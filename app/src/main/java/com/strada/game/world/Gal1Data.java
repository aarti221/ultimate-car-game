package com.strada.game.world;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;

/**
 * Pure-Java parser for the tunnel survey format (GAL1, from tunnels.js).
 * Vertices are encoded unrolled as (lateral, station, height) fixed point
 * against the route survey and are placed onto the road frame here, exactly
 * like the original placePalette (linear interpolation between metre
 * samples of heading/grade/bank and the centreline point):
 *
 * <pre>
 *   uint32 magic 0x314c4147 ('GAL1'), uint32 blockCount
 *   per block (20-byte header):
 *     uint16 spanStart, uint16 spanEnd
 *     uint32 vertexCount, fullIndexCount
 *     uint16 slots, farIndexCount, midIndexCount
 *     byte planes: slots*12 deltas (lateral, station, height; 1/1024 m)
 *     int8   normals[vertexCount][4]
 *     uint8  tint[vertexCount][4]
 *     int16  uv[vertexCount][2]        (skipped by this port)
 *     uint16 slotRefs[vertexCount]     (cumulative)
 *     uint16 indexDeltas[fullIndexCount] (cumulative)
 *     2-byte pad to a 4-byte boundary
 * </pre>
 *
 * Output positions are absolute world coordinates (the original subtracts
 * the span origin and re-adds it via the mesh transform; the result is the
 * same). The asset is gzip-compressed; callers decompress before parsing.
 */
public final class Gal1Data {
    private Gal1Data() {}

    public static final int MAGIC = 0x314c4147;

    public static final class Block {
        public int spanStart, spanEnd;
        public float[] positions; // world metres
        public byte[] normals;    // 4 per vertex (xyz packed, w = material code)
        public byte[] tint;       // 4 per vertex, unsigned bytes
        public float[] survey;    // 4 per vertex: raw lateral, station*64, raw height, yaw*16384
        public float[] rake;      // 2 per vertex: slope*768 (wrapped byte), roll*1536 (wrapped byte)
        public float[] metres;    // 2 per vertex: atlas int16 pairs
        public int[] indices;
        public int farCount, midCount;

        public int vertexCount() { return positions.length / 3; }
    }

    public static Block[] parse(byte[] bytes) throws IOException {
        if (bytes.length < 8) throw new IOException("Truncated GAL1 data");
        ByteBuffer buf = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN);
        if (buf.getInt(0) != MAGIC) throw new IOException("Invalid GAL1 magic");
        int count = buf.getInt(4);
        if (count <= 0 || count > 100000) throw new IOException("Invalid GAL1 block count");
        Block[] blocks = new Block[count];
        int offset = 8;
        for (int i = 0; i < count; i++) {
            if (offset + 20 > bytes.length) throw new IOException("Truncated GAL1 header");
            Block block = new Block();
            block.spanStart = buf.getShort(offset) & 0xffff;
            block.spanEnd = buf.getShort(offset + 2) & 0xffff;
            int n = buf.getInt(offset + 4);
            int full = buf.getInt(offset + 8);
            int slots = buf.getShort(offset + 12) & 0xffff;
            block.farCount = buf.getShort(offset + 14) & 0xffff;
            block.midCount = buf.getShort(offset + 16) & 0xffff;
            offset += 20;
            if (n <= 0 || full <= 0 || slots <= 0) throw new IOException("Invalid GAL1 block sizes");
            long need = (long) slots * 12 + (long) n * 4 * 2 + (long) n * 2 * 2 + (long) full * 2;
            if (offset + need > bytes.length) throw new IOException("Truncated GAL1 block");

            int[] raw = unpackCoordinates(bytes, offset, slots);
            offset += slots * 12;
            double[] frames = sampleBore(block.spanStart, block.spanEnd);
            float[] palette = placePalette(raw, frames, slots);
            float[][] aux = placeAux(raw, frames, slots);
            float[] gauge = aux[0];
            float[] slotRake = aux[1];

            block.normals = new byte[n * 4];
            System.arraycopy(bytes, offset, block.normals, 0, n * 4);
            offset += n * 4;
            block.tint = new byte[n * 4];
            System.arraycopy(bytes, offset, block.tint, 0, n * 4);
            offset += n * 4;
            block.metres = new float[n * 2];
            for (int k = 0; k < n * 2; k++) {
                block.metres[k] = buf.getShort(offset + k * 2);
            }
            offset += n * 2 * 2;

            block.positions = new float[n * 3];
            block.survey = new float[n * 4];
            block.rake = new float[n * 2];
            int ptr = 0;
            for (int k = 0; k < n; k++) {
                int id = buf.getShort(offset + k * 2) & 0xffff;
                ptr = (ptr + id) & 0xffff;
                block.positions[k * 3] = palette[ptr * 3];
                block.positions[k * 3 + 1] = palette[ptr * 3 + 1];
                block.positions[k * 3 + 2] = palette[ptr * 3 + 2];
                System.arraycopy(gauge, ptr * 4, block.survey, k * 4, 4);
                block.rake[k * 2] = slotRake[ptr * 2];
                block.rake[k * 2 + 1] = slotRake[ptr * 2 + 1];
            }
            offset += n * 2;
            block.indices = com.strada.game.graphics.Pnt5Data.unpackIndices(buf, offset, full);
            offset += full * 2;
            if ((offset & 3) != 0) offset += 2;
            blocks[i] = block;
        }
        return blocks;
    }

    /** Metre-sampled centreline frames from spanStart-16 to spanEnd+16. */
    static double[] sampleBore(int a, int b) {
        double[] frames = new double[(b - a + 33) * 8];
        double[] p = new double[3];
        int idx = 0;
        for (int d = a - 16; d <= b + 16; d++) {
            Route.roadPoint(d, 0, 0, p);
            double yaw = Route.heading(d);
            frames[idx++] = p[0];
            frames[idx++] = p[1];
            frames[idx++] = p[2];
            frames[idx++] = yaw;
            frames[idx++] = Route.grade(d);
            frames[idx++] = Route.bank(d);
            frames[idx++] = Math.sin(yaw);
            frames[idx++] = Math.cos(yaw);
        }
        return frames;
    }

    /** Places palette slots from (lateral, station, height) onto the frames. */
    static float[] placePalette(int[] raw, double[] frames, int slots) {
        float[] point = new float[slots * 3];
        for (int i = 0; i < slots; i++) {
            int j = i * 3;
            double l = raw[j] / 1024.0;
            double t = raw[j + 1] / 1024.0;
            double h = raw[j + 2] / 1024.0;
            int k = (int) Math.floor(t);
            double f = t - k;
            double w = 1 - f;
            int b = (k + 16) * 8;
            double yawCos = frames[b + 7] * w + frames[b + 15] * f;
            double yawSin = frames[b + 6] * w + frames[b + 14] * f;
            double roll = frames[b + 5] * w + frames[b + 13] * f;
            point[j] = (float) (frames[b] * w + frames[b + 8] * f + l * yawCos);
            point[j + 1] = (float) (frames[b + 1] * w + frames[b + 9] * f + l * roll + h);
            point[j + 2] = (float) (frames[b + 2] * w + frames[b + 10] * f + l * yawSin);
        }
        return point;
    }

    /** Per-slot gauge (rawL, round(t*64), rawH, round(yaw*16384)) and rake bytes. */
    static float[][] placeAux(int[] raw, double[] frames, int slots) {
        float[] gauge = new float[slots * 4];
        float[] rake = new float[slots * 2];
        for (int i = 0; i < slots; i++) {
            int j = i * 3;
            double t = raw[j + 1] / 1024.0;
            int k = (int) Math.floor(t);
            double f = t - k, w = 1 - f;
            int b = (k + 16) * 8;
            double yaw = frames[b + 3] * w + frames[b + 11] * f;
            double slope = frames[b + 4] * w + frames[b + 12] * f;
            double roll = frames[b + 5] * w + frames[b + 13] * f;
            gauge[i * 4] = raw[j];
            gauge[i * 4 + 1] = Math.round((float) (t * 64));
            gauge[i * 4 + 2] = raw[j + 2];
            gauge[i * 4 + 3] = Math.round((float) (yaw * 16384));
            rake[i * 2] = (byte) Math.round(slope * 768);
            rake[i * 2 + 1] = (byte) Math.round(roll * 1536);
        }
        return new float[][]{gauge, rake};
    }

    /** Cumulative delta planes (tunnels.js coordinates). */
    static int[] unpackCoordinates(byte[] stream, int base, int slots) {
        int[] raw = new int[3 * slots];
        for (int axis = 0; axis < 3; axis++) {
            int position = 0;
            int planeBase = base + axis * 4 * slots;
            for (int i = 0; i < slots; i++) {
                int delta = (stream[planeBase + i] & 0xff)
                        | ((stream[planeBase + i + slots] & 0xff) << 8)
                        | ((stream[planeBase + i + 2 * slots] & 0xff) << 16)
                        | ((stream[planeBase + i + 3 * slots] & 0xff) << 24);
                position += delta;
                raw[i * 3 + axis] = position;
            }
        }
        return raw;
    }
}
