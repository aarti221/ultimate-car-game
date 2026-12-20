package com.strada.game.graphics;

/**
 * Camera-frustum cull test for world points.
 *
 * <p>The view-projection matrix (modelViewProjection, column-major, the
 * same buffer bound to uMVP) is transformed to clip space; a point is
 * considered inside the frustum when it projects to NDC within
 * [-1,1]x[-1,1] and is not behind the camera.
 */
public final class Frustum {
    private Frustum() {}

    /** Returns true when the world point lies inside the camera frustum. */
    public static boolean visible(float[] vp, double x, double y, double z) {
        double w = vp[12] * x + vp[13] * y + vp[14] * z + vp[15];
        if (w < 1e-6) return false;
        double nx = (vp[0] * x + vp[1] * y + vp[2] * z + vp[3]) / w;
        double ny = (vp[4] * x + vp[5] * y + vp[6] * z + vp[7]) / w;
        return nx >= -1.0 && nx <= 1.0 && ny >= -1.0 && ny <= 1.0;
    }
}
