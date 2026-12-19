package com.strada.game.world;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Pure-Java parsers for the single-site surveys, following the original
 * loaders: porto.js (PRT1, 20-byte records), osservatorio.js (OBS1,
 * 14-byte records), stella.js (STL1, 18-byte records in named batches)
 * and forte.js (FOR1: JSON header + planar arrays). All use the Blender
 * Z-up to Y-up axis swap (x, zUp, -y) at 1/256 m fixed point.
 */
public final class SiteData {
    private SiteData() {}

    public static class SiteMesh {
        public float[] positions;
        public byte[] normals;
        public byte[] colours; // rgba bytes
        public int[] indices;
        public int vertexCount() { return positions.length / 3; }
    }

    public static final class Placed extends SiteMesh {
        public float east, north, elevation, angle;
        /** Porto only: per-vertex rig (boat id in z, weight in w); null otherwise. */
        public float[] rig;
        /** Observatory only: header articulation angles. */
        public float equator, base, pitch;
    }

    // ------------------------------------------------------------------ Porto

    public static Placed parsePorto(byte[] bytes) throws IOException {
        ByteBuffer buf = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN);
        if (bytes.length < 28 || buf.getInt(0) != 0x31545250) throw new IOException("Invalid PRT1");
        int count = buf.getInt(4);
        int indices = buf.getInt(8);
        Placed mesh = new Placed();
        mesh.east = buf.getFloat(12);
        mesh.north = buf.getFloat(16);
        mesh.angle = buf.getFloat(20);
        if (buf.getInt(24) != 8 || bytes.length != 28 + 20L * count + (long) indices * 2) {
            throw new IOException("Invalid PRT1 sizes");
        }
        mesh.positions = new float[count * 3];
        mesh.normals = new byte[count * 3];
        mesh.colours = new byte[count * 4];
        mesh.rig = new float[count * 4];
        for (int i = 0; i < count; i++) {
            int p = 28 + i * 20;
            mesh.positions[i * 3] = buf.getShort(p) / 256f;
            mesh.positions[i * 3 + 1] = buf.getShort(p + 4) / 256f;
            mesh.positions[i * 3 + 2] = -buf.getShort(p + 2) / 256f;
            mesh.normals[i * 3] = bytes[p + 6];
            mesh.normals[i * 3 + 1] = bytes[p + 8];
            mesh.normals[i * 3 + 2] = (byte) -bytes[p + 7];
            mesh.colours[i * 4] = bytes[p + 10];
            mesh.colours[i * 4 + 1] = bytes[p + 11];
            mesh.colours[i * 4 + 2] = bytes[p + 12];
            mesh.colours[i * 4 + 3] = bytes[p + 9];
            mesh.rig[i * 4] = buf.getShort(p + 16);
            mesh.rig[i * 4 + 1] = -buf.getShort(p + 18);
            mesh.rig[i * 4 + 2] = bytes[p + 13] & 0xff;
            mesh.rig[i * 4 + 3] = bytes[p + 14] & 0xff;
        }
        mesh.indices = readU16(buf, 28 + 20 * count, indices);
        return mesh;
    }

    // ------------------------------------------------------------- Observatory

    public static Placed parseObservatory(byte[] bytes) throws IOException {
        ByteBuffer buf = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN);
        if (bytes.length < 44 || buf.getInt(0) != 0x3153424f) throw new IOException("Invalid OBS1");
        int count = buf.getInt(4);
        int indices = buf.getInt(8);
        Placed mesh = new Placed();
        mesh.east = buf.getFloat(12);
        mesh.north = buf.getFloat(16);
        mesh.elevation = buf.getFloat(20);
        mesh.angle = buf.getFloat(24); // azimuth
        mesh.equator = buf.getFloat(28);
        mesh.base = buf.getFloat(32);
        mesh.pitch = buf.getFloat(36);
        if (44 + 14L * count + (long) indices * 2 != bytes.length) {
            throw new IOException("Invalid OBS1 sizes");
        }
        mesh.positions = new float[count * 3];
        mesh.normals = new byte[count * 3];
        mesh.colours = new byte[count * 4];
        for (int i = 0; i < count; i++) {
            int p = 44 + i * 14;
            mesh.positions[i * 3] = buf.getShort(p) / 256f;
            mesh.positions[i * 3 + 1] = buf.getShort(p + 4) / 256f;
            mesh.positions[i * 3 + 2] = -buf.getShort(p + 2) / 256f;
            mesh.normals[i * 3] = bytes[p + 6];
            mesh.normals[i * 3 + 1] = bytes[p + 8];
            mesh.normals[i * 3 + 2] = (byte) -bytes[p + 7];
            mesh.colours[i * 4] = bytes[p + 10];
            mesh.colours[i * 4 + 1] = bytes[p + 11];
            mesh.colours[i * 4 + 2] = bytes[p + 12];
            mesh.colours[i * 4 + 3] = (byte) ((bytes[p + 9] & 0xff) + 16 * (bytes[p + 13] & 0xff));
        }
        mesh.indices = readU16(buf, 44 + 14 * count, indices);
        return mesh;
    }

    // ------------------------------------------------------------------ Stella

    public static final class StellaBatch extends SiteMesh {
        public String name;
        /** Raw int16 atlas UVs (repeatUV = uv / 256 in stella.js). */
        public short[] uv;
    }

    public static final class Stella {
        public float pivotX, pivotY, pivotZ;
        public StellaBatch[] batches;
        /** 128 x 1024 RG contact-shade / lamp-pool paving texture. */
        public byte[] paving;
    }

    public static Stella parseStella(byte[] bytes) throws IOException {
        ByteBuffer buf = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN);
        if (bytes.length < 20 || !"STL1".equals(new String(bytes, 0, 4, StandardCharsets.US_ASCII))) {
            throw new IOException("Invalid STL1");
        }
        int count = buf.getInt(4);
        if (count <= 0 || count > 1000) throw new IOException("Invalid STL1 batch count");
        Stella stella = new Stella();
        stella.pivotX = buf.getFloat(8);
        stella.pivotY = buf.getFloat(16);
        stella.pivotZ = -buf.getFloat(12);
        stella.batches = new StellaBatch[count];
        int pos = 20;
        for (int b = 0; b < count; b++) {
            if (pos + 16 > bytes.length) throw new IOException("Truncated STL1 batch");
            StellaBatch batch = new StellaBatch();
            batch.name = readAscii(bytes, pos, 8);
            int n = buf.getInt(pos + 8);
            int ni = buf.getInt(pos + 12);
            pos += 16;
            if (n <= 0 || ni <= 0 || pos + (long) n * 18 + (long) ni * 2 > bytes.length) {
                throw new IOException("Invalid STL1 batch sizes");
            }
            batch.positions = new float[n * 3];
            batch.normals = new byte[n * 3];
            batch.colours = new byte[n * 4];
            batch.uv = new short[n * 2];
            for (int i = 0; i < n; i++, pos += 18) {
                batch.positions[i * 3] = buf.getShort(pos) / 256f;
                batch.positions[i * 3 + 1] = buf.getShort(pos + 4) / 256f;
                batch.positions[i * 3 + 2] = -buf.getShort(pos + 2) / 256f;
                batch.normals[i * 3] = bytes[pos + 10];
                batch.normals[i * 3 + 1] = bytes[pos + 12];
                batch.normals[i * 3 + 2] = (byte) -bytes[pos + 11];
                batch.uv[i * 2] = buf.getShort(pos + 6);
                batch.uv[i * 2 + 1] = buf.getShort(pos + 8);
                batch.colours[i * 4] = bytes[pos + 14];
                batch.colours[i * 4 + 1] = bytes[pos + 15];
                batch.colours[i * 4 + 2] = bytes[pos + 16];
                batch.colours[i * 4 + 3] = bytes[pos + 13];
            }
            batch.indices = readU16(buf, pos, ni);
            pos += ni * 2;
            stella.batches[b] = batch;
        }
        int pavingBytes = 128 * 1024 * 2;
        if (pos + pavingBytes <= bytes.length) {
            stella.paving = new byte[pavingBytes];
            System.arraycopy(bytes, pos, stella.paving, 0, pavingBytes);
        }
        return stella;
    }

    // -------------------------------------------------------------------- Forte

    public static final class Forte extends SiteMesh {
        public float siteX, siteY, siteAngle;
        public int totalIndices;
        /** Raw profile bytes (xyz normal /127, w finish code). */
        public byte[] profile;
        /** Raw finish bytes: rgb pigment, packed day/evening/visibility bits. */
        public byte[] finish;
        /** Per-vertex atlas course (int16 pairs, metric * uvScale). */
        public short[] course;
        /** LOD tier per vertex: 0 near, 1 mid, 2 far. */
        public byte[] tier;
        public int nearCount, midCount, fullCount;
        /** Clock-hand dial centre and atlas scale from the FOR1 header. */
        public float dialX, dialY, uvScale;
    }

    public static Forte parseForte(byte[] raw) throws IOException {
        byte[] bytes = maybeGunzip(raw);
        ByteBuffer buf = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN);
        if (bytes.length < 8 || buf.getInt(0) != 0x31524f46) throw new IOException("Invalid FOR1");
        int size = buf.getInt(4);
        if (size <= 0 || 8 + size > bytes.length) throw new IOException("Invalid FOR1 header size");
        String json = new String(bytes, 8, size, StandardCharsets.UTF_8);
        int count = jsonInt(json, "count");
        int[] indexCounts = jsonIntArray(json, "indexCounts");
        double positionUnits = jsonDouble(json, "positionUnits");
        double[] site = jsonDoubleArray(json, "site");
        if (count <= 0 || indexCounts.length < 3 || site.length < 3 || positionUnits <= 0) {
            throw new IOException("Invalid FOR1 header fields");
        }
        int offset = 8 + size;
        long need = (long) count * 3 * 2 + (long) count * 4 + (long) count * 4
                + (long) count * 2 * 2 + (long) indexCounts[2] * 2;
        if (offset + need != bytes.length) throw new IOException("Invalid FOR1 stream length");

        Forte forte = new Forte();
        forte.siteX = (float) site[0];
        forte.siteY = (float) site[1];
        forte.siteAngle = (float) site[2];
        double[] dial = jsonDoubleArray(json, "dial");
        forte.dialX = (float) dial[0];
        forte.dialY = (float) dial[1];
        forte.uvScale = (float) (1.0 / jsonDouble(json, "uvUnits"));
        forte.positions = new float[count * 3];
        for (int i = 0; i < count * 3; i++) {
            forte.positions[i] = (float) (buf.getShort(offset + i * 2) / positionUnits);
        }
        offset += count * 3 * 2;
        forte.profile = new byte[count * 4];
        forte.normals = new byte[count * 3];
        System.arraycopy(bytes, offset, forte.profile, 0, count * 4);
        for (int i = 0; i < count; i++) {
            forte.normals[i * 3] = forte.profile[i * 4];
            forte.normals[i * 3 + 1] = forte.profile[i * 4 + 1];
            forte.normals[i * 3 + 2] = forte.profile[i * 4 + 2];
        }
        offset += count * 4;
        forte.finish = new byte[count * 4];
        forte.colours = new byte[count * 4];
        System.arraycopy(bytes, offset, forte.finish, 0, count * 4);
        System.arraycopy(bytes, offset, forte.colours, 0, count * 4);
        offset += count * 4;
        forte.course = new short[count * 2];
        for (int i = 0; i < count * 2; i++) forte.course[i] = buf.getShort(offset + i * 2);
        offset += count * 2 * 2;
        forte.totalIndices = indexCounts[2];
        forte.nearCount = indexCounts[0];
        forte.midCount = indexCounts[1];
        forte.fullCount = indexCounts[2];
        forte.indices = readU16(buf, offset, forte.totalIndices);
        // Tier from the index prefixes (forte.js: mid range → 1, full → 2).
        forte.tier = new byte[count];
        for (int i = indexCounts[0]; i < forte.indices.length; i++) {
            int v = forte.indices[i];
            if (v < 0 || v >= count) throw new IOException("Invalid FOR1 index");
            forte.tier[v] = (byte) (i < indexCounts[1] ? 1 : 2);
        }
        return forte;
    }

    // ------------------------------------------------------------------ helpers

    /** forte.bin ships gzipped (first byte 0x1f); the others are raw. */
    public static byte[] maybeGunzip(byte[] bytes) throws IOException {
        if ((bytes[0] & 0xff) != 0x1f) return bytes;
        try (java.io.ByteArrayInputStream in = new java.io.ByteArrayInputStream(bytes);
             java.util.zip.GZIPInputStream gz = new java.util.zip.GZIPInputStream(in)) {
            return gz.readAllBytes();
        }
    }

    private static String readAscii(byte[] bytes, int offset, int length) {
        int end = offset;
        while (end < offset + length && bytes[end] != 0) end++;
        return new String(bytes, offset, end - offset, StandardCharsets.US_ASCII);
    }

    private static int[] readU16(ByteBuffer buf, int offset, int count) {
        int[] indices = new int[count];
        for (int i = 0; i < count; i++) indices[i] = buf.getShort(offset + i * 2) & 0xffff;
        return indices;
    }

    private static int jsonInt(String json, String key) throws IOException {
        Matcher m = Pattern.compile("\"" + key + "\"\\s*:\\s*(-?\\d+)").matcher(json);
        if (!m.find()) throw new IOException("Missing FOR1 field " + key);
        return Integer.parseInt(m.group(1));
    }

    private static double jsonDouble(String json, String key) throws IOException {
        Matcher m = Pattern.compile("\"" + key + "\"\\s*:\\s*(-?[\\d.eE+-]+)").matcher(json);
        if (!m.find()) throw new IOException("Missing FOR1 field " + key);
        return Double.parseDouble(m.group(1));
    }

    private static int[] jsonIntArray(String json, String key) throws IOException {
        String inner = jsonArray(json, key);
        String[] parts = inner.split(",");
        int[] out = new int[parts.length];
        for (int i = 0; i < parts.length; i++) out[i] = Integer.parseInt(parts[i].trim());
        return out;
    }

    private static double[] jsonDoubleArray(String json, String key) throws IOException {
        String inner = jsonArray(json, key);
        String[] parts = inner.split(",");
        double[] out = new double[parts.length];
        for (int i = 0; i < parts.length; i++) out[i] = Double.parseDouble(parts[i].trim());
        return out;
    }

    private static String jsonArray(String json, String key) throws IOException {
        Matcher m = Pattern.compile("\"" + key + "\"\\s*:\\s*\\[([^\\]]+)\\]").matcher(json);
        if (!m.find()) throw new IOException("Missing FOR1 array " + key);
        return m.group(1);
    }
}
