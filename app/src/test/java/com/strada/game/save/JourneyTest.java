package com.strada.game.save;

import com.strada.game.vehicle.VehicleState;

/** Validates the free-drive bookmark rules (journey.js). */
public final class JourneyTest {
    private static int checks, failures;

    private static final class FakeStore implements Journey.Store {
        int value;
        FakeStore(int v) { value = v; }
        public int get() { return value; }
        public void put(int d) { value = d; }
        public void clear() { value = 0; }
    }

    private static VehicleState car(double d) {
        VehicleState s = new VehicleState(0);
        s.d = d;
        s.vel = 20;
        return s;
    }

    public static void main(String[] args) {
        // No stored bookmark: nothing to continue from.
        FakeStore store = new FakeStore(0);
        Journey j = new Journey(store);
        check("empty not available", !j.available() && j.saved() == 0);

        // Stored bookmark loads as available.
        Journey j2 = new Journey(new FakeStore(5000));
        check("stored available", j2.available() && j2.saved() == 5000);
        check("option from start", j2.option(car(0)) == 5000);
        check("option suppressed near bookmark", j2.option(car(5030)) == 0);

        // Invalid stored values are rejected.
        check("too small rejected", new Journey(new FakeStore(50)).saved() == 0);
        check("too far rejected", new Journey(new FakeStore(23990)).saved() == 0);

        // Checkpoint writes after travelling 180 m from the last mark.
        FakeStore store3 = new FakeStore(0);
        Journey j3 = new Journey(store3);
        VehicleState s = car(1000);
        j3.begin(s);
        s.d = 1100;
        j3.checkpoint(s);
        check("too soon suppressed", store3.value == 0);
        s.d = 1300;
        j3.checkpoint(s);
        check("checkpoint written", store3.value == 1300 && j3.saved() == 1300);
        check("checkpoint clears availability", !j3.available());

        // Moving backwards keeps the last mark until 180 m is travelled.
        s.d = 1400;
        j3.checkpoint(s);
        check("further mark suppressed", store3.value == 1300);

        // Damage/wear guards.
        s.d = 1600;
        s.bodyWear = .8;
        j3.checkpoint(s);
        check("worn car not bookmarked", store3.value == 1300);
        s.bodyWear = 0;
        s.vel = -1;
        j3.checkpoint(s);
        check("reversing not bookmarked", store3.value == 1300);
        s.vel = 20;
        j3.checkpoint(s);
        check("clean run bookmarked", store3.value == 1600);

        // Wrecked cars never checkpoint.
        s.wrecked = true;
        s.d = 1900;
        j3.checkpoint(s);
        check("wrecked not bookmarked", store3.value == 1600);
        s.wrecked = false;

        // Finish clears the bookmark, unless this session began past it.
        j3.finish(s);
        check("finish clears", store3.value == 0 && j3.saved() == 0);

        FakeStore store4 = new FakeStore(2000);
        Journey j4 = new Journey(store4);
        VehicleState s4 = car(9000);
        j4.begin(s4);
        j4.finish(s4);
        check("jump past bookmark keeps it", store4.value == 2000);

        // Trial/race modes never checkpoint.
        VehicleState st = car(3000);
        st.mode = "trial";
        FakeStore store5 = new FakeStore(0);
        Journey j5 = new Journey(store5);
        j5.begin(st);
        st.d = 3400;
        j5.checkpoint(st);
        check("trial not bookmarked", store5.value == 0);

        System.out.printf("%d checks, %d failures%n", checks, failures);
        if (failures > 0) System.exit(1);
        System.out.println("Journey PASS");
    }

    private static void check(String name, boolean ok) {
        checks++;
        if (!ok) {
            failures++;
            System.out.println("FAIL " + name);
        }
    }
}
