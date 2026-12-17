package com.strada.game.world;

import com.strada.game.graphics.Mesh;
import com.strada.game.graphics.MeshBuilder;

import java.util.Random;

/**
 * Procedural roadside trees and bushes, merged into one static mesh.
 *
 * <p>Placement follows the original forest bands ({@link Route#FORESTS}):
 * density rises inside forests and falls in towns. This is a simplified
 * native stand-in for the original vegetation system (instanced textured
 * trees in bosco.js/vegetation.js) using the same analytic placement fields.
 */
public final class VegetationSystem {
    private Mesh mesh;

    public void init() {
        if (mesh != null) mesh.dispose();
        MeshBuilder b = new MeshBuilder();
        Random rnd = new Random(20261217);
        double[] gp = new double[3];
        for (double d = 20; d < Route.LENGTH - 20; d += 6.5) {
            double forest = Route.blend(d, Route.FORESTS, 76);
            double town = Route.blend(d, Route.TOWNS, 32);
            double density = .06 + forest * .75 - town * .6;
            if (rnd.nextDouble() > density) continue;
            double side = rnd.nextBoolean() ? 1 : -1;
            double l = side * (8.5 + rnd.nextDouble() * 38);
            Route.groundPoint(d, l, 0, gp);
            double scale = .8 + rnd.nextDouble() * .9;
            double heading = rnd.nextDouble() * Math.PI * 2;
            tree(b, gp[0], gp[1], gp[2], scale, heading, rnd);
        }
        mesh = b.build();
    }

    private static void tree(MeshBuilder b, double cx, double cy, double cz,
                             double s, double heading, Random rnd) {
        // Trunk: 5-sided tapered cylinder.
        float trunkR = .30f, trunkG = .21f, trunkB = .14f;
        ringSides(b, cx, cy, cz, heading, .16 * s, 2.1 * s, .11 * s, 5, trunkR, trunkG, trunkB);

        // Two canopy tiers with per-tree green variation.
        float vary = (float) (rnd.nextDouble() - .5) * .07f;
        float r1 = .15f + vary, g1 = .32f + Math.abs(vary), b1 = .13f;
        ringSides(b, cx, cy + 1.4 * s, cz, heading + .4, 1.9 * s, 3.6 * s, .18 * s, 6, r1, g1, b1);
        float r2 = r1 * 1.15f, g2 = g1 * 1.12f, b2 = b1 * 1.1f;
        ringSides(b, cx, cy + 2.6 * s, cz, heading + .9, 1.25 * s, 4.7 * s, .10 * s, 6, r2, g2, b2);
    }

    /** Adds the sides of a tapered ring column from y0 (baseY offset) upward. */
    private static void ringSides(MeshBuilder b, double cx, double y0, double cz, double heading,
                                  double rBottom, double topY, double rTop, int sides,
                                  float r, float g, float bl) {
        int base = b.vertexCount();
        for (int i = 0; i < sides; i++) {
            double a = heading + (double) i / sides * Math.PI * 2;
            double ca = Math.cos(a), sa = Math.sin(a);
            float nx = (float) ca, nz = (float) sa;
            b.add9((float) (cx + ca * rBottom), (float) y0, (float) (cz + sa * rBottom),
                    nx, .35f, nz, r, g, bl);
            b.add9((float) (cx + ca * rTop), (float) (y0 + topY), (float) (cz + sa * rTop),
                    nx, .35f, nz, r * 1.08f, g * 1.08f, bl * 1.08f);
        }
        for (int i = 0; i < sides; i++) {
            int cur = base + i * 2;
            int nxt = base + ((i + 1) % sides) * 2;
            b.quad(cur, nxt, nxt + 1, cur + 1);
        }
    }

    public void draw() { if (mesh != null) mesh.draw(); }

    public void dispose() {
        if (mesh != null) mesh.dispose();
        mesh = null;
    }
}
