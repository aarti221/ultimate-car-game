package com.strada.game.world;

import com.strada.game.graphics.Mesh;

import java.util.Random;

/**
 * Damage smoke/steam puffs from the player's hood. Billboarded quads pooled
 * and recycled; emission rate and darkness follow body/engine damage.
 * Drawn with the shared alpha program (see GlesRenderer).
 */
public final class SmokeSystem {
    private static final int MAX = 70;

    private final Random random = new Random(0xC0FFEE);
    private final float[] vertices = new float[MAX * 4 * 7]; // pos3 + color4
    private final double[] px = new double[MAX];
    private final double[] py = new double[MAX];
    private final double[] pz = new double[MAX];
    private final double[] vx = new double[MAX];
    private final double[] vy = new double[MAX];
    private final double[] vz = new double[MAX];
    private final double[] age = new double[MAX];
    private final double[] life = new double[MAX];
    private int head;
    private double emitAcc;
    private Mesh mesh;

    public void init() {
        if (mesh != null) mesh.dispose();
        int[] indices = new int[MAX * 6];
        int k = 0;
        for (int i = 0; i < MAX; i++) {
            int a = i * 4;
            indices[k++] = a; indices[k++] = a + 1; indices[k++] = a + 2;
            indices[k++] = a; indices[k++] = a + 2; indices[k++] = a + 3;
            age[i] = 1e9;
            life[i] = 1;
        }
        mesh = new Mesh(vertices, indices, new int[]{0, 1}, new int[]{3, 4});
    }

    /**
     * @param hoodX/hoodY/hoodZ world position of the hood emission point
     * @param severity 0..1 (0 = no emission)
     * @param dark 1 = dark oil smoke, 0 = pale steam
     * @param rightX/rightY/rightZ camera-right basis
     * @param upX/upY/upZ camera-up basis
     */
    public void update(double hoodX, double hoodY, double hoodZ,
                       double heading, double vel,
                       double severity, boolean dark,
                       float rightX, float rightY, float rightZ,
                       float upX, float upY, float upZ, double dt) {
        if (mesh == null || dt <= 0) return;
        if (severity > 0.03) {
            emitAcc += dt * (4 + severity * 26);
            double fx = Math.sin(heading), fz = -Math.cos(heading);
            while (emitAcc >= 1) {
                emitAcc -= 1;
                int i = head;
                head = (head + 1) % MAX;
                age[i] = 0;
                life[i] = 1.1 + random.nextDouble() * 1.2;
                px[i] = hoodX + (random.nextDouble() - .5) * .5;
                py[i] = hoodY + random.nextDouble() * .15;
                pz[i] = hoodZ + (random.nextDouble() - .5) * .5;
                vx[i] = -fx * vel * .35 + (random.nextDouble() - .5) * .4;
                vy[i] = 1.1 + random.nextDouble() * .7 + severity;
                vz[i] = -fz * vel * .35 + (random.nextDouble() - .5) * .4;
            }
        } else {
            emitAcc = 0;
        }

        float grey = dark ? .16f : .62f;
        int v = 0;
        for (int i = 0; i < MAX; i++) {
            if (age[i] >= life[i]) {
                // Park the quad far underground with zero alpha.
                for (int c = 0; c < 4; c++) {
                    vertices[v++] = 0; vertices[v++] = -10000; vertices[v++] = 0;
                    vertices[v++] = 0; vertices[v++] = 0; vertices[v++] = 0; vertices[v++] = 0;
                }
                continue;
            }
            age[i] += dt;
            px[i] += vx[i] * dt;
            py[i] += vy[i] * dt;
            pz[i] += vz[i] * dt;
            vy[i] += dt * .25;
            double t = age[i] / life[i];
            double size = .32 + t * 1.5;
            float alpha = (float) (.5 * (1 - t) * Math.min(1, severity + .25));
            double rx = rightX * size, ry = rightY * size, rz = rightZ * size;
            double ux = upX * size, uy = upY * size, uz = upZ * size;
            // bottom-left, bottom-right, top-right, top-left
            v = put(v, px[i] - rx - ux, py[i] - ry - uy, pz[i] - rz - uz, grey, alpha);
            v = put(v, px[i] + rx - ux, py[i] + ry - uy, pz[i] + rz - uz, grey, alpha);
            v = put(v, px[i] + rx + ux, py[i] + ry + uy, pz[i] + rz + uz, grey, alpha);
            v = put(v, px[i] - rx + ux, py[i] - ry + uy, pz[i] - rz + uz, grey, alpha);
        }
        mesh.updateVertices(vertices);
    }

    private int put(int v, double x, double y, double z, float grey, float alpha) {
        vertices[v++] = (float) x;
        vertices[v++] = (float) y;
        vertices[v++] = (float) z;
        vertices[v++] = grey;
        vertices[v++] = grey;
        vertices[v++] = grey;
        vertices[v++] = alpha;
        return v;
    }

    public void draw() {
        if (mesh != null) mesh.draw();
    }

    public void dispose() {
        if (mesh != null) mesh.dispose();
        mesh = null;
    }
}
