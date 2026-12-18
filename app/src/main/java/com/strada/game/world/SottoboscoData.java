package com.strada.game.world;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;

/**
 * Pure-Java parser for the woodland understory specimens
 * ({@code sottobosco.js}, {@code sottobosco.bin}, 'SOT1' header): the same
 * three Blender specimens — Felce (fern), Rovo (bramble) and Epilobio
 * (willowherb) — covering the western woodland, tall creek banks and low
 * verges. Per vertex, 16 bytes: int16 position (/16000), int8 normal,
 * int8 rib (blade fold coordinate), uint8 tissue tint (rgb plus kind).
 * Index streams are uint16, little-endian throughout after the header.
 */
public final class SottoboscoData {
    private SottoboscoData() {}

    public static final String[] NAMES = {"Felce", "Rovo", "Epilobio"};

    public static final class Specimen {
        public String name;
        public float[] positions; // 3 per vertex, metres
        public float[] normals;   // 3 per vertex, unit-ish (int8 / 127)
        public float[] rib;       // 2 per vertex (int8 / 127)
        public float[] tissue;    // 4 per vertex (uint8 / 255; alpha is the kind)
        public int[] indices;

        public int vertexCount() { return positions.length / 3; }
        public int triangleCount() { return indices.length / 3; }

        /** Radius of the sphere about the specimen root (local origin). */
        public float radius() {
            float r2 = 0;
            for (int i = 0; i < vertexCount(); i++) {
                float x = positions[i * 3], y = positions[i * 3 + 1], z = positions[i * 3 + 2];
                r2 = Math.max(r2, x * x + y * y + z * z);
            }
            return (float) Math.sqrt(r2);
        }
    }

    public static Specimen[] parse(byte[] bytes) throws IOException {
        if (bytes.length < 4 || bytes[0] != 'S' || bytes[1] != 'O'
                || bytes[2] != 'T' || bytes[3] != '1') {
            throw new IOException("Invalid woodland plants archive");
        }
        ByteBuffer buf = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN);
        int cursor = 4;
        Specimen[] out = new Specimen[NAMES.length];
        for (int s = 0; s < NAMES.length; s++) {
            int points = buf.getShort(cursor) & 0xffff;
            int tris = buf.getShort(cursor + 2) & 0xffff;
            cursor += 4;
            Specimen sp = new Specimen();
            sp.name = NAMES[s];
            sp.positions = new float[points * 3];
            sp.normals = new float[points * 3];
            sp.rib = new float[points * 2];
            sp.tissue = new float[points * 4];
            for (int i = 0; i < points; i++, cursor += 16) {
                for (int j = 0; j < 3; j++) {
                    sp.positions[i * 3 + j] = buf.getShort(cursor + 2 * j) / 16000f;
                    sp.normals[i * 3 + j] = buf.get(cursor + 6 + j) / 127f;
                }
                sp.rib[i * 2] = buf.get(cursor + 9) / 127f;
                sp.rib[i * 2 + 1] = buf.get(cursor + 10) / 127f;
                for (int j = 0; j < 4; j++) {
                    sp.tissue[i * 4 + j] = (buf.get(cursor + 11 + j) & 0xff) / 255f;
                }
            }
            sp.indices = new int[tris * 3];
            for (int i = 0; i < sp.indices.length; i++) {
                sp.indices[i] = buf.getShort(cursor + 2 * i) & 0xffff;
            }
            cursor += tris * 6;
            out[s] = sp;
        }
        if (cursor != bytes.length) {
            throw new IOException("Incomplete undergrowth archive: " + cursor + "/" + bytes.length);
        }
        return out;
    }
}
