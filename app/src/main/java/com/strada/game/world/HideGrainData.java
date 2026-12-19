package com.strada.game.world;

/**
 * Pure port of cockpit-grain.js makeHide(): the periodic split-grain
 * height/naps field baked to a 256x256 RGBA texture (normal slopes from
 * field differences, relief, nap roughness), shared across interiors.
 */
public final class HideGrainData {
    private HideGrainData() {}

    public static final int SIZE = 256;

    public static byte[] bakeRgba() {
        int n = SIZE, mask = n - 1;
        Route.Rand rng = Route.random(0xd55106);
        float[] field = new float[n * n];
        float[] nap = new float[n * n];
        float[] cells = new float[2 * 64 * 64];
        for (int i = 0; i < cells.length; i++) cells[i] = (float) (.08 + .84 * rng.next());

        for (int y = 0; y < n; y++) {
            for (int x = 0; x < n; x++) {
                double a = 2 * Math.PI * x / n, b = 2 * Math.PI * y / n;
                double fold = .54 * Math.sin(3 * a + 2 * b) + .17 * Math.sin(9 * b - 5 * a);
                double u = x * .125 + .12 * Math.sin(11 * b + fold) + .059 * (rng.next() - .5);
                double v = y * .125 + .148 * Math.sin(8 * a) + .067 * (rng.next() - .5) + fold * .34;
                double crease = Math.abs(Math.sin(7 * b + fold * 2.36 + 1.348 * Math.sin(4 * a - 3 * b)));
                double scar = Math.max(0, 1 - 7.64 * crease) * Math.max(0, .817 * Math.sin(3 * a - b) + .246);
                double split = ridge(cells, u, v, 32);
                double pore = ridge(cells, 2 * u + .25, 2 * v + .33, 64);
                field[y * n + x] = (float) (split * .533 + pore * .307 + rng.next() * .16 - scar * .219);
                double warp = .437 * Math.sin(2 * a - 3 * b + Math.sin(7 * a + b))
                        + .31 * Math.cos(4 * a + 5 * b + 1.38 * Math.sin(3 * b));
                nap[y * n + x] = (float) (.5 + .26 * (split - .79) + .049 * fold + .058 * warp
                        + .461 * (rng.next() - .5) - .313 * scar);
            }
        }
        byte[] out = new byte[n * n * 4];
        for (int y = 0; y < n; y++) {
            for (int x = 0; x < n; x++) {
                int j = (y * n + x) * 4;
                out[j] = (byte) clampRound(128 + 232 * (field[y * n + ((x - 1) & mask)] - field[y * n + ((x + 1) & mask)]));
                out[j + 1] = (byte) clampRound(128 + 232 * (field[((y - 1) & mask) * n + x] - field[((y + 1) & mask) * n + x]));
                out[j + 2] = (byte) clampRound(255 * field[y * n + x]);
                out[j + 3] = (byte) clampRound(255 * nap[y * n + x]);
            }
        }
        return out;
    }

    private static int clampRound(double v) {
        return (int) Math.max(0, Math.min(255, Math.round(v)));
    }

    private static double ridge(float[] cells, double x, double y, int period) {
        int ix = (int) Math.floor(x), iy = (int) Math.floor(y);
        double d1 = 9, d2 = 9;
        for (int i = iy - 1; i <= iy + 1; i++) {
            for (int j = ix - 1; j <= ix + 1; j++) {
                int index = 2 * (((i & (period - 1)) * 64) + (j & (period - 1)));
                double u = x - j - cells[index];
                double v = y - i - cells[index + 1];
                double d = u * u + v * v;
                if (d < d1) { d2 = d1; d1 = d; }
                else if (d < d2) d2 = d;
            }
        }
        double edge = Math.sqrt(d2) - Math.sqrt(d1);
        double t = Math.min(1, edge * 6.67);
        return t * (2 - t) * .65 + .35 * (1 - d1);
    }
}
