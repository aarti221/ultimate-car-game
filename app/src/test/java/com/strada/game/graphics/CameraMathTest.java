package com.strada.game.graphics;

/**
 * Cross-validates the camera math against an independent implementation:
 * Mat4.lookAt against the textbook gluLookAt, the perspective against the
 * textbook projection, and Frustum.visible against a direct clip-space NDC
 * test on random cameras and points. Catches convention mistakes (which
 * silently break every shader).
 */
public final class CameraMathTest {
    private static int checks, failures;

    private static void check(String name, boolean ok) {
        checks++;
        if (!ok) { failures++; System.out.println("FAIL " + name); }
    }

    /** Independent gluLookAt in column-major storage. */
    private static float[] gluLookAt(double[] eye, double[] center, double[] up) {
        double fx = center[0] - eye[0], fy = center[1] - eye[1], fz = center[2] - eye[2];
        double fl = Math.sqrt(fx * fx + fy * fy + fz * fz);
        fx /= fl; fy /= fl; fz /= fl;
        double sx = fy * up[2] - fz * up[1], sy = fz * up[0] - fx * up[2], sz = fx * up[1] - fy * up[0];
        double sl = Math.sqrt(sx * sx + sy * sy + sz * sz);
        sx /= sl; sy /= sl; sz /= sl;
        double ux = sy * fz - sz * fy, uy = sz * fx - sx * fz, uz = sx * fy - sy * fx;
        float[] m = new float[16];
        m[0] = (float) sx; m[4] = (float) sy; m[8] = (float) sz;
        m[1] = (float) ux; m[5] = (float) uy; m[9] = (float) uz;
        m[2] = (float) -fx; m[6] = (float) -fy; m[10] = (float) -fz;
        m[12] = (float) -(sx * eye[0] + sy * eye[1] + sz * eye[2]);
        m[13] = (float) -(ux * eye[0] + uy * eye[1] + uz * eye[2]);
        m[14] = (float) (fx * eye[0] + fy * eye[1] + fz * eye[2]);
        m[15] = 1;
        return m;
    }

    /** Independent gluPerspective in column-major storage. */
    private static float[] gluPerspective(double fovy, double aspect, double near, double far) {
        float[] m = new float[16];
        double f = 1 / Math.tan(fovy / 2);
        m[0] = (float) (f / aspect);
        m[5] = (float) f;
        m[10] = (float) ((far + near) / (near - far));
        m[11] = -1;
        m[14] = (float) (2 * far * near / (near - far));
        return m;
    }

    /** GLSL convention: clip = m * p (column vectors, column-major m). */
    private static double[] apply(float[] m, double x, double y, double z) {
        return new double[]{
                m[0] * x + m[4] * y + m[8] * z + m[12],
                m[1] * x + m[5] * y + m[9] * z + m[13],
                m[2] * x + m[6] * y + m[10] * z + m[14],
                m[3] * x + m[7] * y + m[11] * z + m[15]};
    }

    public static void main(String[] args) {
        java.util.Random rng = new java.util.Random(7);
        int mismatches = 0, lookMismatches = 0, perspMismatches = 0, frustumErrors = 0;
        for (int t = 0; t < 200; t++) {
            double[] eye = {(rng.nextDouble() - .5) * 2000, rng.nextDouble() * 50, (rng.nextDouble() - .5) * 2000};
            // Horizontal heading with a small pitch: never parallel to up.
            double heading = rng.nextDouble() * Math.PI * 2;
            double[] center = {eye[0] + Math.cos(heading) * 80, eye[1] + (rng.nextDouble() - .5) * 12,
                    eye[2] + Math.sin(heading) * 80};
            double[] up = {0, 1, 0};
            float[] view = new float[16];
            Mat4.lookAt(view, new float[]{(float) eye[0], (float) eye[1], (float) eye[2]},
                    new float[]{(float) center[0], (float) center[1], (float) center[2]},
                    new float[]{(float) up[0], (float) up[1], (float) up[2]});
            float[] expectedView = gluLookAt(eye, center, up);
            for (int i = 0; i < 16; i++) if (Math.abs(view[i] - expectedView[i]) > 1e-3) { lookMismatches++; break; }

            double aspect = 0.5 + rng.nextDouble() * 3;
            double fovy = Math.toRadians(30 + rng.nextDouble() * 60);
            float[] persp = new float[16];
            Mat4.perspective(persp, (float) fovy, (float) aspect, .22f, 6600f);
            float[] expectedPersp = gluPerspective(fovy, aspect, .22, 6600);
            for (int i = 0; i < 16; i++) {
                if (Math.abs(persp[i] - expectedPersp[i]) > 1e-3) { perspMismatches++; break; }
            }
            if (Math.abs(persp[11] + 1) > 1e-6 || Math.abs(persp[15]) > 1e-6) perspMismatches++;

            float[] vp = new float[16];
            Mat4.multiply(vp, persp, view);
            for (int k = 0; k < 200; k++) {
                double[] p = {(rng.nextDouble() - .5) * 6000, (rng.nextDouble() - .5) * 200,
                        (rng.nextDouble() - .5) * 6000};
                double[] c = apply(vp, p[0], p[1], p[2]);
                boolean inside = c[3] > 1e-6 && Math.abs(c[0] / c[3]) <= 1
                        && Math.abs(c[1] / c[3]) <= 1 && Math.abs(c[2] / c[3]) <= 1;
                boolean frustum = Frustum.visible(vp, p[0], p[1], p[2]);
                if (inside != frustum) frustumErrors++;
            }
        }
        check("lookAt matches gluLookAt", lookMismatches == 0);
        check("perspective matches gluPerspective", perspMismatches == 0);
        check("frustum matches NDC test", frustumErrors == 0);

        // A sphere whose centre is well inside must be visible; a sphere far
        // outside must not be.
        float[] view = new float[16];
        Mat4.lookAt(view, new float[]{0, 0, 0}, new float[]{0, 0, -50}, new float[]{0, 1, 0});
        float[] persp = new float[16];
        Mat4.perspective(persp, (float) Math.toRadians(60), 1.5f, .22f, 6600f);
        float[] vp = new float[16];
        Mat4.multiply(vp, persp, view);
        check("ahead sphere visible", Frustum.visible(vp, 0, 0, -100, 2));
        check("far sphere hidden", !Frustum.visible(vp, 0, 0, -20000, 2));

        System.out.printf("%d checks, %d failures%n", checks, failures);
        if (failures > 0) System.exit(1);
        System.out.println("CameraMath PASS");
    }
}
