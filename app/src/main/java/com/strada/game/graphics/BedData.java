package com.strada.game.graphics;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;

/**
 * Pure-Java parser for the shared interleaved stone-bed archives
 * (pietra.js parseBeds): big-endian magic, then per bed little-endian
 * vertex/index counts followed by interleaved float vertices
 * (position3, normal3, uv2, extra...) and uint16 indices.
 * stride 12 = pietra/argine (extra = info4); stride 16 = falesia
 * (extra = erosion3 + reliefNormal3 + quartz2).
 */
public final class BedData {
    private BedData() {}

    public static final int MAGIC_PIETRA = 0x50494531;  // 'PIE1'
    public static final int MAGIC_ARGINE = 0x41524731;  // 'ARG1'
    public static final int MAGIC_FALESIA = 0x46414c31; // 'FAL1'

    public static final class Bed {
        public float[] positions;
        public float[] normals;
        public float[] uv;
        public float[] extra;
        public int[] indices;

        public int vertexCount() { return positions.length / 3; }
    }

    public static Bed[] parse(byte[] bytes, int magic, int bedCount, int stride) throws IOException {
        if (bytes.length < 4) throw new IOException("Truncated bed archive");
        ByteBuffer head = ByteBuffer.wrap(bytes).order(ByteOrder.BIG_ENDIAN);
        if (head.getInt(0) != magic) throw new IOException("Invalid bed magic");
        ByteBuffer buf = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN);
        Bed[] beds = new Bed[bedCount];
        int start = 4;
        for (int id = 0; id < bedCount; id++) {
            if (start + 8 > bytes.length) throw new IOException("Truncated bed header");
            int n = buf.getInt(start);
            int count = buf.getInt(start + 4);
            if (n <= 0 || n > 65535 || count <= 0 || count % 3 != 0) {
                throw new IOException("Invalid bed sizes");
            }
            long vertBytes = (long) n * stride * 4;
            if (start + 8 + vertBytes + (long) count * 2 > bytes.length) {
                throw new IOException("Truncated bed data");
            }
            Bed bed = new Bed();
            bed.positions = new float[n * 3];
            bed.normals = new float[n * 3];
            bed.uv = new float[n * 2];
            int extraFloats = stride - 8;
            bed.extra = new float[n * extraFloats];
            int base = start + 8;
            for (int k = 0; k < n; k++) {
                int o = base + k * stride * 4;
                bed.positions[k * 3] = buf.getFloat(o);
                bed.positions[k * 3 + 1] = buf.getFloat(o + 4);
                bed.positions[k * 3 + 2] = buf.getFloat(o + 8);
                bed.normals[k * 3] = buf.getFloat(o + 12);
                bed.normals[k * 3 + 1] = buf.getFloat(o + 16);
                bed.normals[k * 3 + 2] = buf.getFloat(o + 20);
                bed.uv[k * 2] = buf.getFloat(o + 24);
                bed.uv[k * 2 + 1] = buf.getFloat(o + 28);
                for (int e = 0; e < extraFloats; e++) {
                    bed.extra[k * extraFloats + e] = buf.getFloat(o + 32 + e * 4);
                }
            }
            int indexBase = base + (int) vertBytes;
            bed.indices = new int[count];
            for (int j = 0; j < count; j++) {
                bed.indices[j] = buf.getShort(indexBase + j * 2) & 0xffff;
            }
            beds[id] = bed;
            start += 8 + (int) vertBytes + count * 2;
        }
        if (start != bytes.length) throw new IOException("Trailing bed bytes");
        return beds;
    }
}
