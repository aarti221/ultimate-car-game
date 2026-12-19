package com.strada.game.graphics;

/**
 * Sun, ambient and fog values. Styles mirror the original
 * journey/afternoon/sunset. The active style is blended toward sunset by
 * route progress (the journey sun cycle) and then dimmed by the current
 * weather cover/rain and by tunnel shade, matching how the original
 * climate drives both grip and the visible light.
 */
public final class LightingSystem {
    public static final int JOURNEY = 0, AFTERNOON = 1, SUNSET = 2;

    private static final float[][] SUN_DIR = {
        {.35f, .72f, .6f}, {-0.42f, .79f, -.44f}, {-.65f, .28f, .71f}
    };
    private static final float[][] SUN_COLOR = {
        {1f, .95f, .86f}, {1f, .97f, .90f}, {1f, .62f, .38f}
    };
    private static final float[][] AMBIENT = {
        {.30f, .33f, .37f}, {.34f, .38f, .43f}, {.25f, .20f, .22f}
    };
    private static final float[][] FOG_COLOR = {
        {.55f, .59f, .63f}, {.54f, .58f, .62f}, {.52f, .34f, .30f}
    };
    private static final float[] FOG_START = {160, 200, 120};
    private static final float[] FOG_END = {1400, 1600, 1100};

    public final float[] sunDir = new float[3];
    public final float[] sunColor = new float[3];
    public final float[] ambient = new float[3];
    public final float[] fogColor = new float[3];
    public float fogStart, fogEnd;
    /** Sky-shader uniforms from the original LightRig. */
    public float dusk, rainCloud, seaGate, rangeShift;

    private int baseStyle = AFTERNOON;

    public LightingSystem() { setStyle(AFTERNOON); }

    public void setStyle(int style) {
        baseStyle = Math.max(0, Math.min(SUN_DIR.length - 1, style));
        apply(0, 0, 0, 0);
    }

    /**
     * Recomputes the live light values. {@code progress} is 0..1 along the
     * route, {@code rain}/{@code cover}/{@code tunnel} are 0..1 weather terms.
     */
    public void apply(double progress, double rain, double cover, double tunnel) {
        // Exact LightRig.update (light.js): style blend a, fixed azimuth,
        // elevation mix, cover greying. Progress is route fraction.
        double d = progress * 24000;
        double a = baseStyle == SUNSET ? 1 : baseStyle == JOURNEY ? smooth(12500, 23500, d) : 0;
        double az = -.536;
        double h = lerp(.206, .062, a);
        sunDir[0] = (float) (Math.sin(az) * Math.cos(h));
        sunDir[1] = (float) Math.sin(h);
        sunDir[2] = (float) (-Math.cos(az) * Math.cos(h));
        dusk = (float) a;
        rainCloud = (float) clamp01(cover + rain * .25);
        seaGate = (float) smooth(17260, 20620, d);
        rangeShift = (float) (d * .000079);

        sunColor[0] = (float) lerp(1.09, 1.22, a);
        sunColor[1] = (float) lerp(.94, .639, a);
        sunColor[2] = (float) lerp(.71, .32, a);
        ambient[0] = (float) lerp(.465, .378, a);
        ambient[1] = (float) lerp(.495, .341, a);
        ambient[2] = (float) lerp(.547, .39, a);
        fogColor[0] = (float) lerp(.728, .803, a);
        fogColor[1] = (float) lerp(.805, .623, a);
        fogColor[2] = (float) lerp(.871, .571, a);

        double cov = rainCloud;
        if (cov > 0) {
            scale3(sunColor, (float) (1 - .933 * cov));
            ambient[0] = (float) lerp(ambient[0], .489 - a * .079, cov);
            ambient[1] = (float) lerp(ambient[1], .541 - a * .131, cov);
            ambient[2] = (float) lerp(ambient[2], .593 - a * .151, cov);
            fogColor[0] = (float) lerp(fogColor[0], .566 - a * .107, cov);
            fogColor[1] = (float) lerp(fogColor[1], .625 - a * .159, cov);
            fogColor[2] = (float) lerp(fogColor[2], .675 - a * .171, cov);
        }
        // Tunnel dimming approximates the original per-shader `under`
        // factors (ambient mix + surfaceLight attenuation).
        scale3(sunColor, (float) (1 - .85 * tunnel));
        scale3(ambient, (float) (1 - .3 * tunnel));

        // Linear fog range derived from the original exponential aerial
        // thickness (thick = .00082 + forest*.00197 + rainCloud*.00581).
        double thick = .00082 + .00197 * com.strada.game.world.Route.blend(d, com.strada.game.world.Route.FORESTS, 76)
                + cov * .00581;
        fogEnd = (float) Math.max(250, Math.min(3200, 2.2 / thick));
        fogStart = fogEnd * .15f;
    }

    private static double smooth(double a, double b, double x) {
        double t = Math.max(0, Math.min(1, (x - a) / (b - a)));
        return t * t * (3 - 2 * t);
    }

    private static double lerp(double a, double b, double t) { return a + (b - a) * t; }

    private static double clamp01(double v) { return Math.max(0, Math.min(1, v)); }

    private static void mix3(float[] out, float[] a, float[] b, double t) {
        for (int i = 0; i < 3; i++) out[i] = (float) lerp(a[i], b[i], t);
    }

    private static void scale3(float[] a, float s) {
        a[0] *= s; a[1] *= s; a[2] *= s;
    }

    private static void normalize(float[] v) {
        float len = (float) Math.sqrt(v[0] * v[0] + v[1] * v[1] + v[2] * v[2]);
        if (len > 1e-6f) { v[0] /= len; v[1] /= len; v[2] /= len; }
    }
}
