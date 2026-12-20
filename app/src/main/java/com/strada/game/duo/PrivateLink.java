package com.strada.game.duo;

/**
 * Port of the PrivateLink state machine from private-link.js: the lobby
 * handshake (claim/admit), the clock-offset estimate, the one-request-at-a-
 * time sync loop with its backoff schedule, and the direct WebRTC route
 * (offers, sealed signals, unreliable frames).
 *
 * <p>Networking is injected: {@link Hooks#call} performs the /api/drive
 * request and returns a parsed {@link Row}, and {@link Peer} is the WebRTC
 * data channel (implemented on Android by {@code RtcDirect}, faked in
 * tests). Nothing here touches threads or the network directly.
 */
public final class PrivateLink {

    /** A parsed /api/drive response row (only the fields the link uses). */
    public static final class Row {
        public long now;
        public long start;
        public long expires;
        public long seen;
        public Object setup;
        public int pin;
        public String signal;
        public String frame;
        public String mine;
    }

    /** One outstanding direct-connection route (WebRTC data channel). */
    public interface Peer {
        boolean ready();

        long last();

        void send(String data);

        void close();

        void offer();

        void accept(String signal);
    }

    /** Host-provided side effects and the injected transport. */
    public interface Hooks {
        long now();

        Row call(String op, Integer pin, String signal, String frame) throws LinkError;

        void start(Row row);

        boolean receive(String frame, long clock);

        String frame(long clock);

        void changed();

        void end(String reason);

        Peer peer(PrivateLink link);

        /** Blocking wait used by the claim retry (tests override). */
        default void sleep(long ms) throws InterruptedException {
            Thread.sleep(ms);
        }

        /** Fresh four-digit verification pin (tests override for determinism). */
        default String randomPin() {
            java.security.SecureRandom rng = new java.security.SecureRandom();
            StringBuilder sb = new StringBuilder();
            for (int i = 0; i < 4; i++) sb.append(rng.nextInt(10));
            return sb.toString();
        }
    }

    /** Error with the original's reason words (network, closed, request, busy, away...). */
    public static final class LinkError extends Exception {
        public final String reason;

        public LinkError(String reason) {
            super(reason);
            this.reason = reason;
        }
    }

    public final String code;
    public final int seat;
    public final boolean host;
    public final String key;
    private final Hooks hooks;
    private final boolean allowRTC;

    private boolean running = true;
    private long start;
    private double offset;
    private final double[][] samples = new double[12][];
    private int sampleCount;
    private long lastFrame = Long.MIN_VALUE;
    private int pin = -1;
    private String signal;
    private int failures;
    private boolean linked;
    private long nextOffer;
    private long lastContact;
    private String room;
    private Peer peer;
    private boolean busy;
    private boolean again;
    private long nextSyncAt = Long.MAX_VALUE;
    private long nextTxAt;
    private boolean accepting;
    private boolean entering;

    public PrivateLink(String code, int seat, String key, boolean direct, Hooks hooks) {
        this.code = InviteCode.normalizeCode(code);
        this.seat = seat;
        this.host = seat == 0;
        this.key = key;
        this.allowRTC = direct;
        this.hooks = hooks;
    }

    /** Estimated remote/server clock in milliseconds. */
    public long clock() {
        return hooks.now() + Math.round(offset);
    }

    /** True while fresh frames arrive over the direct route. */
    public boolean fast() {
        return peer != null && peer.ready() && hooks.now() - peer.last() < 1020;
    }

    public long start() {
        return start;
    }

    public int pin() {
        return pin;
    }

    public String room() {
        return room;
    }

    public long expires() {
        return expiresAt;
    }

    private long expiresAt;

    public int failures() {
        return failures;
    }

    public boolean linked() {
        return linked;
    }

    public boolean running() {
        return running;
    }

    /** Earliest time the next sync may run (tests drive the clock). */
    public long nextSyncAt() {
        return nextSyncAt;
    }

    public String signal() {
        return signal;
    }

    public Peer peerHandle() {
        return peer;
    }

    /** Direct route published a sealed signal: hand it to the next sync. */
    public void publishSignal(String packet) {
        signal = packet;
        wake(0);
    }

    /** The data channel opened: the pending signal is no longer needed. */
    public void clearSignal() {
        signal = null;
        wake(0);
    }

    /** duo.js connect(): claim (host) or join (guest) the room. */
    public void begin(String op) throws LinkError {
        if (code.isEmpty() || !InviteCode.validTicket(key) || (seat != 0 && seat != 1)) {
            throw new LinkError("request");
        }
        room = InviteCode.roomId(code);
        String joinPin = op.equals("join") ? hooks.randomPin() : null;
        entering = true;
        Row result;
        try {
            result = claim(op, joinPin);
        } finally {
            entering = false;
        }
        if (!running || result == null) return;
        linked = true;
        process(result);
        wake(0);
    }

    private Row claim(String op, String joinPin) throws LinkError {
        try {
            return call(op, joinPin);
        } catch (LinkError e) {
            if (!"network".equals(e.reason) || !running) throw e;
            try {
                hooks.sleep(350);
            } catch (InterruptedException ie) {
                Thread.currentThread().interrupt();
                throw e;
            }
            if (!running) return null;
            return call(op, joinPin);
        }
    }

    private Row call(String op, String joinPin) throws LinkError {
        // The join pin rides in the request; keep it on the pin field until admitted.
        Integer sentPin = null;
        if (joinPin != null) {
            pin = Integer.parseInt(joinPin);
            sentPin = pin;
        }
        return hooks.call(op, sentPin, null, null);
    }

    /** Host admits the guest once both screens show the same pin. */
    public void admit() throws LinkError {
        if (!host || start != 0 || pin < 0 || accepting || !running) return;
        accepting = true;
        try {
            Row result = hooks.call("admit", pin, null, null);
            if (running) process(result);
        } finally {
            accepting = false;
        }
        wake(0);
    }

    /** A data-channel frame arrived from the other car. */
    public boolean receive(String frame) {
        if (!running || start == 0 || frame == null || frame.length() > 1800) return false;
        if (hooks.receive(frame, clock())) {
            lastFrame = hooks.now();
            return true;
        }
        return false;
    }

    /** Applies a server row (private-link.js process()). */
    public void process(Row row) {
        if (!running || row == null) return;
        failures = 0;
        lastContact = hooks.now();
        expiresAt = row.expires;
        setup = row.setup;
        if (row.pin >= 0) pin = row.pin;
        if (start == 0 && row.start != 0) {
            start = row.start;
            hooks.start(row);
            if (allowRTC) {
                peer = hooks.peer(this);
                if (peer != null && host) peer.offer();
                nextOffer = hooks.now() + 14500;
            }
            nextTxAt = hooks.now();
        }
        if (start != 0) {
            if (row.signal != null && peer != null) peer.accept(row.signal);
            if (!fast() && row.frame != null) receive(row.frame);
            if (peer != null && host && !fast() && hooks.now() > nextOffer) {
                nextOffer = hooks.now() + 30000;
                peer.offer();
            }
        }
        hooks.changed();
    }

    private Object setup;

    public Object setup() {
        return setup;
    }

    /** Schedules the next sync attempt. */
    public void wake(long ms) {
        if (!running || !linked) return;
        if (busy) {
            again = true;
            return;
        }
        nextSyncAt = hooks.now() + ms;
    }

    /** Call regularly: runs sync() when it is due. */
    public void tick() {
        if (running && !busy && hooks.now() >= nextSyncAt) sync();
    }

    /** Sends a direct frame every 45 ms once the channel is open. */
    public void transmit() {
        if (!running || start == 0 || peer == null || !peer.ready()) return;
        long now = hooks.now();
        if (now < nextTxAt) return;
        nextTxAt = now + 45;
        String f = hooks.frame(clock());
        peer.send(f != null ? f : ".");
    }

    /** One relay request (private-link.js sync()). */
    public void sync() {
        if (!running || busy) return;
        busy = true;
        boolean direct = fast();
        long t = hooks.now();
        String sent = signal;
        try {
            String frame = start != 0 ? hooks.frame(clock()) : null;
            Row result = hooks.call("sync", null, sent, frame);
            if (!running) return;
            if (java.util.Objects.equals(sent, signal)) signal = null;
            process(result);
        } catch (LinkError e) {
            if (!running) return;
            if ("closed".equals(e.reason) || "request".equals(e.reason)) {
                stop("closed");
                return;
            }
            failures++;
            hooks.changed();
            if (hooks.now() - lastContact >= 120000) {
                stop("network");
                return;
            }
        } finally {
            busy = false;
        }
        long elapsed = hooks.now() - t;
        long ms;
        if (again) ms = 0;
        else if (failures > 0) ms = Math.min(4100, failures * 720L);
        else if (start == 0) ms = Math.max(300, 870 - elapsed);
        else if (direct && fast()) ms = 3200;
        else ms = Math.max(12, 172 - elapsed);
        again = false;
        wake(ms);
    }

    /** duo.js disconnect(): polite bye, stop, then close the room. */
    public void leave() {
        if (!running) return;
        if (peer != null) peer.send("bye");
        stop(null);
        if (room != null) {
            try {
                hooks.call("close", null, null, null);
            } catch (LinkError e) {
                try {
                    hooks.sleep(150);
                    hooks.call("close", null, null, null);
                } catch (LinkError | InterruptedException ignored) {
                    // Best effort, as in the original.
                }
            }
        }
    }

    public void stop(String reason) {
        if (!running) return;
        running = false;
        nextSyncAt = Long.MAX_VALUE;
        if (peer != null) {
            peer.close();
            peer = null;
        }
        if (reason != null) hooks.end(reason);
    }

    /** The best-RTT sample decides the offset (min lag). */
    public void sample(long lag, double estimate) {
        if (sampleCount == samples.length) {
            System.arraycopy(samples, 1, samples, 0, samples.length - 1);
            sampleCount--;
        }
        samples[sampleCount++] = new double[]{lag, estimate};
        int best = 0;
        for (int i = 1; i < sampleCount; i++) {
            if (samples[i][0] < samples[best][0]) best = i;
        }
        offset = samples[best][1];
    }

    public double offset() {
        return offset;
    }

    public long lastFrame() {
        return lastFrame;
    }

    /** pairCode in duo.js: "1234" reads as "12 34". */
    public static String pairText(int pin) {
        String s = String.format("%04d", Math.max(0, pin));
        return s.substring(0, 2) + " " + s.substring(2);
    }
}
