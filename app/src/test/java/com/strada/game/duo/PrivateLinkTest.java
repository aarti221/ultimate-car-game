package com.strada.game.duo;

/**
 * Validates the PrivateLink port: lobby handshake, clock-offset sample
 * selection, one-request-at-a-time sync with the original backoff
 * schedule, direct-route fast detection, 45 ms transmit cadence and the
 * leave path.
 */
public final class PrivateLinkTest {
    private static int checks, failures;

    private static void check(String name, boolean ok) {
        checks++;
        if (!ok) { failures++; System.out.println("FAIL " + name); }
    }

    private static final class FakePeer implements PrivateLink.Peer {
        boolean ready = true;
        long last;
        int offers, accepts, sent, closed;
        String lastAccept;

        public boolean ready() { return ready; }
        public long last() { return last; }
        public void send(String data) { sent++; }
        public void close() { closed++; }
        public void offer() { offers++; }
        public void accept(String signal) { accepts++; lastAccept = signal; }
    }

    private static final class FakeHooks implements PrivateLink.Hooks {
        long now = 1000;
        PrivateLink link;
        final FakePeer peer = new FakePeer();
        final java.util.ArrayList<String> ops = new java.util.ArrayList<>();
        final java.util.ArrayList<Integer> pins = new java.util.ArrayList<>();
        final java.util.ArrayList<String> signals = new java.util.ArrayList<>();
        final java.util.ArrayList<String> framesSent = new java.util.ArrayList<>();
        final java.util.ArrayList<String> framesReceived = new java.util.ArrayList<>();
        final java.util.ArrayList<String> ends = new java.util.ArrayList<>();
        final java.util.ArrayDeque<PrivateLink.Row> script = new java.util.ArrayDeque<>();
        PrivateLink.LinkError error;
        int starts, changed;
        String pin = "1234";
        String outgoingFrame = "[1,2]";

        public long now() { return now; }

        public PrivateLink.Row call(String op, Integer pin, String signal, String frame)
                throws PrivateLink.LinkError {
            ops.add(op);
            pins.add(pin);
            signals.add(signal);
            if (frame != null) framesSent.add(frame);
            if (error != null) {
                PrivateLink.LinkError e = error;
                error = null;
                throw e;
            }
            if (script.isEmpty()) {
                PrivateLink.Row row = new PrivateLink.Row();
                row.now = now;
                return row;
            }
            return script.pollFirst();
        }

        public void start(PrivateLink.Row row) { starts++; }

        public boolean receive(String frame, long clock) {
            framesReceived.add(frame);
            return true;
        }

        public String frame(long clock) { return outgoingFrame; }

        public void changed() { changed++; }

        public void end(String reason) { ends.add(reason); }

        public PrivateLink.Peer peer(PrivateLink link) { return peer; }

        public void sleep(long ms) { }

        public String randomPin() { return pin; }
    }

    private static PrivateLink.Row row(long start, String signal, String frame) {
        PrivateLink.Row r = new PrivateLink.Row();
        r.start = start;
        r.signal = signal;
        r.frame = frame;
        r.pin = -1;
        return r;
    }

    public static void main(String[] args) throws Exception {
        String code = "ABCDEFGH2345";
        String key = InviteCode.newTicket();

        // 1. Input validation mirrors begin()'s request error.
        FakeHooks h = new FakeHooks();
        PrivateLink bad = new PrivateLink("", 0, key, false, h);
        boolean rejected = false;
        try { bad.begin("create"); } catch (PrivateLink.LinkError e) { rejected = e.reason.equals("request"); }
        check("empty code rejected", rejected);
        bad = new PrivateLink(code, 2, key, false, h);
        rejected = false;
        try { bad.begin("create"); } catch (PrivateLink.LinkError e) { rejected = e.reason.equals("request"); }
        check("bad seat rejected", rejected);
        bad = new PrivateLink(code, 0, "short", false, h);
        rejected = false;
        try { bad.begin("create"); } catch (PrivateLink.LinkError e) { rejected = e.reason.equals("request"); }
        check("bad ticket rejected", rejected);

        // 2. Host create: claim op, room id derived, start hook + offer.
        h = new FakeHooks();
        PrivateLink host = new PrivateLink(code, 0, key, true, h);
        h.link = host;
        h.script.add(row(5000, null, null));
        host.begin("create");
        check("host create op", h.ops.get(0).equals("create"));
        check("room id derived", host.room().equals(InviteCode.roomId(code)));
        check("start hook", h.starts == 1);
        check("host offered", h.peer.offers == 1);
        check("start recorded", host.start() == 5000);
        check("linked", host.linked());

        // 3. Guest join sends the generated pin and never offers.
        h = new FakeHooks();
        PrivateLink guest = new PrivateLink(code, 1, key, true, h);
        h.script.add(row(5000, null, null));
        guest.begin("join");
        check("guest join op", h.ops.get(0).equals("join"));
        check("join pin sent", h.pins.get(0) != null && h.pins.get(0) == 1234);
        check("guest did not offer", h.peer.offers == 0);

        // 4. Clock samples: the smallest lag decides the offset.
        host.sample(120, 40);
        host.sample(30, 15);
        host.sample(80, 25);
        check("best sample offset", host.offset() == 15);

        // 5. fast(): ready peer and a frame within 1020 ms.
        h = new FakeHooks();
        PrivateLink link = new PrivateLink(code, 0, key, true, h);
        h.script.add(row(5000, null, null));
        link.begin("create");
        h.peer.last = h.now;
        check("fast while fresh", link.fast());
        h.now += 1100;
        check("stale after 1020 ms", !link.fast());

        // 6. Transmit cadence: 45 ms between sends over the direct route.
        h = new FakeHooks();
        link = new PrivateLink(code, 0, key, true, h);
        h.script.add(row(5000, null, null));
        link.begin("create");
        h.peer.last = h.now;
        int before = h.peer.sent;
        link.transmit();
        link.transmit();
        check("one send per 45 ms", h.peer.sent == before + 1);
        h.now += 45;
        link.transmit();
        check("second send after 45 ms", h.peer.sent == before + 2);

        // 7. Sync scheduling before start: max(300, 870 - elapsed).
        h = new FakeHooks();
        link = new PrivateLink(code, 0, key, true, h);
        h.script.add(row(0, null, null)); // begin: no start yet
        link.begin("create");
        long scheduled = link.nextSyncAt();
        h.now = scheduled;
        link.sync(); // instant call -> elapsed 0 -> 870
        check("pre-start backoff 870", link.nextSyncAt() == h.now + 870);

        // 8. Failure backoff: 720 ms per failure, capped at 4100.
        h.error = new PrivateLink.LinkError("network");
        h.now = link.nextSyncAt();
        link.sync();
        check("failure backoff 720", link.nextSyncAt() == h.now + 720);
        h.error = new PrivateLink.LinkError("network");
        h.now = link.nextSyncAt();
        link.sync();
        check("second failure 1440", link.nextSyncAt() == h.now + 1440);
        for (int i = 0; i < 10; i++) {
            h.error = new PrivateLink.LinkError("network");
            h.now = link.nextSyncAt();
            link.sync();
        }
        check("failure cap 4100", link.nextSyncAt() == h.now + 4100);

        // 9. A 'closed' error stops the link with the closed reason.
        h = new FakeHooks();
        link = new PrivateLink(code, 0, key, true, h);
        h.script.add(row(0, null, null));
        link.begin("create");
        h.error = new PrivateLink.LinkError("closed");
        h.now = link.nextSyncAt();
        link.sync();
        check("closed stops", !link.running());
        check("closed reported", h.ends.contains("closed"));

        // 10. Signal is handed to sync once and cleared.
        h = new FakeHooks();
        link = new PrivateLink(code, 0, key, true, h);
        h.script.add(row(5000, null, null));
        link.begin("create");
        link.publishSignal("SEALED");
        h.now = link.nextSyncAt();
        link.sync();
        check("signal sent", "SEALED".equals(h.signals.get(h.signals.size() - 1)));
        check("signal cleared", link.signal() == null);

        // 11. Leave sends bye, closes the room and ends quietly.
        h = new FakeHooks();
        link = new PrivateLink(code, 0, key, true, h);
        h.script.add(row(5000, null, null));
        link.begin("create");
        int sentBefore = h.peer.sent;
        link.leave();
        check("bye sent", h.peer.sent == sentBefore + 1);
        check("peer closed", h.peer.closed >= 1);
        check("close op", h.ops.contains("close"));
        check("no end reason", h.ends.isEmpty());
        check("not running", !link.running());

        // 12. Pair code formatting.
        check("pair text", PrivateLink.pairText(1234).equals("12 34"));
        check("pair text pads", PrivateLink.pairText(7).equals("00 07"));

        System.out.printf("%d checks, %d failures%n", checks, failures);
        if (failures > 0) System.exit(1);
        System.out.println("PrivateLink PASS");
    }
}
