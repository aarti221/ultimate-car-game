package com.strada.game.vehicle;

import com.strada.game.physics.VehiclePhysics;

/** Validates the cruise autopilot planner (traffic.js cruiseControls). */
public final class CruiseTest {
    private static int checks, failures;

    private static VehicleState player(double d, double l, double vel) {
        VehicleState s = new VehicleState(0);
        s.d = d;
        s.l = l;
        s.vel = vel;
        s.autopilot = true;
        return s;
    }

    private static TrafficSystem.Car car(boolean oncoming, double d, double l, double speed) {
        TrafficSystem.Car c = new TrafficSystem.Car();
        c.model = 0;
        c.oncoming = oncoming;
        c.d = d;
        c.l = l;
        c.speed = speed;
        return c;
    }

    public static void main(String[] args) {
        VehiclePhysics.Controls out = new VehiclePhysics.Controls();

        // Free road: accelerates toward the route ceiling, stays in lane.
        VehicleState s = player(5000, 1.866, 10);
        CruiseControl.apply(s, new TrafficSystem.Car[0], .016, out);
        check("free road sets target", s.cruiseTarget > 20);
        check("free road throttles", out.throttle > 0 && out.brake == 0);
        check("free road steers to lane", Math.abs(out.turn) < .5);

        // Blocked by a slow car ahead in the cruise lane.
        VehicleState s2 = player(5000, 1.866, 20);
        TrafficSystem.Car blocked = car(false, 5030, 1.9, 5);
        CruiseControl.apply(s2, new TrafficSystem.Car[]{blocked}, .016, out);
        check("blocked slows target", s2.cruiseTarget < 20);
        check("blocked handled", s2.passing == null || s2.passing == blocked);

        // Stationary obstacle close ahead at low speed: full stop output.
        s2.vel = .5;
        blocked.d = 5008;
        blocked.speed = 0;
        s2.nextPlan = 0; // force replan
        CruiseControl.apply(s2, new TrafficSystem.Car[]{blocked}, .016, out);
        check("stop target zero", s2.cruiseTarget < .38);
        check("stop brakes", out.throttle == 0 && out.brake > .3);

        // Passing reservation: faster player, slow car ahead, clear oncoming.
        VehicleState s3 = player(5000, 1.866, 20);
        TrafficSystem.Car slow = car(false, 5020, 1.9, 8);
        TrafficSystem.Car farOncoming = car(true, 6000, -1.9, 15);
        CruiseControl.apply(s3, new TrafficSystem.Car[]{slow, farOncoming}, .016, out);
        check("pass reserved", s3.passing == slow);
        CruiseControl.apply(s3, new TrafficSystem.Car[]{slow, farOncoming}, 1.0, out);
        check("lane swings to passing lane", s3.cruiseLane < 0);

        // Passing completes once the passed car falls behind: lane returns.
        slow.d = 4979; // 21 m behind
        s3.nextPlan = 0;
        CruiseControl.apply(s3, new TrafficSystem.Car[]{slow, farOncoming}, 1.0, out);
        check("pass cleared", s3.passing == null);
        check("lane returns right", s3.cruiseLane > 0);

        // Steering correction pulls toward the cruise lane.
        VehicleState s4 = player(5000, 0.5, 15);
        CruiseControl.apply(s4, new TrafficSystem.Car[0], .016, out);
        check("correction turns right", out.turn > .2);

        System.out.printf("%d checks, %d failures%n", checks, failures);
        if (failures > 0) System.exit(1);
        System.out.println("Cruise PASS");
    }

    private static void check(String name, boolean ok) {
        checks++;
        if (!ok) {
            failures++;
            System.out.println("FAIL " + name);
        }
    }
}
