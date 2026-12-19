package com.strada.game.world;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Pure-Java parser for the Passo ivy/saxifrage archive
 * ({@code ivy.js archive()}, {@code models/ivy.bin}, gzipped IVY1): a
 * compact JSON header (anchor/offset units, 4 rock hosts x 11 support
 * parts with original index segments) followed by packed single-copy
 * vertex arrays (position Int16x3, blade Int16x3, profile Int8x4,
 * pigment Uint8x4, anatomy Int8x2) and a Uint16 index stream.
 *
 * <p>Keeps the raw normalised semantics of the original attributes:
 * pigment is 0..1 (uint8/255); position, blade, profile and anatomy stay
 * in their raw integer scales (the shader applies ivyUnits / .01).
 * Part centre/bounds are divided by anchor and support by 127, exactly
 * like the original archive() setup. For every part and every one of
 * the 8 simultaneous copy slots the expanded Uint32 index list into the
 * 8x vertex stream is precomputed ({@code draw[copy]}).
 */
public final class IvyData {
    public static final int COPIES = 8;
    public static final int HOSTS = 4;
    public static final int PARTS = 11;

    public static final class Part {
        public int type;
        public int first, count;
        public float[] root = new float[3];
        public float[] centre = new float[3];
        public float[] bounds = new float[6];
        public float[] support = new float[3];
        /** Expanded indices per copy slot into the COPIES-fold vertex stream. */
        public int[][] draw;
    }

    public static final class Host {
        public int id, first, count;
        public Part[] parts;
    }

    public int anchor, offset, vertexCount, indexCount;
    /** Raw Int16 position triples (single copy). */
    public float[] positions;
    /** Raw Int16 blade-offset triples. */
    public float[] blades;
    /** Raw Int8 profile quadruples (xyz normal, w = plant kind). */
    public float[] profiles;
    /** Normalised pigment quadruples (0..1). */
    public float[] pigments;
    /** Raw Int8 anatomy pairs (vein coordinates x100 in the shader). */
    public float[] anatomy;
    /** Original single-copy Uint16 index stream. */
    public int[] indices;
    public Host[] hosts;

    public static IvyData parse(byte[] raw) throws IOException {
        if (raw == null || raw.length < 8) throw new IOException("Empty ivy archive");
        byte[] bytes = SiteData.maybeGunzip(raw);
        ByteBuffer buf = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN);
        if (buf.getInt(0) != 0x31595649) throw new IOException("Unknown ivy archive");
        int size = buf.getInt(4);
        if (size <= 0 || 8L + size > bytes.length) throw new IOException("Invalid ivy header size");
        String json = new String(bytes, 8, size, StandardCharsets.UTF_8);
        @SuppressWarnings("unchecked")
        Map<String, Object> root = (Map<String, Object>) new Json(json).parse();

        IvyData d = new IvyData();
        d.anchor = intField(root, "anchor");
        d.offset = intField(root, "offset");
        d.vertexCount = intField(root, "vertices");
        d.indexCount = intField(root, "indices");
        int n = d.vertexCount;
        if (d.anchor <= 0 || d.offset <= 0 || n <= 0 || d.indexCount <= 0
                || n > 200_000 || d.indexCount > 400_000) {
            throw new IOException("Invalid ivy header fields");
        }
        int dataOffset = 8 + size;
        long need = (long) n * 22 + (long) d.indexCount * 2;
        if (dataOffset + need != bytes.length) throw new IOException("Incomplete ivy archive");

        int off = dataOffset;
        d.positions = new float[n * 3];
        for (int i = 0; i < n * 3; i++) d.positions[i] = buf.getShort(off + i * 2);
        off += n * 6;
        d.blades = new float[n * 3];
        for (int i = 0; i < n * 3; i++) d.blades[i] = buf.getShort(off + i * 2);
        off += n * 6;
        d.profiles = new float[n * 4];
        for (int i = 0; i < n * 4; i++) d.profiles[i] = bytes[off + i];
        off += n * 4;
        d.pigments = new float[n * 4];
        for (int i = 0; i < n * 4; i++) d.pigments[i] = (bytes[off + i] & 0xff) / 255f;
        off += n * 4;
        d.anatomy = new float[n * 2];
        for (int i = 0; i < n * 2; i++) d.anatomy[i] = bytes[off + i];
        off += n * 2;
        d.indices = new int[d.indexCount];
        for (int i = 0; i < d.indexCount; i++) {
            int v = buf.getShort(off + i * 2) & 0xffff;
            if (v >= n) throw new IOException("Ivy index out of range: " + v);
            d.indices[i] = v;
        }
        off += d.indexCount * 2;
        if (off != bytes.length) throw new IOException("Invalid ivy stream length");

        Object hostsObj = root.get("hosts");
        if (!(hostsObj instanceof List) || ((List<?>) hostsObj).size() != HOSTS) {
            throw new IOException("Invalid ivy host list");
        }
        List<?> hostList = (List<?>) hostsObj;
        d.hosts = new Host[HOSTS];
        for (int h = 0; h < HOSTS; h++) {
            Map<?, ?> hm = (Map<?, ?>) hostList.get(h);
            Host host = new Host();
            host.id = intField(hm, "id");
            host.first = intField(hm, "first");
            host.count = intField(hm, "count");
            if (host.id != 5 + h) throw new IOException("Unknown ivy support " + host.id);
            if (host.first < 0 || host.count <= 0 || host.first + host.count > n) {
                throw new IOException("Invalid ivy host range");
            }
            Object partsObj = hm.get("parts");
            if (!(partsObj instanceof List) || ((List<?>) partsObj).size() != PARTS) {
                throw new IOException("Invalid ivy parts count");
            }
            List<?> partList = (List<?>) partsObj;
            host.parts = new Part[PARTS];
            for (int p = 0; p < PARTS; p++) {
                Map<?, ?> pm = (Map<?, ?>) partList.get(p);
                Part part = new Part();
                part.type = intField(pm, "type");
                double[] seg = doubleArray(pm.get("indices"), 2, "indices");
                part.first = (int) seg[0];
                part.count = (int) seg[1];
                if (part.first < 0 || part.count <= 0
                        || part.first + part.count > d.indexCount) {
                    throw new IOException("Invalid ivy part index range");
                }
                part.root = floatArray(pm.get("root"), 3, 1.0, "root");
                part.centre = floatArray(pm.get("centre"), 3, 1.0 / d.anchor, "centre");
                part.bounds = floatArray(pm.get("bounds"), 6, 1.0 / d.anchor, "bounds");
                part.support = floatArray(pm.get("support"), 3, 1.0 / 127.0, "support");
                part.draw = new int[COPIES][part.count];
                for (int copy = 0; copy < COPIES; copy++) {
                    int base = copy * n;
                    for (int j = 0; j < part.count; j++) {
                        part.draw[copy][j] = base + d.indices[part.first + j];
                    }
                }
                host.parts[p] = part;
            }
            d.hosts[h] = host;
        }
        return d;
    }

    // ------------------------------------------------------------- helpers

    private static int intField(Map<?, ?> map, String key) throws IOException {
        Object v = map.get(key);
        if (!(v instanceof Number)) throw new IOException("Missing ivy field " + key);
        return ((Number) v).intValue();
    }

    private static double[] doubleArray(Object obj, int length, String name) throws IOException {
        if (!(obj instanceof List) || ((List<?>) obj).size() != length) {
            throw new IOException("Invalid ivy array " + name);
        }
        List<?> list = (List<?>) obj;
        double[] out = new double[length];
        for (int i = 0; i < length; i++) {
            Object v = list.get(i);
            if (!(v instanceof Number)) throw new IOException("Invalid ivy number in " + name);
            out[i] = ((Number) v).doubleValue();
        }
        return out;
    }

    private static float[] floatArray(Object obj, int length, double scale, String name)
            throws IOException {
        double[] d = doubleArray(obj, length, name);
        float[] out = new float[length];
        for (int i = 0; i < length; i++) out[i] = (float) (d[i] * scale);
        return out;
    }

    /** Minimal recursive-descent JSON reader for the ivy header. */
    private static final class Json {
        private final String s;
        private int i;

        Json(String s) { this.s = s; }

        Object parse() throws IOException {
            Object v = value();
            skip();
            if (i != s.length()) throw new IOException("Trailing ivy JSON");
            return v;
        }

        private void skip() {
            while (i < s.length() && Character.isWhitespace(s.charAt(i))) i++;
        }

        private Object value() throws IOException {
            skip();
            if (i >= s.length()) throw new IOException("Truncated ivy JSON");
            char c = s.charAt(i);
            if (c == '{') return object();
            if (c == '[') return array();
            if (c == '"') return string();
            if (c == '-' || (c >= '0' && c <= '9')) return number();
            if (s.startsWith("true", i)) { i += 4; return Boolean.TRUE; }
            if (s.startsWith("false", i)) { i += 5; return Boolean.FALSE; }
            if (s.startsWith("null", i)) { i += 4; return null; }
            throw new IOException("Bad ivy JSON at " + i);
        }

        private Map<String, Object> object() throws IOException {
            Map<String, Object> map = new LinkedHashMap<>();
            i++; // {
            skip();
            if (i < s.length() && s.charAt(i) == '}') { i++; return map; }
            while (true) {
                skip();
                if (i >= s.length() || s.charAt(i) != '"') throw new IOException("Expected ivy key");
                String key = string();
                skip();
                if (i >= s.length() || s.charAt(i) != ':') throw new IOException("Expected ivy ':'");
                i++;
                map.put(key, value());
                skip();
                if (i >= s.length()) throw new IOException("Truncated ivy object");
                char c = s.charAt(i++);
                if (c == '}') return map;
                if (c != ',') throw new IOException("Expected ivy ','");
            }
        }

        private List<Object> array() throws IOException {
            List<Object> list = new ArrayList<>();
            i++; // [
            skip();
            if (i < s.length() && s.charAt(i) == ']') { i++; return list; }
            while (true) {
                list.add(value());
                skip();
                if (i >= s.length()) throw new IOException("Truncated ivy array");
                char c = s.charAt(i++);
                if (c == ']') return list;
                if (c != ',') throw new IOException("Expected ivy ','");
            }
        }

        private String string() throws IOException {
            i++; // opening quote
            StringBuilder sb = new StringBuilder();
            while (i < s.length()) {
                char c = s.charAt(i++);
                if (c == '"') return sb.toString();
                if (c == '\\') {
                    if (i >= s.length()) throw new IOException("Bad ivy escape");
                    char e = s.charAt(i++);
                    switch (e) {
                        case 'n': sb.append('\n'); break;
                        case 't': sb.append('\t'); break;
                        case 'r': sb.append('\r'); break;
                        case 'b': sb.append('\b'); break;
                        case 'f': sb.append('\f'); break;
                        case 'u':
                            if (i + 4 > s.length()) throw new IOException("Bad ivy unicode escape");
                            sb.append((char) Integer.parseInt(s.substring(i, i + 4), 16));
                            i += 4;
                            break;
                        default: sb.append(e);
                    }
                } else {
                    sb.append(c);
                }
            }
            throw new IOException("Unterminated ivy string");
        }

        private Double number() throws IOException {
            int start = i;
            if (s.charAt(i) == '-') i++;
            while (i < s.length()) {
                char c = s.charAt(i);
                if ((c >= '0' && c <= '9') || c == '.' || c == 'e' || c == 'E'
                        || c == '+' || c == '-') i++;
                else break;
            }
            return Double.parseDouble(s.substring(start, i));
        }
    }
}
