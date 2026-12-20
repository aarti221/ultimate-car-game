package com.strada.game.physics;

import com.strada.game.vehicle.TrafficSystem;
import com.strada.game.vehicle.VehicleState;

/** Validates the SAT car-to-car solver (contact.js) behaviour. */
public final class CollisionTest {
    private static int checks, failures;

    private static VehicleState player(double d, double l, double vel) {
        VehicleState s = new VehicleState(0);
        s.d = d;
        s.l = l;
        s.vel = vel;
        return s;
    }

    private static TrafficSystem.Car traffic(int model, boolean oncoming, double d, double l, double speed) {
        TrafficSystem.Car c = new TrafficSystem.Car();
        c.model = model;
        c.oncoming = oncoming;
        c.d = d;
        c.l = l;
        c.speed = speed;
        return c;
    }

    public static void main(String[] args) {
        // Rear-end: faster player strikes a slower same-direction car.
        VehicleState p = player(1000, 1.9, 20);
        TrafficSystem.Car t = traffic(0, false, 1003.6, 1.9, 5);
        CollisionSystem.vehicleContact(p, t);
        check("rear-end slows player", p.vel < 20);
        check("rear-end pushes traffic", t.speed > 5);
        check("rear-end records contact", p.contact != null);
        check("traffic delayed after hit", t.delay > 0);

        // No overlap: nothing changes.
        VehicleState p2 = player(1000, 1.9, 20);
        TrafficSystem.Car t2 = traffic(0, false, 1014, 1.9, 5);
        CollisionSystem.vehicleContact(p2, t2);
        check("far car untouched", p2.vel == 20 && t2.speed == 5);

        // Moving apart: positions separate but no impulse.
        VehicleState p3 = player(1000, 1.9, 5);
        TrafficSystem.Car t3 = traffic(0, false, 1003.6, 1.9, 20);
        CollisionSystem.vehicleContact(p3, t3);
        check("separating keeps speeds", p3.vel == 5 && t3.speed == 20);
        check("separating pushes apart", t3.d - p3.d > 3.6);

        // Lateral graze: player drifts into the traffic car's side face.
        VehicleState p4 = player(1000, 0.4, 15);
        p4.sideVel = 2.5;
        TrafficSystem.Car t4 = traffic(0, false, 1000.4, 2.0, 15);
        CollisionSystem.vehicleContact(p4, t4);
        check("graze deflects player", p4.sideVel < 2.5);
        check("graze deflects traffic", t4.sideVel > .01);

        // Very hard hit: both cars wreck (deltaV >= 15).
        VehicleState p5 = player(1000, 1.9, 45);
        TrafficSystem.Car t5 = traffic(0, false, 1003.6, 1.9, 0);
        CollisionSystem.vehicleContact(p5, t5);
        check("critical hit wrecks player", p5.wrecked);
        check("critical hit wrecks traffic", t5.wrecked);

        System.out.printf("%d checks, %d failures%n", checks, failures);
        if (failures > 0) System.exit(1);
        System.out.println("Collision PASS");
    }

    private static void check(String name, boolean ok) {
        checks++;
        if (!ok) {
            failures++;
            System.out.println("FAIL " + name);
        }
    }
}
