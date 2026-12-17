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
        double t = baseStyle == AFTERNOON ? smooth(.45, .98, progress) : 0;
        int a = baseStyle;
        int b = baseStyle == AFTERNOON ? SUNSET : baseStyle;

        mix3(sunDir, SUN_DIR[a], SUN_DIR[b], t);
        mix3(sunColor, SUN_COLOR[a], SUN_COLOR[b], t);
        mix3(ambient, AMBIENT[a], AMBIENT[b], t);
        mix3(fogColor, FOG_COLOR[a], FOG_COLOR[b], t);
        fogStart = (float) lerp(FOG_START[a], FOG_START[b], t);
        fogEnd = (float) lerp(FOG_END[a], FOG_END[b], t);
        normalize(sunDir);

        double sunScale = (1 - .5 * cover) * (1 - .3 * rain) * (1 - .85 * tunnel);
        scale3(sunColor, (float) sunScale);

        double greyMix = clamp01(cover * .7 + rain * .25);
        for (int i = 0; i < 3; i++) {
            ambient[i] = (float) lerp(ambient[i], .3f + i * .015f, greyMix);
            fogColor[i] = (float) lerp(fogColor[i], .45f, clamp01(rain * .5 + cover * .3));
        }
        double ambScale = (1 - .25 * rain) * (1 - .3 * tunnel);
        scale3(ambient, (float) ambScale);

        fogStart *= (float) (1 - .35 * rain);
        fogEnd *= (float) ((1 - .5 * rain) * (1 - .25 * cover));
        if (fogEnd < 250) fogEnd = 250;
        if (fogStart > fogEnd * .6f) fogStart = fogEnd * .6f;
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
