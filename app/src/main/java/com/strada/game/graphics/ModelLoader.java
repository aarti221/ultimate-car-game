package com.strada.game.graphics;

import android.content.res.AssetManager;

import java.io.IOException;
import java.io.InputStream;

/** Uploads the parsed vehicle meshes to the GPU. */
public final class ModelLoader {
    private ModelLoader() {}

    private static final int[] LOCS = {0, 1, 2};
    private static final int[] SIZES = {3, 3, 2};

    public static final class Group {
        public final Mesh mesh;
        public final int vertices;
        Group(Mesh mesh, int vertices) { this.mesh = mesh; this.vertices = vertices; }
    }

    public static final class CarModel {
        public Group body, wheel;
        public float offset, radius, frontRadius, rear, front, tail;
        /** Fixed brake calipers per corner (prepareCalipers split), or null. */
        public Mesh[] calipers;
    }

    public static CarModel loadCar(AssetManager assets, String path) throws IOException {
        byte[] bytes;
        try (InputStream in = assets.open(path)) {
            bytes = in.readAllBytes();
        }
        CarMeshData.Car data = CarMeshData.parse(bytes);
        CarModel model = new CarModel();
        model.offset = data.offset;
        model.radius = data.radius;
        model.frontRadius = data.frontRadius;
        model.rear = data.rear;
        model.front = data.front;
        model.tail = data.tail;
        model.body = new Group(new Mesh(data.body.vertices, data.body.indices, LOCS, SIZES),
                data.body.vertexCount());
        model.wheel = new Group(new Mesh(data.wheel.vertices, data.wheel.indices, LOCS, SIZES),
                data.wheel.vertexCount());
        if (!path.contains("-lite")) {
            splitCalipers(model, data);
        }
        return model;
    }

    /**
     * prepareCalipers port: the four fixed calipers are packed at the end
     * of the body vertex stream in rim order. Splits the shell mesh and
     * builds one small mesh per corner (verts relative to body space).
     */
    private static void splitCalipers(CarModel model, CarMeshData.Car data) {
        float[] bv = data.body.vertices;
        int[] bi = data.body.indices;
        int vc = data.body.vertexCount();
        java.util.ArrayList<Integer> cuts = new java.util.ArrayList<>();
        cuts.add(vc);
        int first = vc;
        int part = 3;
        boolean ok = true;
        while (first > 0) {
            int i = first - 1;
            int m = (int) bv[i * 8 + 6];
            if (m != 11 && m != 15 && m != 16 && m != 17) break;
            float x = bv[i * 8], z = bv[i * 8 + 2];
            float y = bv[i * 8 + 1] - (z < 0 ? data.frontRadius : data.radius);
            float dz = z - (z < 0 ? data.front : data.rear);
            if (Math.abs(Math.abs(x) - data.offset) > .116 || y * y + dz * dz > .0635) break;
            int wheel = (z < 0 ? 2 : 0) + (x > 0 ? 1 : 0);
            if (wheel != part) {
                if (wheel != part - 1) { ok = false; break; }
                cuts.add(0, first);
                part = wheel;
            }
            first--;
        }
        if (!ok || part != 0 || first == 0) return;
        cuts.add(0, first);
        int split = bi.length;
        while (split > 0 && bi[split - 1] >= first) split--;
        if (split == 0 || split % 3 != 0) return;
        // Shell mesh replaces the full body mesh.
        model.body.mesh.dispose();
        float[] shellVerts = java.util.Arrays.copyOf(bv, first * 8);
        int[] shellIdx = java.util.Arrays.copyOf(bi, split);
        model.body = new Group(new Mesh(shellVerts, shellIdx, LOCS, SIZES), first);
        // Caliper tail: shared vertex slice, per-wheel index ranges.
        float[] tailVerts = java.util.Arrays.copyOfRange(bv, first * 8, vc * 8);
        int tailCount = bi.length - split;
        int[] tailIdx = new int[tailCount];
        for (int i = 0; i < tailCount; i++) tailIdx[i] = bi[split + i] - first;
        model.calipers = new Mesh[4];
        for (int w = 0; w < 4; w++) {
            int vStart = cuts.get(w) - first;
            int vEnd = cuts.get(w + 1) - first;
            java.util.ArrayList<Integer> idx = new java.util.ArrayList<>();
            for (int t = 0; t < tailCount; t += 3) {
                int v0 = tailIdx[t];
                if (v0 >= vStart && v0 < vEnd) {
                    idx.add(tailIdx[t]);
                    idx.add(tailIdx[t + 1]);
                    idx.add(tailIdx[t + 2]);
                }
            }
            if (idx.isEmpty()) continue;
            int[] arr = new int[idx.size()];
            for (int i = 0; i < arr.length; i++) arr[i] = idx.get(i);
            float[] sub = java.util.Arrays.copyOfRange(tailVerts, vStart * 8, vEnd * 8);
            int[] rebased = new int[arr.length];
            for (int i = 0; i < arr.length; i++) rebased[i] = arr[i] - vStart;
            model.calipers[w] = new Mesh(sub, rebased, LOCS, SIZES);
        }
    }
}
