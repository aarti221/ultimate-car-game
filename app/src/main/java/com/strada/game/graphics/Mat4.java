package com.strada.game.graphics;

/** Minimal column-major 4x4 matrix math for OpenGL. */
public final class Mat4 {
    private Mat4() {}

    public static float[] identity() {
        float[] m = new float[16];
        m[0] = m[5] = m[10] = m[15] = 1;
        return m;
    }

    /** Orthographic projection (column-major), for the shadow camera. */
    public static void ortho(float[] out, float left, float right, float bottom, float top,
                             float near, float far) {
        for (int i = 0; i < 16; i++) out[i] = 0;
        out[0] = 2f / (right - left);
        out[5] = 2f / (top - bottom);
        out[10] = -2f / (far - near);
        out[12] = -(right + left) / (right - left);
        out[13] = -(top + bottom) / (top - bottom);
        out[14] = -(far + near) / (far - near);
        out[15] = 1;
    }

    /** out = a × b (b is applied first, like glMatrix's multiply). */
    public static void multiply(float[] out, float[] a, float[] b) {
        float[] r = new float[16];
        for (int c = 0; c < 4; c++) {
            for (int row = 0; row < 4; row++) {
                float sum = 0;
                for (int k = 0; k < 4; k++) sum += a[k * 4 + row] * b[c * 4 + k];
                r[c * 4 + row] = sum;
            }
        }
        System.arraycopy(r, 0, out, 0, 16);
    }

    public static void perspective(float[] out, float fovyRad, float aspect, float near, float far) {
        float f = (float) (1.0 / Math.tan(fovyRad / 2));
        for (int i = 0; i < 16; i++) out[i] = 0;
        out[0] = f / aspect;
        out[5] = f;
        out[10] = (far + near) / (near - far);
        out[11] = -1;
        out[14] = 2 * far * near / (near - far);
    }

    public static void lookAt(float[] out, float[] eye, float[] center, float[] up) {
        float[] f = normalize(sub(center, eye));
        float[] s = normalize(cross(f, up));
        float[] u = cross(s, f);
        // Column-major gluLookAt: the rotation rows are s, u, -f.
        out[0] = s[0]; out[4] = s[1]; out[8] = s[2]; out[12] = -dot(s, eye);
        out[1] = u[0]; out[5] = u[1]; out[9] = u[2]; out[13] = -dot(u, eye);
        out[2] = -f[0]; out[6] = -f[1]; out[10] = -f[2]; out[14] = dot(f, eye);
        out[3] = 0; out[7] = 0; out[11] = 0; out[15] = 1;
    }

    public static void translate(float[] out, float x, float y, float z) {
        float[] t = identity();
        t[12] = x; t[13] = y; t[14] = z;
        multiply(out, out, t);
    }

    public static void rotateY(float[] out, float radians) {
        float c = (float) Math.cos(radians), s = (float) Math.sin(radians);
        float[] r = identity();
        r[0] = c; r[2] = -s; r[8] = s; r[10] = c;
        multiply(out, out, r);
    }

    public static void rotateX(float[] out, float radians) {
        float c = (float) Math.cos(radians), s = (float) Math.sin(radians);
        float[] r = identity();
        r[5] = c; r[6] = s; r[9] = -s; r[10] = c;
        multiply(out, out, r);
    }

    public static void rotateZ(float[] out, float radians) {
        float c = (float) Math.cos(radians), s = (float) Math.sin(radians);
        float[] r = identity();
        r[0] = c; r[1] = s; r[4] = -s; r[5] = c;
        multiply(out, out, r);
    }

    public static void scale(float[] out, float x, float y, float z) {
        float[] s = identity();
        s[0] = x; s[5] = y; s[10] = z;
        multiply(out, out, s);
    }

    public static float[] normalMatrix(float[] model) {
        // Uniform scale is assumed; take the upper-left 3x3.
        return new float[]{model[0], model[1], model[2], model[4], model[5], model[6], model[8], model[9], model[10]};
    }

    private static float[] sub(float[] a, float[] b) { return new float[]{a[0] - b[0], a[1] - b[1], a[2] - b[2]}; }
    private static float dot(float[] a, float[] b) { return a[0] * b[0] + a[1] * b[1] + a[2] * b[2]; }
    private static float[] cross(float[] a, float[] b) {
        return new float[]{a[1] * b[2] - a[2] * b[1], a[2] * b[0] - a[0] * b[2], a[0] * b[1] - a[1] * b[0]};
    }
    private static float[] normalize(float[] v) {
        float len = (float) Math.sqrt(dot(v, v));
        if (len < 1e-8f) return new float[]{0, 0, 1};
        return new float[]{v[0] / len, v[1] / len, v[2] / len};
    }
}
