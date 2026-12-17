package com.strada.game.graphics;

import com.strada.game.world.Gal1Data;
import com.strada.game.world.Route;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.zip.GZIPInputStream;

/**
 * Parses the real gzipped bridges.bin (PNT5) and tunnels.bin (GAL1) from app
 * assets with the pure-Java parsers and validates structure and bounds.
 * Runs without Android (see tools/run-tests.sh).
 */
public final class BridgeTunnelDataTest {
    private static int checks, failures;

    public static void main(String[] args) throws Exception {
        Path base = Path.of(args.length > 0 ? args[0] : "app/src/main/assets/models");

        Pnt5Data.Section[] bridges = Pnt5Data.parse(gunzip(base.resolve("bridges.bin")));
        check("bridge sections == 39", bridges.length == 39);
        long bridgeVerts = 0;
        for (Pnt5Data.Section s : bridges) {
            bridgeVerts += s.vertexCount();
            boolean spanKnown = false;
            for (double[] span : Route.BRIDGES) {
                if (Math.abs(s.spanStart - span[0]) < .01 && Math.abs(s.spanEnd - span[1]) < .01) {
                    spanKnown = true;
                    break;
                }
            }
            check("bridge span " + s.spanStart + ".." + s.spanEnd + " known", spanKnown);
            boolean inBox = true;
            boolean finite = true;
            for (int k = 0; k < s.vertexCount(); k++) {
                float x = s.positions[k * 3], y = s.positions[k * 3 + 1], z = s.positions[k * 3 + 2];
                if (!Float.isFinite(x) || !Float.isFinite(y) || !Float.isFinite(z)) finite = false;
                if (x < s.minX - 1 || x > s.maxX + 1 || y < s.minY - 1 || y > s.maxY + 1
                        || z < s.minZ - 1 || z > s.maxZ + 1) inBox = false;
            }
            check("bridge verts finite", finite);
            check("bridge verts inside header box", inBox);
            boolean indicesOk = true;
            for (int idx : s.indices) {
                if (idx < 0 || idx >= s.vertexCount()) indicesOk = false;
            }
            check("bridge indices in range", indicesOk);
        }
        check("bridge total verts > 10000", bridgeVerts > 10000);
        System.out.println("bridges: " + bridges.length + " sections, " + bridgeVerts + " verts");

        Gal1Data.Block[] tunnels = Gal1Data.parse(gunzip(base.resolve("tunnels.bin")));
        check("tunnel blocks == 40", tunnels.length == 40);
        double minAlt = Double.MAX_VALUE, maxAlt = -Double.MAX_VALUE;
        for (double d = 0; d <= Route.LENGTH; d += 100) {
            minAlt = Math.min(minAlt, Route.altitude(d));
            maxAlt = Math.max(maxAlt, Route.altitude(d));
        }
        long tunnelVerts = 0;
        double[] mid = new double[3];
        for (Gal1Data.Block t : tunnels) {
            tunnelVerts += t.vertexCount();
            boolean spanKnown = false;
            for (double[] span : Route.TUNNELS) {
                if ((int) span[0] == t.spanStart && (int) span[1] == t.spanEnd) spanKnown = true;
            }
            check("tunnel span " + t.spanStart + ".." + t.spanEnd + " known", spanKnown);
            Route.roadPoint((t.spanStart + t.spanEnd) / 2.0, 0, 0, mid);
            boolean near = true;
            boolean finite = true;
            for (int k = 0; k < t.vertexCount(); k++) {
                float x = t.positions[k * 3], y = t.positions[k * 3 + 1], z = t.positions[k * 3 + 2];
                if (!Float.isFinite(x) || !Float.isFinite(y) || !Float.isFinite(z)) finite = false;
                double dx = x - mid[0], dy = y - mid[1], dz = z - mid[2];
                if (dx * dx + dy * dy + dz * dz > 90000) near = false; // >300 m from span middle
                if (y < minAlt - 30 || y > maxAlt + 180) near = false;
            }
            check("tunnel verts finite", finite);
            check("tunnel verts near span survey", near);
            boolean indicesOk = true;
            for (int idx : t.indices) {
                if (idx < 0 || idx >= t.vertexCount()) indicesOk = false;
            }
            check("tunnel indices in range", indicesOk);
        }
        check("tunnel total verts > 10000", tunnelVerts > 10000);
        System.out.println("tunnels: " + tunnels.length + " blocks, " + tunnelVerts + " verts");

        System.out.printf("%d checks, %d failures%n", checks, failures);
        if (failures > 0) System.exit(1);
        System.out.println("Bridge/tunnel data parsing PASS");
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
