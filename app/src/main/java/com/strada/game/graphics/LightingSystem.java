package com.strada.game.graphics;

/** Sun, ambient and fog values. Styles mirror the original journey/afternoon/sunset. */
public final class LightingSystem {
    public static final int JOURNEY = 0, AFTERNOON = 1, SUNSET = 2;

    public final float[] sunDir = new float[3];
    public final float[] sunColor = new float[3];
    public final float[] ambient = new float[3];
    public final float[] fogColor = new float[3];
    public float fogStart, fogEnd;

    public LightingSystem() { setStyle(AFTERNOON); }

    public void setStyle(int style) {
        switch (style) {
            case JOURNEY -> {
                set(sunDir, .35f, .72f, .6f);
                set(sunColor, 1f, .95f, .86f);
                set(ambient, .30f, .33f, .37f);
                set(fogColor, .55f, .59f, .63f);
                fogStart = 160; fogEnd = 1400;
            }
            case SUNSET -> {
                set(sunDir, -.65f, .28f, .71f);
                set(sunColor, 1f, .62f, .38f);
                set(ambient, .25f, .20f, .22f);
                set(fogColor, .52f, .34f, .30f);
                fogStart = 120; fogEnd = 1100;
            }
            default -> {
                set(sunDir, -.42f, .79f, -.44f);
                set(sunColor, 1f, .97f, .90f);
                set(ambient, .34f, .38f, .43f);
                set(fogColor, .54f, .58f, .62f);
                fogStart = 200; fogEnd = 1600;
            }
        }
        normalize(sunDir);
    }

    private static void set(float[] a, float x, float y, float z) { a[0] = x; a[1] = y; a[2] = z; }

    private static void normalize(float[] v) {
        float len = (float) Math.sqrt(v[0] * v[0] + v[1] * v[1] + v[2] * v[2]);
        if (len > 1e-6f) { v[0] /= len; v[1] /= len; v[2] /= len; }
    }
}
