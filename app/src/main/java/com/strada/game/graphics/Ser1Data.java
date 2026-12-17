package com.strada.game.graphics;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Pure-Java parser for the villages kit format (SER1, from villages.js):
 *
 * <pre>
 *   char[4] 'SER1', uint32 kitCount
 *   per kit:
 *     char[32] name (NUL-terminated), uint32 vertexCount, uint32 indexCount
 *     per-vertex 18-byte records:
 *       int16 x, y, z (metres = value/512; x/y ground plane, z up)
 *       int16 uvU, uvV (raw; shader repeat = uv/512)
 *       int8  nx, ny, nz at bytes 10..12
 *       uint8 data0..2 at bytes 14..16 (tint), data3 = byte13 + 128*byte17
 *     uint16 indices[indexCount] (absolute, not delta-coded)
 *   optional 'AOM1' shelter trailer (ignored by this port)
 * </pre>
 */
public final class Ser1Data {
    private Ser1Data() {}

    public static final class Kit {
        public final String name;
        public final float[] points;   // xyz per vertex (z is up), metres
        public final byte[] normals;   // int8 xyz per vertex
        public final short[] uv;       // raw int16 pairs
        public final short[] data;     // 4 per vertex: tint r,g,b + slot/flags
        public final int[] indices;

        Kit(String name, float[] points, byte[] normals, short[] uv, short[] data, int[] indices) {
            this.name = name;
            this.points = points;
            this.normals = normals;
            this.uv = uv;
            this.data = data;
            this.indices = indices;
        }

        public int vertexCount() { return points.length / 3; }
    }

    public static Map<String, Kit> parse(byte[] bytes) throws IOException {
        if (bytes.length < 8) throw new IOException("Truncated SER1 data");
        if (!"SER1".equals(new String(bytes, 0, 4, StandardCharsets.US_ASCII))) {
            throw new IOException("Invalid SER1 magic");
        }
        ByteBuffer buf = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN);
        int num = buf.getInt(4);
        if (num <= 0 || num > 100000) throw new IOException("Invalid SER1 kit count");
        Map<String, Kit> kits = new LinkedHashMap<>();
        int offset = 8;
        for (int i = 0; i < num; i++) {
            if (offset + 40 > bytes.length) throw new IOException("Truncated SER1 kit header");
            String name = readName(bytes, offset);
            int count = buf.getInt(offset + 32);
            int n = buf.getInt(offset + 36);
            offset += 40;
            if (count <= 0 || n <= 0) throw new IOException("Invalid SER1 kit sizes for " + name);
            long need = (long) count * 18 + (long) n * 2;
            if (offset + need > bytes.length) throw new IOException("Truncated SER1 kit " + name);

            float[] points = new float[count * 3];
            byte[] normals = new byte[count * 3];
            short[] uv = new short[count * 2];
            short[] data = new short[count * 4];
            for (int k = 0; k < count; k++, offset += 18) {
                int o = offset;
                points[k * 3] = buf.getShort(o) / 512f;
                points[k * 3 + 1] = buf.getShort(o + 2) / 512f;
                points[k * 3 + 2] = buf.getShort(o + 4) / 512f;
                uv[k * 2] = buf.getShort(o + 6);
                uv[k * 2 + 1] = buf.getShort(o + 8);
                normals[k * 3] = bytes[o + 10];
                normals[k * 3 + 1] = bytes[o + 11];
                normals[k * 3 + 2] = bytes[o + 12];
                data[k * 4] = (short) (bytes[o + 14] & 0xff);
                data[k * 4 + 1] = (short) (bytes[o + 15] & 0xff);
                data[k * 4 + 2] = (short) (bytes[o + 16] & 0xff);
                data[k * 4 + 3] = (short) ((bytes[o + 13] & 0xff) + 128 * (bytes[o + 17] & 0xff));
            }
            int[] indices = new int[n];
            for (int j = 0; j < n; j++) {
                indices[j] = buf.getShort(offset + j * 2) & 0xffff;
            }
            offset += n * 2;
            kits.put(name, new Kit(name, points, normals, uv, data, indices));
        }
        return kits;
    }

    private static String readName(byte[] bytes, int offset) {
        int end = offset;
        while (end < offset + 32 && bytes[end] != 0) end++;
        return new String(bytes, offset, end - offset, StandardCharsets.US_ASCII);
    }
}
