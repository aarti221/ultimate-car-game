package com.strada.game.graphics;

/**
 * Camera-frustum cull tests for world objects.
 *
 * <p>The view-projection matrix (column-major, the same buffer bound to
 * uMVP) is turned into the six clip-space planes (Gribb–Hartmann); a
 * point is inside when it is on the positive side of every plane, and a
 * sphere is inside when it is not fully outside any plane. Testing the
 * sphere at an instance's origin with its real radius is the conservative
 * test: instances whose origin is just outside the screen but whose
 * geometry reaches into view are still kept.
 */
public final class Frustum {
    private Frustum() {}

    /** Returns true when the world point lies inside the camera frustum. */
    public static boolean visible(float[] vp, double x, double y, double z) {
        return visible(vp, x, y, z, 0);
    }

    /** Returns true when the sphere (centre + radius) meets the frustum. */
    public static boolean visible(float[] vp, double x, double y, double z, double radius) {
        // Row i of the column-major matrix is {m[i], m[4+i], m[8+i], m[12+i]}.
        double[] left = {vp[3] + vp[0], vp[7] + vp[4], vp[11] + vp[8], vp[15] + vp[12]};
        double[] right = {vp[3] - vp[0], vp[7] - vp[4], vp[11] - vp[8], vp[15] - vp[12]};
        double[] bottom = {vp[3] + vp[1], vp[7] + vp[5], vp[11] + vp[9], vp[15] + vp[13]};
        double[] top = {vp[3] - vp[1], vp[7] - vp[5], vp[11] - vp[9], vp[15] - vp[13]};
        double[] near = {vp[3] + vp[2], vp[7] + vp[6], vp[11] + vp[10], vp[15] + vp[14]};
        double[] far = {vp[3] - vp[2], vp[7] - vp[6], vp[11] - vp[10], vp[15] - vp[14]};
        return inside(left, x, y, z, radius) && inside(right, x, y, z, radius)
                && inside(bottom, x, y, z, radius) && inside(top, x, y, z, radius)
                && inside(near, x, y, z, radius) && inside(far, x, y, z, radius);
    }

    private static boolean inside(double[] plane, double x, double y, double z, double radius) {
        double len = Math.sqrt(plane[0] * plane[0] + plane[1] * plane[1] + plane[2] * plane[2]);
        if (len < 1e-9) return true;
        double dist = (plane[0] * x + plane[1] * y + plane[2] * z + plane[3]) / len;
        return dist >= -radius;
    }

    /** True when two view-projection matrices differ enough to re-cull. */
    public static boolean changed(float[] previous, float[] vp) {
        if (previous == null || vp == null) return true;
        for (int i = 0; i < 16; i++) {
            if (Math.abs(previous[i] - vp[i]) > 1e-5f) return true;
        }
        return false;
    }
}
