package com.strada.game.engine;

import com.strada.game.vehicle.VehicleState;

/** Validates the incident slow-motion curves against incident.js. */
public final class IncidentTest {
    private static int checks, failures;

    public static void main(String[] args) {
        VehicleState s = new VehicleState(0);
        check("rate 1 when not wrecked", Incident.impactRate(s, false, false) == 1);
        s.wrecked = true;
        s.wreckTime = 0;
        s.incident = Incident.capture(0, 0, 1, 0, true, false, false, true);
        check("capture produced", s.incident != null);
        double r0 = Incident.impactRate(s, false, false);
        check("rate(0) ~ .302", Math.abs(r0 - .302) < .001);
        s.wreckTime = Incident.WRECK_DURATION;
        check("rate(end) ~ 1", Math.abs(Incident.impactRate(s, false, false) - 1) < .001);
        check("rate 1 in race", Incident.impactRate(s, true, false) == 1);
        check("repair remaining at end 0", Incident.timeToRepair(s, false, false) < .01);
        s.wreckTime = 0;
        double rem = Incident.timeToRepair(s, false, false);
        check("repair remaining plausible", rem > 5.4 && rem < 8.4);
        s.incident = null;
        check("no dilation without incident", Incident.impactRate(s, false, false) == 1);

        Incident.Capture c = Incident.capture(2.0, .1, -1, 0, true, false, false, true);
        check("barrier side priority", c.side == 1);
        c = Incident.capture(0, .1, 1, -1.53, true, false, false, true);
        check("centre hit opposes x", c.side == -1);
        check("end from front hit", Math.abs(c.end - 1) < .001);
        check("not critical -> null", Incident.capture(0, 0, 1, 0, true, false, false, false) == null);
        check("racing -> null", Incident.capture(0, 0, 1, 0, true, true, false, true) == null);

        Incident.Capture v = Incident.impactView(c, 0, false, false);
        double expectedAz = -1 * (Math.PI * .5 + .497 - .176) + c.angle * .68;
        check("azimuth at t0", Math.abs(v.azimuth - expectedAz) < .001);
        double radius0 = v.radius;
        check("radius grows", Incident.impactView(c, 4.8, false, false).radius > radius0);
        check("view null in race", Incident.impactView(c, 0, true, false) == null);

        System.out.printf("%d checks, %d failures%n", checks, failures);
        if (failures > 0) System.exit(1);
        System.out.println("Incident PASS");
    }

    private static void check(String name, boolean ok) {
        checks++;
        if (!ok) {
            failures++;
            System.out.println("FAIL " + name);
        }
    }
}
