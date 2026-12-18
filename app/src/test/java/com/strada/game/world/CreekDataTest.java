package com.strada.game.world;

/** Validates the analytic creek ribbon geometry against the route fields. */
public final class CreekDataTest {
    private static int checks, failures;

    public static void main(String[] args) {
        CreekData.Ribbon rb = CreekData.build();
        check("verts > 20000", rb.vertexCount() > 20000);
        check("indices > 30000", rb.indices.length > 30000);
        check("finite", finite(rb.positions) && finite(rb.normals)
                && finite(rb.coord) && finite(rb.paint) && finite(rb.depthZone));
        boolean idxOk = true;
        for (int i : rb.indices) if (i < 0 || i >= rb.vertexCount()) idxOk = false;
        check("indices in range", idxOk);
        check("coord/paint/depth sizes", rb.coord.length == rb.vertexCount() * 2
                && rb.paint.length == rb.vertexCount() * 3
                && rb.depthZone.length == rb.vertexCount() * 2);

        double minD = Double.MAX_VALUE, maxD = -Double.MAX_VALUE;
        double frothMax = -1, deflectMin = 1, deflectMax = -1;
        boolean spanA = false, spanB = false, plunge = false;
        boolean unit = true;
        for (int i = 0; i < rb.vertexCount(); i++) {
            double l = rb.coord[i * 2], d = rb.coord[i * 2 + 1];
            minD = Math.min(minD, d);
            maxD = Math.max(maxD, d);
            if (d < 4676) spanA = true;
            if (d > 4968) spanB = true;
            frothMax = Math.max(frothMax, rb.paint[i * 3]);
            deflectMin = Math.min(deflectMin, rb.paint[i * 3 + 1]);
            deflectMax = Math.max(deflectMax, rb.paint[i * 3 + 1]);
            if (Math.abs(d - CreekData.FALL) < 3 && Math.abs(l - CreekData.IMPACT) < 1.5
                    && rb.paint[i * 3] > .5) plunge = true;
            double nx = rb.normals[i * 3], ny = rb.normals[i * 3 + 1], nz = rb.normals[i * 3 + 2];
            double len = Math.sqrt(nx * nx + ny * ny + nz * nz);
            if (Math.abs(len - 1) > .01) unit = false;
            // Surface sits within a couple of metres of the creek waterline.
            double head = Route.creekHead(d);
            if (Math.abs(rb.positions[i * 3 + 1] - head) > 2.5) unit = false;
            if (rb.depthZone[i * 2] < 0 || rb.depthZone[i * 2] > 1.25) unit = false;
        }
        check("covers both creek spans", spanA && spanB);
        check("d span within survey", minD >= 3688 && maxD <= 5296);
        check("froth reaches white water", frothMax > .9);
        check("deflect clamped", deflectMin >= -1 && deflectMax <= 1);
        check("cascade plunge froths", plunge);
        check("normals unit + heights + depths sane", unit);
        System.out.printf("creek: %d v / %d i, d %.0f..%.0f%n",
                rb.vertexCount(), rb.indices.length, minD, maxD);

        System.out.printf("%d checks, %d failures%n", checks, failures);
        if (failures > 0) System.exit(1);
        System.out.println("Creek data PASS");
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
