package com.strada.game.world;

import java.nio.file.Files;
import java.nio.file.Path;

/** Validates the IVY1 archive parser and 8-copy index expansion. */
public final class IvyDataTest {
    private static int checks, failures;

    public static void main(String[] args) throws Exception {
        Path base = Path.of(args.length > 0 ? args[0] : "app/src/main/assets/models");
        IvyData d = IvyData.parse(Files.readAllBytes(base.resolve("ivy.bin")));

        check("anchor 24576", d.anchor == 24576);
        check("offset 65536", d.offset == 65536);
        check("vertices 13704", d.vertexCount == 13704);
        check("indices 31707", d.indexCount == 31707);
        check("copies 8", IvyData.COPIES == 8);
        check("attribute sizes", d.positions.length == d.vertexCount * 3
                && d.blades.length == d.vertexCount * 3
                && d.profiles.length == d.vertexCount * 4
                && d.pigments.length == d.vertexCount * 4
                && d.anatomy.length == d.vertexCount * 2
                && d.indices.length == d.indexCount);

        // Golden first vertex (raw integer scales preserved, pigment 0..1).
        check("v0 position raw", d.positions[0] == -20155 && d.positions[1] == 21020
                && d.positions[2] == -2095);
        check("v0 blade raw", d.blades[0] == 58 && d.blades[1] == 4 && d.blades[2] == 200);
        check("v0 profile raw", d.profiles[0] == -114 && d.profiles[1] == 46
                && d.profiles[2] == 32 && d.profiles[3] == 0);
        check("v0 pigment normalised", near(d.pigments[0], .3412f) && near(d.pigments[1], .2745f)
                && near(d.pigments[2], .1412f) && d.pigments[3] == 0);
        check("v0 anatomy raw", d.anatomy[0] == 0 && d.anatomy[1] == 0);
        check("first indices", d.indices[0] == 0 && d.indices[1] == 1 && d.indices[2] == 3);

        boolean indicesOk = true;
        for (int i : d.indices) if (i < 0 || i >= d.vertexCount) indicesOk = false;
        check("single-copy indices in range", indicesOk);
        boolean finite = true;
        for (float v : d.positions) if (!Float.isFinite(v)) finite = false;
        for (float v : d.blades) if (!Float.isFinite(v)) finite = false;
        for (float v : d.pigments) if (!Float.isFinite(v)) finite = false;
        check("attributes finite", finite);

        int[] firsts = {0, 3332, 6808, 10049};
        int[] counts = {3332, 3476, 3241, 3655};
        check("4 hosts", d.hosts.length == 4);
        int partTotal = 0;
        boolean hostOk = true, partsOk = true, drawOk = true, segOk = true;
        for (int h = 0; h < 4; h++) {
            IvyData.Host host = d.hosts[h];
            if (host.id != 5 + h || host.first != firsts[h] || host.count != counts[h]) hostOk = false;
            if (host.parts == null || host.parts.length != 11) { partsOk = false; continue; }
            for (int p = 0; p < 11; p++) {
                IvyData.Part part = host.parts[p];
                partTotal++;
                if (part.type != p) partsOk = false;
                if (part.first < 0 || part.count <= 0
                        || part.first + part.count > d.indexCount) partsOk = false;
                if (part.root.length != 3 || part.centre.length != 3
                        || part.bounds.length != 6 || part.support.length != 3) partsOk = false;
                if (!allFinite(part.root) || !allFinite(part.centre)
                        || !allFinite(part.bounds) || !allFinite(part.support)) partsOk = false;
                if (part.draw == null || part.draw.length != IvyData.COPIES) { drawOk = false; continue; }
                for (int copy = 0; copy < IvyData.COPIES; copy++) {
                    int[] list = part.draw[copy];
                    if (list == null || list.length != part.count) { drawOk = false; continue; }
                    if (list[0] != copy * d.vertexCount + d.indices[part.first]
                            || list[list.length - 1] != copy * d.vertexCount
                            + d.indices[part.first + part.count - 1]) drawOk = false;
                    for (int v : list) {
                        int local = v - copy * d.vertexCount;
                        if (local < host.first || local >= host.first + host.count) segOk = false;
                    }
                }
            }
        }
        check("host ids/ranges", hostOk);
        check("11 parts per host with types 0..10", partsOk && partTotal == 44);
        check("8-copy expanded indices match single copy", drawOk);
        check("part indices stay inside host vertex range", segOk);

        // Golden host 0 / part 0 header numbers from the archive JSON.
        IvyData.Part p0 = d.hosts[0].parts[0];
        check("part0 segment", p0.type == 0 && p0.first == 0 && p0.count == 1530);
        check("part0 root", near(p0.root[0], -.82430f, 2e-5f) && near(p0.root[1], .85618f, 2e-5f)
                && near(p0.root[2], -.08492f, 2e-5f));
        check("part0 centre scaled by anchor", near(p0.centre[0], -21417f / 24576f)
                && near(p0.centre[1], 14010f / 24576f)
                && near(p0.centre[2], -2297f / 24576f));
        check("part0 bounds scaled by anchor", near(p0.bounds[0], -23533f / 24576f)
                && near(p0.bounds[3], -19152f / 24576f)
                && near(p0.bounds[5], 1790f / 24576f));
        check("part0 support scaled by 127", near(p0.support[0], -124f / 127f)
                && near(p0.support[1], 26f / 127f)
                && near(p0.support[2], 10f / 127f));
        System.out.printf("ivy: %d verts, %d indices, 4 hosts x 11 parts (3332/3476/3241/3655)%n",
                d.vertexCount, d.indexCount);

        System.out.printf("%d checks, %d failures%n", checks, failures);
        if (failures > 0) System.exit(1);
        System.out.println("Ivy data parsing PASS");
    }

    private static boolean allFinite(float[] a) {
        for (float v : a) if (!Float.isFinite(v)) return false;
        return true;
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
