package com.strada.game.graphics;

import com.strada.game.world.LagoData;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.zip.GZIPInputStream;

public final class LagoDataTest {
    private static int checks, failures;

    public static void main(String[] args) throws Exception {
        Path base = Path.of(args.length > 0 ? args[0] : "app/src/main/assets/models");
        checkTiles("lago.bin", LagoData.parse(gunzip(base.resolve("lago.bin"))));
        checkTiles("promontorio.bin", LagoData.parse(gunzip(base.resolve("promontorio.bin"))));
        System.out.printf("%d checks, %d failures%n", checks, failures);
        if (failures > 0) System.exit(1);
        System.out.println("LAGO data parsing PASS");
    }

    private static void checkTiles(String name, LagoData.Tile[] tiles) {
        check(name + " tiles > 0", tiles.length > 0);
        long verts = 0;
        boolean finite = true;
        boolean indicesOk = true;
        for (LagoData.Tile t : tiles) {
            verts += t.vertexCount();
            for (float v : t.positions) {
                if (!Float.isFinite(v)) finite = false;
            }
            for (int idx : t.indices) {
                if (idx < 0 || idx >= t.vertexCount()) indicesOk = false;
            }
        }
        check(name + " finite", finite);
        check(name + " indices in range", indicesOk);
        check(name + " verts > 1000", verts > 1000);
        System.out.println(name + ": " + tiles.length + " tiles, " + verts + " verts");
    }

    private static byte[] gunzip(Path file) throws IOException {
        try (InputStream in = new GZIPInputStream(Files.newInputStream(file))) {
            return in.readAllBytes();
        }
    }

    private static void check(String what, boolean ok) {
        checks++;
        if (!ok) {
            failures++;
            if (failures <= 20) System.out.println("FAIL " + what);
        }
    }
}
