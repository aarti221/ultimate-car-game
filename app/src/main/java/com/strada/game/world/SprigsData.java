package com.strada.game.world;

import java.io.IOException;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/**
 * Pure-Java parser for the branchlet archive ({@code sprigs.js archive()},
 * {@code models/rami.bin}, big-endian magic RAM1) and the
 * {@code shootsOn()} socket extractor over the five detailed tree
 * specimens of pass.bin.
 *
 * <p>RAM1 holds two meshes (broad-leaved Acero and needle Abete). Each
 * vertex stride is 16 bytes: position Int16x3/16000, normal Int8x3
 * normalised, vein Int8x2 normalised (the second vein is negated for
 * the fir so one material can tell the blade kinds apart), pigment
 * Uint8x4 normalised, one pad byte; then Uint16 indices.
 *
 * <p>shootsOn reproduces the original spray-card walk exactly: card
 * origins sit between the first two spine vertices, the tip between the
 * last two, every third socket is skipped, the local light-facing frame
 * is built from the card tangent/axis and a hashed droop/basis twist,
 * sockets are sorted by visibility priority and the warmest
 * {@code 57/57/57/71/33} per tree id are kept.
 */
public final class SprigsData {
    private SprigsData() {}

    public static final class MeshData {
        /** Interleaved pos3 normal3 vein2 pigment4 (12 floats per vertex). */
        public float[] vertices;
        public int[] indices;
        public int vertexCount() { return vertices.length / 12; }
    }

    public static final class Socket {
        public float[] root = new float[3];
        /** Column-major local matrix (basis x/y/z scaled, translation = root). */
        public float[] local = new float[16];
        public float priority;
        public float phase;
    }

    // ------------------------------------------------------------- rami.bin

    public static MeshData[] parse(byte[] bytes) throws IOException {
        if (bytes == null || bytes.length < 4) throw new IOException("Empty branch archive");
        if (bytes[0] != 'R' || bytes[1] != 'A' || bytes[2] != 'M' || bytes[3] != '1') {
            throw new IOException("Invalid branch archive");
        }
        int pos = 4;
        MeshData[] out = new MeshData[2];
        for (int m = 0; m < 2; m++) {
            boolean broad = m == 0;
            if (pos + 4 > bytes.length) throw new IOException("Truncated branch mesh");
            int n = u16(bytes, pos);
            int tris = u16(bytes, pos + 2);
            pos += 4;
            if (n <= 0 || tris <= 0 || pos + (long) n * 16 + (long) tris * 6 > bytes.length) {
                throw new IOException("Invalid branch mesh size");
            }
            MeshData md = new MeshData();
            md.vertices = new float[n * 12];
            md.indices = new int[tris * 3];
            for (int i = 0; i < n; i++) {
                int base = pos + i * 16;
                int o = i * 12;
                for (int j = 0; j < 3; j++) {
                    md.vertices[o + j] = s16(bytes, base + j * 2) / 16000f;
                    md.vertices[o + 3 + j] = norm8(bytes[base + 6 + j]);
                }
                md.vertices[o + 6] = norm8(bytes[base + 9]);
                int second = bytes[base + 10] * (broad ? 1 : -1);
                md.vertices[o + 7] = norm8((byte) second);
                for (int j = 0; j < 4; j++) {
                    md.vertices[o + 8 + j] = (bytes[base + 11 + j] & 0xff) / 255f;
                }
            }
            pos += n * 16;
            for (int j = 0; j < tris * 3; j++) {
                int idx = u16(bytes, pos + j * 2);
                if (idx >= n) throw new IOException("Branch index out of range");
                md.indices[j] = idx;
            }
            pos += tris * 6;
            out[m] = md;
        }
        if (pos != bytes.length) throw new IOException("Unexpected branch data");
        return out;
    }

    private static int u16(byte[] b, int off) {
        return (b[off] & 0xff) | ((b[off + 1] & 0xff) << 8);
    }

    private static int s16(byte[] b, int off) {
        return (short) ((b[off] & 0xff) | ((b[off + 1] & 0xff) << 8));
    }

    private static float norm8(byte v) {
        float f = v / 127f;
        return Math.max(-1f, Math.min(1f, f));
    }

    // ------------------------------------------------------------ shootsOn

    public static Socket[] shootsOn(PassData.Geo g, int id) throws IOException {
        float[] pos = g.positions;
        float[] info = g.info;
        int n = g.vertexCount();
        List<Socket> sockets = new ArrayList<>();
        int k = 0;
        for (int i = 0; i < n; i++) {
            if (info[i * 4] < 1.9f) continue;
            int size = info[(i + 2) * 4 + 3] > .64f ? 4 : 6;
            int source = i;
            if (i + size - 1 >= n) throw new IOException("Incomplete tip");
            if (info[i * 4 + 3] > .001f || info[(i + size - 1) * 4 + 3] < .64f) {
                throw new IOException("Incomplete tip");
            }
            i += size - 1;
            if (info[i * 4 + 3] < .9f) continue;
            double[] root = mid(pos, source, source + 1);
            double[] tip = mid(pos, i - 1, i);
            double[] axis = {tip[0] - root[0], tip[1] - root[1], tip[2] - root[2]};
            double L = length(axis);
            int socketN = k++;
            if (L < .66 || root[1] > 11.8 || socketN % 3 == 0) continue;
            double rand = ((socketN * 3127 + id * 197) % 157) / 157.0;
            // Fork out of the flat plane. A drooping shoot should show even when
            // its parent's broad side is nearly parallel to the line of sight.
            double[] tangent = normalize(new double[]{
                    pos[i * 3] - pos[(i - 1) * 3],
                    pos[i * 3 + 1] - pos[(i - 1) * 3 + 1],
                    pos[i * 3 + 2] - pos[(i - 1) * 3 + 2]});
            axis = normalize(axis);
            double[] out = normalize(cross(tangent, axis));
            double sign = rand > .5 ? 1 : -1;
            out[0] *= sign;
            out[1] *= sign;
            out[2] *= sign;
            double scaleOut = -.714 - .52 * rand;
            double[] z = {
                    -axis[0] + out[0] * scaleOut,
                    -axis[1] + out[1] * scaleOut + .21 + .53 * rand,
                    -axis[2] + out[2] * scaleOut};
            z = normalize(z);
            double[] x = {z[2], 0, -z[0]}; // cross((0,1,0), z)
            if (x[0] * x[0] + x[1] * x[1] + x[2] * x[2] < .0001) {
                x[0] = 1; x[1] = 0; x[2] = 0;
            }
            x = normalize(x);
            x = rotateAroundAxis(x, z, rand * 1.52 - .76);
            double[] y = normalize(cross(z, x));
            double scale = Math.min(1.169, .461 * L + .357) * (.91 + .214 * rand);
            Socket s = new Socket();
            s.root[0] = (float) root[0];
            s.root[1] = (float) root[1];
            s.root[2] = (float) root[2];
            s.local[0] = (float) (x[0] * scale);
            s.local[1] = (float) (x[1] * scale);
            s.local[2] = (float) (x[2] * scale);
            s.local[3] = 0;
            s.local[4] = (float) (y[0] * scale);
            s.local[5] = (float) (y[1] * scale);
            s.local[6] = (float) (y[2] * scale);
            s.local[7] = 0;
            s.local[8] = (float) (z[0] * scale);
            s.local[9] = (float) (z[1] * scale);
            s.local[10] = (float) (z[2] * scale);
            s.local[11] = 0;
            s.local[12] = s.root[0];
            s.local[13] = s.root[1];
            s.local[14] = s.root[2];
            s.local[15] = 1;
            double radius = Math.hypot(root[0], root[2]);
            s.priority = (float) (.31 * root[1] + 4.14 * rand - .81 * radius);
            s.phase = (float) (rand * 6.28);
            sockets.add(s);
        }
        sockets.sort(Comparator.comparingDouble(s -> s.priority));
        int limit = id == 4 ? 33 : id == 3 ? 71 : 57;
        int count = Math.min(limit, sockets.size());
        Socket[] out = new Socket[count];
        for (int i = 0; i < count; i++) out[i] = sockets.get(i);
        return out;
    }

    private static double[] mid(float[] pos, int a, int b) {
        return new double[]{
                (pos[a * 3] + pos[b * 3]) * .5,
                (pos[a * 3 + 1] + pos[b * 3 + 1]) * .5,
                (pos[a * 3 + 2] + pos[b * 3 + 2]) * .5};
    }

    private static double length(double[] v) {
        return Math.sqrt(v[0] * v[0] + v[1] * v[1] + v[2] * v[2]);
    }

    private static double[] normalize(double[] v) {
        double len = length(v);
        if (len < 1e-12) return new double[]{0, 0, 1};
        return new double[]{v[0] / len, v[1] / len, v[2] / len};
    }

    private static double[] cross(double[] a, double[] b) {
        return new double[]{
                a[1] * b[2] - a[2] * b[1],
                a[2] * b[0] - a[0] * b[2],
                a[0] * b[1] - a[1] * b[0]};
    }

    /** three.js Vector3.applyAxisAngle (Rodrigues) with unit axis. */
    private static double[] rotateAroundAxis(double[] v, double[] axis, double angle) {
        double c = Math.cos(angle), s = Math.sin(angle);
        double[] cr = cross(axis, v);
        double dot = axis[0] * v[0] + axis[1] * v[1] + axis[2] * v[2];
        double t = 1 - c;
        return new double[]{
                v[0] * c + cr[0] * s + axis[0] * dot * t,
                v[1] * c + cr[1] * s + axis[1] * dot * t,
                v[2] * c + cr[2] * s + axis[2] * dot * t};
    }
}
