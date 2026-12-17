package com.strada.game.world;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Pure-Java parsers for the waterfall (cascata.js, 'CASC' header: two
 * interleaved groups of position/normal/flow) and the cable car
 * (funivia.js, 'AQL1' gzipped header + planar float streams). Both follow
 * the original loaders exactly, including Blender axis handling where the
 * original applies it.
 */
public final class MotionData {
    private MotionData() {}

    // --------------------------------------------------------------- Cascata

    public static final class Group {
        public float[] positions;
        public float[] normals;
        public float[] flow;    // 4 floats: ribbon params for the water shader
        public int[] indices;

        public int vertexCount() { return positions.length / 3; }
    }

    public static final class Cascata {
        public Group rock;   // 'Strata and moss'
        public Group veils;  // 'Falling water' (transparent curtain)
    }

    public static Cascata parseCascata(byte[] bytes) throws IOException {
        ByteBuffer buf = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN);
        if (bytes.length < 4 || buf.getInt(0) != 0x31534143) throw new IOException("Invalid CASC");
        Cascata out = new Cascata();
        int pos = 4;
        for (int g = 0; g < 2; g++) {
            if (pos + 8 > bytes.length) throw new IOException("Truncated CASC group");
            int n = buf.getInt(pos);
            int ni = buf.getInt(pos + 4);
            pos += 8;
            long need = (long) n * 40 + (long) ni * 2;
            if (n <= 0 || ni <= 0 || pos + need > bytes.length) throw new IOException("Invalid CASC group sizes");
            Group group = new Group();
            group.positions = new float[n * 3];
            group.normals = new float[n * 3];
            group.flow = new float[n * 4];
            for (int i = 0; i < n; i++) {
                int p = pos + i * 40;
                for (int c = 0; c < 3; c++) group.positions[i * 3 + c] = buf.getFloat(p + c * 4);
                for (int c = 0; c < 3; c++) group.normals[i * 3 + c] = buf.getFloat(p + 12 + c * 4);
                for (int c = 0; c < 4; c++) group.flow[i * 4 + c] = buf.getFloat(p + 24 + c * 4);
            }
            pos += n * 40;
            group.indices = new int[ni];
            for (int i = 0; i < ni; i++) group.indices[i] = buf.getShort(pos + i * 2) & 0xffff;
            pos += ni * 2;
            if (g == 0) out.rock = group; else out.veils = group;
        }
        if (pos != bytes.length) throw new IOException("Incomplete CASC archive");
        return out;
    }

    // --------------------------------------------------------------- Funivia

    public static final class Block {
        public String name;
        public float[] positions;
        public byte[] coat;    // int8 x4 per vertex
        public byte[] tint;    // uint8 x4 per vertex
        public int[] indices;
        public int far, medium, full;

        public int vertexCount() { return positions.length / 3; }
    }

    public static final class Funivia {
        public double origin, yaw, radius, stationSpeed, speed, runout, phase;
        public int cabins, samples;
        public float[] path;                 // samples x 4 (distance, t, h, grip)
        public double[][] supports;          // {t, h, r}
        public int[][] colours;              // 8 liveries x rgb
        public Block[] blocks;               // rope, pylons, summit, valley, car.*
    }

    public static Funivia parseFunivia(byte[] raw) throws IOException {
        byte[] bytes = SiteData.maybeGunzip(raw);
        ByteBuffer buf = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN);
        if (bytes.length < 8 || buf.getInt(0) != 0x314c5141) throw new IOException("Invalid AQL1");
        int size = buf.getInt(4);
        if (size <= 0 || 8 + size > bytes.length) throw new IOException("Invalid AQL1 header size");
        String json = new String(bytes, 8, size, StandardCharsets.UTF_8);

        Funivia out = new Funivia();
        out.origin = jsonDouble(json, "origin");
        out.yaw = jsonDouble(json, "yaw");
        out.radius = jsonDouble(json, "radius");
        out.stationSpeed = jsonDouble(json, "stationSpeed");
        out.speed = jsonDouble(json, "speed");
        out.runout = jsonDouble(json, "runout");
        out.phase = jsonDouble(json, "phase");
        out.cabins = (int) jsonDouble(json, "cabins");
        out.samples = (int) jsonDouble(json, "samples");
        out.supports = jsonSupports(json);
        out.colours = jsonColours(json);

        int pos = 8 + size;
        out.path = new float[out.samples * 4];
        if (pos + (long) out.path.length * 4 > bytes.length) throw new IOException("Truncated AQL1 path");
        for (int i = 0; i < out.path.length; i++) out.path[i] = buf.getFloat(pos + i * 4);
        pos += out.path.length * 4;

        Matcher m = Pattern.compile("\\{[^{}]*\"name\"[^{}]*\\}").matcher(json);
        java.util.List<Block> blocks = new java.util.ArrayList<>();
        while (m.find()) {
            String bj = m.group();
            Block b = new Block();
            b.name = jsonString(bj, "name");
            b.far = (int) jsonDouble(bj, "far");
            b.medium = (int) jsonDouble(bj, "medium");
            b.full = (int) jsonDouble(bj, "full");
            int n = (int) jsonDouble(bj, "count");
            long need = (long) n * 12 + (long) n * 4 + (long) n * 4 + (long) b.full * 2;
            if (n <= 0 || pos + need > bytes.length) throw new IOException("Invalid AQL1 block " + b.name);
            b.positions = new float[n * 3];
            for (int i = 0; i < n * 3; i++) b.positions[i] = buf.getFloat(pos + i * 4);
            pos += n * 12;
            b.coat = new byte[n * 4];
            for (int i = 0; i < n * 4; i++) b.coat[i] = bytes[pos + i];
            pos += n * 4;
            b.tint = new byte[n * 4];
            for (int i = 0; i < n * 4; i++) b.tint[i] = bytes[pos + i];
            pos += n * 4;
            b.indices = new int[b.full];
            for (int i = 0; i < b.full; i++) b.indices[i] = buf.getShort(pos + i * 2) & 0xffff;
            pos += b.full * 2;
            if (pos % 4 != 0) pos += 2;
            blocks.add(b);
        }
        if (pos != bytes.length) throw new IOException("Invalid AQL1 stream length");
        out.blocks = blocks.toArray(new Block[0]);
        return out;
    }

    // ---------------------------------------------------------------- helpers

    private static double[][] jsonSupports(String json) throws IOException {
        Matcher m = Pattern.compile("\"supports\"\\s*:\\s*\\[([^\\]]*)\\]").matcher(json);
        if (!m.find()) throw new IOException("Missing AQL1 supports");
        Matcher e = Pattern.compile("\\{[^}]*\\}").matcher(m.group(1));
        java.util.List<double[]> list = new java.util.ArrayList<>();
        while (e.find()) {
            String s = e.group();
            list.add(new double[]{jsonDouble(s, "t"), jsonDouble(s, "h"), jsonDouble(s, "r")});
        }
        if (list.isEmpty()) throw new IOException("Empty AQL1 supports");
        return list.toArray(new double[0][]);
    }

    private static int[][] jsonColours(String json) throws IOException {
        Matcher m = Pattern.compile(
                "\"colours\"\\s*:\\s*(\\[\\s*\\[[^\\]]*\\](?:\\s*,\\s*\\[[^\\]]*\\])*\\s*\\])")
                .matcher(json);
        if (!m.find()) throw new IOException("Missing AQL1 colours");
        Matcher e = Pattern.compile("\\[\\s*(\\d+)\\s*,\\s*(\\d+)\\s*,\\s*(\\d+)\\s*\\]").matcher(m.group(1));
        java.util.List<int[]> list = new java.util.ArrayList<>();
        while (e.find()) {
            list.add(new int[]{Integer.parseInt(e.group(1)), Integer.parseInt(e.group(2)),
                    Integer.parseInt(e.group(3))});
        }
        if (list.isEmpty()) throw new IOException("Empty AQL1 colours");
        return list.toArray(new int[0][]);
    }

    private static String jsonString(String json, String key) throws IOException {
        Matcher m = Pattern.compile("\"" + key + "\"\\s*:\\s*\"([^\"]*)\"").matcher(json);
        if (!m.find()) throw new IOException("Missing field " + key);
        return m.group(1);
    }

    private static double jsonDouble(String json, String key) throws IOException {
        Matcher m = Pattern.compile("\"" + key + "\"\\s*:\\s*(-?[\\d.eE+-]+)").matcher(json);
        if (!m.find()) throw new IOException("Missing field " + key);
        return Double.parseDouble(m.group(1));
    }
}
