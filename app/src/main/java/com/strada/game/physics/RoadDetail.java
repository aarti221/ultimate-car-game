package com.strada.game.physics;

import com.strada.game.vehicle.VehicleState;
import com.strada.game.world.Route;

/**
 * Roadside drain grilles and cat's-eye studs at exact world stations,
 * shared by wheel contact, audio and the road mesh. Ported from
 * {@code src/road-detail.js}.
 */
public final class RoadDetail {
    private RoadDetail() {}

    public static final double DRAIN_LANE = 4.187, BUTTON_LANE = 4.056;
    public static final int DRAIN_STEP = 46, BUTTON_STEP = 16;
    public static final int DRAIN_START = 22, BUTTON_START = 10;

    public static boolean drainAt(double d) {
        return d >= 0 && (d - DRAIN_START) % DRAIN_STEP == 0 && d < 23920
            && Route.ranges(d, Route.TUNNELS, 6) == null
            && Route.ranges(d, Route.TOWNS, 6) == null
            && Route.ranges(d, Route.BRIDGES, 6) == null;
    }

    public static boolean studAt(double d) {
        return d >= 0 && (d - BUTTON_START) % BUTTON_STEP == 0 && d < 23914 && !drainAt(d)
            && Route.ranges(d, Route.TUNNELS, 5) == null
            && Route.ranges(d, Route.TOWNS, 4) == null
            && Route.ranges(d, Route.BRIDGES, 6) == null;
    }

    /**
     * Sweeps the contact patch past the feature instead of testing one sample.
     * Updates {@code wheel.clacks}, {@code wheel.steel} and {@code wheel.strength}
     * when a crossing happens, and returns the contact weight.
     */
    public static double shoulderContact(double previous, double d, double l, VehicleState.Wheel wheel) {
        double lane = Math.abs(l);
        if (lane < 3.86 || lane > 4.5) return 0;
        double centre = .5 * (previous + d), half = .5 * Math.abs(previous - d);
        if (l > 0 && lane > 3.92) {
            double c = DRAIN_START + DRAIN_STEP * Math.round((centre - DRAIN_START) / DRAIN_STEP);
            double gap = Math.max(0, Math.abs(centre - c) - half);
            if (gap < .346 && drainAt(c)) {
                double lat = 1 - Route.smooth(.056, .258, Math.abs(lane - DRAIN_LANE));
                double weight = .826 + .174 * Math.cos(Route.clamp(d - c, -.28, .28) * 110.231);
                if (wheel != null && lat > .05 && crosses(previous, d, c)) {
                    wheel.clacks++;
                    wheel.steel = true;
                    wheel.strength = lat;
                }
                return (1 - Route.smooth(.219, .346, gap)) * lat * weight;
            }
        }
        double b = BUTTON_START + BUTTON_STEP * Math.round((centre - BUTTON_START) / BUTTON_STEP);
        double gap = Math.max(0, Math.abs(centre - b) - half);
        if (gap < .153 && studAt(b)) {
            double lat = 1 - Route.smooth(.051, .196, Math.abs(lane - BUTTON_LANE));
            if (wheel != null && lat > .05 && crosses(previous, d, b)) {
                wheel.clacks++;
                wheel.steel = false;
                wheel.strength = lat;
            }
            return .873 * (1 - Route.smooth(.022, .153, gap)) * lat;
        }
        return 0;
    }

    private static boolean crosses(double a, double b, double line) {
        return a < line && b >= line || a > line && b <= line;
    }
}
