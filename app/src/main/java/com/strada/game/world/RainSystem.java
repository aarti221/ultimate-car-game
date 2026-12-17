package com.strada.game.world;

import com.strada.game.graphics.Mesh;

import java.util.Random;

/**
 * Rain streaks around the player, recycled in a fixed pool. Each drop is a
 * thin camera-facing quad positioned relative to the car's route distance,
 * so the field travels with the player at no allocation cost per frame.
 * Falls back silently when rain intensity is near zero or before init.
 */
public final class RainSystem {
    private static final int DROPS = 420;

    private final Random random = new Random(0x57DA);
    private final double[] ahead = new double[DROPS];
    private final double[] lateral = new double[DROPS];
    private final double[] height = new double[DROPS];
    private final double[] speed = new double[DROPS];
    private final float[] vertices = new float[DROPS * 4 * 9];
    private final double[] scratch = new double[3];

    private Mesh mesh;
    private boolean visible;

    public void init() {
        if (mesh != null) mesh.dispose();
        int[] indices = new int[DROPS * 6];
        int k = 0;
        for (int i = 0; i < DROPS; i++) {
            int a = i * 4;
            indices[k++] = a; indices[k++] = a + 1; indices[k++] = a + 2;
            indices[k++] = a; indices[k++] = a + 2; indices[k++] = a + 3;
            ahead[i] = -15 + random.nextDouble() * 90;
            lateral[i] = -38 + random.nextDouble() * 76;
            height[i] = random.nextDouble() * 22;
            speed[i] = 16 + random.nextDouble() * 9;
        }
        mesh = new Mesh(vertices, indices, new int[]{0, 1, 2}, new int[]{3, 3, 3});
        visible = false;
    }

    /**
     * Advances the streak field. {@code heading} is the route heading plus car
     * yaw; {@code vel} is forward speed (used for wind slant).
     */
    public void update(double playerD, double heading, double vel, double dt, double rain) {
        if (mesh == null) return;
        visible = rain > 0.03 && dt > 0;
        if (!visible) return;

        double fx = Math.sin(heading), fz = -Math.cos(heading);
        double rx = Math.cos(heading), rz = Math.sin(heading);
        double slant = Math.max(-1.2, Math.min(1.2, -vel * .012));
        float brightness = (float) (.45 + .5 * Math.min(1, rain));
        float cr = .72f * brightness, cg = .8f * brightness, cb = .9f * brightness;
        float nx = (float) -fx, ny = 0f, nz = (float) -fz;

        int v = 0;
        for (int i = 0; i < DROPS; i++) {
            height[i] -= speed[i] * dt;
            if (height[i] < 0) {
                height[i] = 16 + random.nextDouble() * 7;
                ahead[i] = -15 + random.nextDouble() * 90;
                lateral[i] = -38 + random.nextDouble() * 76;
            }
            double dropD = playerD + ahead[i];
            if (dropD < 0) dropD = 0;
            if (dropD > Route.LENGTH) dropD = Route.LENGTH;
            Route.roadPoint(dropD, lateral[i], 0, scratch);
            double baseX = scratch[0] + rx * .0;
            double baseY = scratch[1] + height[i];
            double baseZ = scratch[2];
            double length = .5 + speed[i] * .012;
            double topX = baseX - fx * slant + rx * .0;
            double topZ = baseZ - fz * slant;
            float hw = .014f;
            // bottom-left, bottom-right, top-right, top-left
            v = put(v, baseX - rx * hw, baseY, baseZ - rz * hw, nx, ny, nz, cr, cg, cb);
            v = put(v, baseX + rx * hw, baseY, baseZ + rz * hw, nx, ny, nz, cr, cg, cb);
            v = put(v, topX + rx * hw, baseY + length, topZ + rz * hw, nx, ny, nz, cr, cg, cb);
            v = put(v, topX - rx * hw, baseY + length, topZ - rz * hw, nx, ny, nz, cr, cg, cb);
        }
        mesh.updateVertices(vertices);
    }

    private int put(int v, double x, double y, double z,
                    float nx, float ny, float nz, float r, float g, float b) {
        vertices[v++] = (float) x;
        vertices[v++] = (float) y;
        vertices[v++] = (float) z;
        vertices[v++] = nx;
        vertices[v++] = ny;
        vertices[v++] = nz;
        vertices[v++] = r;
        vertices[v++] = g;
        vertices[v++] = b;
        return v;
    }

    public boolean visible() { return visible; }

    public void draw() {
        if (visible && mesh != null) mesh.draw();
    }

    public void dispose() {
        if (mesh != null) mesh.dispose();
        mesh = null;
        visible = false;
    }
}
