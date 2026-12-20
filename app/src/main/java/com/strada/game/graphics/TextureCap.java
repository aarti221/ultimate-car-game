package com.strada.game.graphics;

/**
 * Texture decode/upload size cap. Overlarge decoded bitmaps are downscaled
 * to at most {@link #MAX_SIZE} on the longest edge before upload.
 * ETC2/3 GPU compression is not applied: this port has no NDK, and
 * minSdk 26 does not expose a Java API for it.
 */
public final class TextureCap {
    public static final int MAX_SIZE = 1024;
    private TextureCap() {}

    public static boolean oversized(int width, int height) {
        return width > MAX_SIZE || height > MAX_SIZE;
    }

    /** Integer scale factor that brings the longest edge to at most MAX_SIZE. */
    public static int scaleFactor(int width, int height) {
        int max = Math.max(width, height);
        if (max <= MAX_SIZE) return 1;
        return (int) Math.ceil((double) max / MAX_SIZE);
    }
}
