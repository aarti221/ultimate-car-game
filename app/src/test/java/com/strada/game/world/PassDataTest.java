package com.strada.game.world;

import java.nio.file.Files;
import java.nio.file.Path;

/** Validates the pass.bin habitat parser against the real specimens. */
public final class PassDataTest {
    private static int checks, failures;

    public static void main(String[] args) throws Exception {
        Path base = Path.of(args.length > 0 ? args[0] : "app/src/main/assets/models");
        PassData.Geo[] geos = PassData.parse(Files.readAllBytes(base.resolve("pass.bin")));

        check("11 geos", geos.length == 11);
        int[] expectVerts = {5420, 5476, 5532, 5672, 1416};
        for (int s = 0; s < 5; s++) {
            PassData.Geo g = geos[s];
            check(g.name + " verts", g.vertexCount() == expectVerts[s]);
            check(g.name + " indices multiple of 3", g.indices.length % 3 == 0);
            check(g.name + " finite", finite(g.positions) && finite(g.normals)
                    && finite(g.uv) && finite(g.info));
            check(g.name + " uv/info sizes", g.uv.length == g.vertexCount() * 2
                    && g.info.length == g.vertexCount() * 4);
            boolean idxOk = true;
            for (int i : g.indices) if (i < 0 || i >= g.vertexCount()) idxOk = false;
            check(g.name + " indices in range", idxOk);
            boolean wood = false, spray = false;
            for (int i = 0; i < g.vertexCount(); i++) {
                float mode = g.info[i * 4];
                if (mode < 1.5) wood = true;
                if (mode > 1.5 && mode < 3.5) spray = true;
            }
            check(g.name + " wood+spray modes", wood && spray);
            System.out.printf("%s: %d v / %d tris%n", g.name, g.vertexCount(), g.triangleCount());
        }
        for (int s = 5; s < 11; s++) {
            check(geos[s].name + " present", geos[s].vertexCount() > 0);
        }

        System.out.printf("%d checks, %d failures%n", checks, failures);
        if (failures > 0) System.exit(1);
        System.out.println("Pass data parsing PASS");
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
