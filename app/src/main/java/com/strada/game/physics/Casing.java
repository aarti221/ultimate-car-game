package com.strada.game.physics;

import com.strada.game.vehicle.VehicleState;

import static com.strada.game.world.Route.clamp;
import static com.strada.game.world.Route.smooth;

/**
 * Tyre casing model: pressure, leaks, tread heat, sidewall fatigue, abrasion,
 * bursts and run-flat behaviour. Ported from the original {@code src/casing.js}.
 */
public final class Casing {
    private Casing() {}

    public static final double RUPTURE = .902;
    private static final String[] WHEEL_LABELS = {"Front left", "Front right", "Rear left", "Rear right"};

    /** Payload of a blowout event. */
    public static final class Blowout {
        public final int wheel;
        public final double side, speed, charge, load, d, l, time, wet;
        public final String cause;
        public final boolean critical;
        Blowout(int wheel, double side, double speed, double charge, double load, String cause,
                double d, double l, double time, double wet, boolean critical) {
            this.wheel = wheel; this.side = side; this.speed = speed; this.charge = charge;
            this.load = load; this.cause = cause; this.d = d; this.l = l; this.time = time;
            this.wet = wet; this.critical = critical;
        }
    }

    /** Resets the casing fields of a wheel, keeping its position. */
    public static void newCasing(VehicleState.Wheel w) {
        w.burst = false; w.burstAge = 0; w.runFlat = 0; w.treadHeat = 0; w.fatigue = 0;
        w.abrasion = 0; w.shred = 0; w.hammer = 0; w.fold = 0; w.burstAngle = 0;
        w.burstCause = ""; w.pressure = 1; w.leak = 0;
    }

    private static void ruptureWheel(VehicleState s, VehicleState.Wheel w, int i,
                                     String cause, double speed, double load) {
        double side = w.x < 0 ? -1 : 1;
        boolean front = i < 2;
        double charge = w.pressure;
        double rolling = smooth(2, 26, speed);
        w.burst = true;
        w.burstCause = cause;
        w.burstAge = 0;
        w.pressure = 0;
        w.leak = 1;
        w.burstAngle = (front ? s.frontWheel : s.rearWheel);
        s.tyreDamage[i] = 1;
        s.ride.burstMask |= 1 << i;
        double shock = clamp(.24 + load * 2.17, .36, 1.31) * (.43 + .57 * charge);
        s.ride.leftRate = clamp(s.ride.leftRate + .48 * side * shock, -7, 7);
        s.ride.frontRate = clamp(s.ride.frontRate + (front ? -.34 : .34) * shock, -7, 7);
        if (front) s.ride.rackRate = clamp(s.ride.rackRate + side * rolling * shock * 1.14, -3.1, 3.1);
        s.rollRate = clamp(s.rollRate - .163 * side * shock, -1.96, 1.96);
        s.heaveRate = clamp(s.heaveRate - .137 * shock, -.79, .79);
        if (s.event != null) {
            s.event.on("blowout", new Blowout(i, side, speed, charge, load, cause,
                    w.d, w.l, s.time, w.film, s.wrecked));
        }
    }

    /**
     * Called per wheel per physics substep from the suspension sampler.
     * Healthy wheels return immediately.
     */
    public static void stepCasing(VehicleState s, VehicleState.Wheel w, int i, double dt,
                                  double speed, double load, double move) {
        double damage = s.tyreDamage[i];
        boolean rear = i > 1;
        double lock = rear ? s.hand : 0;
        if (!w.burst) {
            boolean rub = s.scrape > .1 && w.shoulder > .22 && !isTrafficContact(s) && w.x * w.l > 0;
            if (damage == 0 && !rub && lock < .4 && w.treadHeat == 0) return;
            if (rub) {
                double abrasion = dt * Math.min(speed, 72) * s.scrape * w.shoulder
                        * (.0058 + .0056 * s.grinding);
                w.abrasion = Math.min(1, w.abrasion + abrasion);
                damage = s.tyreDamage[i] = Math.min(1, damage + abrasion);
            }
            double bearing = clamp(load * 4, .28, 1.86);
            if (lock > .4 || w.treadHeat > 0) {
                double friction = smooth(.4, .96, lock) * smooth(8, 41, speed)
                        * bearing * (1 - .66 * w.film);
                double cooling = .045 + .14 * w.film + .012 * smooth(0, 39, speed);
                w.treadHeat = Math.max(0, w.treadHeat + dt * (.214 * friction - w.treadHeat * cooling));
                if (w.treadHeat < .0005) w.treadHeat = 0;
            }
            if (damage > .43 && w.pressure < .84) {
                double strain = smooth(.16, .76, 1 - w.pressure);
                w.fatigue += dt * speed * strain * (.0028 + .009 * strain) * bearing
                        * (1 + Math.min(w.treadHeat, 1));
            }
            if (damage >= RUPTURE || w.fatigue >= 1 || w.treadHeat >= 1) {
                ruptureWheel(s, w, i,
                        w.treadHeat >= 1 ? "lock" : w.fatigue >= 1 ? "puncture" : w.abrasion > .34 ? "rail" : "impact",
                        speed, load);
            }
        }
        if (!w.burst) return;
        w.burstAge += dt;
        w.runFlat += dt * Math.min(speed, 92) * clamp(load * 4, .3, 1.67);
        w.shred = smooth(4, 86, w.runFlat);
        double angle = (rear ? s.rearWheel : s.frontWheel) - w.burstAngle;
        double pulse = .5 + .5 * Math.sin(angle + 1.57);
        w.hammer = move * Math.pow(pulse, 6) * (1 - lock);
        double fold = 1 - Math.exp(-w.burstAge * 43);
        w.grip *= 1 - fold * (.318 + .242 * w.shred + .128 * w.hammer);
        w.drag += move * fold * (.98 + speed * .026 + .86 * w.shred + 1.7 * w.hammer);
        w.fold = fold * ((s.carId == 2 ? .028 : .019) + .011 * w.shred + .004 * w.hammer);
    }

    private static boolean isTrafficContact(VehicleState s) {
        return s.contact instanceof ContactFlag flag && flag.isTraffic();
    }

    /** Marker interface implemented by the contact payload when it has a traffic flag. */
    public interface ContactFlag { boolean isTraffic(); }

    public static String tyreMessage(VehicleState s) {
        VehicleState.Ride ride = s.ride;
        if (ride == null || ride.wheels == null) return "";
        int low = -1, count = 0, index = 0;
        for (int i = 0; i < 4; i++) {
            VehicleState.Wheel w = ride.wheels[i];
            if (w.burst) { index = i; count++; }
            else if (w.pressure < .81 && (low < 0 || w.pressure < ride.wheels[low].pressure)) low = i;
        }
        if (count > 0) return count == 1 ? WHEEL_LABELS[index] + " tyre burst" : count + " tyres burst";
        return low >= 0 ? WHEEL_LABELS[low] + " losing pressure" : "";
    }
}
