package com.strada.game.graphics;

import java.nio.file.Files;
import java.nio.file.Path;

public final class BedDataTest {
    private static int checks, failures;

    public static void main(String[] args) throws Exception {
        Path base = Path.of(args.length > 0 ? args[0] : "app/src/main/assets/models");
        checkBeds("pietra.bin", BedData.parse(Files.readAllBytes(base.resolve("pietra.bin")),
                BedData.MAGIC_PIETRA, 4, 12));
        checkBeds("argine.bin", BedData.parse(Files.readAllBytes(base.resolve("argine.bin")),
                BedData.MAGIC_ARGINE, 3, 12));
        checkBeds("falesia.bin", BedData.parse(Files.readAllBytes(base.resolve("falesia.bin")),
                BedData.MAGIC_FALESIA, 6, 16));
        System.out.printf("%d checks, %d failures%n", checks, failures);
        if (failures > 0) System.exit(1);
        System.out.println("Bed data parsing PASS");
    }

    private static void checkBeds(String name, BedData.Bed[] beds) {
        long verts = 0;
        boolean finite = true;
        boolean indicesOk = true;
        for (BedData.Bed bed : beds) {
            verts += bed.vertexCount();
            for (float v : bed.positions) {
                if (!Float.isFinite(v)) finite = false;
            }
            for (int idx : bed.indices) {
                if (idx < 0 || idx >= bed.vertexCount()) indicesOk = false;
            }
        }
        check(name + " finite", finite);
        check(name + " indices in range", indicesOk);
        check(name + " verts > 100", verts > 100);
        System.out.println(name + ": " + beds.length + " beds, " + verts + " verts");
    }

    private static void check(String what, boolean ok) {
        checks++;
        if (!ok) {
            failures++;
            if (failures <= 20) System.out.println("FAIL " + what);
        }
    }
}
