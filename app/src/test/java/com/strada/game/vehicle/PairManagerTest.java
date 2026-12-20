package com.strada.game.vehicle;

/** Validates the pair-drive frame codec, validation and interpolation. */
public final class PairManagerTest {
    private static int checks, failures;

    private static void check(String name, boolean ok) {
        checks++;
        if (!ok) { failures++; System.out.println("FAIL " + name); }
    }

    private static VehicleState car(int id, double d, double l, double vel, double yaw) {
        VehicleState s = new VehicleState(id);
        s.d = d;
        s.l = l;
        s.vel = vel;
        s.yaw = yaw;
        s.rot = 0.1;
        s.steer = 0.2;
        s.brakeLight = 1;
        s.frontWheel = 1.1;
        s.rearWheel = 1.2;
        s.bodyWear = 0.3;
        return s;
    }

    public static void main(String[] args) {
        long now = 1_000_000;

        // 1. Round trip: the sender's frame decodes on the peer.
        PairManager sender = new PairManager();
        PairManager peer = new PairManager();
        VehicleState local = car(1, 500, 1.4, 27.5, 0.2);
        String frame = sender.frame(local, now, false);
        check("frame is an array", frame.startsWith("[") && frame.endsWith("]"));
        check("frame accepted", peer.receive(frame, now));
        check("peer active", peer.active());
        check("car id", peer.remote().carId == 1);
        check("d snap", Math.abs(peer.remote().d - 500) < 1e-3);
        check("l snap", Math.abs(peer.remote().l - 1.4) < 1e-3);
        check("speed snap", Math.abs(peer.remote().vel - 27.5) < 1e-3);
        check("brake light", peer.remote().brakeLight == 1);

        // 2. Stale stamp is rejected; a newer one is accepted.
        check("stale rejected", !peer.receive(frame, now));
        String newer = sender.frame(local, now + 45, false);
        check("newer accepted", peer.receive(newer, now + 45));

        // 3. Malformed and out-of-range frames are rejected.
        check("empty rejected", !peer.receive("[]", now));
        check("non-array rejected", !peer.receive("{\"a\":1}", now));
        check("short rejected", !peer.receive("[1,2,3]", now));
        String badVersion = frame.replaceFirst("\\[1,", "[2,");
        check("version rejected", !peer.receive(badVersion, now + 500));
        String badL = sender.frame(car(1, 500, 40, 20, 0), now + 900, false);
        check("l range rejected", !peer.receive(badL, now + 900));
        String badSpeed = sender.frame(car(1, 500, 1, 400, 0), now + 1400, false);
        check("speed range rejected", !peer.receive(badSpeed, now + 1400));
        check("too old rejected", !peer.receive(sender.frame(local, now + 20000, false), now + 40000));

        // 4. Interpolation moves the remote car toward the target.
        PairManager smooth = new PairManager();
        VehicleState moving = car(0, 100, 0, 30, 0);
        smooth.receive(smoothSenderFrame(moving, 2_000_000), 2_000_000);
        double before = smooth.remote().d;
        for (int i = 0; i < 30; i++) smooth.step(car(0, before, 0, 30, 0), 1 / 120.0);
        check("remote advanced", smooth.remote().d > before);
        check("remote speed converges", Math.abs(smooth.remote().vel - 30) < 1.5);

        // 5. Dead reckoning keeps the remote car moving after the last frame.
        PairManager dead = new PairManager();
        dead.receive(deadSenderFrame(car(0, 1000, 0, 40, 0), 3_000_000), 3_000_000);
        double at = dead.remote().d;
        for (int i = 0; i < 12; i++) dead.step(car(0, at, 0, 40, 0), 1 / 120.0);
        check("dead reckoning moves", dead.remote().d > at);
        // After the frame ages out the car is no longer active.
        for (int i = 0; i < 200; i++) dead.step(car(0, at, 0, 40, 0), 1 / 60.0);
        check("ages out", !dead.active());

        System.out.printf("%d checks, %d failures%n", checks, failures);
        if (failures > 0) System.exit(1);
        System.out.println("PairManager PASS");
    }

    private static String smoothSenderFrame(VehicleState s, long now) {
        return new PairManager().frame(s, now, false);
    }

    private static String deadSenderFrame(VehicleState s, long now) {
        return new PairManager().frame(s, now, false);
    }
}
