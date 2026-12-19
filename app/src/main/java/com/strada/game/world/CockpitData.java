package com.strada.game.world;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;

/**
 * Pure-Java parser for the driver compartments archive
 * ({@code cockpit.js} unpackCockpits, CKP2/CKP3, gzipped): three cars,
 * each with a seat camera offset (x, y, z, phi) and four meshes
 * (cabin trim, steering wheel, glass, gloves when rigged). Vertices are
 * 16-byte int16 records: position/12000, int8 normal, material code,
 * uv/8192 (divisor 64 for codes 12/57), occlusion/255, role code.
 */
public final class CockpitData {
    private CockpitData() {}

    public static final class MeshData {
        public float[] positions; // 3 per vertex, metres (car local)
        public float[] normals;   // 3 per vertex (int8 / 127)
        public float[] uv;        // 2 per vertex
        public float[] finish;    // 3 per vertex: material, occlusion, role
        public int[] indices;

        public int vertexCount() { return positions.length / 3; }
    }

    public static final class Cabin {
        public float seatX, seatY, seatZ, seatPhi;
        public MeshData cabin, wheel, glass, gloves;
    }

    public static Cabin[] parse(byte[] gzipOrRaw) throws IOException {
        byte[] bytes = SiteData.maybeGunzip(gzipOrRaw);
        ByteBuffer buf = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN);
        if (bytes.length < 4) throw new IOException("Truncated cockpit archive");
        int magic = buf.getInt(0);
        boolean rigged = magic == 0x33504b43;
        if (!rigged && magic != 0x32504b43) throw new IOException("Invalid cockpit archive");
        int[] cursor = {4};
        Cabin[] out = new Cabin[3];
        for (int car = 0; car < 3; car++) {
            Cabin c = new Cabin();
            c.seatX = buf.getFloat(cursor[0]);
            c.seatY = buf.getFloat(cursor[0] + 4);
            c.seatZ = buf.getFloat(cursor[0] + 8);
            c.seatPhi = buf.getFloat(cursor[0] + 12);
            cursor[0] += 16;
            c.cabin = readMesh(buf, bytes, cursor);
            c.wheel = readMesh(buf, bytes, cursor);
            c.glass = readMesh(buf, bytes, cursor);
            c.gloves = rigged ? readMesh(buf, bytes, cursor) : null;
            out[car] = c;
        }
        if (cursor[0] != bytes.length) throw new IOException("Incomplete cockpit archive");
        return out;
    }

    private static MeshData readMesh(ByteBuffer buf, byte[] bytes, int[] cursorRef) throws IOException {
        int offset = cursorRef[0];
        if (offset + 8 > bytes.length) throw new IOException("Truncated cockpit mesh");
        int n = buf.getInt(offset);
        int count = buf.getInt(offset + 4);
        offset += 8;
        if (n <= 0 || count < 0 || offset + (long) n * 16 + (long) count * 2 > bytes.length) {
            throw new IOException("Invalid cockpit mesh sizes");
        }
        MeshData m = new MeshData();
        m.positions = new float[n * 3];
        m.normals = new float[n * 3];
        m.uv = new float[n * 2];
        m.finish = new float[n * 3];
        for (int i = 0; i < n; i++, offset += 16) {
            for (int j = 0; j < 3; j++) {
                m.positions[i * 3 + j] = buf.getShort(offset + 2 * j) / 12000f;
                m.normals[i * 3 + j] = buf.get(offset + 6 + j) / 127f;
            }
            int mat = bytes[offset + 9] & 0xff;
            m.finish[i * 3] = mat;
            m.finish[i * 3 + 1] = (bytes[offset + 14] & 0xff) / 255f;
            m.finish[i * 3 + 2] = bytes[offset + 15] & 0xff;
            m.uv[i * 2] = buf.getShort(offset + 10) / 8192f;
            m.uv[i * 2 + 1] = buf.getShort(offset + 12) / (mat == 12 || mat == 57 ? 64f : 8192f);
        }
        m.indices = new int[count];
        for (int i = 0; i < count; i++) {
            int v = buf.getShort(offset + i * 2) & 0xffff;
            if (v >= n) throw new IOException("Cockpit index out of range");
            m.indices[i] = v;
        }
        cursorRef[0] = offset + count * 2;
        return m;
    }
}
