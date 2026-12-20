package com.strada.game.duo;

import com.sun.net.httpserver.HttpServer;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * End-to-end private-drive test: two PrivateLink clients talk over HTTP to
 * a live DriveRelay - host create, guest join with the four-digit pin,
 * admission, clock/start propagation, relayed frames, sealed signal
 * hand-off to the direct route, busy rejection and close.
 */
public final class DriveLinkTest {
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

    private static final class Side implements PrivateLink.Hooks {
        final RelayTransport transport;
        PrivateLink link;
        long now = 100000;
        final FakePeer peer = new FakePeer();
        final ArrayList<String> received = new ArrayList<>();
        final ArrayList<String> ends = new ArrayList<>();
        int starts;
        String frameOut = "";

        Side(int port) {
            transport = new RelayTransport("http://127.0.0.1:" + port);
        }

        public long now() { return now; }

        public PrivateLink.Row call(String op, Integer pin, String signal, String frame)
                throws PrivateLink.LinkError {
            return transport.call(op, pin, signal, frame);
        }

        public void start(PrivateLink.Row row) { starts++; }

        public boolean receive(String frame, long clock) {
            received.add(frame);
            return true;
        }

        public String frame(long clock) { return frameOut.isEmpty() ? null : frameOut; }

        public void changed() { }

        public void end(String reason) { ends.add(reason); }

        public PrivateLink.Peer peer(PrivateLink link) { return peer; }

        public void sleep(long ms) { }

        public String randomPin() { return "1234"; }
    }

    private static Side side(int port, PrivateLink[] out, String code, int seat) {
        Side s = new Side(port);
        PrivateLink link = new PrivateLink(code, seat, InviteCode.newTicket(), true, s);
        s.link = link;
        s.transport.attach(link);
        out[0] = link;
        return s;
    }

    public static void main(String[] args) throws Exception {
        HttpServer server = DriveRelay.start(0);
        int port = server.getAddress().getPort();
        try {
            String code = InviteCode.newRoom();
            PrivateLink[] ref = new PrivateLink[1];
            Side hostSide = side(port, ref, code, 0);
            PrivateLink host = ref[0];
            Side guestSide = side(port, ref, code, 1);
            PrivateLink guest = ref[0];

            Map<String, Object> setup = new LinkedHashMap<>();
            setup.put("sector", 0L);
            setup.put("car", 1L);
            hostSide.transport.extras().put("setup", setup);

            host.begin("create");
            check("host linked", host.linked());
            check("host not started", host.start() == 0);

            guest.begin("join");
            check("guest linked", guest.linked());
            check("guest got setup", guest.setup() instanceof Map);
            check("guest pin sent", guest.pin() == 1234);

            host.wake(0);
            host.tick();
            check("host sees pin", host.pin() == 1234);

            host.admit();
            check("host started", host.start() != 0);
            check("host peer offered", hostSide.peer.offers >= 1);

            guest.wake(0);
            guest.tick();
            check("guest started", guest.start() == host.start());

            hostSide.frameOut = "FRAME-HOST";
            host.wake(0);
            host.tick();
            guest.wake(0);
            guest.tick();
            check("guest received host frame", guestSide.received.contains("FRAME-HOST"));

            guestSide.frameOut = "FRAME-GUEST";
            guest.wake(0);
            guest.tick();
            host.wake(0);
            host.tick();
            check("host received guest frame", hostSide.received.contains("FRAME-GUEST"));

            host.publishSignal("SEALED-HOST");
            host.wake(0);
            host.tick();
            guest.wake(0);
            guest.tick();
            check("guest accepted signal", "SEALED-HOST".equals(guestSide.peer.lastAccept));

            // A second host with a different credential is refused.
            PrivateLink[] other = new PrivateLink[1];
            Side otherSide = side(port, other, code, 0);
            boolean busy = false;
            try {
                other[0].begin("create");
            } catch (PrivateLink.LinkError e) {
                busy = e.reason.equals("busy");
            }
            check("second host busy", busy);

            // Host leaves: the room closes and the guest is told.
            host.leave();
            check("host closed room", !host.running());
            guest.wake(0);
            guest.tick();
            check("guest stopped", !guest.running());
            check("guest ended closed", guestSide.ends.contains("closed"));
        } finally {
            server.stop(0);
        }

        System.out.printf("%d checks, %d failures%n", checks, failures);
        if (failures > 0) System.exit(1);
        System.out.println("DriveLink PASS");
    }
}
