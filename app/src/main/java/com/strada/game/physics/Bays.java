package com.strada.game.physics;

/** Bridge bay joint helpers, ported from {@code src/bays.js}. */
public final class Bays {
    private Bays() {}

    /** A crossing can run either way when reversing onto a span. */
    public static double nearestJoint(double[] span, double d) {
        double first = span[0] + 18;
        double mark = first + 32 * Math.round((d - first) / 32);
        if (mark >= first && mark < span[1] - 3
                && Math.abs(d - mark) < Math.min(Math.abs(d - span[0]), Math.abs(d - span[1]))) {
            return mark;
        }
        return d < (span[0] + span[1]) * .5 ? span[0] : span[1];
    }

    /** First joint crossed between from and to, or null. */
    public static Double crossing(double[] span, double from, double to) {
        if (from == to) return null;
        double a = Math.min(from, to), b = Math.max(from, to);
        double first = span[0] + 18;
        double next = first + Math.max(0, Math.floor((a - first) / 32) + 1) * 32;
        if (a < span[0] && span[0] <= b) return span[0];
        if (next < span[1] - 3 && next <= b) return next;
        if (a < span[1] && span[1] <= b) return span[1];
        return null;
    }
}
