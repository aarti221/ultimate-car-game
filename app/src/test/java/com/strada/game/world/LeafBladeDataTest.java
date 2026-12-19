package com.strada.game.world;

import java.util.Arrays;

/** Validates the folded-blade geometry and procedural cuticle bake. */
public final class LeafBladeDataTest {
    private static int checks, failures;

    public static void main(String[] args) {
        LeafBladeData.Blade b = LeafBladeData.foldedBlade();
        check("18 verts", b.positions.length == 54);
        check("60 indices", b.indices.length == 60);
        check("finite", finite(b.positions) && finite(b.normals) && finite(b.uv));
        boolean idxOk = true;
        for (int i : b.indices) if (i < 0 || i >= 18) idxOk = false;
        check("indices in range", idxOk);
        boolean unit = true;
        for (int i = 0; i < 18; i++) {
            double nx = b.normals[i * 3], ny = b.normals[i * 3 + 1], nz = b.normals[i * 3 + 2];
            if (Math.abs(Math.sqrt(nx * nx + ny * ny + nz * nz) - 1) > .01) unit = false;
        }
        check("normals unit", unit);
        check("widths", LeafBladeData.BLADE_WIDTHS.length == 4);

        byte[] map = LeafBladeData.cuticleRgba();
        check("cuticle size", map.length == 256 * 256 * 4);
        int covered = 0, maxA = 0;
        for (int i = 3; i < map.length; i += 4) {
            int a = map[i] & 0xff;
            if (a > 0) covered++;
            maxA = Math.max(maxA, a);
        }
        check("cuticle coverage plausible", covered > 4000 && covered < 40000);
        check("cuticle alpha reaches 255", maxA == 255);
        byte[] again = LeafBladeData.cuticleRgba();
        check("cuticle deterministic", Arrays.equals(map, again));
        System.out.printf("cuticle coverage %d px%n", covered);

        System.out.printf("%d checks, %d failures%n", checks, failures);
        if (failures > 0) System.exit(1);
        System.out.println("Leaf blade data PASS");
    }

    private static boolean finite(float[] a) {
        for (float f : a) if (!Float.isFinite(f)) return false;
        return true;
    }

    private static void check(String name, boolean ok) {
        checks++;
        if (!ok) {
            failures++;
            System.out.println("FAIL " + name);
        }
    }
}
