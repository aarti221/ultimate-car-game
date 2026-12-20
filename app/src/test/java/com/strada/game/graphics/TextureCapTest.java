package com.strada.game.graphics;

/** Validates the texture size-cap helper used by TextureManager. */
public final class TextureCapTest {
    private static int checks, failures;

    private static void check(String name, boolean ok) {
        checks++;
        if (!ok) { failures++; System.out.println("FAIL " + name); }
    }

    public static void main(String[] args) {
        check("1024 not oversized", !TextureCap.oversized(1024, 1024));
        check("2048 oversized", TextureCap.oversized(2048, 2048));
        check("scale 2048", TextureCap.scaleFactor(2048, 2048) == 2);
        check("scale 4096", TextureCap.scaleFactor(4096, 100) == 4);
        check("scale 1025", TextureCap.scaleFactor(1025, 10) == 2);
        check("scale small", TextureCap.scaleFactor(64, 32) == 1);
        System.out.printf("%d checks, %d failures%n", checks, failures);
        if (failures > 0) System.exit(1);
        System.out.println("TextureCap PASS");
    }
}
