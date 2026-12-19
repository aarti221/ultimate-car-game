package com.strada.game.world;

import java.nio.file.Files;
import java.nio.file.Path;

/**
 * Validates the RAM1 branchlet parser and the tree-socket extractor
 * against golden values generated from the original src/sprigs.js logic
 * over the shipped rami.bin / pass.bin assets.
 */
public final class SprigsDataTest {
    private static int checks, failures;

    public static void main(String[] args) throws Exception {
        Path base = Path.of(args.length > 0 ? args[0] : "app/src/main/assets/models");
        SprigsData.MeshData[] mesh = SprigsData.parse(Files.readAllBytes(base.resolve("rami.bin")));
        check("two meshes", mesh.length == 2);
        check("Acero 189 verts / 192 tris",
                mesh[0].vertexCount() == 189 && mesh[0].indices.length == 192 * 3);
        check("Abete 408 verts / 160 tris",
                mesh[1].vertexCount() == 408 && mesh[1].indices.length == 160 * 3);
        boolean finite = true, idxOk = true, strideOk = true;
        for (SprigsData.MeshData md : mesh) {
            if (md.vertices.length != md.vertexCount() * 12) strideOk = false;
            for (float v : md.vertices) if (!Float.isFinite(v)) finite = false;
            for (int i : md.indices) if (i < 0 || i >= md.vertexCount()) idxOk = false;
        }
        check("stride 12 floats", strideOk);
        check("vertices finite", finite);
        check("indices in range", idxOk);

        // Golden first vertex for each mesh (position/normal/vein/pigment).
        float[] a = mesh[0].vertices;
        check("Acero v0 position", near(a[0], .00719f) && near(a[1], .00719f) && near(a[2], .00344f));
        check("Acero v0 normal", near(a[3], .6693f) && near(a[4], .6693f) && near(a[5], .315f));
        check("Acero v0 pigment", near(a[8], .2078f) && near(a[9], .149f)
                && near(a[10], .0863f) && a[11] == 0f);
        check("Acero first indices", mesh[0].indices[0] == 0 && mesh[0].indices[1] == 1
                && mesh[0].indices[2] == 4);
        float[] b = mesh[1].vertices;
        check("Abete v0 position", near(b[0], .00775f) && near(b[1], .00775f) && near(b[2], .00094f));
        check("Abete v0 normal", near(b[3], .7087f) && near(b[4], .7087f) && near(b[5], .0709f));
        check("Abete v0 pigment", near(b[8], .2078f) && near(b[9], .149f)
                && near(b[10], .0863f) && b[11] == 0f);
        check("Abete first indices", mesh[1].indices[0] == 0 && mesh[1].indices[1] == 1
                && mesh[1].indices[2] == 4);
        // The fir negates its second vein byte (44 vs 39 stamped sign) so the
        // shared material can tell needles from broad leaves.
        check("Acero v25 veinY +44/127", near(a[25 * 12 + 7], 44f / 127f));
        check("Abete v22 veinY -39/127", near(b[22 * 12 + 7], -39f / 127f));
        boolean range = true, posOk = true;
        for (SprigsData.MeshData md : mesh) {
            for (int i = 0; i < md.vertexCount(); i++) {
                int o = i * 12;
                for (int j = 0; j < 3; j++) if (Math.abs(md.vertices[o + j]) > 2f) posOk = false;
                for (int j = 3; j < 12; j++) {
                    float v = md.vertices[o + j];
                    if (v < -1f || v > 1f) range = false;
                }
            }
        }
        check("normals/veins/pigment clamped to -1..1", range);
        check("positions in metres (|p| <= 2)", posOk);

        PassData.Geo[] geos = PassData.parse(Files.readAllBytes(base.resolve("pass.bin")));
        int[] expect = {57, 57, 57, 71, 33};
        float[] firstRootX = {.01875f, -4.29494f, 3.64083f, .82810f, .07760f};
        float[] firstRootY = {8.47422f, 8.29311f, 8.79164f, 4.29477f, 1.69043f};
        float[] firstRootZ = {6.02227f, -4.22877f, 2.21699f, -3.18470f, -.05151f};
        float[] firstPriority = {-1.69730f, -1.70480f, -.20000f, -.83299f, .89687f};
        float[] firstPhase = {.84f, .92f, .80f, .76f, .68f};
        float[] firstCol0 = {-.31791f, -.74255f, .84030f, .83833f, -.54487f};
        int total = 0;
        for (int id = 0; id < 5; id++) {
            SprigsData.Socket[] s = SprigsData.shootsOn(geos[id], id);
            check("sockets[" + id + "] count " + expect[id], s.length == expect[id]);
            total += s.length;
            SprigsData.Socket f = s[0];
            check("sockets[" + id + "] root golden",
                    near(f.root[0], firstRootX[id], 2e-5f) && near(f.root[1], firstRootY[id], 2e-5f)
                            && near(f.root[2], firstRootZ[id], 2e-5f));
            check("sockets[" + id + "] priority golden", near(f.priority, firstPriority[id], 2e-5f));
            check("sockets[" + id + "] phase golden", near(f.phase, firstPhase[id], 2e-5f));
            check("sockets[" + id + "] basis col0 golden", near(f.local[0], firstCol0[id], 2e-5f));
            check("sockets[" + id + "] local translation = root",
                    near(f.local[12], f.root[0], 1e-6f) && near(f.local[13], f.root[1], 1e-6f)
                            && near(f.local[14], f.root[2], 1e-6f)
                            && f.local[3] == 0 && f.local[7] == 0 && f.local[11] == 0 && f.local[15] == 1);
            boolean sorted = true, framesOk = true;
            for (int i = 1; i < s.length; i++) if (s[i].priority < s[i - 1].priority) sorted = false;
            for (SprigsData.Socket sock : s) {
                if (!Float.isFinite(sock.priority) || !Float.isFinite(sock.phase)) framesOk = false;
                for (float v : sock.local) if (!Float.isFinite(v)) framesOk = false;
            }
            check("sockets[" + id + "] sorted by priority", sorted);
            check("sockets[" + id + "] finite frames", framesOk);
        }
        check("total sockets 275", total == 275);
        System.out.printf("rami: 189/192 + 408/160, sockets 57/57/57/71/33 = %d%n", total);

        System.out.printf("%d checks, %d failures%n", checks, failures);
        if (failures > 0) System.exit(1);
        System.out.println("Sprigs data parsing PASS");
    }

    private static boolean near(float a, float b) { return Math.abs(a - b) < 2e-4f; }

    private static boolean near(float a, float b, float eps) { return Math.abs(a - b) < eps; }

    private static void check(String what, boolean ok) {
        checks++;
        if (!ok) {
            failures++;
            System.out.println("FAIL: " + what);
        }
    }
}
