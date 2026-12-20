package com.strada.game.input;

import com.strada.game.vehicle.VehicleState;

/** Validates the haptic level model (feedback.js). */
public final class FeedbackTest {
    private static int checks, failures;

    private static VehicleState car(double vel) {
        VehicleState s = new VehicleState(0);
        s.vel = vel;
        s.ride = new VehicleState.Ride();
        for (int i = 0; i < 4; i++) {
            s.ride.wheels[i] = new VehicleState.Wheel(i < 2 ? -1 : 1, i % 2 == 0 ? -1 : 1);
        }
        return s;
    }

    public static void main(String[] args) {
        // Idle car: nothing to flush.
        Feedback f = new Feedback();
        VehicleState s = car(0);
        f.sample(s, .016);
        check("idle silent", f.flush(1000) == -1);

        // Impact weight becomes a strong pulse, then rate-limited.
        f.impact(17, false);
        check("impact weight full", Math.abs(f.weight() - 1) < .001);
        f.sample(s, .016);
        int amp = f.flush(1000);
        check("impact flushes", amp > 150);
        check("flush rate limited", f.flush(1010) == -1);
        f.sample(s, .016);
        check("later flush allowed", f.flush(1100) > 0);

        // Scrapes do not buzz.
        Feedback f2 = new Feedback();
        f2.impact(17, true);
        check("scrape ignored", f2.weight() == 0 && f2.flush(1000) == -1);

        // Blowout pulse.
        Feedback f3 = new Feedback();
        f3.blowout();
        check("blowout weight", Math.abs(f3.weight() - .76) < .001);

        // Rolling joint load produces weak rumble at speed only.
        Feedback f4 = new Feedback();
        VehicleState fast = car(20);
        fast.ride.wheels[0].joint = 1;
        f4.sample(fast, .016);
        check("joint weak at speed", f4.weak() > .1);
        Feedback f5 = new Feedback();
        VehicleState parked = car(0);
        parked.ride.wheels[0].joint = 1;
        f5.sample(parked, .016);
        check("joint silent parked", f5.weak() == 0);

        // Stop clears everything.
        f4.stop();
        check("stop clears", f4.weak() == 0 && f4.strong() == 0 && f4.flush(5000) == -1);

        System.out.printf("%d checks, %d failures%n", checks, failures);
        if (failures > 0) System.exit(1);
        System.out.println("Feedback PASS");
    }

    private static void check(String name, boolean ok) {
        checks++;
        if (!ok) {
            failures++;
            System.out.println("FAIL " + name);
        }
    }
}
