package com.strada.game.world;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;

/**
 * Pure-Java parser for the habitat specimens archive
 * ({@code nature.js} habitatData, {@code pass.bin}): 11 interleaved
 * float geometries (stride 12: position3, normal3, uv2, info4) with
 * uint32 index streams. Ids 0–4 are the detailed trees (Oak, Maple,
 * Birch, Fir, Cypress); ids 5–10 are the rock/scree beds. Each block is
 * prefixed by uint32 vertex/index counts, little-endian throughout.
 */
public final class PassData {
    private PassData() {}

    public static final String[] NAMES = {
            "Oak", "Maple", "Birch", "Fir", "Cypress",
            "Rock A", "Rock B", "Rock C", "Rock D", "Scree A", "Scree B"};

    public static final class Geo {
        public String name;
        public float[] positions; // 3 per vertex
        public float[] normals;   // 3 per vertex
        public float[] uv;        // 2 per vertex
        public float[] info;      // 4 per vertex: mode, ao, tint, wind weight
        public int[] indices;

        public int vertexCount() { return positions.length / 3; }
        public int triangleCount() { return indices.length / 3; }
    }

    public static Geo[] parse(byte[] bytes) throws IOException {
        ByteBuffer buf = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN);
        Geo[] out = new Geo[NAMES.length];
        int cursor = 0;
        for (int id = 0; id < NAMES.length; id++) {
            if (cursor + 8 > bytes.length) throw new IOException("Truncated pass.bin at geo " + id);
            int n = buf.getInt(cursor);
            int ni = buf.getInt(cursor + 4);
            cursor += 8;
            if (n <= 0 || ni <= 0 || n > 1_000_000 || ni > 4_000_000
                    || cursor + (long) n * 48 + (long) ni * 4 > bytes.length) {
                throw new IOException("Invalid pass.bin block " + id + ": " + n + "/" + ni);
            }
            Geo g = new Geo();
            g.name = NAMES[id];
            g.positions = new float[n * 3];
            g.normals = new float[n * 3];
            g.uv = new float[n * 2];
            g.info = new float[n * 4];
            for (int i = 0; i < n; i++) {
                int o = cursor + i * 48;
                for (int j = 0; j < 3; j++) {
                    g.positions[i * 3 + j] = buf.getFloat(o + j * 4);
                    g.normals[i * 3 + j] = buf.getFloat(o + 12 + j * 4);
                }
                g.uv[i * 2] = buf.getFloat(o + 24);
                g.uv[i * 2 + 1] = buf.getFloat(o + 28);
                for (int j = 0; j < 4; j++) g.info[i * 4 + j] = buf.getFloat(o + 32 + j * 4);
            }
            cursor += n * 48;
            g.indices = new int[ni];
            for (int i = 0; i < ni; i++) {
                long v = buf.getInt(cursor + i * 4) & 0xffffffffL;
                g.indices[i] = (int) v;
            }
            cursor += ni * 4;
            out[id] = g;
        }
        if (cursor != bytes.length) {
            throw new IOException("Incomplete pass.bin: " + cursor + "/" + bytes.length);
        }
        return out;
    }
}
