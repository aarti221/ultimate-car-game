package com.strada.game.vehicle;

import java.util.Random;

/**
 * Ambient traffic on the Passo Sera road, using the original lite fleet
 * models (0-lite … 5-lite). Same-direction cars cruise in the player's lane
 * side and oncoming cars pass on the other side; cars keep a gap to the car
 * ahead, accelerate away when the player closes in, and recycle around the
 * player's window so the road always feels alive.
 *
 * <p>This is a simplified native traffic model. The original traffic.js
 * adds lane-change negotiation, junction behaviour and per-driver
 * personalities, none of which are ported yet.
 */
public final class TrafficSystem {
    /** Lite fleet models bundled under assets/models/<model>-lite.car. */
    public static final int MODELS = 6;

    public static final class Car {
        public int model;
        public boolean oncoming;
        public double d, l, speed, cruise, spin;
        /** Contact-reaction state (contact.js solve/apply). */
        public double sideVel, rot, pitch, roll, delay;
        public boolean wrecked;
        public double lastImpactTime = -1e9, lastImpactDeltaV;
    }

    private final Car[] cars = new Car[7];
    private final Random random = new Random(0x7FAFF1C);

    public TrafficSystem() {
        for (int i = 0; i < cars.length; i++) {
            cars[i] = new Car();
            cars[i].oncoming = i >= 5;
            cars[i].model = random.nextInt(MODELS);
            cars[i].cruise = cars[i].oncoming ? 10 + random.nextDouble() * 8
                    : 11 + random.nextDouble() * 9;
            cars[i].speed = cars[i].cruise;
            cars[i].l = cars[i].oncoming ? -1.9 : 1.9;
        }
        reset(250);
    }

    public Car[] cars() { return cars; }

    private static void clearContact(Car c) {
        c.wrecked = false;
        c.sideVel = 0;
        c.rot = 0;
        c.pitch = 0;
        c.roll = 0;
        c.delay = 0;
    }

    public void reset(double playerD) {
        for (int i = 0; i < cars.length; i++) {
            Car c = cars[i];
            c.d = playerD + 120 + i * 110 + random.nextDouble() * 60;
            c.spin = 0;
        }
    }

    /** Race grid: five rivals ahead of the player, no recycling. Cars 5-6 park off-screen. */
    public void resetRace() {
        for (int i = 0; i < cars.length; i++) {
            Car c = cars[i];
            if (i < 5) {
                c.oncoming = false;
                c.d = (i + 1) * 9.0;
                c.l = (i % 2 == 0) ? 1.9 : -1.9;
                c.cruise = 24 + i * 1.6 + random.nextDouble() * 1.5;
                c.speed = 0;
            } else {
                c.d = -1000;
                c.speed = 0;
            }
        }
    }

    /** Race update: rivals accelerate to cruise, keep gaps, never recycle. */
    public void updateRace(VehicleState player, double dt) {
        if (dt <= 0) return;
        for (int i = 0; i < 5; i++) {
            Car c = cars[i];
            double target = c.cruise;
            if (c.wrecked || c.delay > 0) target = 0;
            for (int j = 0; j < 5; j++) {
                if (j == i) continue;
                double gap = cars[j].d - c.d;
                if (gap > 0 && gap < 24 && Math.abs(cars[j].l - c.l) < 1.8) {
                    target = Math.min(target, cars[j].speed);
                }
            }
            double distToPlayer = c.d - player.d;
            if (distToPlayer > 0 && distToPlayer < 30 && Math.abs(c.l - player.l) < 1.8) {
                target = Math.min(target, Math.max(player.vel, c.speed));
            }
            c.speed += (target - c.speed) * Math.min(1, (target > c.speed ? 6.5 : 5.0) * dt / Math.max(1, c.speed * .12 + 1));
            if (Math.abs(c.speed) < .01 && target > 1) c.speed = Math.min(target, 6 * dt + .5);
            c.d += c.speed * dt;
            c.spin += c.speed * dt / .34;
            if (c.d > com.strada.game.world.Route.LENGTH) c.d = com.strada.game.world.Route.LENGTH;
            if (c.delay > 0) c.delay -= dt;
            c.l += c.sideVel * dt;
            c.l = Math.max(-3.4, Math.min(3.4, c.l));
            double decay = Math.exp(-2.5 * dt);
            c.sideVel *= decay;
            c.rot *= Math.exp(-2 * dt);
            c.pitch *= decay;
            c.roll *= decay;
        }
    }

    public void update(VehicleState player, double dt) {
        if (dt <= 0) return;
        for (Car c : cars) {
            // Gap keeping against the nearest car ahead in the same direction.
            double target = c.cruise;
            for (Car other : cars) {
                if (other == c || other.oncoming != c.oncoming) continue;
                double gap = other.d - c.d;
                if (gap > 0 && gap < 26) {
                    target = Math.min(target, other.speed);
                }
            }
            // Same-direction car directly ahead of the player hurries away.
            if (!c.oncoming && c.d >= player.d && c.d - player.d < 30
                    && Math.abs(c.l - player.l) < 1.8) {
                target = Math.max(target, c.cruise + 5);
            }
            if (c.wrecked) target = 0;
            if (c.delay > 0) {
                c.delay -= dt;
                target = 0;
            }
            double accel = target > c.speed ? 2.2 : 5.0;
            c.speed += (target - c.speed) * Math.min(1, accel * dt);
            c.d += (c.oncoming ? -c.speed : c.speed) * dt;
            c.spin += c.speed * dt / .34;
            // Contact reaction decay (sideVel/rot from the SAT solver).
            c.l += c.sideVel * dt;
            c.l = Math.max(-3.4, Math.min(3.4, c.l));
            double decay = Math.exp(-2.5 * dt);
            c.sideVel *= decay;
            c.rot *= Math.exp(-2 * dt);
            c.pitch *= decay;
            c.roll *= decay;

            // Recycle outside the player's window.
            if (!c.oncoming) {
                if (c.d < player.d - 260 || c.d > player.d + 760) {
                    c.d = player.d + 560 + random.nextDouble() * 200;
                    c.cruise = 11 + random.nextDouble() * 9;
                    c.speed = c.cruise;
                    clearContact(c);
                }
            } else {
                if (c.d > player.d + 760 || c.d < player.d - 260) {
                    c.d = player.d + 620 + random.nextDouble() * 160;
                    c.cruise = 10 + random.nextDouble() * 8;
                    c.speed = c.cruise;
                    clearContact(c);
                }
            }
            if (c.wrecked) c.speed = Math.max(0, c.speed - 6 * dt);
            if (c.d < 0) c.d = 0;
            if (c.d > com.strada.game.world.Route.LENGTH) c.d = com.strada.game.world.Route.LENGTH;
        }
    }
}
