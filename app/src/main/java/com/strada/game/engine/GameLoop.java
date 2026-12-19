package com.strada.game.engine;

/**
 * Fixed-timestep accumulator, matching the original game's 120 Hz simulation.
 * Rendering happens once per frame after all due simulation steps.
 */
public final class GameLoop {
    /** The original {@code TICK} in src/drive.js. */
    public static final double TICK = 1.0 / 120;
    private static final double MAX_FRAME = 0.1;
    private static final int MAX_STEPS = 14;

    private double accumulator;
    private long last = -1;

    public interface Step { void step(double dt); }

    /** Advances the simulation; returns how many fixed steps ran. */
    public int advance(long nowNanos, Step step) {
        return advance(nowNanos, step, () -> 1.0);
    }

    /** Advances with a time-scale (incident slow-motion dilates the accumulator). */
    public int advance(long nowNanos, Step step, java.util.function.DoubleSupplier timeScale) {
        if (last < 0) {
            last = nowNanos;
            return 0;
        }
        double frame = (nowNanos - last) * 1e-9;
        last = nowNanos;
        if (frame < 0) frame = 0;
        if (frame > MAX_FRAME) frame = MAX_FRAME;
        accumulator += frame * Math.max(0, timeScale.getAsDouble());
        int steps = 0;
        while (accumulator >= TICK && steps < MAX_STEPS) {
            step.step(TICK);
            accumulator -= TICK;
            steps++;
        }
        if (steps == MAX_STEPS) accumulator = 0;
        return steps;
    }

    /** Fraction into the next tick, for render interpolation. */
    public double alpha() { return accumulator / TICK; }

    public void reset() {
        last = -1;
        accumulator = 0;
    }
}
