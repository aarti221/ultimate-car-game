package com.strada.game.world;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;

/**
 * Pure-Java parser for the three car lamp hardcoat covers in
 * {@code lampglass.bin} (lamp-glass.js {@code covers()}): little-endian magic
 * VLG1 (0x31474c56), then per car a little-endian uint32 header
 * (vertexCount, indexCount, frontSplitIndex) followed by 16-byte vertices
 * (int16 position xyz scaled by 1/12000, int16 normal xyz in int8-array
 * units, uint8 finish seal/edge/kind/shoulder) and uint16 indices.
 */
public final class LampGlassData {
    private LampGlassData() {}

    public static final int MAGIC = 0x31474c56; // "VLG1" as LE uint32

    public static final class Cover {
        public float[] positions; // 3 per vertex, metres
        public float[] normals;   // 3 per vertex, int16 / 32767
        public int[] finish;      // 4 per vertex, raw bytes (0..255)
        public int[] indices;
        public int frontSplit;    // index count of the rear-only split point

        public int vertexCount() { return positions.length / 3; }
        public int indexCount() { return indices.length; }
    }

    public static Cover[] parse(byte[] bytes) throws IOException {
        if (bytes.length < 4) throw new IOException("Truncated lamp cover packet");
        ByteBuffer buf = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN);
        if (buf.getInt(0) != MAGIC) throw new IOException("Invalid lamp cover packet");
        Cover[] out = new Cover[3];
        int at = 4;
        for (int id = 0; id < 3; id++) {
            if (at + 12 > bytes.length) throw new IOException("Truncated lamp header");
            long n = buf.getInt(at) & 0xffffffffL;
            long count = buf.getInt(at + 4) & 0xffffffffL;
            long split = buf.getInt(at + 8) & 0xffffffffL;
            at += 12;
            if (n < 3 || n > 200000 || split == 0 || split >= count
                    || count % 3 != 0 || split % 3 != 0
                    || at + n * 16 + count * 2 > bytes.length) {
                throw new IOException("Invalid lamp geometry");
            }
            int nv = (int) n, ni = (int) count;
            Cover c = new Cover();
            c.positions = new float[nv * 3];
            c.normals = new float[nv * 3];
            c.finish = new int[nv * 4];
            c.frontSplit = (int) split;
            for (int i = 0; i < nv; i++) {
                int o = at + i * 16;
                for (int j = 0; j < 3; j++) {
                    short s = buf.getShort(o + j * 2);
                    c.positions[i * 3 + j] = s / 12000f;
                    c.normals[i * 3 + j] = buf.getShort(o + 6 + j * 2) / 32767f;
                }
                for (int j = 0; j < 4; j++) {
                    c.finish[i * 4 + j] = bytes[o + 12 + j] & 0xff;
                }
            }
            at += nv * 16;
            c.indices = new int[ni];
            for (int j = 0; j < ni; j++) {
                c.indices[j] = buf.getShort(at + j * 2) & 0xffff;
            }
            at += ni * 2;
            out[id] = c;
        }
        if (at != bytes.length) throw new IOException("Unexpected lamp cover data");
        return out;
    }
}
