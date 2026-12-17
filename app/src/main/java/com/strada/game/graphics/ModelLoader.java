package com.strada.game.graphics;

import android.content.res.AssetManager;

import java.io.IOException;
import java.io.InputStream;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;

/**
 * Loads Strada's own binary formats. The vehicle format is documented here:
 *
 * <pre>
 *   uint32 magic 'STR1' (0x31525453)
 *   float  wheel offset, wheel radius, front wheel radius, rear axle z,
 *          front axle z, tail
 *   repeated twice (body, wheel):
 *     uint32 vertexCount, uint32 indexCount
 *     int16  vertices[vertexCount][8]  // xyz/12000, normal xyz, finish, occlusion
 *     uint32 indices[indexCount]
 * </pre>
 */
public final class ModelLoader {
    private ModelLoader() {}

    private static final int MAGIC = 0x31525453;
    private static final int[] LOCS = {0, 1, 2};
    private static final int[] SIZES = {3, 3, 2};

    public static final class Group {
        public final Mesh mesh;
        public final int vertices;
        final int next;
        Group(Mesh mesh, int vertices, int next) {
            this.mesh = mesh; this.vertices = vertices; this.next = next;
        }
    }

    public static final class CarModel {
        public Group body, wheel;
        public float offset, radius, frontRadius, rear, front, tail;
    }

    public static CarModel loadCar(AssetManager assets, String path) throws IOException {
        byte[] bytes;
        try (InputStream in = assets.open(path)) {
            bytes = in.readAllBytes();
        }
        ByteBuffer buf = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN);
        if (buf.getInt(0) != MAGIC) throw new IOException("Invalid vehicle data: " + path);
        CarModel model = new CarModel();
        model.offset = buf.getFloat(4);
        model.radius = buf.getFloat(8);
        model.frontRadius = buf.getFloat(12);
        model.rear = buf.getFloat(16);
        model.front = buf.getFloat(20);
        model.tail = buf.getFloat(24);
        model.body = group(buf, 28);
        model.wheel = group(buf, model.body.next);
        return model;
    }

    private static Group group(ByteBuffer buf, int p) {
        int n = buf.getInt(p);
        int indexCount = buf.getInt(p + 4);
        p += 8;
        float[] verts = new float[n * 8];
        for (int k = 0; k < n; k++) {
            for (int j = 0; j < 3; j++) {
                verts[k * 8 + j] = buf.getShort(p + (k * 8 + j) * 2) / 12000f;
            }
            for (int j = 0; j < 3; j++) {
                verts[k * 8 + 3 + j] = buf.getShort(p + (k * 8 + 3 + j) * 2) / 32767f;
            }
            verts[k * 8 + 6] = buf.get(p + (k * 8 + 6) * 2) & 0xff;
            verts[k * 8 + 7] = buf.get(p + (k * 8 + 7) * 2) & 0xff;
        }
        p += n * 16;
        int[] idx = new int[indexCount];
        for (int k = 0; k < indexCount; k++) idx[k] = buf.getInt(p + k * 4);
        return new Group(new Mesh(verts, idx, LOCS, SIZES), n, p + indexCount * 4);
    }
}
