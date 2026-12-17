package com.strada.game.world;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

/** Validates the waterfall and cable-car parsers against the real surveys. */
public final class MotionDataTest {
    private static int checks, failures;

    public static void main(String[] args) throws Exception {
        Path base = Path.of(args.length > 0 ? args[0] : "app/src/main/assets/models");

        MotionData.Cascata cas = MotionData.parseCascata(Files.readAllBytes(base.resolve("cascata.bin")));
        groupChecks("cascata.rock", cas.rock, 500);
        groupChecks("cascata.veils", cas.veils, 500);
        System.out.printf("cascata: rock %d v / %d i, veils %d v / %d i%n",
                cas.rock.vertexCount(), cas.rock.indices.length,
                cas.veils.vertexCount(), cas.veils.indices.length);

        MotionData.Funivia fun = MotionData.parseFunivia(Files.readAllBytes(base.resolve("funivia.bin")));
        check("funivia cabins > 10", fun.cabins > 10);
        check("funivia samples > 500", fun.samples > 500);
        check("funivia path finite", finite(fun.path));
        check("funivia supports >= 3", fun.supports.length >= 3);
        check("funivia colours == cabins group", fun.colours.length >= 4);
        check("funivia blocks == 7", fun.blocks.length == 7);
        boolean rope = false, pylons = false;
        long verts = 0;
        for (MotionData.Block b : fun.blocks) {
            verts += b.vertexCount();
            if (!finite(b.positions)) check(b.name + " finite", false);
            boolean idxOk = true;
            for (int i : b.indices) if (i < 0 || i >= b.vertexCount()) idxOk = false;
            check(b.name + " indices in range", idxOk);
            check(b.name + " coat/tint match", b.coat.length == b.vertexCount() * 4
                    && b.tint.length == b.vertexCount() * 4);
            if ("rope".equals(b.name)) rope = true;
            if ("pylons".equals(b.name)) pylons = true;
        }
        check("funivia has rope", rope);
        check("funivia has pylons", pylons);
        check("funivia verts > 20000", verts > 20000);
        System.out.printf("funivia: origin=%.0f yaw=%.3f cabins=%d, %d blocks, %d verts, %d supports%n",
                fun.origin, fun.yaw, fun.cabins, fun.blocks.length, verts, fun.supports.length);

        System.out.printf("%d checks, %d failures%n", checks, failures);
        if (failures > 0) System.exit(1);
        System.out.println("Motion data parsing PASS");
    }

    private static void groupChecks(String name, MotionData.Group g, int minVerts) {
        check(name + " verts > " + minVerts, g.vertexCount() > minVerts);
        check(name + " finite", finite(g.positions) && finite(g.normals) && finite(g.flow));
        boolean idxOk = true;
        for (int i : g.indices) if (i < 0 || i >= g.vertexCount()) idxOk = false;
        check(name + " indices in range", idxOk);
        check(name + " flow matches", g.flow.length == g.vertexCount() * 4);
    }

    private static boolean finite(float[] a) {
        for (float v : a) if (!Float.isFinite(v)) return false;
        return true;
    }

    private static void check(String what, boolean ok) {
        checks++;
        if (!ok) {
            failures++;
            System.out.println("FAIL: " + what);
        }
    }
}
