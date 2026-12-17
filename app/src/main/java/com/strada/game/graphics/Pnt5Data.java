package com.strada.game.graphics;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;

/**
 * Pure-Java parser for the bridges survey format (PNT5, from bridges.js):
 *
 * <pre>
 *   uint32 magic 0x35544e50 ('PNT5'), uint32 sectionCount
 *   per section (60-byte header):
 *     float32 spanStart, spanEnd, center[3], min[3], max[3]
 *     uint32 vertexCount, fullIndexCount, slots
 *     uint16 lowIndexCount, mediumIndexCount
 *     byte planes: slots*12 position deltas (3 axes × 4 planes, 1/1024 m)
 *     int8   normals[vertexCount][4]   (xyz + kind in w)
 *     uint8  finish[vertexCount][4]
 *     uint16 slotIds[vertexCount]      (cumulative palette references)
 *     uint16 indexDeltas[fullIndexCount] (cumulative)
 *     2-byte pad when (vertexCount + fullIndexCount) is odd
 * </pre>
 *
 * Positions are local to the section; world position = local + center.
 * The file itself is gzip-compressed in assets (bridges.js decompresses it
 * in the browser); callers decompress before parsing.
 */
public final class Pnt5Data {
    private Pnt5Data() {}

    public static final int MAGIC = 0x35544e50;

    public static final class Section {
        public float spanStart, spanEnd;
        public float cx, cy, cz;
        public float minX, minY, minZ, maxX, maxY, maxZ;
        public float[] positions; // local, metres
        public byte[] normals;    // 4 per vertex, xyz + kind
        public byte[] finish;     // 4 per vertex, unsigned bytes
        public int[] indices;
        public int lowCount, mediumCount;

        public int vertexCount() { return positions.length / 3; }
    }

    public static Section[] parse(byte[] bytes) throws IOException {
        if (bytes.length < 8) throw new IOException("Truncated PNT5 data");
        ByteBuffer buf = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN);
        if (buf.getInt(0) != MAGIC) throw new IOException("Invalid PNT5 magic");
        int count = buf.getInt(4);
        if (count <= 0 || count > 100000) throw new IOException("Invalid PNT5 section count");
        Section[] sections = new Section[count];
        int offset = 8;
        for (int i = 0; i < count; i++) {
            if (offset + 60 > bytes.length) throw new IOException("Truncated PNT5 header");
            Section s = new Section();
            s.spanStart = buf.getFloat(offset);
            s.spanEnd = buf.getFloat(offset + 4);
            s.cx = buf.getFloat(offset + 8);
            s.cy = buf.getFloat(offset + 12);
            s.cz = buf.getFloat(offset + 16);
            s.minX = buf.getFloat(offset + 20);
            s.minY = buf.getFloat(offset + 24);
            s.minZ = buf.getFloat(offset + 28);
            s.maxX = buf.getFloat(offset + 32);
            s.maxY = buf.getFloat(offset + 36);
            s.maxZ = buf.getFloat(offset + 40);
            int n = buf.getInt(offset + 44);
            int full = buf.getInt(offset + 48);
            int slots = buf.getInt(offset + 52);
            s.lowCount = buf.getShort(offset + 56) & 0xffff;
            s.mediumCount = buf.getShort(offset + 58) & 0xffff;
            offset += 60;
            if (n <= 0 || full <= 0 || slots <= 0) throw new IOException("Invalid PNT5 section sizes");
            long need = (long) slots * 12 + (long) n * 4 * 2 + (long) n * 2 + (long) full * 2;
            if (offset + need > bytes.length) throw new IOException("Truncated PNT5 section");

            int[] table = unpackPositions(bytes, offset, slots);
            offset += slots * 12;
            s.normals = new byte[n * 4];
            System.arraycopy(bytes, offset, s.normals, 0, n * 4);
            offset += n * 4;
            s.finish = new byte[n * 4];
            System.arraycopy(bytes, offset, s.finish, 0, n * 4);
            offset += n * 4;

            s.positions = new float[n * 3];
            int ptr = 0;
            for (int k = 0; k < n; k++) {
                int id = buf.getShort(offset + k * 2) & 0xffff;
                ptr = (ptr + id) & 0xffff;
                s.positions[k * 3] = table[ptr * 3] / 1024f;
                s.positions[k * 3 + 1] = table[ptr * 3 + 1] / 1024f;
                s.positions[k * 3 + 2] = table[ptr * 3 + 2] / 1024f;
            }
            offset += n * 2;
            s.indices = unpackIndices(buf, offset, full);
            offset += full * 2;
            if (((n + full) & 1) != 0) offset += 2;
            sections[i] = s;
        }
        return sections;
    }

    /** Cumulative per-axis delta planes (bridge unpackPositions). */
    static int[] unpackPositions(byte[] packed, int base, int slots) {
        int[] table = new int[slots * 3];
        for (int axis = 0; axis < 3; axis++) {
            int position = 0;
            int planeBase = base + axis * 4 * slots;
            for (int i = 0; i < slots; i++) {
                int delta = (packed[planeBase + i] & 0xff)
                        | ((packed[planeBase + i + slots] & 0xff) << 8)
                        | ((packed[planeBase + i + 2 * slots] & 0xff) << 16)
                        | ((packed[planeBase + i + 3 * slots] & 0xff) << 24);
                position += delta;
                table[i * 3 + axis] = position;
            }
        }
        return table;
    }

    /** Cumulative uint16 index-delta unpacking (shared with Gal1Data). */
    public static int[] unpackIndices(ByteBuffer buf, int offset, int count) {
        int[] indices = new int[count];
        int k = 0;
        for (int i = 0; i < count; i++) {
            k = (k + (buf.getShort(offset + i * 2) & 0xffff)) & 0xffff;
            indices[i] = k;
        }
        return indices;
    }
}
