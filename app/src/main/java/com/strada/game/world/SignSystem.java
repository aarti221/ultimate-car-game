package com.strada.game.world;

import com.strada.game.graphics.Mesh;
import com.strada.game.graphics.MeshBuilder;

/**
 * Direction signs at section starts and town entries: post plus a green
 * board with a white inset panel, facing approaching traffic. Simplified
 * native stand-in for signage.js (no lettering textures yet); boards are
 * vertex-coloured quads merged into one static mesh.
 */
public final class SignSystem {
    private Mesh mesh;

    public void init() {
        if (mesh != null) mesh.dispose();
        MeshBuilder b = new MeshBuilder();
        double[] gp = new double[3];
        int sign = 0;
        for (Route.Section section : Route.SECTIONS) {
            if (section.start > 0) addSign(b, section.start + 15, gp, sign++);
        }
        for (double[] town : Route.TOWNS) {
            addSign(b, town[0] - 12, gp, sign++);
            addSign(b, town[1] + 12, gp, sign++);
        }
        mesh = b.build();
    }

    private static void addSign(MeshBuilder b, double d, double[] gp, int index) {
        if (d < 5 || d > Route.LENGTH - 5) return;
        double side = (index % 2 == 0) ? 1 : -1;
        Route.groundPoint(d, side * 5.4, 0, gp);
        double heading = Route.heading(d);
        double fx = Math.sin(heading), fz = -Math.cos(heading);
        double rx = Math.cos(heading), rz = Math.sin(heading);

        // Post: thin box from ground to board centre height.
        box(b, gp, fx, fz, rx, rz, 0, 1.1, 0, .06, 1.1, .06, .35f, .36f, .37f);

        // Board: facing the approaching driver (normal = -forward), centred
        // 2.3 m up, 2.0 m wide (along road-right) and .62 m tall. The board
        // plane is across the road, so its width runs along the lateral axis.
        double cy = gp[1] + 2.3;
        double hw = 1.0, hh = .31;
        quad(b, gp, fx, fz, rx, rz, -hw, cy, hw, cy + hh * 2, -.02, 0, -fx, 0, -fz, .04f, .42f, .24f);
        // White inset panel slightly toward the driver.
        quad(b, gp, fx, fz, rx, rz, -hw * .82, cy, hw * .82, cy + hh * 2, -.05, 0, -fx, 0, -fz, .92f, .93f, .90f);
    }

    /** Adds one board quad in road-local axes (a along, y up interpolated, l lateral). */
    private static void quad(MeshBuilder b, double[] gp, double fx, double fz, double rx, double rz,
                             double l0, double y0, double l1, double y1, double aOff, double unused,
                             double nx, double ny, double nz, float r, float g, float bl) {
        int base = b.vertexCount();
        // Bottom-left, bottom-right, top-right, top-left in (lateral, height).
        b.add9((float) (gp[0] + fx * aOff + rx * l0), (float) y0, (float) (gp[2] + fz * aOff + rz * l0),
                (float) nx, (float) ny, (float) nz, r, g, bl);
        b.add9((float) (gp[0] + fx * aOff + rx * l1), (float) y0, (float) (gp[2] + fz * aOff + rz * l1),
                (float) nx, (float) ny, (float) nz, r, g, bl);
        b.add9((float) (gp[0] + fx * aOff + rx * l1), (float) y1, (float) (gp[2] + fz * aOff + rz * l1),
                (float) nx, (float) ny, (float) nz, r, g, bl);
        b.add9((float) (gp[0] + fx * aOff + rx * l0), (float) y1, (float) (gp[2] + fz * aOff + rz * l0),
                (float) nx, (float) ny, (float) nz, r, g, bl);
        b.quad(base, base + 1, base + 2, base + 3);
    }

    /** Oriented box (same local frame as LampSystem). */
    private static void box(MeshBuilder b, double[] origin,
                            double fx, double fz, double rx, double rz,
                            double ca, double cy, double cl,
                            double ha, double hy, double hl,
                            float r, float g, float bl) {
        double[][] corners = new double[8][3];
        for (int i = 0; i < 8; i++) {
            double a = ca + ((i & 1) != 0 ? ha : -ha);
            double y = cy + ((i & 2) != 0 ? hy : -hy);
            double l = cl + ((i & 4) != 0 ? hl : -hl);
            corners[i][0] = origin[0] + fx * a + rx * l;
            corners[i][1] = origin[1] + y;
            corners[i][2] = origin[2] + fz * a + rz * l;
        }
        int[][] faces = {
            {0, 1, 3, 2}, {4, 6, 7, 5}, {0, 4, 5, 1},
            {2, 3, 7, 6}, {0, 2, 6, 4}, {1, 5, 7, 3},
        };
        double[][] normals = {
            {0, -1, 0}, {0, 1, 0}, {-fx, 0, -fz}, {fx, 0, fz}, {-rx, 0, -rz}, {rx, 0, rz},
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
