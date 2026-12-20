package com.strada.game.graphics;

/** Validates Mat4 perspective affinity and the MVP multiply order. */
public final class Mat4Test {
    private static int checks, failures;

    private static void check(String name, boolean ok) {
        checks++;
        if (!ok) { failures++; System.out.println("FAIL " + name); }
    }

    /** Standard column-major matrix-vector product (v = m * p). */
    private static double[] apply(float[] m, double x, double y, double z) {
        double w = m[12] * x + m[13] * y + m[14] * z + m[15];
        double nx = (m[0] * x + m[1] * y + m[2] * z + m[3]) / w;
        double ny = (m[4] * x + m[5] * y + m[6] * z + m[7]) / w;
        double nz = (m[8] * x + m[9] * y + m[10] * z + m[11]) / w;
        return new double[]{nx, ny, nz, w};
    }

    public static void main(String[] args) {
        // 1. A perspective matrix must be affine (last row [0,0,c,1]).
        float[] persp = new float[16];
        Mat4.perspective(persp, (float) (Math.PI / 3), 1f, 0.1f, 500f);
        check("perspective affine", persp[15] == 1f);

        // 2. The MVP for view-then-perspective is built as
        //    multiply(vp, view, persp) in this codebase's multiply order,
        //    and must match applying view first, then perspective.
        float[] eye = {0, 0, 0}, center = {0, 0, 50}, up = {0, 1, 0};
        float[] view = new float[16];
        Mat4.lookAt(view, eye, center, up);
        float[] vp = new float[16];
        Mat4.multiply(vp, view, persp);
        double[] p = {0, 0, 10};
        double[] full = apply(vp, p[0], p[1], p[2]);
        double[] pv = apply(view, p[0], p[1], p[2]);
        double[] two = apply(persp, pv[0], pv[1], pv[2]);
        check("MVP w matches two-step", Math.abs(full[3] - two[3]) < 1e-3);
        check("MVP nx matches two-step", Math.abs(full[0] - two[0]) < 1e-3);
        check("in-front point has w>0", full[3] > 0);

        System.out.printf("%d checks, %d failures%n", checks, failures);
        if (failures > 0) System.exit(1);
        System.out.println("Mat4 PASS");
    }
}
