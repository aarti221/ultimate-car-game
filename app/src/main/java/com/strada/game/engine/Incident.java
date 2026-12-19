package com.strada.game.engine;

import com.strada.game.vehicle.VehicleState;

/**
 * Pure port of incident.js: critical-hit time dilation and the free-drive
 * impact camera. The simulation always steps at a uniform 120 Hz; while
 * wrecked in free drive the frame accumulator is scaled by
 * {@link #impactRate} (0.302 easing back to 1 over the 4.8 s repair),
 * and {@code captureImpact} freezes the hit side/end for the orbit
 * cutaway driven by {@link #impactView}.
 */
public final class Incident {
    private Incident() {}

    public static final double WRECK_DURATION = 4.8;
    private static final int TICKS = 120;
    private static final int LAST = Math.round((float) (WRECK_DURATION * TICKS));
    private static final double[] REMAINING = buildRemaining();

    private static double rate(double t) {
        return .302 + .698 * com.strada.game.world.Route.smooth(.074, .86, t);
    }

    private static double[] buildRemaining() {
        double[] rem = new double[LAST + 1];
        for (int i = LAST - 1; i >= 0; i--) rem[i] = rem[i + 1] + 1.0 / (TICKS * rate(i / (double) TICKS));
        return rem;
    }

    /** Elapsed-time scale while wrecked (1 outside free-drive wrecks). */
    public static double impactRate(VehicleState s, boolean racing, boolean competing) {
        if (!s.wrecked || racing || competing || s.incident == null) return 1;
        return rate(s.wreckTime);
    }

    /** Real seconds left of slowed repair time, or the raw remainder in races. */
    public static double timeToRepair(VehicleState s, boolean racing, boolean competing) {
        if (s.incident == null || racing || competing) {
            return Math.max(0, WRECK_DURATION - s.wreckTime);
        }
        int i = (int) com.strada.game.world.Route.clamp(Math.round(s.wreckTime * TICKS), 0, LAST);
        return REMAINING[i];
    }

    /** Immutable-ish capture of a critical hit (view fields mutate per frame). */
    public static final class Capture {
        public double side, end, angle;
        public double azimuth, pitch = .279, height = .842, radius = 5.8, fov = 49;
    }

    /**
     * captureImpact: side prioritises the free side of the road at a
     * barrier (|l| > 1.24), otherwise opposes the hit x sign.
     */
    public static Capture capture(double l, double yaw, double hitX, double hitZ,
                                  boolean enabled, boolean racing, boolean competing, boolean critical) {
        if (!enabled || racing || competing || !critical) return null;
        double side = Math.abs(l) > 1.24 ? Math.signum(l) : (hitX > 0 ? -1 : 1);
        double end = com.strada.game.world.Route.clamp(-hitZ / 1.53, -1, 1);
        Capture c = new Capture();
        c.side = side;
        c.end = end;
        c.angle = com.strada.game.world.Route.clamp(yaw, -.45, .45);
        return c;
    }

    /** impactView: eased orbit parameters for the current wreck time. */
    public static Capture impactView(Capture v, double wreckTime, boolean racing, boolean competing) {
        if (v == null || racing || competing) return null;
        double t = com.strada.game.world.Route.clamp(wreckTime, 0, WRECK_DURATION);
        double drift = com.strada.game.world.Route.smooth(0, WRECK_DURATION, t);
        double pull = com.strada.game.world.Route.smooth(0, 1.26, t);
        double initial = Math.PI * .5 + v.end * .497;
        v.azimuth = v.side * (initial - .176 + drift * .674) + v.angle * (.68 - .477 * drift);
        v.pitch = .246 + .112 * pull + .229 * drift;
        v.radius = 5.56 + .953 * pull + .637 * drift;
        v.height = .867 + .223 * pull;
        v.fov = 49.7 + 4.49 * pull - 3.68 * drift;
        return v;
    }
}
