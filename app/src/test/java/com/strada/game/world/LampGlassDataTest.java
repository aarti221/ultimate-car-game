package com.strada.game.world;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

/** Validates the VLG1 lamp hardcoat cover parser against the original asset. */
public final class LampGlassDataTest {
    private static int checks, failures;

    private static void check(String name, boolean ok) {
        checks++;
        if (!ok) {
            failures++;
            System.out.println("FAIL " + name);
        }
    }

    private static boolean near(float a, float b) {
        return Math.abs(a - b) < 1e-5f;
    }

    public static void main(String[] args) throws Exception {
        Path base = Path.of(args.length > 0 ? args[0] : "app/src/main/assets/models");
        byte[] bytes = Files.readAllBytes(base.resolve("lampglass.bin"));
        LampGlassData.Cover[] c = LampGlassData.parse(bytes);

        check("3 covers", c.length == 3);
        int[] ns = {2713, 3241, 2630};
        int[] cs = {15600, 18432, 15072};
        int[] splits = {9504, 12336, 6000};
        boolean countsOk = true, layoutOk = true, finite = true, rangeOk = true, splitOk = true;
        for (int i = 0; i < 3; i++) {
            LampGlassData.Cover g = c[i];
            if (g.vertexCount() != ns[i] || g.indexCount() != cs[i] || g.frontSplit != splits[i])
                countsOk = false;
            if (g.positions.length != ns[i] * 3 || g.normals.length != ns[i] * 3
                    || g.finish.length != ns[i] * 4 || g.indices.length != cs[i])
                layoutOk = false;
            for (float v : g.positions) if (!Float.isFinite(v)) finite = false;
            for (float v : g.normals) if (!Float.isFinite(v)) finite = false;
            for (int idx : g.indices) if (idx < 0 || idx >= ns[i]) rangeOk = false;
            if (g.frontSplit <= 0 || g.frontSplit >= g.indexCount()
                    || g.frontSplit % 3 != 0 || g.indexCount() % 3 != 0)
                splitOk = false;
        }
        check("vertex/index/split counts", countsOk);
        check("attribute array lengths", layoutOk);
        check("attributes finite", finite);
        check("indices in range", rangeOk);
        check("front splits valid", splitOk);

        // Golden raw vertex values from the original lamp-glass.js decode.
        float[] v0x = {-0.675f, -0.47666666f, -0.598f};
        float[] v0y = {0.86291666f, 0.5825f, 0.774f};
        float[] v0z = {-1.9045833f, -2.0175833f, -1.8526666f};
        boolean posOk = true, normOk = true, finishOk = true, idxOk = true;
        for (int i = 0; i < 3; i++) {
            LampGlassData.Cover g = c[i];
            if (!near(g.positions[0], v0x[i]) || !near(g.positions[1], v0y[i])
                    || !near(g.positions[2], v0z[i])) posOk = false;
        }
        if (!near(c[0].normals[0], 0.04843287f)
                || !near(c[0].normals[1], 0.8126469f)
                || !near(c[0].normals[2], -0.5807672f)) normOk = false;
        if (!near(c[2].normals[0], -0.07721183f)
                || !near(c[2].normals[1], 0.20490127f)
                || !near(c[2].normals[2], -0.9757378f)) normOk = false;

        // First/last vertices.
        if (!near(c[0].positions[(2713 - 1) * 3], -0.84991666f)
                || !near(c[1].positions[(3241 - 1) * 3 + 2], 2.1944167f)
                || !near(c[2].positions[(2630 - 1) * 3 + 1], 0.6535833f)) posOk = false;

        // Finish bytes: cover 0 v0 zero, cover 1 v0 {0,61,1,255}, cover 2 v0 {0,0,2,0}.
        if (c[0].finish[0] != 0 || c[0].finish[1] != 0 || c[0].finish[2] != 0 || c[0].finish[3] != 0)
            finishOk = false;
        if (c[1].finish[0] != 0 || c[1].finish[1] != 61 || c[1].finish[2] != 1 || c[1].finish[3] != 255)
            finishOk = false;
        if (c[2].finish[0] != 0 || c[2].finish[1] != 0 || c[2].finish[2] != 2 || c[2].finish[3] != 0)
            finishOk = false;
        // Kind histogram per cover: only {0,3}, {1,3}, {2,4}.
        int[] k0 = new int[256], k1 = new int[256], k2 = new int[256];
        for (int i = 0; i < 2713; i++) k0[c[0].finish[i * 4 + 2]]++;
        for (int i = 0; i < 3241; i++) k1[c[1].finish[i * 4 + 2]]++;
        for (int i = 0; i < 2630; i++) k2[c[2].finish[i * 4 + 2]]++;
        if (k0[0] != 1634 || k0[3] != 1079 || k1[1] != 2162 || k1[3] != 1079
                || k2[2] != 1042 || k2[4] != 1588) finishOk = false;

        // Index golden values.
        if (c[0].indices[0] != 1 || c[0].indices[1] != 48 || c[0].indices[2] != 0) idxOk = false;
        if (c[0].indices[15597] != 2587 || c[0].indices[15598] != 2712 || c[0].indices[15599] != 2588)
            idxOk = false;
        if (c[1].indices[0] != 35 || c[1].indices[1] != 36 || c[1].indices[2] != 1) idxOk = false;
        if (c[2].indices[0] != 0 || c[2].indices[1] != 40 || c[2].indices[2] != 1) idxOk = false;
        check("golden first positions", posOk);
        check("golden normals", normOk);
        check("golden finish bytes/kinds", finishOk);
        check("golden indices", idxOk);

        // Rejection paths.
        boolean badMagic = false;
        try {
            byte[] bad = bytes.clone();
            bad[0] ^= 1;
            LampGlassData.parse(bad);
        } catch (IOException e) {
            badMagic = true;
        }
        check("rejects bad magic", badMagic);

        boolean truncated = false;
        try {
            LampGlassData.parse(java.util.Arrays.copyOf(bytes, 1000));
        } catch (IOException e) {
            truncated = true;
        }
        check("rejects truncated archive", truncated);

        boolean trailing = false;
        try {
            byte[] extra = java.util.Arrays.copyOf(bytes, bytes.length + 4);
            LampGlassData.parse(extra);
        } catch (IOException e) {
            trailing = true;
        }
        check("rejects trailing bytes", trailing);

        System.out.println("LampGlassDataTest: " + (checks - failures) + "/" + checks + " checks passed");
        if (failures > 0) System.exit(1);
    }
}
