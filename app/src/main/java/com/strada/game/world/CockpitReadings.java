package com.strada.game.world;

import com.strada.game.vehicle.VehicleState;

/**
 * Pure port of the cockpit-dials.js reading functions:
 * mechanicalReadings (dial angles), paddleTravel, consoleTravel and
 * clutchTravel, evaluated against VehicleState each frame.
 */
public final class CockpitReadings {
    private CockpitReadings() {}

    private static final double LEFT = Math.PI * .716;
    private static final double RIGHT = Math.PI * 2.284;
    private static final double[] SIDE_SWEEP = {Math.PI * 1.122, Math.PI * 1.878};
    private static final double[][] SLOTS = {
            {0, 0}, {-.055, -.063}, {-.055, .063}, {0, -.063}, {0, .063}, {.055, -.063}, {.055, .063}};

    private static double clamp(double v) { return Math.max(0, Math.min(1, v)); }
    private static double smooth(double a, double b, double x) {
        double t = Math.max(0, Math.min(1, (x - a) / (b - a)));
        return t * t * (3 - 2 * t);
    }

    public static double scaleSpeed(VehicleState s, boolean imperial) {
        return s.kmh() * (imperial ? .621371192 : 1);
    }

    /** Writes {rpm, speed, frontTemp, rearTemp} dial angles into out[4]. */
    public static void mechanicalReadings(VehicleState s, boolean imperial, float[] out) {
        double front = 0, rear = 0;
        if (s.ride != null) {
            front = Math.max(s.ride.wheels[0].rotorC, s.ride.wheels[1].rotorC);
            rear = Math.max(s.ride.wheels[2].rotorC, s.ride.wheels[3].rotorC);
        }
        out[0] = (float) (LEFT + (RIGHT - LEFT) * clamp(s.rpm / 8000));
        out[1] = (float) (LEFT + (RIGHT - LEFT) * clamp(scaleSpeed(s, imperial) / (imperial ? 180 : 300)));
        out[2] = (float) tempAngle(front, imperial);
        out[3] = (float) tempAngle(rear, imperial);
    }

    private static double tempAngle(double deg, boolean imperial) {
        return SIDE_SWEEP[0] + (SIDE_SWEEP[1] - SIDE_SWEEP[0])
                * clamp(imperial ? (deg * 1.8 + 32) / 1800 : deg / 900);
    }

    /** Writes {leftPaddle, rightPaddle} travel into out[2]. */
    public static void paddleTravel(VehicleState s, float[] out) {
        boolean armed = s.manual && !s.autopilot && !s.wrecked && s.gear > 0 && s.shiftLength > 0;
        double t = armed ? clamp(s.shift / s.shiftLength) : 0;
        double q = Math.sin(Math.PI * t * (.53 + .47 * t));
        out[0] = (float) (s.downshift ? q : 0);
        out[1] = (float) (s.downshift ? 0 : q);
    }

    /** Writes {throttlePedal, brakePedal, leverX, leverZ} into out[4]. */
    public static void consoleTravel(VehicleState s, int index, float[] out) {
        int gear = s.gear;
        boolean reverse = gear < 0;
        boolean reversing = reverse && s.reverseHold > .39;
        double gas = clamp(s.throttle);
        double stop = clamp(s.brake);
        double pressed = s.wrecked ? 0 : reverse ? (reversing ? stop : 0) : gas;
        double brake = s.wrecked ? .845 : reverse ? (reversing ? 0 : Math.max(.22, gas)) : stop;
        if (index != 2) {
            out[0] = (float) pressed;
            out[1] = (float) brake;
            out[2] = 0;
            out[3] = (float) (Math.signum(gear) * (index == 1 ? .012 : .018));
            return;
        }
        double[] slot = slot(gear);
        double x = slot[0], z = slot[1];
        if (s.shift == 0 || s.shiftLength == 0 || gear < 1 || s.wrecked) {
            out[0] = (float) pressed; out[1] = (float) brake; out[2] = (float) x; out[3] = (float) z;
            return;
        }
        double[] from = slot(gear + (s.downshift ? 1 : -1));
        double t = clamp(1 - s.shift / s.shiftLength);
        if (x == from[0]) {
            out[0] = (float) pressed; out[1] = (float) brake;
            out[2] = (float) x; out[3] = (float) (from[1] + (z - from[1]) * smooth(.085, .875, t));
            return;
        }
        out[0] = (float) pressed;
        out[1] = (float) brake;
        out[2] = (float) (from[0] + (x - from[0]) * smooth(.355, .625, t));
        out[3] = (float) (from[1] * (1 - smooth(.085, .351, t)) + z * smooth(.629, .884, t));
    }

    private static double[] slot(int gear) {
        return SLOTS[gear < 0 ? 6 : Math.min(gear, 6)];
    }

    public static double clutchTravel(VehicleState s, int index) {
        if (index != 2 || s.wrecked) return 0;
        double t = s.shiftLength > 0 && s.shift != 0 ? s.shift / s.shiftLength : 0;
        double travel = smooth(1, .864, t) * smooth(0, .224, t);
        double kmh = Math.abs(s.vel) * 3.6;
        double low = 1 - smooth(1.6, s.gear < 0 ? 6.6 : 10.4, kmh);
        return Math.max(travel, low * (1 - .83 * clamp(s.driveLoad)));
    }
}
