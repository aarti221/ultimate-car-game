package com.strada.game.graphics;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;

/**
 * Parses the real villages.bin (SER1) with the pure-Java parser and checks
 * kit counts, known building sizes, index ranges and finite coordinates.
 */
public final class Ser1DataTest {
    private static int checks, failures;

    public static void main(String[] args) throws Exception {
        Path file = Path.of(args.length > 0 ? args[0] : "app/src/main/assets/models/villages.bin");
        Map<String, Ser1Data.Kit> kits = Ser1Data.parse(Files.readAllBytes(file));
        check("kit count >= 70", kits.size() >= 70);
        checkKit(kits.get("Luna"), 5104, 7590);
        checkKit(kits.get("Fiori"), 4592, 6642);
        checkKit(kits.get("Albergo"), 7792, 11520);

        long totalVerts = 0;
        for (Ser1Data.Kit kit : kits.values()) {
            totalVerts += kit.vertexCount();
            boolean finite = true;
            for (float v : kit.points) {
                if (!Float.isFinite(v)) finite = false;
            }
            check(kit.name + " finite", finite);
            boolean indicesOk = true;
            for (int idx : kit.indices) {
                if (idx < 0 || idx >= kit.vertexCount()) indicesOk = false;
            }
            check(kit.name + " indices in range", indicesOk);
        }
        check("total verts > 100000", totalVerts > 100000);
        System.out.println("villages: " + kits.size() + " kits, " + totalVerts + " verts");

        boolean rejected = false;
        try {
            byte[] bad = Files.readAllBytes(file);
            bad[0] = 'X';
            Ser1Data.parse(bad);
        } catch (Exception e) {
            rejected = true;
        }
        check("rejects bad magic", rejected);

        System.out.printf("%d checks, %d failures%n", checks, failures);
        if (failures > 0) System.exit(1);
        System.out.println("SER1 village data parsing PASS");
    }

    private static void checkKit(Ser1Data.Kit kit, int verts, int indices) {
        check("kit present", kit != null);
        if (kit == null) return;
        check(kit.name + " verts", kit.vertexCount() == verts);
        check(kit.name + " indices", kit.indices.length == indices);
    }

    private static void check(String what, boolean ok) {
        checks++;
        if (!ok) {
            failures++;
            if (failures <= 20) System.out.println("FAIL " + what);
        }
    }
}
