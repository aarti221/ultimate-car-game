package com.strada.game.vehicle;

import com.strada.game.world.Route;

/** Validates the physics race opponents (race.js pace/plan/navigate). */
public final class RaceManagerTest {
    private static int checks, failures;

    private static VehicleState player(double d, double l, double vel) {
        VehicleState s = new VehicleState(0);
        s.d = d;
        s.l = l;
        s.vel = vel;
        s.mode = "race";
        return s;
    }

    public static void main(String[] args) {
        RaceManager rm = new RaceManager();
        VehicleState p = player(0, 1.67, 0);
        rm.resetRace(p, 0);
        VehicleState[] rivals = rm.rivals();
        check("grid front row", rivals[0].d == 35 && rivals[1].d == 35);
        check("grid sides", rivals[0].l == -1.67 && rivals[1].l == 1.67);
        check("grid tail", rivals[4].d == 0);
        check("player last at start", rm.place(p) >= 5);
        p.d = 100;
        check("player leads past grid", rm.place(p) == 1);
        p.d = 0;

        // Rivals launch and drive themselves forward.
        double[] before = new double[5];
        for (int i = 0; i < 5; i++) before[i] = rivals[i].d;
        for (int f = 0; f < 240; f++) rm.step(p, 1 / 60.0);
        boolean allMoved = true;
        for (int i = 0; i < 5; i++) allMoved &= rivals[i].d > before[i] + 5 && rivals[i].vel > 1;
        check("rivals launch", allMoved);

        // A slow car directly ahead caps the target speed.
        RaceManager rm2 = new RaceManager();
        VehicleState p2 = player(5015, rivals[0].l, 0);
        VehicleState t = new VehicleState(1);
        rm2.resetRace(p2, 0);
        // Place a fresh rival 15 m behind the stationary player at speed.
        VehicleState r0 = rm2.rivals()[0];
        r0.d = 5000;
        r0.l = p2.l;
        r0.vel = 25;
        p2.d = 5015;
        p2.l = r0.l;
        p2.vel = 0;
        for (int f = 0; f < 30; f++) rm2.step(p2, 1 / 60.0);
        check("follow caps speed", r0.aiTargetSpeed < 10);

        // Pace slows for a curved section.
        double curveD = -1;
        for (double d = 500; d < Route.LENGTH - 300; d += 25) {
            if (Math.abs(Route.curve(d)) > .006) { curveD = d; break; }
        }
        check("found a curve", curveD > 0);
        if (curveD > 0) {
            RaceManager rm3 = new RaceManager();
            VehicleState p3 = player(0, 1.67, 0);
            rm3.resetRace(p3, 0);
            VehicleState r = rm3.rivals()[0];
            r.d = curveD;
            r.vel = 45;
            p3.d = curveD - 5000; // keep the player out of the plan
            if (p3.d < 0) p3.d = 0;
            for (int f = 0; f < 30; f++) rm3.step(p3, 1 / 60.0);
            check("pace limits in curve", r.aiTargetSpeed < 48.6);
        }

        // Wrecked rivals repair at rest after 5 s.
        RaceManager rm4 = new RaceManager();
        VehicleState p4 = player(0, 1.67, 0);
        rm4.resetRace(p4, 0);
        VehicleState rw = rm4.rivals()[2];
        rw.d = 5000;
        rw.vel = 0;
        rw.wrecked = true;
        rw.wreckTime = 5.0;
        rm4.step(p4, 1 / 60.0);
        check("wreck repaired", !rw.wrecked);
        check("repair keeps station", rw.d == 5000);

        System.out.printf("%d checks, %d failures%n", checks, failures);
        if (failures > 0) System.exit(1);
        System.out.println("RaceManager PASS");
    }

    private static void check(String name, boolean ok) {
        checks++;
        if (!ok) {
            failures++;
            System.out.println("FAIL " + name);
        }
    }
}
