package com.strada.game.world;

import android.content.res.AssetManager;
import android.util.Log;

import com.strada.game.graphics.IvyShader;
import com.strada.game.graphics.LightingSystem;
import com.strada.game.graphics.Mesh;
import com.strada.game.graphics.ShaderProgram;

import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.Map;

/**
 * Passo ivy and saxifrage ({@code ivy.js}): the 8-copy {@code ivy.bin}
 * stream drawn as one dynamic-index mesh. Rock hosts 5–8 are taken from
 * the live {@link RockSystem} lists (Rock A–D, species 0–3); each host is
 * fitted once per position from its real affine matrix and 11 support
 * parts (outcrop aspect, season/wood retreat, road clear-edge test,
 * terrain burial of centre and root, sun exposure, weighted lobe/tuft
 * selection), then up to 8 simultaneously visible hosts per shape share
 * the 32-slot rig uniform with per-rock gain, phase, tone and reach.
 *
 * <p>Ported faithfully: hidden coast/retreat window 14960–19860 m,
 * density clamp .7–1, distance/cone culling, cache keyed on quantised
 * x/z/id with the original seed hash, index assembly capped at 17000
 * triangles, two-sided blade/vein/grass fragment shading.
 * Substitutions (documented in FEATURE_PARITY W16): host transforms come
 * from RockSystem's dedicated per-chunk seed (positions differ from the
 * original shared worker stream); terrainHeight and the exact survey
 * cuts from VergeGround replace the meshed triangle sampler in
 * pocketHeight; the linear fog aerial() replaces exponential fogTint;
 * reflection pass not drawn. No shadow casting (original layer 7, non
 * caster in the main sun pass).
 */
public final class IvySystem {
    private static final String TAG = "StradaIvy";
    private static final int HOSTS = IvyData.HOSTS;
    private static final int COPIES = IvyData.COPIES;
    private static final int MAX_TRIANGLES = 17000;

    private static final class Frame {
        double d, l, ax, az;
    }

    private static final class Rock {
        int seed, id, mask, index;
        double gain, reach, distance;
        long seen;
        final Frame frame = new Frame();
        final Frame test = new Frame();
    }

    private static final class Active {
        Rock rock;
        int index;
        double distance;
    }

    private IvyData data;
    private Mesh mesh;
    private ShaderProgram program;
    private boolean ready;

    /** Shadow camera + availability, set by WorldManager each frame. */
    public float[] shadowVP;
    public boolean shadowEnabled;
    /** Fidelity density (nature.density in the original, 0..1). */
    public float density = 1f;

    private final float[] rigs = new float[HOSTS * COPIES * 16];
    private final int[] dynamicIndices = new int[MAX_TRIANGLES * 3];
    private final int[] used = new int[HOSTS];
    private final Map<Long, Rock> cache = new HashMap<>();
    private final ArrayList<Active> active = new ArrayList<>();

    private int drawCount;
    private long cycle;
    private long previousSurvey = Long.MIN_VALUE;
    private boolean previousOrbit;
    private float previousDensity = -1f;
    private boolean hasPreviousEye;
    private final float[] previousEye = new float[3];

    // ------------------------------------------------------------------ init

    public void init(AssetManager assets) {
        dispose();
        try {
            byte[] raw;
            try (InputStream in = assets.open("models/ivy.bin")) {
                raw = in.readAllBytes();
            }
            data = IvyData.parse(raw);
            int n = data.vertexCount;
            int total = n * COPIES;
            int[] hostOf = new int[n];
            java.util.Arrays.fill(hostOf, -1);
            for (int h = 0; h < HOSTS; h++) {
                IvyData.Host host = data.hosts[h];
                for (int v = host.first; v < host.first + host.count; v++) hostOf[v] = h;
            }
            // Interleaved: pos3 blade3 profile4 pigment4 anatomy2 rig1 = 17 floats.
            float[] vertices = new float[total * 17];
            for (int copy = 0; copy < COPIES; copy++) {
                for (int v = 0; v < n; v++) {
                    int dst = (copy * n + v) * 17;
                    int p = v * 3, q = v * 4, a = v * 2;
                    vertices[dst] = data.positions[p];
                    vertices[dst + 1] = data.positions[p + 1];
                    vertices[dst + 2] = data.positions[p + 2];
                    vertices[dst + 3] = data.blades[p];
                    vertices[dst + 4] = data.blades[p + 1];
                    vertices[dst + 5] = data.blades[p + 2];
                    vertices[dst + 6] = data.profiles[q];
                    vertices[dst + 7] = data.profiles[q + 1];
                    vertices[dst + 8] = data.profiles[q + 2];
                    vertices[dst + 9] = data.profiles[q + 3];
                    vertices[dst + 10] = data.pigments[q];
                    vertices[dst + 11] = data.pigments[q + 1];
                    vertices[dst + 12] = data.pigments[q + 2];
                    vertices[dst + 13] = data.pigments[q + 3];
                    vertices[dst + 14] = data.anatomy[a];
                    vertices[dst + 15] = data.anatomy[a + 1];
                    int h = hostOf[v];
                    vertices[dst + 16] = h >= 0 ? h * COPIES + copy : 0f;
                }
            }
            mesh = new Mesh(vertices, new int[]{0, 1, 2, 3, 4, 5},
                    new int[]{3, 3, 4, 4, 2, 1}, MAX_TRIANGLES * 3);
            program = new ShaderProgram(IvyShader.VERTEX, IvyShader.FRAGMENT);
            ready = true;
            Log.i(TAG, "Loaded ivy archive: " + n + " verts x" + COPIES + ", "
                    + data.indexCount + " indices, " + HOSTS * IvyData.PARTS + " support parts");
        } catch (IOException | RuntimeException e) {
            Log.e(TAG, "Ivy growth unavailable", e);
            ready = false;
        }
    }

    public void dispose() {
        if (mesh != null) {
            try { mesh.dispose(); } catch (RuntimeException ignored) { }
        }
        mesh = null;
        if (program != null) {
            try { program.dispose(); } catch (RuntimeException ignored) { }
        }
        program = null;
        data = null;
        cache.clear();
        active.clear();
        drawCount = 0;
        previousSurvey = Long.MIN_VALUE;
        hasPreviousEye = false;
        ready = false;
    }

    // ------------------------------------------------------------------ draw

    public void draw(float[] viewProjection, float[] eye, LightingSystem light, double focusD,
                     float clock, float rain, float damp, boolean orbit, RockSystem rocks) {
        if (!ready || program == null || mesh == null) return;
        rocks.refreshHosts(focusD);
        update(focusD, eye, light.sunDir, orbit, rocks);
        if (drawCount <= 0) return;
        program.use();
        program.setMatrix4("uMVP", viewProjection);
        program.setMatrix4Array("uIvyRigs[0]", rigs, HOSTS * COPIES);
        program.setVec2("uIvyUnits", 1f / data.anchor, 1f / data.offset);
        program.setVec3("uEye", eye[0], eye[1], eye[2]);
        program.setFloat("uClock", clock);
        program.setFloat("uRain", rain);
        program.setFloat("uDamp", damp);
        program.setVec3("uLightDir", light.sunDir[0], light.sunDir[1], light.sunDir[2]);
        program.setVec3("uSunColor", light.sunColor[0], light.sunColor[1], light.sunColor[2]);
        program.setVec3("uAmbient", light.ambient[0], light.ambient[1], light.ambient[2]);
        program.setVec3("uFogColor", light.fogColor[0], light.fogColor[1], light.fogColor[2]);
        program.setFloat("uFogStart", light.fogStart);
        program.setFloat("uFogEnd", light.fogEnd);
        if (shadowVP != null) {
            program.setMatrix4("uLightVP", shadowVP);
            program.setInt("uShadowMap", 2);
            program.setFloat("uShadowEnabled", shadowEnabled ? 1f : 0f);
        } else {
            program.setFloat("uShadowEnabled", 0f);
        }
        mesh.drawRange(0, drawCount);
    }

    // ----------------------------------------------------------------- update

    private void update(double d, float[] eye, float[] sun, boolean orbit, RockSystem rocks) {
        float density = Math.min(1f, Math.max(.7f, this.density));
        if (d > 14960 && d < 19860) {
            drawCount = 0;
            previousSurvey = Long.MIN_VALUE;
            cache.clear();
            return;
        }
        boolean around = orbit;
        if (previousSurvey == rocks.revision() && previousOrbit == around
                && density == previousDensity && hasPreviousEye
                && dist2(previousEye, eye) < 2.689) {
            return;
        }
        System.arraycopy(eye, 0, previousEye, 0, 3);
        hasPreviousEye = true;
        previousSurvey = rocks.revision();
        previousOrbit = around;
        previousDensity = density;
        cycle++;
        active.clear();
        double a = Route.heading(d), fx = Math.sin(a), fz = -Math.cos(a);
        for (int id = 0; id < HOSTS; id++) {
            IvyData.Host host = data.hosts[id];
            int count = rocks.hostCount(id);
            float[] m = rocks.hostMatrices(id);
            if (m == null) continue;
            for (int j = 0; j < count; j++) {
                int i = j * 16;
                double x = m[i + 12], y = m[i + 13], z = m[i + 14];
                double dx = x - eye[0], dy = y - eye[1], dz = z - eye[2];
                double r2 = dx * dx + dy * dy + dz * dz;
                if (r2 > 835) continue;
                double ahead = dx * fx + dz * fz;
                if (!around && (ahead < -.31
                        || Math.abs(dx * fz - dz * fx) > Math.max(0, ahead) * 1.681 + 5.73)) {
                    continue;
                }
                long key = Math.round(z * 64) * 2097152L + Math.round(x * 64) * 4L + id;
                Rock rock = cache.get(key);
                if (rock == null) {
                    int seed = ((int) Math.round(z * 128)) * 0x6ab7f51d
                            ^ ((int) Math.round(x * 128)) * 0x25ae912b ^ id;
                    rock = new Rock();
                    rock.seed = seed;
                    rock.id = id;
                    rock.mask = 0;
                    project(x, z, d, rock.frame);
                    rock.mask = fit(rock, host, m, i, sun);
                    cache.put(key, rock);
                }
                rock.seen = cycle;
                if (rock.mask == 0 || r2 > Math.pow(rock.reach * density + 1.903, 2)) continue;
                rock.distance = r2;
                rock.index = j;
                Active candidate = new Active();
                candidate.rock = rock;
                candidate.index = j;
                candidate.distance = r2;
                active.add(candidate);
            }
        }
        cache.entrySet().removeIf(e -> e.getValue().seen != cycle);

        // One static copy for each simultaneously visible host of a given
        // shape. Empty patches require no indices or extra draw calls.
        java.util.Arrays.fill(used, 0);
        active.sort((p, q) -> Double.compare(p.distance, q.distance));
        int size = 0;
        for (Active entry : active) {
            Rock rock = entry.rock;
            int id = rock.id;
            int copy = used[id];
            if (copy >= COPIES) continue;
            int at = (id * COPIES + copy) * 16;
            float[] m = rocks.hostMatrices(id);
            float[] colors = rocks.hostColors(id);
            int i = rock.index * 16;
            System.arraycopy(m, i, rigs, at, 16);
            // Nature uses the usual affine top three rows. The fourth row,
            // absent from the position multiplication, carries plant variation.
            rigs[at + 3] = (float) rock.gain;
            rigs[at + 7] = (float) (sample(rock.seed, 24) * 6.2831853);
            rigs[at + 11] = (float) ((.971 + .206 * sample(rock.seed, 25))
                    * colors[rock.index * 3 + 1]);
            rigs[at + 15] = (float) (rock.reach * density);
            for (IvyData.Part part : data.hosts[id].parts) {
                if ((rock.mask & (1 << part.type)) == 0) continue;
                int[] ids = part.draw[copy];
                if (size + ids.length > dynamicIndices.length) continue;
                System.arraycopy(ids, 0, dynamicIndices, size, ids.length);
                size += ids.length;
            }
            used[id]++;
        }
        drawCount = size;
        if (size > 0) mesh.updateIndices(dynamicIndices, size);
    }

    private static float dist2(float[] a, float[] b) {
        float dx = a[0] - b[0], dy = a[1] - b[1], dz = a[2] - b[2];
        return dx * dx + dy * dy + dz * dz;
    }

    // ------------------------------------------------------------- maths port

    private static double sample(int seed, int id) {
        int h = seed ^ ((id + 17) * 0x85157af5);
        h = (h ^ (h >>> 16)) * 0x7feb352d;
        h = (h ^ (h >>> 15)) * 0x846ca68b;
        long out = (h ^ (h >>> 16)) & 0xffffffffL;
        return out / 4294967296.0;
    }

    private static double season(double d, double wood) {
        double temperate = 1 - Route.smooth(13810, 14910, d) + Route.smooth(19910, 20590, d);
        double banks = d < 3990 ? .797 : d < 8280 ? .692 : d < 14000 ? .697 : .451;
        return temperate * Math.min(.937, banks + .238 * wood);
    }

    /**
     * Restore the host's chainage/offset heading from its world position:
     * 4 fixed-point roadPoint/heading iterations rounded to 1/32 m.
     * Returns the road centre for the final chainage in {@code centreOut}.
     */
    private static void project(double x, double z, double seed, Frame frame) {
        double d = seed;
        for (int i = 0; i < 4; i++) {
            double[] c = Route.roadPoint(d, 0, 0);
            double a = Route.heading(d);
            double ax = Math.cos(a), az = Math.sin(a);
            d += (x - c[0]) * az - (z - c[2]) * ax;
        }
        d = Math.round(d * 32) / 32.0;
        double[] c = Route.roadPoint(d, 0, 0);
        double a = Route.heading(d);
        frame.ax = Math.cos(a);
        frame.az = Math.sin(a);
        frame.d = d;
        frame.l = (x - c[0]) * frame.ax + (z - c[2]) * frame.az;
    }

    /** A patch's support box includes full blade extension at the largest scale. */
    private static boolean clearEdge(IvyData.Part part, float[] m, int i, Frame frame, double side) {
        float[] b = part.bounds;
        double l = frame.l * side;
        for (int j = 0; j < 3; j++) {
            double dx = m[i + j * 4], dz = m[i + j * 4 + 2];
            double axis = side * (dx * frame.ax + dz * frame.az);
            l += axis * (axis >= 0 ? b[j] : b[j + 3]);
        }
        return l > 4.862;
    }

    /** Both actual terrain triangles beside the road (verge cuts interpolation). */
    static double pocketHeight(double d, double l) {
        double[] cuts = VergeGround.CUTS;
        double s = l > 0 ? 1 : l < 0 ? -1 : 0;
        double a = Math.abs(l), d0 = Math.floor(d * .5) * 2;
        int i = 0;
        while (i < cuts.length - 2 && cuts[i + 1] < a) i++;
        int j = s > 0 ? i : i + 1, k = j + (int) s;
        double v = (a - cuts[j]) / (cuts[k] - cuts[j]), w = (d - d0) * .5;
        double b = Route.terrainHeight(d0, s * cuts[k]);
        double e = Route.terrainHeight(d0 + 2, s * cuts[j]);
        if (v + w < 1) {
            return Route.terrainHeight(d0, s * cuts[j]) * (1 - v - w) + b * v + e * w;
        }
        return Route.terrainHeight(d0 + 2, s * cuts[k]) * (v + w - 1) + b * (1 - w) + e * (1 - v);
    }

    private static int fit(Rock rock, IvyData.Host host, float[] m, int i, float[] sun) {
        Frame f = rock.frame, t = rock.test;
        int seed = rock.seed;
        double side = Math.signum(f.l);
        double wood = Route.blend(f.d, Route.FORESTS, 76);
        double lush = season(f.d, wood);
        if (lush < .001 || sample(seed, 1) > lush) return 0;
        double h2 = sq(m[i + 4]) + sq(m[i + 5]) + sq(m[i + 6]);
        double w2 = sq(m[i]) + sq(m[i + 1]) + sq(m[i + 2]);
        double d2 = sq(m[i + 8]) + sq(m[i + 9]) + sq(m[i + 10]);
        if (h2 < .24 || w2 < .144) return 0;
        boolean tall = h2 > 6.36 && w2 > 4.;
        boolean big = tall || h2 > 2.;
        double radius = Math.sqrt(Math.max(w2, Math.max(h2, d2)));
        rock.gain = Math.min(1.21, Math.max(.45, 3.051 / radius));
        rock.reach = (big ? 23.971 : 21.11) + 1.823 * sample(seed, 2);
        double x = m[i + 12], y = m[i + 13], z = m[i + 14];
        int first = -1, second = -1, grass = -1;
        double score = -1, next = -1, tuft = -1;
        for (IvyData.Part part : host.parts) {
            int j = part.type;
            if (!clearEdge(part, m, i, f, side)) continue;
            float[] a = part.support;
            double u = a[0] / w2, v = a[1] / h2, w = a[2] / d2;
            double nx = m[i] * u + m[i + 4] * v + m[i + 8] * w;
            double ny = m[i + 1] * u + m[i + 5] * v + m[i + 9] * w;
            double nz = m[i + 2] * u + m[i + 6] * v + m[i + 10] * w;
            double inv = 1 / Math.sqrt(nx * nx + ny * ny + nz * nz);
            double road = -side * (f.ax * nx + f.az * nz) * inv;
            double approach = (nz * f.ax - nx * f.az) * inv;
            double view = .817 * road + .598 * approach;
            if (view < .213) continue;
            double exposure = Math.max(0, (nx * sun[0] + ny * sun[1] + nz * sun[2]) * inv);
            float[] p = part.centre;
            double cx = x + m[i] * p[0] + m[i + 4] * p[1] + m[i + 8] * p[2];
            double cy = y + m[i + 1] * p[0] + m[i + 5] * p[1] + m[i + 9] * p[2];
            double cz = z + m[i + 2] * p[0] + m[i + 6] * p[1] + m[i + 10] * p[2];
            if (cy < .14) continue;
            project(cx, cz, f.d, t);
            if (cy < Route.terrainHeight(t.d, t.l) - .073) continue;
            // A neighbouring bank can bury an otherwise exposed crease. Check
            // the growth point as well as the centre of its trailing foliage.
            float[] r = part.root;
            double rx = x + m[i] * r[0] + m[i + 4] * r[1] + m[i + 8] * r[2];
            double ry = y + m[i + 1] * r[0] + m[i + 5] * r[1] + m[i + 9] * r[2];
            double rz = z + m[i + 2] * r[0] + m[i + 6] * r[1] + m[i + 10] * r[2];
            project(rx, rz, f.d, t);
            if (ry < pocketHeight(t.d, t.l) + .071) continue;
            double weight = .663 * sample(seed, j + 5) + .484 * view + .29 * exposure;
            if (j >= 6) {
                if (weight > tuft) {
                    tuft = weight;
                    grass = j;
                }
            } else if (weight > score) {
                next = score;
                second = first;
                score = weight;
                first = j;
            } else if (weight > next) {
                next = weight;
                second = j;
            }
        }
        int mask = 0;
        if (first >= 0 && (big || sample(seed, 21) < .434 + .082 * wood)) mask |= 1 << first;
        if (second >= 0 && sample(seed, 22) < (tall ? .329 : big ? .062 : .014) + .112 * wood) {
            mask |= 1 << second;
        }
        if (grass >= 0 && (mask == 0 || sample(seed, 23) < .377 + .129 * wood)) mask |= 1 << grass;
        return mask;
    }

    private static double sq(double x) { return x * x; }
}
