package com.strada.game.world;

/**
 * Pure port of verge-ground.js: the shoulder survey cuts and the exact
 * vertical intersection with a road-worker terrain triangle
 * ({@code socketHeight}), including the widened bridge-deck footway.
 */
public final class VergeGround {
    private VergeGround() {}

    public static final double[] CUTS = {4.235, 4.54, 4.97, 5.57, 6.24, 7.19, 8.35, 9.43, 11.02, 13.43,
            16.58, 20.64, 25.9, 32, 36.4, 41, 46.6, 53, 59.7, 66, 71, 79.7, 88, 97, 108.5, 121, 135,
            150.5, 167, 182, 202, 331, 468};
    private static final double[] DECK_WIDTH = {7.94, 6.59, 6.74, 7.59, 6.85, 6.63, 6.39, 6.87, 8.34, 6.76, 7.83};

    private static double[] gp(double d, double l) {
        return Route.roadPoint(d, l, 0);
    }

    private static double groundY(double d, double l) {
        double[] out = new double[3];
        Route.groundPoint(d, l, 0, out);
        return out[1];
    }

    private static double inTriangle(double x, double z, double[] a, double[] b, double[] c) {
        double u = b[0] - a[0], v = b[2] - a[2], w = c[0] - a[0], t = c[2] - a[2];
        double area = u * t - w * v;
        if (area == 0) return Double.NEGATIVE_INFINITY;
        double i = ((x - a[0]) * t - (z - a[2]) * w) / area;
        double j = (u * (z - a[2]) - v * (x - a[0])) / area;
        if (i < -1e-6 || j < -1e-6 || i + j > 1.000001) return Double.NEGATIVE_INFINITY;
        return a[1] + i * (b[1] - a[1]) + j * (c[1] - a[1]);
    }

    /** Exact vertical intersection with a road worker triangle. */
    public static double socketHeight(double d, double l, double yaw, double offset) {
        return socketHeight(d, l, yaw, offset, .1);
    }

    public static double socketHeight(double d, double l, double yaw, double offset, double depth) {
        double[] parent = gp(d, l);
        double s = Math.signum(l);
        double a = Route.heading(d);
        double x = parent[0] + offset * Math.cos(yaw) + depth * Math.sin(yaw);
        double z = parent[2] + offset * Math.sin(yaw) - depth * Math.cos(yaw);
        double v = d - offset * Math.sin(yaw - a) + depth * Math.cos(yaw - a);
        double u = l + offset * Math.cos(yaw - a) + depth * Math.sin(yaw - a);
        double start = v < d ? d - 2 : d;
        int k = 0;
        while (k < CUTS.length - 2 && CUTS[k + 1] < Math.abs(u)) k++;
        double y = tryCell(x, z, s, start, k);
        if (!Double.isFinite(y)) {
            for (double shift : new double[]{0, -2, 2}) {
                y = Math.max(tryCell(x, z, s, start + shift, k - 1),
                        Math.max(tryCell(x, z, s, start + shift, k),
                                tryCell(x, z, s, start + shift, k + 1)));
                if (Double.isFinite(y)) break;
            }
        }
        double[] span = Route.ranges(v, Route.BRIDGES, 24);
        if (span != null) {
            int bi = -1;
            for (int i = 0; i < Route.BRIDGES.length; i++) if (Route.BRIDGES[i] == span) bi = i;
            double deckWidth = bi >= 0 ? DECK_WIDTH[Math.min(bi, DECK_WIDTH.length - 1)] : 7.0;
            double t = Route.smooth(0, 20, Math.min(v - span[0] + 24, span[1] + 24 - v));
            double width = 4.974 + (deckWidth - 4.974) * t;
            if (Math.abs(u) < width) {
                boolean onRight = s > 0 && (v < span[0] - 2 || v > span[1] + 4);
                double inner = onRight ? 4.608 : 4.66;
                double hh = onRight ? .121 : .127 + .01 * t;
                double p = Math.abs(u) - inner;
                double rise = hh + (.121 + .051 * Math.min(1, t * 3) - hh) * Math.min(1, p / (width - .236 - inner));
                double lip = .124 + .119 * Math.min(1, t * 3);
                y = Math.max(y, Route.altitude(v) + u * Route.bank(v)
                        + (Math.abs(u) >= width - .224 ? lip : rise));
            }
        }
        return (Double.isFinite(y) ? y : groundY(v, u)) - parent[1];
    }

    private static double tryCell(double x, double z, double s, double station, int j) {
        if (j < 0 || j >= CUTS.length - 1) return Double.NEGATIVE_INFINITY;
        double l0 = s * CUTS[s > 0 ? j : j + 1];
        double l1 = s * CUTS[s > 0 ? j + 1 : j];
        double[] a = groundPointArr(station, l0);
        double[] b = groundPointArr(station, l1);
        double[] e = groundPointArr(station + 2, l0);
        double h = inTriangle(x, z, a, b, e);
        if (Double.isFinite(h)) return h;
        return inTriangle(x, z, b, groundPointArr(station + 2, l1), e);
    }

    private static double[] groundPointArr(double d, double l) {
        double[] out = new double[3];
        Route.groundPoint(d, l, 0, out);
        return out;
    }
}
