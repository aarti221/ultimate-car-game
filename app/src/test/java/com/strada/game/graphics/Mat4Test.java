package com.strada.game.graphics;

/** Validates Mat4 perspective shape and the MVP multiply order. */
public final class Mat4Test {
    private static int checks, failures;

    private static void check(String name, boolean ok) {
        checks++;
        if (!ok) { failures++; System.out.println("FAIL " + name); }
    }

    /** GLSL convention: v = m * p with column vectors (column-major m). */
    private static double[] apply(float[] m, double x, double y, double z) {
        double w = m[3] * x + m[7] * y + m[11] * z + m[15];
        double nx = (m[0] * x + m[4] * y + m[8] * z + m[12]) / w;
        double ny = (m[1] * x + m[5] * y + m[9] * z + m[13]) / w;
        double nz = (m[2] * x + m[6] * y + m[10] * z + m[14]) / w;
        return new double[]{nx, ny, nz, w};
    }

    public static void main(String[] args) {
        // 1. A standard OpenGL perspective has its -1 in m[11]
        //    (w_clip = -z_eye) and 0 in m[15].
        float[] persp = new float[16];
        Mat4.perspective(persp, (float) (Math.PI / 3), 1f, 0.1f, 500f);
        check("perspective w row", persp[11] == -1f && persp[15] == 0f);

        // 2. MVP for view-then-perspective is multiply(vp, projection, view)
        //    (standard product projection * view, applied to p).
        float[] eye = {5, 0, 0}, center = {5, 0, -50}, up = {0, 1, 0};
        float[] view = new float[16];
        Mat4.lookAt(view, eye, center, up);
        float[] vp = new float[16];
        Mat4.multiply(vp, persp, view);
        double[] p = {5, 0, -10};
        double[] full = apply(vp, p[0], p[1], p[2]);
        double[] pv = apply(view, p[0], p[1], p[2]);
        double[] two = apply(persp, pv[0], pv[1], pv[2]);
        check("MVP w matches two-step", Math.abs(full[3] - two[3]) < 1e-3);
        check("MVP nx matches two-step", Math.abs(full[0] - two[0]) < 1e-3);
        check("MVP ny matches two-step", Math.abs(full[1] - two[1]) < 1e-3);
        check("in-front point has w>0", full[3] > 0);

        System.out.printf("%d checks, %d failures%n", checks, failures);
        if (failures > 0) System.exit(1);
        System.out.println("Mat4 PASS");
    }
}
