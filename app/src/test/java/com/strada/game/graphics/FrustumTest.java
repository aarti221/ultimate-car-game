package com.strada.game.graphics;

/** Validates the camera-frustum cull tests against a perspective MVP. */
public final class FrustumTest {
    private static int checks, failures;

    private static void check(String name, boolean ok) {
        checks++;
        if (!ok) { failures++; System.out.println("FAIL " + name); }
    }

    public static void main(String[] args) {
        // OpenGL camera at the origin looking down -z
        // (the validated multiply order builds view-then-perspective).
        float[] eye = {0, 0, 0}, center = {0, 0, -50}, up = {0, 1, 0};
        float[] view = new float[16];
        Mat4.lookAt(view, eye, center, up);
        float[] persp = new float[16];
        Mat4.perspective(persp, (float) (Math.PI / 3), 1f, 0.1f, 500f);
        float[] vp = new float[16];
        Mat4.multiply(vp, view, persp);

        check("ahead visible", Frustum.visible(vp, 0, 0, -10));
        check("just past near visible", Frustum.visible(vp, 0, 0, -1));
        check("behind not visible", !Frustum.visible(vp, 0, 0, 10));
        check("far side not visible", !Frustum.visible(vp, 500, 0, -10));
        check("beyond far not visible", !Frustum.visible(vp, 0, 0, -900));
        check("high above frustum not visible", !Frustum.visible(vp, 0, 500, -5));

        // Sphere variant: a point just outside the side plane is still
        // kept when its radius reaches into view; a far sphere is not.
        double edgeZ = -100;
        double side = 100 * Math.tan(Math.PI / 6) + 4;
        check("point outside side plane", !Frustum.visible(vp, side, 0, edgeZ));
        check("sphere reaches into view", Frustum.visible(vp, side, 0, edgeZ, 6));
        check("far sphere not visible", !Frustum.visible(vp, 0, 0, -900, 10));
        check("behind sphere not visible", !Frustum.visible(vp, 0, 0, 100, 10));

        check("changed detects equal", !Frustum.changed(vp.clone(), vp));
        float[] other = vp.clone();
        other[0] *= 2;
        check("changed detects difference", Frustum.changed(vp, other));
        check("changed with null", Frustum.changed(null, vp));

        System.out.printf("%d checks, %d failures%n", checks, failures);
        if (failures > 0) System.exit(1);
        System.out.println("Frustum PASS");
    }
}
