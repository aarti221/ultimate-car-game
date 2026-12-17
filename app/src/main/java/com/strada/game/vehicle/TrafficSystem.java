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

    public void reset(double playerD) {
        for (int i = 0; i < cars.length; i++) {
            Car c = cars[i];
            c.d = playerD + 120 + i * 110 + random.nextDouble() * 60;
            c.spin = 0;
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
            double accel = target > c.speed ? 2.2 : 5.0;
            c.speed += (target - c.speed) * Math.min(1, accel * dt);
            c.d += (c.oncoming ? -c.speed : c.speed) * dt;
            c.spin += c.speed * dt / .34;

            // Gentle contact: deep overlap drags the player and scrapes.
            double dd = c.d - player.d;
            if (Math.abs(dd) < 6 && Math.abs(c.l - player.l) < 1.6) {
                if (!c.oncoming) {
                    c.speed += 7 * dt;
                    c.d += 2.5 * dt;
                    player.vel *= (1 - Math.min(.5, 1.4 * dt));
                } else {
                    player.l += (player.l < c.l ? -1 : 1) * 1.6 * dt;
                }
                player.scrape = Math.max(player.scrape, .3);
            }

            // Recycle outside the player's window.
            if (!c.oncoming) {
                if (c.d < player.d - 260 || c.d > player.d + 760) {
                    c.d = player.d + 560 + random.nextDouble() * 200;
                    c.cruise = 11 + random.nextDouble() * 9;
                    c.speed = c.cruise;
                }
            } else {
                if (c.d > player.d + 760 || c.d < player.d - 260) {
                    c.d = player.d + 620 + random.nextDouble() * 160;
                    c.cruise = 10 + random.nextDouble() * 8;
                    c.speed = c.cruise;
                }
            }
            if (c.d < 0) c.d = 0;
            if (c.d > com.strada.game.world.Route.LENGTH) c.d = com.strada.game.world.Route.LENGTH;
        }
    }
}
