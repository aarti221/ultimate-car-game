package com.strada.game.world;

import java.util.ArrayList;

/**
 * Pure-Java port of {@code leaf-blade.js}: the folded-blade geometry
 * (3 vertices across, raised midrib) and the 256x256 cuticle texture
 * baked procedurally (four mirrored species quadrants: outlines,
 * veins, rust blooms, bites and wax beads) from the seeded rng.
 */
public final class LeafBladeData {
    private LeafBladeData() {}

    public static final double[] BLADE_WIDTHS = {.857, .578, .679, .231};

    private static final int[][] OUTLINES = {
            {65, 4, 66, 23, 84, 17, 82, 24, 94, 22, 92, 28, 111, 27, 105, 38, 116, 43, 104, 48, 107, 55, 88, 52, 84, 56, 108, 68, 106, 73, 121, 86, 109, 85, 110, 94, 97, 88, 95, 96, 81, 75, 77, 74, 85, 104, 76, 101, 74, 114, 70, 111, 64, 124},
            {65, 4, 66, 22, 73, 20, 81, 20, 88, 23, 91, 28, 88, 33, 83, 37, 85, 40, 103, 41, 110, 45, 111, 51, 106, 55, 91, 57, 90, 61, 110, 65, 117, 70, 118, 76, 112, 81, 95, 81, 92, 84, 103, 90, 106, 96, 104, 101, 98, 104, 84, 102, 81, 105, 84, 112, 80, 118, 71, 122, 64, 122},
            {65, 4, 66, 22, 84, 24, 81, 26, 99, 29, 95, 32, 113, 37, 108, 39, 120, 47, 114, 48, 119, 55, 114, 55, 115, 63, 109, 63, 111, 72, 105, 71, 105, 79, 100, 77, 98, 87, 94, 86, 92, 94, 88, 93, 85, 102, 82, 101, 79, 107, 76, 106, 71, 115, 69, 114, 64, 124},
            {66, 4, 68, 15, 85, 20, 99, 25, 109, 31, 116, 41, 119, 54, 117, 62, 107, 79, 92, 96, 77, 108, 68, 118, 57, 124}};

    private static final int[][][] VEINS = {
            {{66, 26, 111, 28}, {64, 27, 120, 86}, {78, 42, 107, 55}, {86, 53, 107, 68}, {95, 63, 103, 83}, {71, 66, 78, 74}, {64, 63, 85, 103}, {64, 84, 74, 114}},
            {{64, 27, 87, 25}, {65, 35, 108, 48}, {65, 51, 115, 73}, {64, 70, 102, 97}, {64, 89, 82, 114}},
            {{64, 24, 99, 29}, {64, 30, 119, 47}, {64, 38, 114, 63}, {64, 49, 105, 79}, {64, 62, 92, 94}, {64, 76, 80, 105}, {64, 92, 72, 114}},
            {{64, 18, 99, 25}, {64, 23, 113, 37}, {64, 30, 118, 53}, {64, 40, 112, 68}, {64, 51, 100, 85}, {64, 64, 89, 98}, {64, 79, 76, 108}}};

    public static final class Blade {
        public float[] positions; // 3 per vertex
        public float[] normals;   // 3 per vertex
        public float[] uv;        // 2 per vertex
        public int[] indices;
    }

    /** foldedBlade(): rows at z = 0,.13,.28,.51,.77,1 with width profile. */
    public static Blade foldedBlade() {
        double[][] rows = {{0, .09, .033}, {.13, .37, .017}, {.28, .5, .005},
                {.51, .5, 0}, {.77, .5, .019}, {1, .284, .091}};
        Blade b = new Blade();
        int nv = rows.length * 3;
        b.positions = new float[nv * 3];
        b.uv = new float[nv * 2];
        ArrayList<Integer> idx = new ArrayList<>();
        int vi = 0;
        for (double[] row : rows) {
            double z = row[0], w = row[1], h = row[2];
            int base = vi;
            for (int j = -1; j <= 1; j++) {
                double x = j * w;
                int o = vi * 3;
                b.positions[o] = (float) x;
                b.positions[o + 1] = (float) (h + Math.abs(x) * (.157 + j * (.036 - .139 * z)));
                b.positions[o + 2] = (float) (z - .5);
                b.uv[vi * 2] = (float) (x + .5);
                b.uv[vi * 2 + 1] = (float) z;
                vi++;
            }
            if (base > 0) {
                for (int j = 0; j < 2; j++) {
                    int n = base + j;
                    idx.add(n - 3); idx.add(n); idx.add(n + 1);
                    idx.add(n - 3); idx.add(n + 1); idx.add(n - 2);
                }
            }
        }
        b.indices = new int[idx.size()];
        for (int i = 0; i < idx.size(); i++) b.indices[i] = idx.get(i);
        b.normals = computeVertexNormals(b.positions, b.indices);
        return b;
    }

    private static float[] computeVertexNormals(float[] pos, int[] indices) {
        float[] n = new float[pos.length];
        for (int t = 0; t < indices.length; t += 3) {
            int a = indices[t] * 3, b = indices[t + 1] * 3, c = indices[t + 2] * 3;
            float cbx = pos[c] - pos[b], cby = pos[c + 1] - pos[b + 1], cbz = pos[c + 2] - pos[b + 2];
            float abx = pos[a] - pos[b], aby = pos[a + 1] - pos[b + 1], abz = pos[a + 2] - pos[b + 2];
            float nx = cby * abz - cbz * aby;
            float ny = cbz * abx - cbx * abz;
            float nz = cbx * aby - cby * abx;
            n[a] += nx; n[a + 1] += ny; n[a + 2] += nz;
            n[b] += nx; n[b + 1] += ny; n[b + 2] += nz;
            n[c] += nx; n[c + 1] += ny; n[c + 2] += nz;
        }
        for (int i = 0; i < n.length; i += 3) {
            float len = (float) Math.sqrt(n[i] * n[i] + n[i + 1] * n[i + 1] + n[i + 2] * n[i + 2]);
            if (len > 1e-12f) { n[i] /= len; n[i + 1] /= len; n[i + 2] /= len; }
            else n[i + 1] = 1;
        }
        return n;
    }

    /** bladeMap(): 256x256 RGBA cuticle, row-major, values 0..255. */
    public static byte[] cuticleRgba() {
        float[] data = new float[256 * 256 * 4];
        Route.Rand rng = Route.random(0xece502);
        float[] field = new float[64 * 64];
        for (int i = 0; i < field.length; i++) field[i] = (float) (rng.next() - .5);

        for (int y = 0; y < 128; y++) {
            for (int x = 0; x < 128; x++) {
                int a = 4 * (x + y * 256), bb = 4 * (255 - x + y * 256);
                int c = 4 * (x + (255 - y) * 256), d = 4 * (255 - x + (255 - y) * 256);
                float v = (float) (126 + 75 * fleck(field, x * .047, y * .062)
                        + 36 * fleck(field, x * .182, y * .19) + 29 * rng.next());
                float w = (float) (36 + 37 * rng.next());
                data[a] = data[bb] = data[c] = data[d] = v;
                data[a + 2] = data[bb + 2] = data[c + 2] = data[d + 2] = w;
            }
        }
        for (int k = 0; k < 4; k++) {
            int offset = (k & 1) * 512 + (k >> 1) * 131072;
            int[] edge = OUTLINES[k];
            ArrayList<double[]> points = new ArrayList<>();
            for (int j = 0; j < edge.length; j += 2) points.add(new double[]{edge[j], edge[j + 1]});
            for (int j = edge.length - 4; j >= 0; j -= 2) {
                double x = edge[j], y = edge[j + 1];
                points.add(new double[]{128 - x + .045 * (x - 64), y + Math.sin(y * .19) * (x - 64) * .081});
            }
            ArrayList<Double> crossings = new ArrayList<>();
            for (int y = 4; y < 124; y++) {
                crossings.clear();
                for (int j = 0; j < points.size(); j++) {
                    double[] p0 = points.get(j), p1 = points.get((j + 1) % points.size());
                    if ((p0[1] <= y) == (p1[1] <= y)) continue;
                    crossings.add(p0[0] + (p1[0] - p0[0]) * (y - p0[1]) / (p1[1] - p0[1]));
                }
                crossings.sort(Double::compareTo);
                for (int j = 0; j < crossings.size(); j += 2) {
                    double left = crossings.get(j) + (rng.next() - .5) * 1.5;
                    double right = crossings.get(j + 1) + (rng.next() - .5) * 1.5;
                    for (int x = (int) Math.ceil(left); x <= right; x++) {
                        int i = offset + (x + y * 256) * 4;
                        data[i + 3] = 255;
                        if (Math.min(x - left, right - x) < 1.9) data[i] *= .75;
                    }
                }
            }
            double bend = (rng.next() - .5) * .104;
            double tipX = k == 3 ? 57 : 64;
            rib(data, offset, 64, 5, tipX, 123, 1.56, 246, bend);
            for (int sign = -1; sign <= 1; sign += 2) {
                for (int[] vein : VEINS[k]) {
                    double x = vein[0], y = vein[1], a = vein[2], b = vein[3];
                    double t = (y - 5) / 118;
                    double mid = 64 + (tipX - 64) * t - bend * t * (1 - t) * 118;
                    double root = mid + (x - 64) * sign;
                    double tip = 64 + (a - 64) * sign;
                    double ty = b + sign * .94;
                    double curve = (rng.next() - .5) * .136;
                    rib(data, offset, root, y, tip, ty, .83, 198, curve);
                    for (int j = 1; j <= 4; j++) {
                        double f = .17 * j, cf = curve * f * (1 - f);
                        double uu = root + (tip - root) * f - cf * (ty - y);
                        double vv = y + (ty - y) * f + cf * (tip - root);
                        rib(data, offset, uu, vv, uu + sign * (4 + rng.next() * 6),
                                vv + 6 + rng.next() * 6, .39, 123, (rng.next() - .5) * .136);
                    }
                }
            }
            for (int j = 0; j < 47; j++) {
                int y = 25 + (int) (rng.next() * 72);
                int side = rng.next() > .5 ? 1 : -1;
                int x = (59 + (int) (rng.next() * 9)) + side * (int) (rng.next() * 38);
                boolean bite = j < 3, droplet = j >= 20;
                if (bite) {
                    x = 64;
                    while (x > 3 && x < 124 && data[offset + (x + y * 256) * 4 + 3] > 0) x += side;
                }
                double r = bite ? 2.6 + rng.next() * 4 : droplet ? .6 + rng.next() * 1.64 : 1 + rng.next() * 2.38;
                for (int uu = Math.max(0, (int) Math.floor(x - r - 1)); uu <= Math.min(127, x + r + 1); uu++) {
                    for (int vv = Math.max(0, (int) Math.floor(y - r - 1)); vv <= Math.min(127, y + r + 1); vv++) {
                        int i = offset + (uu + vv * 256) * 4;
                        double dist = ((x - uu) * (x - uu) + (y - vv) * (y - vv)) / (r * r);
                        if (droplet) {
                            if (dist < 1.17) data[i + 2] = (float) (dist > .84 ? 7 : 168 + 74 * (vv - y) / r);
                        } else if (dist < 1.04) {
                            if (bite || j < 6 && dist < .34) data[i + 3] = 0;
                            else data[i] *= .59 + .28 * dist;
                        } else if (dist < 1.41) data[i] *= .825;
                    }
                }
            }
        }
        byte[] out = new byte[data.length];
        for (int i = 0; i < data.length; i++) {
            double v = Math.max(0, Math.min(255, data[i]));
            out[i] = (byte) Math.round(v);
        }
        return out;
    }

    private static float fleck(float[] field, double x, double y) {
        int u = (int) x, v = (int) y;
        double f = x - u, g = y - v;
        int i = u + v * 64;
        return (float) ((field[i] * (1 - f) + field[i + 1] * f) * (1 - g)
                + (field[i + 64] * (1 - f) + field[i + 65] * f) * g);
    }

    private static void rib(float[] data, int offset, double x, double y, double tx, double ty,
                            double r, double light, double curve) {
        double dx = tx - x, dy = ty - y;
        int n = (int) Math.ceil(Math.hypot(dx, dy) * 1.6);
        for (int j = 0; j <= n; j++) {
            double t = j / (double) n;
            double b = curve * t * (1 - t);
            double uu = x + t * dx - b * dy;
            double vv = y + t * dy + b * dx;
            double w = r * (1 - .66 * t) + .51;
            for (int p = (int) Math.ceil(uu - w); p <= uu + w; p++) {
                for (int q = (int) Math.ceil(vv - w); q <= vv + w; q++) {
                    if (p < 0 || p > 127 || q < 0 || q > 127) continue;
                    int i = offset + (p + q * 256) * 4 + 1;
                    double level = light * Math.min(1, w - Math.sqrt((p - uu) * (p - uu) + (q - vv) * (q - vv)));
                    if (level > data[i]) data[i] = (float) level;
                }
            }
        }
    }
}
