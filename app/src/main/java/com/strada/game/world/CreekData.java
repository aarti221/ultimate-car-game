package com.strada.game.world;

import java.util.ArrayList;

/**
 * Pure-Java port of the creek ribbon geometry ({@code creek.js}
 * creekMesh/joinCreek/streamStone): the Bosco Verde streams on the
 * positive side of the road, stations increasing upstream (d step .5),
 * 19 across at .392 spacing from l=5.272. Water surface follows
 * creekHead, piles and deflects around the seeded stream stones, and
 * froths at the cascade landing (FALL/IMPACT). Normals are the original
 * triangle-accumulated normals ({@code computeVertexNormals}) with the
 * analytic centre-difference overwrite at every 80 m packet boundary
 * and the open ends, exactly as joinCreek does per packet.
 *
 * <p>One extra per-vertex pair is baked for the port's fragment shader:
 * (mixed surface-to-bed depth, creekExtent zone) standing in for the
 * soil-tile groundContact() of the original (see CreekSystem).
 */
public final class CreekData {
    private CreekData() {}

    public static final double FALL = 4114, IMPACT = 8.61;
    private static final int ACROSS = 19;

    public static final class Ribbon {
        public float[] positions; // 3 per vertex, world
        public float[] normals;   // 3 per vertex
        public float[] coord;     // 2 per vertex: (l, d)
        public float[] paint;     // 3 per vertex: (froth, deflect, shoal flow)
        public float[] depthZone; // 2 per vertex: (mixed depth, creekExtent)
        public int[] indices;

        public int vertexCount() { return positions.length / 3; }
    }

    private static final class Stone {
        double d, l, r, height;
    }

    /** streamStone(index): the seeded boulder each ribbon flows around. */
    private static Stone streamStone(int index) {
        Route.Rand u = Route.random(457 * index + 1923);
        Stone q = new Stone();
        q.d = index * 2 + u.next() * 1.34;
        boolean side = u.next() < .5;
        q.l = side ? 5.783 + u.next() * 1.832 : Route.creekWidth(q.d) - .18 - u.next() * 1.85;
        double r = .233 + Math.pow(u.next(), 2) * .756;
        if (Math.abs(q.d - FALL) < 2.13 && Math.abs(q.l - IMPACT) < 1.86) r *= .428;
        q.r = r;
        u.next(); // j (stone variant, scatter only)
        u.next(); // yaw (scatter only)
        q.height = .42 + u.next() * .548;
        u.next(); // gloss (scatter only)
        return q;
    }

    public static Ribbon build() {
        ArrayList<Float> pos = new ArrayList<>();
        ArrayList<Float> coord = new ArrayList<>();
        ArrayList<Float> paint = new ArrayList<>();
        ArrayList<Float> depthZone = new ArrayList<>();
        ArrayList<Integer> idx = new ArrayList<>();
        ArrayList<Double> rowD = new ArrayList<>();
        ArrayList<Integer> rowBase = new ArrayList<>();

        ArrayList<Stone> stones = new ArrayList<>();
        for (int i = 3688 / 2 - 3; i <= 5296 / 2 + 3; i++) stones.add(streamStone(i));

        int prevBase = -1;
        for (int k = 3688 * 2; k <= 5296 * 2; k++) {
            double d = k * .5;
            double ext = Route.creekExtent(d);
            if (ext < .012) {
                prevBase = -1;
                continue;
            }
            double y = Route.creekHead(d), edge = Route.creekWidth(d);
            double flow = Route.clamp((Route.creekHead(d + .571) - Route.creekHead(d - .571)) * 5.04, 0, 1);
            int base = pos.size() / 3;
            for (int i = 0; i < ACROSS; i++) {
                double l = 5.272 + i * .392;
                double rapid = 0, deflect = 0, lift = 0;
                for (Stone q : stones) {
                    double dz = (d - q.d) / q.r;
                    if (dz < -4.18 || dz > 1.91) continue;
                    double side = (l - q.l) / q.r, x = Math.abs(side);
                    if (x > 2.42) continue;
                    double belt = Math.hypot(side * 1.14, dz * .89);
                    double nose = (1 - Route.smooth(.75, 1.63, belt)) * Route.smooth(-1.04, .71, dz);
                    double gap = Math.abs(x - .47 + .214 * dz);
                    double tail = (1 - Route.smooth(.086, 1.04, gap))
                            * (1 - Route.smooth(.36, 4.18, -dz)) * (1 - Route.smooth(0, .84, dz));
                    double choke = Route.smooth(.12, .32, q.height * q.r) * .6 + .4;
                    double curve = (1 - Route.smooth(.599, 2.13, belt)) * side;
                    double cross = Route.smooth(-1.15, .095, dz);
                    deflect += curve * (cross * 1.25 - .36) * choke;
                    lift += q.r * (nose * .147 - .047 * tail);
                    rapid += choke * (nose * .959 + tail * .868 + Math.abs(curve) * .311);
                }
                double[] p = Route.roadPoint(d, l, 0);
                double depth = Math.min(l - 5.73, edge - .3 - l);
                double plume = (1 - Route.smooth(.39, 2.231, Math.abs(l - IMPACT)))
                        * (1 - Route.smooth(1.759, 5.9, Math.abs(d - FALL + .42)));
                double froth = Route.clamp(rapid + plume, 0, 1);
                deflect += plume * .45 * (l - IMPACT);
                p[1] = y - (1 - ext) * 1.48 + Route.clamp(lift, -.059, .124)
                        + (.013 + .062 * froth) * Route.noise(d * 2, l * 1.76);
                double rim = 1 - Route.smooth(.126, .71, depth);
                pos.add((float) p[0]);
                pos.add((float) p[1]);
                pos.add((float) p[2]);
                coord.add((float) l);
                coord.add((float) d);
                paint.add((float) froth);
                paint.add((float) Route.clamp(deflect, -1, 1));
                paint.add((float) (flow * (1 - rim * .47)));
                double bedDepth = Route.clamp(p[1] - Route.terrainHeight(d, l), 0, 1.24);
                depthZone.add((float) Route.mix(.369, bedDepth, ext));
                depthZone.add((float) ext);
                if (prevBase >= 0 && i > 0) {
                    int j = base + i;
                    int a = prevBase + i - 1, b = prevBase + i, c = j, dd = j - 1;
                    idx.add(a); idx.add(b); idx.add(dd);
                    idx.add(b); idx.add(c); idx.add(dd);
                }
            }
            rowD.add(d);
            rowBase.add(base);
            prevBase = base;
        }

        Ribbon rb = new Ribbon();
        rb.positions = toFloatArray(pos);
        rb.coord = toFloatArray(coord);
        rb.paint = toFloatArray(paint);
        rb.depthZone = toFloatArray(depthZone);
        rb.indices = new int[idx.size()];
        for (int i = 0; i < idx.size(); i++) rb.indices[i] = idx.get(i);
        rb.normals = computeVertexNormals(rb.positions, rb.indices);

        // joinCreek: analytic normals at packet boundaries and open ends.
        for (int r = 0; r < rowD.size(); r++) {
            double d = rowD.get(r);
            boolean boundary = r == 0 || r == rowD.size() - 1 || Math.abs(d % 80) < 1e-9;
            if (!boundary) continue;
            double a = Route.heading(d);
            int base = rowBase.get(r);
            for (int i = 0; i < ACROSS; i++) {
                double l = coord.get((base + i) * 2);
                double denom = Math.max(.5, 1 - l * Route.curve(d));
                double dhh = (Route.creekHead(d + .5) - Route.creekHead(d - .5)) / denom;
                double ny = 1 / Math.sqrt(1 + dhh * dhh);
                int o = (base + i) * 3;
                rb.normals[o] = (float) (-Math.sin(a) * dhh * ny);
                rb.normals[o + 1] = (float) ny;
                rb.normals[o + 2] = (float) (Math.cos(a) * dhh * ny);
            }
        }
        return rb;
    }

    /** THREE computeVertexNormals: accumulate cross(cb, ab) per triangle. */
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
            if (len > 1e-12f) {
                n[i] /= len; n[i + 1] /= len; n[i + 2] /= len;
            } else {
                n[i + 1] = 1;
            }
        }
        return n;
    }

    private static float[] toFloatArray(ArrayList<Float> list) {
        float[] out = new float[list.size()];
        for (int i = 0; i < list.size(); i++) out[i] = list.get(i);
        return out;
    }
}
