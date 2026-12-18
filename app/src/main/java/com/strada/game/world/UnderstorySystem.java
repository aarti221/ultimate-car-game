package com.strada.game.world;

import android.content.res.AssetManager;
import android.util.Log;

import com.strada.game.graphics.LightingSystem;
import com.strada.game.graphics.Mat4;
import com.strada.game.graphics.Mesh;
import com.strada.game.graphics.ShaderCommon;
import com.strada.game.graphics.ShaderProgram;
import com.strada.game.graphics.TextureManager;

import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.Map;

/**
 * Sottobosco — woodland understory (sottobosco.js + underplant.js): the
 * same three Blender specimens (Felce fern, Rovo bramble, Epilobio
 * willowherb) planted by a faithful port of the survey-side
 * {@code underplant()} for the 80 m chunk at the player and its
 * neighbours, drawn as GPU instances (max 116 per species, the original
 * cap) with the original wind-bend vertex shader, range fade toward the
 * tuft root, and two-sided blade lighting.
 *
 * <p>Ported: SOT1 specimens, placement seeds/order (mulberry32 streams
 * identical to the original), clearing rules, creek strand following,
 * transplant grounding, after-cane rosettes, sign sight-lane pockets
 * (rebuilt against this port's sign sites), instance packing (range end,
 * phase, warm/cool multipliers in the spare matrix row), wind + bloom
 * vertex shading, ribbed/teethed blade fragment shading.
 *
 * <p>Simplified: the soil-contact darkening needs the worker-generated
 * soil tiles (W23 streaming), so groundContact is dropped; ground
 * placement uses the analytic {@code terrainHeight} every call instead
 * of the survey triangle sampler; the ivy (ivy.bin host rigs) and
 * branchlet sprigs (rami.bin sockets on detailed trees) of W16 are not
 * ported — see FEATURE_PARITY.
 */
public final class UnderstorySystem {
    private static final String TAG = "StradaUnderstory";
    private static final double FALL = 4114;
    private static final double[] DISTANCE = {22.6, 29.3, 24.5};
    private static final int MAXIMUM = 116;
    private static final double[] CROWNS = {.884, .919, .505};
    private static final double[] TIPS = {.811, .96, 1.121};
    private static final int[] SITES = {38, 42, 45};
    private static final int POCKET_OFFSET = 128;

    private Mesh[] meshes;
    private ShaderProgram program;
    private TextureManager textures;
    private int fieldsTexture;
    private boolean ready;

    /** Shadow camera set by WorldManager each frame, like VillageSystem. */
    public float[] shadowVP;
    public boolean shadowEnabled;

    private final Map<Integer, ChunkPlants> chunkCache = new HashMap<>();
    private final float[][] staging = new float[3][MAXIMUM * 16];
    private final int[] counts = new int[3];
    private int lastChunk = Integer.MIN_VALUE;
    private double lastEyeX, lastEyeZ;
    private boolean hasEye;

    /** Sign sight-lane pockets, rebuilt from this port's sign sites. */
    private float[][] pockets;

    private static final class ChunkPlants {
        int[] species;
        float[] flat; // 16 floats per plant, survey order
        int count;
    }

    // ------------------------------------------------------------------ init

    public void init(AssetManager assets) {
        dispose();
        try {
            SottoboscoData.Specimen[] specimens =
                    SottoboscoData.parse(read(assets, "models/sottobosco.bin"));
            meshes = new Mesh[specimens.length];
            for (int s = 0; s < specimens.length; s++) {
                meshes[s] = build(specimens[s]);
                meshes[s].attachInstances(MAXIMUM, 4);
            }
            program = new ShaderProgram(VERT, ShaderCommon.HEAD + FRAG);
            textures = new TextureManager(assets);
            fieldsTexture = textures.load("textures/fields.png");
            pockets = buildPockets();
            ready = true;
        } catch (IOException | RuntimeException e) {
            Log.e(TAG, "Understory survey unavailable", e);
            ready = false;
        }
    }

    private static byte[] read(AssetManager assets, String path) throws IOException {
        try (InputStream in = assets.open(path)) {
            return in.readAllBytes();
        }
    }

    /** position(3) + normal(3) + rib(2) + tissue(4) interleaved. */
    private static Mesh build(SottoboscoData.Specimen sp) {
        int n = sp.vertexCount();
        float[] v = new float[n * 12];
        for (int i = 0; i < n; i++) {
            int o = i * 12;
            v[o] = sp.positions[i * 3];
            v[o + 1] = sp.positions[i * 3 + 1];
            v[o + 2] = sp.positions[i * 3 + 2];
            v[o + 3] = sp.normals[i * 3];
            v[o + 4] = sp.normals[i * 3 + 1];
            v[o + 5] = sp.normals[i * 3 + 2];
            v[o + 6] = sp.rib[i * 2];
            v[o + 7] = sp.rib[i * 2 + 1];
            v[o + 8] = sp.tissue[i * 4];
            v[o + 9] = sp.tissue[i * 4 + 1];
            v[o + 10] = sp.tissue[i * 4 + 2];
            v[o + 11] = sp.tissue[i * 4 + 3];
        }
        return new Mesh(v, sp.indices, new int[]{0, 1, 2, 3}, new int[]{3, 3, 2, 4});
    }

    public void dispose() {
        if (meshes != null) {
            for (Mesh m : meshes) if (m != null) m.dispose();
            meshes = null;
        }
        try {
            if (program != null) program.dispose();
        } catch (RuntimeException ignored) { }
        program = null;
        try {
            if (textures != null) textures.dispose();
        } catch (RuntimeException ignored) { }
        textures = null;
        fieldsTexture = 0;
        chunkCache.clear();
        lastChunk = Integer.MIN_VALUE;
        hasEye = false;
        ready = false;
    }

    // ------------------------------------------------------------------ draw

    /**
     * Opaque two-sided blades for the chunks around {@code focusD}.
     * {@code playerPos} is the car position on the road axis (used for the
     * range fade and the behind/around instance culling, as in the
     * original's playerPos uniform).
     */
    public void draw(float[] viewProjection, float[] eye, float[] playerPos,
                     LightingSystem light, double focusD, float clock, float damp) {
        if (!ready || meshes == null) return;
        updateInstances(focusD, playerPos);
        program.use();
        program.setMatrix4("uMVP", viewProjection);
        program.setVec3("uPlayerPos", playerPos[0], playerPos[1], playerPos[2]);
        program.setFloat("uClock", clock);
        program.setFloat("uDamp", damp);
        program.setVec3("uLightDir", light.sunDir[0], light.sunDir[1], light.sunDir[2]);
        program.setVec3("uSunColor", light.sunColor[0], light.sunColor[1], light.sunColor[2]);
        program.setVec3("uAmbient", light.ambient[0], light.ambient[1], light.ambient[2]);
        program.setVec3("uFogColor", light.fogColor[0], light.fogColor[1], light.fogColor[2]);
        program.setVec3("uEye", eye[0], eye[1], eye[2]);
        program.setFloat("uFogStart", light.fogStart);
        program.setFloat("uFogEnd", light.fogEnd);
        if (shadowVP != null) {
            program.setMatrix4("uLightVP", shadowVP);
            program.setInt("uShadowMap", 2);
            program.setFloat("uShadowEnabled", shadowEnabled ? 1f : 0f);
        } else {
            program.setFloat("uShadowEnabled", 0f);
        }
        program.setInt("uFields", 0);
        android.opengl.GLES30.glActiveTexture(android.opengl.GLES30.GL_TEXTURE0);
        android.opengl.GLES30.glBindTexture(android.opengl.GLES30.GL_TEXTURE_2D, fieldsTexture);
        for (int s = 0; s < 3; s++) {
            if (counts[s] > 0) meshes[s].drawInstanced(counts[s]);
        }
        android.opengl.GLES30.glBindTexture(android.opengl.GLES30.GL_TEXTURE_2D, 0);
    }

    /** Rebuilds the three instance buffers when the chunk or eye moves. */
    private void updateInstances(double focusD, float[] playerPos) {
        int center = (int) Math.floor(focusD / Route.CHUNK);
        double dxEye = playerPos[0] - lastEyeX, dzEye = playerPos[2] - lastEyeZ;
        boolean moved = hasEye && dxEye * dxEye + dzEye * dzEye > 8.41;
        if (center == lastChunk && hasEye && !moved) return;
        lastChunk = center;
        lastEyeX = playerPos[0];
        lastEyeZ = playerPos[2];
        hasEye = true;

        counts[0] = counts[1] = counts[2] = 0;
        double a = Route.heading(focusD), fx = Math.sin(a), fz = -Math.cos(a);
        double eyeX = playerPos[0], eyeZ = playerPos[2];
        for (int ci = center - 1; ci <= center + 1; ci++) {
            ChunkPlants cp = chunkPlants(ci);
            if (cp == null) continue;
            for (int pi = 0; pi < cp.count; pi++) {
                int id = cp.species[pi];
                int base = pi * 16;
                double dx = cp.flat[base + 12] - eyeX;
                double dz = cp.flat[base + 14] - eyeZ;
                if (dx * fx + dz * fz < -12.75) continue;
                double seed = cp.flat[base + 3];
                double end = DISTANCE[id] + (seed - .5) * 3.2;
                double range = end + 2.92;
                if (dx * dx + dz * dz > range * range) continue;
                if (counts[id] >= MAXIMUM) continue;
                double rank = cp.flat[base + 12] * .621 + cp.flat[base + 14] * .421;
                double weight = Route.clamp((1 - (rank - Math.floor(rank)) * .38 - .423) * 8, 0, 1);
                if (weight < .019) continue;
                float[] dst = staging[id];
                int p = counts[id] * 16;
                for (int j = 0; j < 12; j++) dst[p + j] = (float) (cp.flat[base + j] * weight);
                dst[p + 12] = cp.flat[base + 12];
                dst[p + 13] = cp.flat[base + 13];
                dst[p + 14] = cp.flat[base + 14];
                dst[p + 3] = (float) end;
                dst[p + 7] = (float) seed;
                dst[p + 11] = cp.flat[base + 11];
                dst[p + 15] = cp.flat[base + 15];
                counts[id]++;
            }
        }
        // Evict chunks that have left the window (regeneration is seeded).
        chunkCache.keySet().removeIf(k -> Math.abs(k - center) > 2);
        for (int s = 0; s < 3; s++) {
            meshes[s].uploadInstances(staging[s], counts[s]);
        }
    }

    private ChunkPlants chunkPlants(int index) {
        ChunkPlants cp = chunkCache.get(index);
        if (cp != null) return cp;
        if (index < 0 || index * Route.CHUNK >= Route.LENGTH) return null;
        cp = generateChunk(index);
        chunkCache.put(index, cp);
        return cp;
    }

    // ------------------------------------------------- placement (underplant)

    private static double[] ground(double d, double l) {
        double[] out = new double[3];
        Route.groundPoint(d, l, 0, out);
        return out;
    }

    private static boolean clearing(double d, double s) {
        if (Route.ranges(d, Route.BRIDGES, 26) != null
                || Route.ranges(d, Route.TUNNELS, 8) != null
                || Route.ranges(d, Route.TOWNS, 7) != null) return true;
        if (s < 0) {
            return d > 8657 && d < 8890 || d > 17058 && d < 17224
                    || d > 18204 && d < 18265 || d > 23878 && d < 24135;
        }
        return d > 18161 && d < 18216 || d > 17264 && d < 17294
                || d > 23944 && d < 24021;
    }

    private static boolean cascadeClearing(double d, double l, double pad) {
        return l > 7.23 && l < 21.8 + pad && d > FALL - 8.5 - pad && d < FALL + 10.1 + pad;
    }

    /** Waterline crossing: bank height at the creek's true water line. */
    private static double strand(double d, double rise) {
        double width = Route.creekWidth(d), level = Route.creekHead(d) + rise;
        double low = width - 1.72, high = width + 1.06;
        for (int i = 0; i < 6; i++) {
            double mid = .5 * (low + high);
            if (ground(d, mid)[1] < level) low = mid;
            else high = mid;
        }
        return high;
    }

    private ChunkPlants generateChunk(int index) {
        ArrayList<Integer> speciesList = new ArrayList<>();
        ArrayList<Float> flatList = new ArrayList<>();
        double first = index * Route.CHUNK;
        for (int si = 0; si < 2; si++) {
            double s = si == 0 ? -1 : 1;
            for (int species = 0; species < 3; species++) {
                boolean fern = species == 0, cane = species == 1;
                int n = SITES[species];
                Route.Rand rng = Route.random((index * 101 + (si == 0 ? -5 : 5) + species) * 63971 + 58791);
                for (int i = 0; i < n; i++) {
                    double d = first + Route.CHUNK * (i + .04 + .92 * rng.next()) / n;
                    if (clearing(d, s)) continue;
                    double wood = Route.blend(d, Route.FORESTS, 67);
                    double river = s > 0 ? Route.creekExtent(d) : 0;
                    double high = Route.smooth(16540, 16860, d) * (1 - Route.smooth(18176, 18420, d));
                    double thicket = Route.noise(d * .129, s * 31.14 + species * 1.323);
                    double lake = s < 0 ? 1 - wood : 0;
                    double lush = (fern ? .694 : cane ? .858 : .948) + wood * .318 + thicket * .38;
                    if (rng.next() > lush * (1 - high * .942)
                            * (1 - lake * (cane ? .81 : fern ? .453 : .063))) continue;
                    double patch = Route.noise(d * .078, s * 114.5);
                    double t = rng.next(), reach = rng.next();
                    int site = index * n + i;
                    double width, height, a;
                    if (cane) {
                        a = s > 0 ? 5.419 + reach * (1.274 + wood * 4.146)
                                : 6.095 + reach * (2.627 + wood * 4.519);
                        if (river > .14) a = Route.creekWidth(d) + .131 + reach * 2.649;
                        double rise = .842 + .22 * thicket + .592 * wood + .107 * patch
                                + (s > 0 ? .126 * (1 - wood) : 0);
                        width = rise * (.826 + .479 * t);
                        height = rise * (.623 + .62 * rng.next());
                        if (river > .14) height *= .847;
                    } else if (fern) {
                        a = 5.273 + reach * reach * (2.448 + wood * 1.903);
                        width = (.668 + .749 * t) * (1 + .173 * wood + .195 * thicket);
                        height = width * (.669 + .46 * rng.next());
                        if (river > .48) {
                            if (site % 5 == 0 || site % 5 == 3) {
                                a = 5.172 + reach * .739;
                            } else {
                                a = strand(d, .118 + .337 * reach + .261 * Math.max(0, thicket));
                                width = 1.008 + .562 * t;
                                height = .777 + .521 * t;
                            }
                        } else if (river > .14) {
                            a = reach < .42 ? 5.172 + reach * 1.76
                                    : Route.creekWidth(d) - .29 + (reach - .42) * 2.19;
                        }
                    } else {
                        a = 5.026 + reach * reach * (.861 + .872 * wood);
                        width = (.513 + .73 * t) * (1 + .181 * patch);
                        height = (.376 + .621 * rng.next()) * (1 - .142 * lake + .09 * thicket);
                        if (river > .14) {
                            height *= 1.198;
                            if (river <= .48) {
                                a = reach < .748 ? 5.093 + .964 * reach
                                        : Route.creekWidth(d) - .188 + (reach - .748) * 3.897;
                            } else if (site % 4 == 0) {
                                a = strand(d, .088 + .449 * reach);
                                height = .641 + .503 * t;
                            } else {
                                a = 5.093 + .723 * reach;
                            }
                        }
                    }
                    double l = s * a;
                    if (cascadeClearing(d, l, 1.74) || Route.drift(d, l) > .057) continue;
                    double tilt = (rng.next() - .5) * .164;
                    double roll = (rng.next() - .5) * .147;
                    double lean = (Math.abs(tilt) + Math.abs(roll)) * TIPS[species] * height;
                    width = Math.min(width, (a - 4.654 - lean - .048) / CROWNS[species]);
                    if (width < .24) continue;
                    double[] p = ground(d, l);
                    if (p[1] < .269 || river > .35 && p[1] < Route.creekHead(d) - .115) continue;
                    double lateral = width * CROWNS[species];
                    double radius = lateral + lean + .059;
                    if (signPocket(d, l, 1.33 * radius, radius) > .001) {
                        double level = p[1] - Route.altitude(d) - l * Route.bank(d);
                        double space = .884 - level - lateral * (Math.abs(tilt) + Math.abs(roll));
                        if (space < .284) continue;
                        height = Math.min(height, space / TIPS[species]);
                    }
                    boolean wet = river > .48 && l > 7.23;
                    double season = fern || cane ? rng.next()
                            : Route.clamp(.54 * patch + .265 * rng.next() + .329
                                    - (wet ? 0 : .25 * wood), 0, 1);
                    double weight = .826 + .343 * rng.next() + .124 * thicket;
                    double warmth = .873 + .254 * rng.next() + .112 * patch;
                    transplant(speciesList, flatList, d, l, p, species, width, height,
                            weight, warmth, tilt, roll, season, rng, wet);
                    if (cane && wet) {
                        rosette(speciesList, flatList, site, d, l, thicket, patch);
                    }
                }
            }
        }
        ChunkPlants cp = new ChunkPlants();
        cp.count = speciesList.size();
        cp.species = new int[cp.count];
        for (int i = 0; i < cp.count; i++) cp.species[i] = speciesList.get(i);
        cp.flat = new float[flatList.size()];
        for (int i = 0; i < flatList.size(); i++) cp.flat[i] = flatList.get(i);
        return cp;
    }

    private void transplant(ArrayList<Integer> speciesList, ArrayList<Float> flatList,
                            double d, double l, double[] p, int species,
                            double width, double height, double weight, double warmth,
                            double tilt, double roll, double season,
                            Route.Rand rng, boolean wet) {
        double depth = width * (.761 + .237 * rng.next());
        double rot = rng.next() * Route.TAU;
        if (wet) {
            double yaw = rot + Route.heading(d), lean = .093 + .088 * season;
            tilt -= Math.sin(yaw) * lean;
            roll += Math.cos(yaw) * lean;
            weight *= 1.117;
        }
        double root = (species == 0 ? .033 : .069) * width + (wet ? .041 : .024) * height;
        double floor = Math.min(
                Math.min(ground(d, l - root)[1], ground(d, l + root)[1]),
                Math.min(ground(d - root, l)[1], ground(d + root, l)[1]));
        p[1] = Math.min(p[1] - .019 * height, floor + .039 * height);
        put(speciesList, flatList, species, p, width, height, depth, rot,
                weight, warmth, tilt, roll, season);
    }

    private void rosette(ArrayList<Integer> speciesList, ArrayList<Float> flatList,
                         int site, double d, double l, double thicket, double patch) {
        Route.Rand rng = Route.random(site * 7919 + 11361);
        if (rng.next() > .634 + .176 * thicket) return;
        d += (rng.next() - .5) * .608;
        l -= .113 + .249 * rng.next();
        if (l < 7.7 || cascadeClearing(d, l, 1.74) || signPocket(d, l, 1.91, 1.45) > 0) return;
        double[] p = ground(d, l);
        if (p[1] < Route.creekHead(d) - .065) return;
        boolean fern = rng.next() < .721;
        double w = (fern ? .833 : .652) + .469 * rng.next();
        double h = (fern ? .833 : .614) + .382 * rng.next();
        double stage = fern ? rng.next()
                : Route.clamp(.51 * patch + .271 * rng.next() + .348, 0, 1);
        transplant(speciesList, flatList, d, l, p, fern ? 0 : 2, w, h,
                .855 + .265 * rng.next(), .896 + .188 * rng.next(),
                (rng.next() - .5) * .144, (rng.next() - .5) * .17, stage, rng, true);
    }

    /** Survey put(): YXZ euler (rot, tilt, roll) + scale at p, spare row repurposed. */
    private static void put(ArrayList<Integer> speciesList, ArrayList<Float> flatList,
                            int species, double[] p,
                            double width, double height, double depth, double rot,
                            double bri, double tint, double tilt, double roll, double attr) {
        float[] m = Mat4.identity();
        Mat4.translate(m, (float) p[0], (float) p[1], (float) p[2]);
        Mat4.rotateY(m, (float) rot);
        Mat4.rotateX(m, (float) tilt);
        Mat4.rotateZ(m, (float) roll);
        Mat4.scale(m, (float) width, (float) height, (float) depth);
        m[3] = (float) attr;
        m[11] = (float) (bri * tint);
        m[15] = (float) (bri * (1.025 - tint * .025));
        speciesList.add(species);
        for (float f : m) flatList.add(f);
    }

    // ------------------------------------------------------------- sign pockets

    private float signPocket(double d, double l, double forward, double radius) {
        if (pockets == null) return 0;
        float[] row = pockets[l > 0 ? 1 : 0];
        int lo = Math.max(0, POCKET_OFFSET + (int) Math.floor(d - forward));
        int hi = Math.min(row.length - 1, POCKET_OFFSET + (int) Math.ceil(d + forward));
        float best = 0;
        for (int i = lo; i <= hi; i++) if (row[i] > best) best = row[i];
        return best != 0 ? (float) Math.max(0, best + radius - Math.abs(l)) : 0;
    }

    /** Sight-line pockets for this port's SignSystem sites (see class notes). */
    private static float[][] buildPockets() {
        int size = (int) Route.LENGTH + POCKET_OFFSET * 2;
        float[][] rows = {new float[size], new float[size]};
        int sign = 0;
        for (Route.Section section : Route.SECTIONS) {
            if (section.start > 0) addPocketSite(rows, section.start + 15, sign++);
        }
        for (double[] town : Route.TOWNS) {
            addPocketSite(rows, town[0] - 12, sign++);
            addPocketSite(rows, town[1] + 12, sign++);
        }
        return rows;
    }

    private static void addPocketSite(float[][] rows, double d, int index) {
        if (d < 5 || d > Route.LENGTH - 5) return;
        double side = (index % 2 == 0) ? 1 : -1;
        double x = side * 5.4, half = 1.0;
        double yaw = Route.heading(d);
        float[] row = rows[side > 0 ? 1 : 0];
        double[] p = Route.roadPoint(d, x, 0);
        p[0] += side * half * Math.cos(yaw);
        p[2] += side * half * Math.sin(yaw);
        for (double span : new double[]{18, 30, 46}) {
            double[] eye = Route.roadPoint(d - span, 1.48, 0);
            double vx = p[0] - eye[0], vz = p[2] - eye[2];
            for (int dd = (int) (d - span); dd <= d + 1; dd++) {
                int ri = POCKET_OFFSET + dd;
                if (ri < 0 || ri >= row.length) continue;
                double a = Route.heading(dd), cx = Math.cos(a), cz = Math.sin(a);
                double[] r = Route.roadPoint(dd, 0, 0);
                double ex = eye[0] - r[0], ez = eye[2] - r[2];
                double denom = vx * cz - vz * cx;
                if (denom == 0) continue;
                double t = Route.clamp((ez * cx - ex * cz) / denom, 0, 1);
                double gap = (cx * (ex + vx * t) + cz * (ez + vz * t)) * side;
                if (gap > 3.64) row[ri] = Math.max(row[ri], (float) (gap + .28));
            }
        }
        double clearance = half + .204;
        for (int dd = (int) d - 1; dd <= d + 1; dd++) {
            int ri = POCKET_OFFSET + dd;
            if (ri < 0 || ri >= row.length) continue;
            row[ri] = Math.max(row[ri], (float) (Math.abs(x) + clearance));
        }
    }

    // ---------------------------------------------------------------- shaders

    private static final String VERT = """
            #version 300 es
            layout(location=0) in vec3 aPos;
            layout(location=1) in vec3 aNormal;
            layout(location=2) in vec2 aRib;
            layout(location=3) in vec4 aTissue;
            layout(location=4) in mat4 iMatrix;
            uniform mat4 uMVP;
            uniform vec3 uPlayerPos;
            uniform float uClock;
            out vec3 vP;
            out vec3 vN;
            out vec3 vInk;
            out vec3 vBlade;
            void main(){
              vec3 root=iMatrix[3].xyz;
              float end=iMatrix[0].w;
              float d=distance(root.xz,uPlayerPos.xz);
              float open=1.-smoothstep(.626*end,end,d);
              vP=root;
              vN=vec3(0.,1.,0.);
              vInk=vec3(0.);
              vBlade=vec3(aRib,0.);
              if(open<.009){
                gl_Position=vec4(3.,3.,3.,1.);
                return;
              }
              mat3 m=mat3(iMatrix);
              vec3 q=m*aPos;
              float phase=iMatrix[1].w;
              float stem=clamp(aPos.y*1.024,0.,1.);
              float flex=stem*stem;
              float gust=sin(dot(root.xz,vec2(.651,.159))+uClock*1.35);
              gust+=.5*sin(root.z*.13-uClock*2.83);
              float tip=sin(.725+phase*6.28+uClock*3.247+dot(q,vec3(3.13,1.77,-2.16)));
              float bend=flex*(.0181*gust+.0089*tip);
              q.x+=bend;
              q.z+=.476*bend;
              q.y+=.0058*tip*stem;
              vec3 delta=q*open;
              vP=root+delta;
              vec3 norm=aNormal/vec3(dot(m[0],m[0]),dot(m[1],m[1]),dot(m[2],m[2]));
              vN=normalize(m*norm);
              vN.y-=dot(vN.xz,vec2(1.,.476))*bend*1.8;
              float kind=floor(.5+255.*aTissue.a);
              float green=iMatrix[3].w,red=iMatrix[2].w;
              vec3 tint=vec3(red,green,1.18*green-.18*red);
              vec3 ink=aTissue.rgb*tint;
              if(kind>4.5){
                vec3 bud=mix(vec3(.333,.403,.108),vec3(.536,.474,.206),min(1.,phase*1.864));
                float bloom=smoothstep(.344,.653,phase+(.951-aPos.y)*.531);
                vec3 petal=mix(vec3(.963,.606,.816),vec3(.985,.941,.839),smoothstep(.791,.914,phase));
                if(kind>5.5)petal=vec3(.967,.857,.432);
                ink=aTissue.rgb*mix(bud,petal,bloom)*(.31*red+.69*green);
              }
              ink*=.413+.667*smoothstep(-.012,.692,aPos.y);
              vInk=ink;
              vBlade=vec3(aRib,kind);
              gl_Position=uMVP*vec4(vP,1.);
            }
            """;

    // Ported from sottobosco.js fragment (common renamed to this renderer's
    // uniforms); the soil-map groundContact term is dropped (see class notes).
    private static final String FRAG = """
            uniform sampler2D uFields;
            uniform float uDamp;
            in vec3 vP;
            in vec3 vN;
            in vec3 vInk;
            in vec3 vBlade;
            out vec4 fragColor;
            float sunShaft(vec3 v){float k=max(0.,dot(v,uLightDir));return k*k*k*k;}
            void main(){
              vec3 v=safeNorm(uEye-vP);
              vec3 n=safeNorm(vN);
              float side=dot(n,v);
              side*=inversesqrt(side*side+.012);
              float facing=dot(n,uLightDir)*side;
              float front=max(0.,facing);
              float back=max(0.,-facing);
              float sheer=sunShaft(-v);
              float light=surfaceLight(vP,vec3(0.,.768,0.)+n*.21);
              float x=abs(vBlade.x);
              float y=clamp(vBlade.y,0.,1.);
              float leaf=step(1.5,vBlade.z)*(1.-step(4.5,vBlade.z));
              float stem=1.-step(1.5,vBlade.z);
              float fw=max(.024,fwidth(vBlade.x));
              float mid=sat(.5+(.043-x)/fw)*min(1.,.091/fw);
              float pitch=6.7*y-.85*x;
              float lateral=1.-smoothstep(.027,.121,abs(fract(pitch)-.5));
              lateral*=1.-smoothstep(.111,.46,fwidth(pitch));
              float ribv=leaf*(.237*mid+.117*lateral*(1.-x));
              float cells=texture(uFields,vec2(vP.x+.572*vP.y,vP.z+.756*vP.y)*.711).a;
              float teeth=1.-smoothstep(.19,.85,11.*fwidth(y));
              if(vBlade.z>2.5&&vBlade.z<3.5){
                float cycle=fract(y*11.);
                float tooth=min(1.,min(cycle/.74,(1.-cycle)/.26));
                float arc=min(3.43*y,sqrt(4.*y*(1.-y))*(.826-.135*y));
                float edge=arc*(.941+.118*(tooth-.5)*teeth);
                if(x>edge)discard;
                ribv+=sat(.5+(.033-(edge-x))/fw)*min(.179,.017/fw);
              }
              vec3 c=vInk*(.934+.138*cells+ribv);
              vec3 sky=uAmbient*(.937+.17*n.y*side+.017*light);
              float diffuse=.169+.668*front+.082*abs(n.y);
              float thin=(.312+.58*sheer)*back*(1.-stem*.772);
              float gloss=pow(abs(dot(n,safeNorm(uLightDir+v))),39.);
              c*=sky+uSunColor*light*(diffuse+thin*vec3(1.19,1.04,.69));
              c+=vec3(.017,.021,.012)*leaf*(1.-light)*(.58+.42*abs(n.y));
              c+=uSunColor*(.056+.242*uDamp)*light*gloss*front*leaf;
              c+=uSunColor*vec3(.024,.022,.005)*light*sheer*back*leaf;
              fragColor=vec4(aerial(c,vP),1.);
            }
            """;
}
