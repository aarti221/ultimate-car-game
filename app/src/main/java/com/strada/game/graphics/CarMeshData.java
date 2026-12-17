package com.strada.game.graphics;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;

/**
 * Pure-Java parser for Strada's vehicle format (no Android dependencies, so it
 * is unit-tested on the JVM):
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
 *
 * Each output vertex is 8 floats: position xyz (metres), normal xyz
 * (-1..1), finish id (0..255) and occlusion (0..255).
 */
public final class CarMeshData {
    private CarMeshData() {}

    public static final int MAGIC = 0x31525453;

    public static final class Group {
        public final float[] vertices;
        public final int[] indices;
        Group(float[] vertices, int[] indices) {
            this.vertices = vertices;
            this.indices = indices;
        }
        public int vertexCount() { return vertices.length / 8; }
    }

    public static final class Car {
        public Group body, wheel;
        public float offset, radius, frontRadius, rear, front, tail;
    }

    public static Car parse(byte[] bytes) throws IOException {
        if (bytes.length < 28) throw new IOException("Truncated vehicle data");
        ByteBuffer buf = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN);
        if (buf.getInt(0) != MAGIC) throw new IOException("Invalid vehicle data");
        Car car = new Car();
        car.offset = buf.getFloat(4);
        car.radius = buf.getFloat(8);
        car.frontRadius = buf.getFloat(12);
        car.rear = buf.getFloat(16);
        car.front = buf.getFloat(20);
        car.tail = buf.getFloat(24);
        int[] next = new int[1];
        car.body = group(buf, 28, next);
        car.wheel = group(buf, next[0], next);
        return car;
    }

    private static Group group(ByteBuffer buf, int p, int[] next) throws IOException {
        if (p + 8 > buf.capacity()) throw new IOException("Truncated group header");
        int n = buf.getInt(p);
        int indexCount = buf.getInt(p + 4);
        p += 8;
        if (n <= 0 || indexCount <= 0 || p + (long) n * 16 + (long) indexCount * 4 > buf.capacity()) {
            throw new IOException("Invalid group size");
        }
        float[] verts = new float[n * 8];
        for (int k = 0; k < n; k++) {
            int base = p + k * 16;
            for (int j = 0; j < 3; j++) verts[k * 8 + j] = buf.getShort(base + j * 2) / 12000f;
            for (int j = 0; j < 3; j++) verts[k * 8 + 3 + j] = buf.getShort(base + (3 + j) * 2) / 32767f;
            verts[k * 8 + 6] = buf.get(base + 12) & 0xff;
            verts[k * 8 + 7] = buf.get(base + 14) & 0xff;
        }
        p += n * 16;
        int[] idx = new int[indexCount];
        for (int k = 0; k < indexCount; k++) {
            idx[k] = buf.getInt(p + k * 4);
            if (idx[k] < 0 || idx[k] >= n) throw new IOException("Index out of range");
        }
        next[0] = p + indexCount * 4;
        return new Group(verts, idx);
    }
}
