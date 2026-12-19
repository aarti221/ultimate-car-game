package com.strada.game.world;

import com.strada.game.graphics.Mesh;

/**
 * Streamed terrain skirt around the road, generated from the ported
 * {@link Route#terrainHeight} field. A fixed-topology grid is rebuilt in place
 * as the car advances, so no buffers are allocated while driving.
 */
public final class TerrainSystem {
    private static final int ALONG = 64;          // rows - 1
    private static final double STEP = 8;          // metres between rows
    private static final double[] LATERAL = {
        -160, -120, -85, -64, -60, -48, -35, -25, -18, -13, -9.5, -7, -5.5, -4.25,
        4.25, 5.5, 7, 9.5, 13, 18, 25, 35, 48, 60, 80, 110, 170, 260, 400,
    };
    private static final int COLS = LATERAL.length;

    private final double[] dScratch = new double[3];
    private final double[] lScratch = new double[3];
    private Mesh mesh;
    private float[] vertices;
    private double windowStart = Double.NaN;
    private final double[][] heights = new double[ALONG + 1][COLS];

    public void init() {
        if (mesh != null) mesh.dispose();
        // Vertex layout: pos3, normal3, color3, uv2 (11 floats).
        vertices = new float[(ALONG + 1) * COLS * 11];
        int[] indices = new int[ALONG * (COLS - 1) * 6];
        int k = 0;
        for (int row = 0; row < ALONG; row++) {
            for (int col = 0; col < COLS - 1; col++) {
                int a = row * COLS + col, b = a + 1, c = a + COLS + 1, d = a + COLS;
                indices[k++] = a; indices[k++] = b; indices[k++] = c;
                indices[k++] = a; indices[k++] = c; indices[k++] = d;
            }
        }
        mesh = new Mesh(vertices, indices, new int[]{0, 1, 2, 3}, new int[]{3, 3, 3, 2});
        ensureWindow(0, true);
    }

    public void update(double playerD) { ensureWindow(playerD, false); }

    private void ensureWindow(double playerD, boolean force) {
        // update() is called from the engine constructor before init() has run
        // on the GL thread; there is no mesh to rebuild yet.
        if (mesh == null || vertices == null) return;
        double start = Math.max(0, Math.min(Route.LENGTH - ALONG * STEP, playerD - ALONG * STEP * .5));
        if (!force && !Double.isNaN(windowStart) && Math.abs(start - windowStart) < STEP * 12) return;
        windowStart = start;
        rebuild();
    }

    private void rebuild() {
        if (mesh == null || vertices == null) return;
        for (int row = 0; row <= ALONG; row++) {
            double d = windowStart + row * STEP;
            for (int col = 0; col < COLS; col++) {
                heights[row][col] = Route.terrainHeight(d, LATERAL[col]);
            }
        }
        int v = 0;
        for (int row = 0; row <= ALONG; row++) {
            double d = windowStart + row * STEP;
            double heading = Route.heading(d);
            double fx = Math.sin(heading), fz = -Math.cos(heading);
            double lx = Math.cos(heading), lz = Math.sin(heading);
            for (int col = 0; col < COLS; col++) {
                double l = LATERAL[col];
                Route.groundPoint(d, l, 0, dScratch);
                double hd = (heights[Math.min(ALONG, row + 1)][col]
                        - heights[Math.max(0, row - 1)][col]) / (2 * STEP);
                double hl = (heights[row][Math.min(COLS - 1, col + 1)]
                        - heights[row][Math.max(0, col - 1)]) / (2 * lateralSpan(col));
                double tx = fx, ty = hd, tz = fz;
                double ux = lx, uy = hl, uz = lz;
                double nx = uy * tz - uz * ty;
                double ny = uz * tx - ux * tz;
                double nz = ux * ty - uy * tx;
                double len = Math.sqrt(nx * nx + ny * ny + nz * nz);
                if (len < 1e-9) { nx = 0; ny = 1; nz = 0; } else { nx /= len; ny /= len; nz /= len; }
                if (ny < 0) { nx = -nx; ny = -ny; nz = -nz; }
                double altitude = Route.altitude(d);
                double relative = heights[row][col] - altitude;
                double wood = Route.blend(d, Route.FORESTS, 76);
                double grain = Route.noise(d * .07, l * .11) * .5 + .5;
                float r, g, b;
                if (relative < -2.5) {
                    r = (float) (.33 + grain * .05); g = (float) (.31 + grain * .04); b = (float) (.26 + grain * .03);
                } else if (relative > 40) {
                    r = (float) (.30 + grain * .06); g = (float) (.30 + grain * .05); b = (float) (.29 + grain * .05);
                } else {
                    r = (float) (.17 + grain * .05 - wood * .03);
                    g = (float) (.24 + grain * .07 - wood * .02);
                    b = (float) (.14 + grain * .03);
                }
                float shade = (float) (1 - Math.min(.45, Math.max(0, hd) * .6));
                vertices[v++] = (float) dScratch[0];
                vertices[v++] = (float) dScratch[1];
                vertices[v++] = (float) dScratch[2];
                vertices[v++] = (float) nx;
                vertices[v++] = (float) ny;
                vertices[v++] = (float) nz;
                vertices[v++] = r * shade;
                vertices[v++] = g * shade;
                vertices[v++] = b * shade;
                // Road-frame coordinates (lateral l, station d) for the
                // surface shader, matching the original hill packet uv.
                vertices[v++] = (float) l;
                vertices[v++] = (float) d;
            }
        }
        mesh.updateVertices(vertices);
    }

    private static double lateralSpan(int col) {
        if (col == 0) return LATERAL[1] - LATERAL[0];
        if (col == COLS - 1) return LATERAL[COLS - 1] - LATERAL[COLS - 2];
        return (LATERAL[col + 1] - LATERAL[col - 1]) * .5;
    }

    public void draw() { if (mesh != null) mesh.draw(); }
    public void dispose() {
        if (mesh != null) mesh.dispose();
        mesh = null;
        vertices = null;
        windowStart = Double.NaN;
    }
}
