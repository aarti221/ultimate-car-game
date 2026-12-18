package com.strada.game.world;

import java.nio.file.Files;
import java.nio.file.Path;

/** Validates the SOT1 understory parser against the real specimens. */
public final class SottoboscoDataTest {
    private static int checks, failures;

    public static void main(String[] args) throws Exception {
        Path base = Path.of(args.length > 0 ? args[0] : "app/src/main/assets/models");
        SottoboscoData.Specimen[] sp =
                SottoboscoData.parse(Files.readAllBytes(base.resolve("sottobosco.bin")));

        check("3 specimens", sp.length == 3);
        int[][] expect = {{637, 383}, {504, 342}, {544, 287}};
        boolean blossom = false;
        for (int s = 0; s < 3; s++) {
            SottoboscoData.Specimen m = sp[s];
            check(m.name + " verts", m.vertexCount() == expect[s][0]);
            check(m.name + " tris", m.triangleCount() == expect[s][1]);
            check(m.name + " finite", finite(m.positions) && finite(m.normals)
                    && finite(m.rib) && finite(m.tissue));
            boolean idxOk = true;
            for (int i : m.indices) if (i < 0 || i >= m.vertexCount()) idxOk = false;
            check(m.name + " indices in range", idxOk);
            check(m.name + " rib/tissue match", m.rib.length == m.vertexCount() * 2
                    && m.tissue.length == m.vertexCount() * 4);
            check(m.name + " radius plausible", m.radius() > .4 && m.radius() < 2);
            for (int i = 0; i < m.vertexCount(); i++) {
                int kind = Math.round(m.tissue[i * 4 + 3] * 255);
                if (kind >= 5) blossom = true;
            }
            System.out.printf("%s: %d v / %d i, radius %.3f%n",
                    m.name, m.vertexCount(), m.triangleCount(), m.radius());
        }
        check("epilobio blossom kinds present", blossom);

        System.out.printf("%d checks, %d failures%n", checks, failures);
        if (failures > 0) System.exit(1);
        System.out.println("Sottobosco data parsing PASS");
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
