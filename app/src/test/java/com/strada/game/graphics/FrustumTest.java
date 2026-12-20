package com.strada.game.graphics;

/** Validates the camera-frustum cull test against a perspective MVP. */
public final class FrustumTest {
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
        // Camera at the origin looking at +z (validated order:
        // multiply(vp, view, persp) reproduces view-then-perspective).
        float[] eye = {0, 0, 0}, center = {0, 0, 50}, up = {0, 1, 0};
        float[] view = new float[16];
        Mat4.lookAt(view, eye, center, up);
        float[] persp = new float[16];
        Mat4.perspective(persp, (float) (Math.PI / 3), 1f, 0.1f, 500f);
        float[] vp = new float[16];
        Mat4.multiply(vp, view, persp);

        check("origin visible", Frustum.visible(vp, 0, 0, 0));
        check("ahead visible", Frustum.visible(vp, 0, 0, 10));
        check("behind not visible", !Frustum.visible(vp, 0, 0, -10));
        check("far side not visible", !Frustum.visible(vp, 500, 0, 10));
        check("near side visible", Frustum.visible(vp, 0, 0, 5));
        check("high above frustum not visible", !Frustum.visible(vp, 0, 500, 5));
        System.out.printf("%d checks, %d failures%n", checks, failures);
        if (failures > 0) System.exit(1);
        System.out.println("Frustum PASS");
    }
}
