package com.strada.game.world;

import com.strada.game.graphics.Mesh;
import com.strada.game.graphics.MeshBuilder;

/**
 * The road ribbon with painted edge lines and centre dashes, generated
 * analytically from Route exactly like the original road bands.
 */
public final class RoadSystem {
    private Mesh mesh;
    private static final double STEP = 4;

    public void init() {
        if (mesh != null) mesh.dispose();
        MeshBuilder b = new MeshBuilder();
        double[] pl = new double[3], pr = new double[3], pl2 = new double[3], pr2 = new double[3];
        double[] lat = new double[3], lat2 = new double[3], tan = new double[3];
        int segments = (int) Math.ceil(Route.LENGTH / STEP);
        int base = b.vertexCount();
        for (int i = 0; i <= segments; i++) {
            double d = Math.min(Route.LENGTH, i * STEP);
            Route.roadPoint(d, -Route.PAVE, 0, pl);
            Route.roadPoint(d, Route.PAVE, 0, pr);
            // Surface normal from the local tangent and lateral directions.
            Route.roadPoint(d + 1, 0, 0, tan);
            Route.roadPoint(d - 1, 0, 0, lat2);
            Route.roadPoint(d, .5, 0, lat);
            tan[0] = lat2[0] - tan[0]; tan[1] = lat2[1] - tan[1]; tan[2] = lat2[2] - tan[2];
            lat[0] -= pl[0];
            lat[1] -= pl[1];
            lat[2] -= pl[2];
            float nx = (float) (lat[1] * tan[2] - lat[2] * tan[1]);
            float ny = (float) (lat[2] * tan[0] - lat[0] * tan[2]);
            float nz = (float) (lat[0] * tan[1] - lat[1] * tan[0]);
            float len = (float) Math.sqrt(nx * nx + ny * ny + nz * nz);
            if (len < 1e-6f) { nx = 0; ny = 1; nz = 0; } else { nx /= len; ny /= len; nz /= len; }
            if (ny < 0) { nx = -nx; ny = -ny; nz = -nz; }
            float shade = (float) (.135 + .018 * Route.noise(d * .021, 3.7));
            b.add9((float) pl[0], (float) pl[1], (float) pl[2], nx, ny, nz, shade, shade, shade * 1.02f);
            b.add9((float) pr[0], (float) pr[1], (float) pr[2], nx, ny, nz, shade, shade, shade * 1.02f);
            if (i > 0) {
                int a = base + (i - 1) * 2, c = base + i * 2;
                b.quad(a, a + 1, c + 1, c);
            }
        }

        // Continuous white edge lines.
        edgeLine(b, 3.937);
        edgeLine(b, -3.937);
        // Short centre dashes, 9 m period.
        centreDashes(b);
        mesh = b.build();
    }

    private void edgeLine(MeshBuilder b, double lane) {
        double[] p0 = new double[3], p1 = new double[3];
        int segments = (int) Math.ceil(Route.LENGTH / STEP);
        int base = b.vertexCount();
        for (int i = 0; i <= segments; i++) {
            double d = Math.min(Route.LENGTH, i * STEP);
            Route.roadPoint(d, lane - .05, .012, p0);
            Route.roadPoint(d, lane + .05, .012, p1);
            b.add9((float) p0[0], (float) p0[1], (float) p0[2], 0, 1, 0, .78f, .78f, .74f);
            b.add9((float) p1[0], (float) p1[1], (float) p1[2], 0, 1, 0, .78f, .78f, .74f);
            if (i > 0) {
                int a = base + (i - 1) * 2, c = base + i * 2;
                b.quad(a, a + 1, c + 1, c);
            }
        }
    }

    private void centreDashes(MeshBuilder b) {
        double[] p0 = new double[3], p1 = new double[3];
        int base = b.vertexCount();
        int count = 0;
        for (double d = 0; d < Route.LENGTH; d += 1) {
            double phase = ((d + 5) % 9 + 9) % 9;
            if (phase < 2.8 || phase > 6.2) continue;
            Route.roadPoint(d, -.05, .012, p0);
            Route.roadPoint(d, .05, .012, p1);
            b.add9((float) p0[0], (float) p0[1], (float) p0[2], 0, 1, 0, .72f, .72f, .68f);
            b.add9((float) p1[0], (float) p1[1], (float) p1[2], 0, 1, 0, .72f, .72f, .68f);
            if (count > 0) {
                int a = base + (count - 1) * 2, c = base + count * 2;
                b.quad(a, a + 1, c + 1, c);
            }
            count++;
        }
    }

    public void draw() { if (mesh != null) mesh.draw(); }

    public void dispose() {
        if (mesh != null) mesh.dispose();
        mesh = null;
    }
}
