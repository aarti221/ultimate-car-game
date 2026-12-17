package com.strada.game.world;

import com.strada.game.graphics.Mesh;
import com.strada.game.graphics.MeshBuilder;

/**
 * Road lamps merged into one static mesh: alternating posts outside tunnels,
 * with a warm head over the carriageway edge. Simplified native stand-in for
 * the original lamp-field/lamp-glass systems (no glass transmission or
 * light pooling yet); spacing follows the road corridor at 55 m intervals.
 */
public final class LampSystem {
    private static final double SPACING = 55;
    private static final double LATERAL = 5.7;

    private Mesh mesh;

    public void init() {
        if (mesh != null) mesh.dispose();
        MeshBuilder b = new MeshBuilder();
        double[] gp = new double[3];
        int index = 0;
        for (double d = 30; d < Route.LENGTH - 30; d += SPACING, index++) {
            if (Route.tunnelShade(d) > .4) continue;
            double side = (index % 2 == 0) ? 1 : -1;
            double l = side * LATERAL;
            Route.groundPoint(d, l, 0, gp);
            double heading = Route.heading(d);
            double fx = Math.sin(heading), fz = -Math.cos(heading);
            double rx = Math.cos(heading), rz = Math.sin(heading);
            // Post (dark steel) rising 4.4 m, arm reaching toward the road,
            // and a warm lamp head at the arm end.
            box(b, gp, fx, fz, rx, rz, 0, 2.2, 0, .07, 2.2, .07, .16f, .17f, .18f);
            box(b, gp, fx, fz, rx, rz, 0, 4.45, -side * .8, .07, .07, .85, .16f, .17f, .18f);
            box(b, gp, fx, fz, rx, rz, 0, 4.38, -side * 1.6, .28, .07, .16, .92f, .76f, .46f);
        }
        mesh = b.build();
    }

    /**
     * Adds an oriented box. Local axes: a = along road, y = up, l = lateral.
     * Centre and half-extents are given in that local frame.
     */
    private static void box(MeshBuilder b, double[] origin,
                            double fx, double fz, double rx, double rz,
                            double ca, double cy, double cl,
                            double ha, double hy, double hl,
                            float r, float g, float bl) {
        // Corners: index bits (a+, y+, l+).
        double[][] corners = new double[8][3];
        for (int i = 0; i < 8; i++) {
            double a = ca + ((i & 1) != 0 ? ha : -ha);
            double y = cy + ((i & 2) != 0 ? hy : -hy);
            double l = cl + ((i & 4) != 0 ? hl : -hl);
            corners[i][0] = origin[0] + fx * a + rx * l;
            corners[i][1] = origin[1] + y;
            corners[i][2] = origin[2] + fz * a + rz * l;
        }
        // Faces (corner indices + local normal transformed to world).
        int[][] faces = {
            {0, 1, 3, 2}, // bottom (-y)
            {4, 6, 7, 5}, // top (+y)
            {0, 4, 5, 1}, // -a
            {2, 3, 7, 6}, // +a
            {0, 2, 6, 4}, // -l
            {1, 5, 7, 3}, // +l
        };
        double[][] normals = {
            {0, -1, 0}, {0, 1, 0},
            {-fx, 0, -fz}, {fx, 0, fz},
            {-rx, 0, -rz}, {rx, 0, rz},
        };
        for (int f = 0; f < faces.length; f++) {
            int base = b.vertexCount();
            float nx = (float) normals[f][0], ny = (float) normals[f][1], nz = (float) normals[f][2];
            for (int c : faces[f]) {
                double[] p = corners[c];
                b.add9((float) p[0], (float) p[1], (float) p[2], nx, ny, nz, r, g, bl);
            }
            b.quad(base, base + 1, base + 2, base + 3);
        }
    }

    public void draw() { if (mesh != null) mesh.draw(); }

    public void dispose() {
        if (mesh != null) mesh.dispose();
        mesh = null;
    }
}
