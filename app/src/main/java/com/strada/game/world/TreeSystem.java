package com.strada.game.world;

import android.content.res.AssetManager;
import android.util.Log;

import com.strada.game.graphics.Frustum;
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
 * Road forest (nature.js + vegetation.js). Instance chunks are the
 * 80 m {@link Route#CHUNK} survey chunks; the instance window is
 * center±1 chunks for detailed specimens and center-2..center+10 for
 * poster cards (the original's ahead/forest/rear windows).
 *
 * The five detailed tree
 * specimens from pass.bin (Oak/Maple/Birch/Fir/Cypress) instanced near
 * the car, handing off to treeline poster cards (growth id 17) across
 * the valley, with the original wind sway, distance keep-dithering and
 * bark/spray/poster fragment branches (bark.png, botany.webp,
 * treeline.webp shipped in assets).
 *
 * <p>Placement follows the original scatter tree rules (forest bands,
 * town/tunnel/creek/porto/observatory/cable-car clearings, firstTrees,
 * the far belt) but with a dedicated per-chunk seed: the original
 * consumes one shared worker stream for rocks and plants too, so exact
 * tree positions differ while densities and rules match. Ground uses
 * the analytic terrainHeight instead of the survey triangle sampler.
 * Simplified vs the original: no crownMesh middle tier (detailed fades
 * straight to posters), no shadow/reflection passes for trees (they
 * receive the sun shadow map but cast none), soil-tile contact
 * darkening dropped, LOD ranges fixed at the Medium fidelity profile.
 */
public final class TreeSystem {
    private static final String TAG = "StradaTrees";
    private static final double[] SPEC_H = {17.37, 17.39, 20.26, 20.5, 14.92};
    private static final double[][] CROWN = {
            {17.37, 19.37}, {18.54, 19.09}, {16.42, 22.58}, {11.125, 22.224}, {3.957, 16.827}};
    private static final double LIMBS = 18.3, CROWN_MID = 37.8, CROWN_R = 64, FOREST = 754, REAR = 125;
    private static final int DET_MAX = 192, POST_MAX = 8192;

    private static final double[][] FIRST_TREES = {
            {-4.6, 7.32, 2, 16.4, 2.52}, {1.68, -7.12, 2, 18.733, 1.947}, {6.68, 6.68, 0, 17.3, 1.31},
            {17.12, 6.47, 2, 15.79, .813}, {22.62, 10.45, 3, 18.729, 1.55}, {30.7, -8.51, 2, 12.58, 1.932},
            {26.95, 6.82, 1, 16.41, .89}, {34.6, 8.42, 3, 16.23, 2.76}, {42.91, 7.11, 4, 14, .91},
            {45.8, -7.77, 2, 16.26, 2.51}, {51.1, 6.34, 0, 15.5, 3.47}, {56.17, 7.99, 2, 13.11, 1.31},
            {60.16, -7.94, 0, 13.43, 2.31}, {65.1, 7.94, 3, 16.9, .24}, {69.42, -7.33, 1, 16.87, .75},
            {70, 7.45, 0, 14.4, 1.0}, {77.4, -7.88, 3, 17.6, .24}, {78.9, 6.16, 2, 15.7, 1.08},
            {89.2, 7.65, 0, 18.3, 1.22}, {92, -6.32, 2, 16.3, 1.2}, {98, 6.75, 1, 14, .26},
            {101.1, 10.26, 3, 13.2, 3.31}};

    private Mesh[] detailed;
    private Mesh poster;
    private ShaderProgram program;
    private TextureManager textures;
    private int barkTex, botanyTex, treelineTex, fieldsTex;
    private boolean ready;

    /** Shadow camera set by WorldManager each frame, like VillageSystem. */
    public float[] shadowVP;
    public boolean shadowEnabled;

    private final Map<Integer, ChunkTrees> cache = new HashMap<>();
    private final float[][] detMat = new float[5][DET_MAX * 16];
    private final float[][] detColor = new float[5][DET_MAX * 3];
    private final int[] detCount = new int[5];
    private final float[] postMat = new float[POST_MAX * 16];
    private final float[] postColor = new float[POST_MAX * 3];
    private int postCount;
    private int lastCenter = Integer.MIN_VALUE;
    private double lastFocus = Double.NaN;
    private final float[] cullVp = new float[16];
    private boolean cullVpValid;
    private long revision;

    private static final class ChunkTrees {
        int[] detSpecies;
        float[] detMat, detColor;
        float[] postMat, postColor;
        int detCount, postCount;
        float[] sites; // triples (d, l, girth) of non-far detailed trees
    }

    // ------------------------------------------------------------------ init

    public void init(AssetManager assets) {
        dispose();
        try {
            PassData.Geo[] geos = PassData.parse(read(assets, "models/pass.bin"));
            detailed = new Mesh[5];
            for (int i = 0; i < 5; i++) {
                detailed[i] = buildDetailed(geos[i]);
                detailed[i].attachInstances(DET_MAX, 4);
                detailed[i].attachInstanceColors(DET_MAX, 8);
            }
            poster = buildPoster();
            poster.attachInstances(POST_MAX, 4);
            poster.attachInstanceColors(POST_MAX, 8);
            program = new ShaderProgram(VERT, ShaderCommon.HEAD + FRAG);
            textures = new TextureManager(assets);
            barkTex = textures.load("textures/bark.png");
            botanyTex = textures.load("textures/botany.webp");
            treelineTex = textures.load("textures/treeline.webp");
            fieldsTex = textures.load("textures/fields.png");
            ready = true;
        } catch (IOException | RuntimeException e) {
            Log.e(TAG, "Forest survey unavailable", e);
            ready = false;
        }
    }

    private static byte[] read(AssetManager assets, String path) throws IOException {
        try (InputStream in = assets.open(path)) {
            return in.readAllBytes();
        }
    }

    private static Mesh buildDetailed(PassData.Geo g) {
        int n = g.vertexCount();
        float[] v = new float[n * 12];
        for (int i = 0; i < n; i++) {
            int o = i * 12;
            v[o] = g.positions[i * 3];
            v[o + 1] = g.positions[i * 3 + 1];
            v[o + 2] = g.positions[i * 3 + 2];
            v[o + 3] = g.normals[i * 3];
            v[o + 4] = g.normals[i * 3 + 1];
            v[o + 5] = g.normals[i * 3 + 2];
            v[o + 6] = g.uv[i * 2];
            v[o + 7] = g.uv[i * 2 + 1];
            v[o + 8] = g.info[i * 4];
            v[o + 9] = g.info[i * 4 + 1];
            v[o + 10] = g.info[i * 4 + 2];
            v[o + 11] = g.info[i * 4 + 3];
        }
        return new Mesh(v, g.indices, new int[]{0, 1, 2, 3}, new int[]{3, 3, 2, 4});
    }

    /** growth(17) 'Tree line' poster: one vertical plane, atlas uv per instance. */
    private static Mesh buildPoster() {
        double[] tvals = {0, .15, .46, .74, 1};
        float[] v = new float[10 * 12];
        int[] idx = new int[24];
        int vi = 0;
        for (int k = 0; k < tvals.length; k++) {
            double t = tvals[k];
            for (double x : new double[]{-0.5, 0.5}) {
                int o = vi * 12;
                v[o] = (float) x;
                v[o + 1] = (float) t;
                v[o + 2] = 0;
                v[o + 5] = 1; // normal +z
                v[o + 6] = (float) (.5 + x);
                v[o + 7] = (float) t;
                v[o + 8] = 5;
                v[o + 9] = (float) (.369 + t * .714);
                v[o + 10] = 1;
                v[o + 11] = 0;
                vi++;
            }
            if (k > 0) {
                int j = vi - 2;
                int p = (k - 1) * 6;
                idx[p] = j - 2; idx[p + 1] = j - 1; idx[p + 2] = j;
                idx[p + 3] = j; idx[p + 4] = j - 1; idx[p + 5] = j + 1;
            }
        }
        return new Mesh(v, idx, new int[]{0, 1, 2, 3}, new int[]{3, 3, 2, 4});
    }

    public void dispose() {
        if (detailed != null) {
            for (Mesh m : detailed) if (m != null) m.dispose();
            detailed = null;
        }
        if (poster != null) poster.dispose();
        poster = null;
        try {
            if (program != null) program.dispose();
        } catch (RuntimeException ignored) { }
        program = null;
        try {
            if (textures != null) textures.dispose();
        } catch (RuntimeException ignored) { }
        textures = null;
        barkTex = botanyTex = treelineTex = fieldsTex = 0;
        cache.clear();
        lastCenter = Integer.MIN_VALUE;
        lastFocus = Double.NaN;
        ready = false;
    }

    // ------------------------------------------------------------------ draw

    public void draw(float[] viewProjection, float[] eye, float[] playerPos,
                     LightingSystem light, double focusD, float clock, float damp) {
        if (!ready || detailed == null) return;
        updateInstances(focusD, playerPos, viewProjection);
        program.use();
        program.setMatrix4("uMVP", viewProjection);
        program.setVec3("uPlayerPos", playerPos[0], playerPos[1], playerPos[2]);
        program.setVec3("uEye", eye[0], eye[1], eye[2]);
        program.setFloat("uClock", clock);
        program.setFloat("uDamp", damp);
        program.setFloat("uOdometer", (float) focusD);
        program.setVec4("uWoodRange", (float) LIMBS, (float) CROWN_MID, (float) CROWN_R, (float) FOREST);
        program.setFloat("uWoodRear", (float) REAR);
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
        program.setInt("uBark", 0);
        program.setInt("uBotany", 1);
        program.setInt("uTreeline", 3);
        program.setInt("uFields", 4);
        bindTex(0, barkTex);
        bindTex(1, botanyTex);
        bindTex(3, treelineTex);
        bindTex(4, fieldsTex);
        for (int s = 0; s < 5; s++) {
            if (detCount[s] > 0) detailed[s].drawInstanced(detCount[s]);
        }
        if (postCount > 0) poster.drawInstanced(postCount);
        bindTex(0, 0);
        bindTex(1, 0);
        bindTex(3, 0);
        bindTex(4, 0);
    }

    private static void bindTex(int unit, int tex) {
        android.opengl.GLES30.glActiveTexture(android.opengl.GLES30.GL_TEXTURE0 + unit);
        android.opengl.GLES30.glBindTexture(android.opengl.GLES30.GL_TEXTURE_2D, tex);
        android.opengl.GLES30.glActiveTexture(android.opengl.GLES30.GL_TEXTURE0);
    }

    /**
     * Ensures the detailed tree lists are fresh for {@code focusD}; used by
     * SprigsSystem to read the same host transforms as the drawn trees.
     */
    public void refreshHosts(double focusD) {
        refreshHosts(focusD, null);
    }

    /** Host refresh with the camera clip matrix, so host lists match the draw. */
    public void refreshHosts(double focusD, float[] viewProjection) {
        if (!ready) return;
        double[] pp = Route.roadPoint(focusD, 0, 0);
        float[] pos = {(float) pp[0], (float) pp[1], (float) pp[2]};
        updateInstances(focusD, pos, viewProjection);
    }

    /** Monotonic counter incremented whenever the detailed host lists change. */
    public long revision() { return revision; }

    /** Focus distance that produced the current detailed host lists. */
    public double lastFocusD() { return lastFocus; }

    /** Live detailed-tree host count for species 0–4 (sprigs.js hosts). */
    public int hostCount(int species) {
        return ready && species >= 0 && species < 5 ? detCount[species] : 0;
    }

    /** Live detailed-tree host matrices (16 floats each). */
    public float[] hostMatrices(int species) {
        return species >= 0 && species < 5 ? detMat[species] : null;
    }

    /** Live detailed-tree host colours (3 floats each). */
    public float[] hostColors(int species) {
        return species >= 0 && species < 5 ? detColor[species] : null;
    }

    private void updateInstances(double focusD, float[] playerPos, float[] viewProjection) {
        int center = (int) Math.floor(focusD / Route.CHUNK);
        boolean vpChanged = viewProjection != null
                && (!cullVpValid || Frustum.changed(cullVp, viewProjection));
        if (center == lastCenter && Math.abs(focusD - lastFocus) < 5.5 && !vpChanged) return;
        lastCenter = center;
        lastFocus = focusD;
        if (viewProjection != null) {
            System.arraycopy(viewProjection, 0, cullVp, 0, 16);
            cullVpValid = true;
        }
        revision++;
        detCount[0] = detCount[1] = detCount[2] = detCount[3] = detCount[4] = 0;
        postCount = 0;
        double eyeX = playerPos[0], eyeZ = playerPos[2];
        double a = Route.heading(focusD), fx = Math.sin(a), fz = -Math.cos(a);
        for (int ci = center - 1; ci <= center + 1; ci++) {
            ChunkTrees cp = chunkTrees(ci);
            if (cp == null) continue;
            for (int pi = 0; pi < cp.detCount; pi++) {
                int id = cp.detSpecies[pi];
                int base = pi * 16;
                double dx = cp.detMat[base + 12] - eyeX;
                double dz = cp.detMat[base + 14] - eyeZ;
                if (dx * fx + dz * fz < -38) continue;
                if (dx * dx + dz * dz > 77 * 77) continue;
                if (viewProjection != null && !Frustum.visible(viewProjection,
                        cp.detMat[base + 12], cp.detMat[base + 13], cp.detMat[base + 14], 25)) continue;
                if (detCount[id] >= DET_MAX) continue;
                System.arraycopy(cp.detMat, base, detMat[id], detCount[id] * 16, 16);
                System.arraycopy(cp.detColor, pi * 3, detColor[id], detCount[id] * 3, 3);
                detCount[id]++;
            }
        }
        for (int ci = center - 2; ci <= center + 10; ci++) {
            ChunkTrees cp = chunkTrees(ci);
            if (cp == null) continue;
            for (int pi = 0; pi < cp.postCount; pi++) {
                int base = pi * 16;
                double ahead = cp.postMat[base + 15] - focusD;
                if (ahead < -REAR - 8 || ahead > FOREST + 9) continue;
                double dx = cp.postMat[base + 12] - eyeX;
                double dz = cp.postMat[base + 14] - eyeZ;
                if (dx * dx + dz * dz > (FOREST + 11) * (FOREST + 11)) continue;
                if (viewProjection != null && !Frustum.visible(viewProjection,
                        cp.postMat[base + 12], cp.postMat[base + 13], cp.postMat[base + 14], 40)) continue;
                if (postCount >= POST_MAX) continue;
                System.arraycopy(cp.postMat, base, postMat, postCount * 16, 16);
                System.arraycopy(cp.postColor, pi * 3, postColor, postCount * 3, 3);
                postCount++;
            }
        }
        cache.keySet().removeIf(k -> k < center - 4 || k > center + 12);
        for (int s = 0; s < 5; s++) {
            detailed[s].uploadInstances(detMat[s], detCount[s]);
            detailed[s].uploadInstanceColors(detColor[s], detCount[s]);
        }
        poster.uploadInstances(postMat, postCount);
        poster.uploadInstanceColors(postColor, postCount);
    }

    private ChunkTrees chunkTrees(int index) {
        ChunkTrees cp = cache.get(index);
        if (cp != null) return cp;
        if (index < 0 || index * Route.CHUNK >= Route.LENGTH) return null;
        cp = generateChunk(index);
        cache.put(index, cp);
        return cp;
    }

    /**
     * Tree sites (d, l, girth triples) of one survey chunk, used by the
     * argine bank-tuft survey (footholds() tree-attached growths).
     */
    public float[] treeSites(int index) {
        ChunkTrees cp = chunkTrees(index);
        return cp != null ? cp.sites : EMPTY_SITES;
    }

    private static final float[] EMPTY_SITES = new float[0];

    // ------------------------------------------------------------- placement

    private ChunkTrees generateChunk(int index) {
        Builder b = new Builder();
        Route.Rand rng = Route.random(index * 977 + 3187);
        double start = index * Route.CHUNK, end = start + Route.CHUNK;
        int sector = Route.stageAt(start);
        for (double[] ft : FIRST_TREES) {
            if (ft[0] >= start && ft[0] < end) {
                tree(b, rng, ft[0], ft[1], (int) ft[2], ft[3], ft[4], false);
            }
        }
        for (int si = 0; si < 2; si++) {
            double s = si == 0 ? -1 : 1;
            boolean nearSide = s > 0;
            for (double d = start + rng.next() * 2.5; d < end; d += 1.52 + rng.next() * 2.2) {
                double wood = Route.blend(d, Route.FORESTS, 65);
                double village = Route.blend(d, Route.TOWNS, 9);
                boolean open = d > -18 && d < 105;
                boolean bare = sector == 4 && d < 18200;
                if (!open && Route.ranges(d, Route.TUNNELS, 8) == null
                        && rng.next() < (nearSide ? .336 + wood * .332 : .091 + wood * .446) * (1 - village * .878)) {
                    int id = rng.next() < .19 + wood * .046 ? 3 : (int) (rng.next() * 3);
                    if (sector == 2 || sector == 5) id = rng.next() < .5 ? 4 : id;
                    if (bare) id = 3;
                    double l = s * (6.221 + rng.next() * (9.21 - 6.221));
                    tree(b, rng, d, l, id, (13.71 + rng.next() * (21.42 - 13.71)) * (bare ? .69 : 1),
                            rng.next() * Route.TAU, false, bare);
                }
                if (!open && rng.next() < (.304 + wood * .27) * (1 - village * .88)) {
                    int id = rng.next() < .578 || bare ? 3 : (int) (rng.next() * 3);
                    double l = s * (10.49 + rng.next() * (17.3 - 10.49));
                    tree(b, rng, d, l, id, 12.71 + rng.next() * (22.04 - 12.71),
                            rng.next() * Route.TAU, false, bare);
                }
            }
            for (int j = 0; j < 175; j++) {
                double d = start + rng.next() * Route.CHUNK;
                if (Route.ranges(d, Route.BRIDGES, 22) != null && s < 0) continue;
                double l = s * (17 + Math.pow(rng.next(), 1.42) * 104);
                if (s < 0 && d > -30 && d < 137) continue;
                if (s < 0 && l < -30 && Route.blend(d, Route.FORESTS, 12) < .5 && rng.next() > .52) continue;
                double nz = Route.noise(d * .015, l * .032);
                int id = nz > .156 ? (int) (rng.next() * 3) : 3;
                if (sector == 4 && rng.next() < .43) continue;
                tree(b, rng, d, l, id, 13.1 + rng.next() * (23.36 - 13.1),
                        .31 + rng.next() * (5.286 - .31), true, sector == 4 && d < 18200);
            }
        }
        return b.build();
    }

    private static final class Builder {
        final ArrayList<Integer> detSpecies = new ArrayList<>();
        final ArrayList<Float> detMat = new ArrayList<>();
        final ArrayList<Float> detColor = new ArrayList<>();
        final ArrayList<Float> postMat = new ArrayList<>();
        final ArrayList<Float> postColor = new ArrayList<>();
        final ArrayList<Float> sites = new ArrayList<>();

        ChunkTrees build() {
            ChunkTrees cp = new ChunkTrees();
            cp.detCount = detSpecies.size();
            cp.detSpecies = new int[cp.detCount];
            for (int i = 0; i < cp.detCount; i++) cp.detSpecies[i] = detSpecies.get(i);
            cp.detMat = toArray(detMat);
            cp.detColor = toArray(detColor);
            cp.postCount = postMat.size() / 16;
            cp.postMat = toArray(postMat);
            cp.postColor = toArray(postColor);
            cp.sites = toArray(sites);
            return cp;
        }

        private static float[] toArray(ArrayList<Float> list) {
            float[] out = new float[list.size()];
            for (int i = 0; i < list.size(); i++) out[i] = list.get(i);
            return out;
        }
    }

    private static double u(Route.Rand rng, double lo, double hi) {
        return lo + (hi - lo) * rng.next();
    }

    private static double[] ground(double d, double l, double h) {
        double[] out = new double[3];
        Route.groundPoint(d, l, h, out);
        return out;
    }

    private static boolean plaza(double d, double l) {
        return l < 0 ? d >= 23882 && d < 24132 : d >= 23947 && d < 24018 && l < 14;
    }

    private static boolean cascadeClearing(double d, double l, double pad) {
        return l > 7.23 && l < 21.8 + pad && d > 4114 - 8.5 - pad && d < 4114 + 10.1 + pad;
    }

    /** scatter.js tree(): placement rules for one candidate tree. */
    private static void tree(Builder b, Route.Rand rng, double d, double l, int id,
                             double h, double rot, boolean far) {
        tree(b, rng, d, l, id, h, rot, far, Route.stageAt(d) == 4 && d < 18200);
    }

    private static void tree(Builder b, Route.Rand rng, double d, double l, int id,
                             double h, double rot, boolean far, boolean bare) {
        if (Math.abs(l) < 24 && Route.ranges(d, Route.TOWNS, 7) != null) return;
        double[] p = ground(d, l, far ? -.688 : -.471);
        if (p[1] < .28 || l < -31 || Math.abs(l) < 10.4 && Route.ranges(d, Route.TUNNELS, 14) != null) return;
        double scale = h / SPEC_H[id];
        double girth = scale * u(rng, .886, 1.136);
        double bright = u(rng, .758, 1.081);
        boolean autumn = id == 1 && rng.next() < .24;
        double hue = autumn ? u(rng, 1.169, 1.356) : u(rng, .911, 1.116);
        double phase = u(rng, -3.7, 3.7);
        double clearance = Math.sin(d * .063 + .019 * l) + .418 * Math.sin(.124 * d - .098 * l);
        if (d > 142 && l < 0 && clearance > .714 - (far ? .127 : 0)
                && Route.blend(d, Route.FORESTS, 76) > .083) return;
        if (plaza(d, l) || cascadeClearing(d, l, 3.8)) return;
        if (l > 0 && Route.creekExtent(d) > .226 && l < Route.creekWidth(d) + .21) return;
        if (d >= 8660 && d < 8886 && l < 0) return;
        if (d >= 18210 && d < 18254 && l < 0 || d >= 18166 && d < 18211 && l > 0 && l < 13) return;
        if (d > 17060 && d < 17220 && l < 0) return;
        if (d > 17175 && d < 17485
                && Math.abs((p[0] - 92.258) * .961262 + (p[2] + 16393.312) * .275637) < (d > 17420 ? 16 : 11)) return;
        if (!far) {
            double r = (id == 2 ? .729 : id == 0 || id == 1 ? .977 : .393) * girth;
            double floor = Math.min(
                    Math.min(ground(d, l - r, -.471)[1], ground(d, l + r, -.471)[1]),
                    Math.min(ground(d - r, l, -.471)[1], ground(d + r, l, -.471)[1]));
            p[1] = Math.max(p[1] - 1.6, Math.min(p[1], floor + .008));
            putDetailed(b, id, p, girth, scale, girth, rot, autumn ? bright * .893 : bright, hue, phase);
            b.sites.add((float) d);
            b.sites.add((float) l);
            b.sites.add((float) girth);
        }
        double w = CROWN[id][0], hc = CROWN[id][1];
        double[] view = Route.roadPoint(d - 60, 1.3, 0);
        double viewYaw = Math.atan2(view[0] - p[0], view[2] - p[2]);
        int tile = (int) ((Math.round((viewYaw - rot) * 4 / Route.TAU) + 32) % 4) + 4 * id;
        putPoster(b, p, girth * w, scale * hc, scale, tile, far, d,
                bright * (autumn ? .84 : .941), hue, phase);
    }

    private static float[] compose(double[] p, double width, double height, double depth,
                                   double rot, double tilt, double roll) {
        float[] m = Mat4.identity();
        Mat4.translate(m, (float) p[0], (float) p[1], (float) p[2]);
        Mat4.rotateY(m, (float) rot);
        Mat4.rotateX(m, (float) tilt);
        Mat4.rotateZ(m, (float) roll);
        Mat4.scale(m, (float) width, (float) height, (float) depth);
        return m;
    }

    private static void putDetailed(Builder b, int id, double[] p, double w, double h, double dep,
                                    double rot, double bri, double tint, double phase) {
        float[] m = compose(p, w, h, dep, rot, 0, 0);
        m[3] = (float) phase;
        b.detSpecies.add(id);
        for (float f : m) b.detMat.add(f);
        b.detColor.add((float) (bri * tint));
        b.detColor.add((float) (bri * (1.025 - tint * .025)));
        b.detColor.add((float) (bri * (1.18 - tint * .18)));
    }

    private static void putPoster(Builder b, double[] p, double w, double h, double dep,
                                  int tile, boolean far, double station,
                                  double bri, double tint, double phase) {
        float[] m = compose(p, w, h, dep, 0, 0, 0);
        m[3] = (float) phase;
        m[7] = tile;
        m[11] = far ? 1 : 0;
        m[15] = (float) station;
        for (float f : m) b.postMat.add(f);
        b.postColor.add((float) (bri * tint));
        b.postColor.add((float) (bri * (1.025 - tint * .025)));
        b.postColor.add((float) (bri * (1.18 - tint * .18)));
    }

    // ---------------------------------------------------------------- shaders

    private static final String VERT = """
            #version 300 es
            layout(location=0) in vec3 aPos;
            layout(location=1) in vec3 aNormal;
            layout(location=2) in vec2 aUv;
            layout(location=3) in vec4 aInfo;
            layout(location=4) in mat4 iMatrix;
            layout(location=8) in vec3 aColor;
            uniform mat4 uMVP;
            uniform vec3 uPlayerPos,uEye;
            uniform float uClock,uOdometer,uWoodRear;
            uniform vec4 uWoodRange;
            out vec3 vP;
            out vec3 vN;
            out vec3 vColor;
            out vec2 vCoord;
            out vec4 vMode;
            out float vKeep;
            void main(){
              vec3 root=iMatrix[3].xyz;
              mat3 m=mat3(iMatrix);
              float dist=length(uPlayerPos.xz-root.xz);
              bool proxy=aInfo.x>4.5;
              float keep=1.;
              if(proxy){
                float distant=iMatrix[2].w;
                float farMix=smoothstep(uWoodRange.y,uWoodRange.z,dist);
                float skyFade=1.-smoothstep(.824*uWoodRange.w,uWoodRange.w,dist);
                keep=-max(distant,farMix)*skyFade;
                float delta=iMatrix[3].w-uOdometer;
                float edge=delta<0.?uWoodRear:uWoodRange.w;
                float fade=1.-smoothstep(.866*edge,edge,abs(delta));
                keep=max(keep,-fade);
              }else{
                float phase=iMatrix[0].w;
                float farMix=smoothstep(uWoodRange.y,uWoodRange.z,dist+phase);
                keep=1.-farMix;
              }
              vP=root;
              vN=vec3(0.,1.,0.);
              vColor=aColor;
              vCoord=aUv;
              vMode=aInfo;
              vKeep=keep;
              if(abs(keep)<.00001){
                gl_Position=vec4(3.,3.,3.,1.);
                return;
              }
              vec3 p=aPos;
              vec3 local;
              vec3 N;
              if(proxy){
                float tile=iMatrix[1].w;
                vec2 grid=vec2(mod(tile,4.),4.-floor(tile*.25));
                float broad=aUv.y<.01?.268:aUv.y<.17?.305:aUv.y<.49?1.:aUv.y<.78?.973:.741;
                float fir=aUv.y<.01?.344:aUv.y<.17?1.:aUv.y<.49?.953:aUv.y<.78?.771:.335;
                float column=aUv.y<.01?.315:aUv.y<.17?.724:aUv.y<.49?.667:aUv.y<.78?.591:.452;
                float breadth=tile>=16.?column:tile>=12.?fir:broad;
                breadth=mix(breadth,1.,smoothstep(185.,517.,length(uEye.xz-root.xz)));
                p.x*=breadth;
                vec2 sampleUV=vec2(.5+p.x,aUv.y);
                vCoord=(grid+sampleUV*.987+.0065)*vec2(.25,.2);
                vec2 toCam=uEye.xz-root.xz;
                vec2 toward=toCam/max(.001,length(toCam));
                vec2 right=vec2(toward.y,-toward.x);
                vec2 delta2=right*(p.x*m[0].x);
                local=vec3(delta2.x,p.y*m[1].y-.84*m[2].z,delta2.y);
                N=vec3(toward.x,.1,toward.y);
                vMode.y=sampleUV.y;
                vMode.z=sampleUV.x;
              }else{
                if(aInfo.w>0.){
                  float a=sin(dot(root.xz,vec2(.651,.159))+uClock*1.35)+.5*sin(root.z*.13-uClock*2.83);
                  float bb=sin(dot(aPos,vec3(.385,1.28,.627))+uClock*1.31);
                  p.x+=(a*.021+bb*.011)*aInfo.w;
                  p.z+=(a*.011-bb*.008)*aInfo.w;
                }
                local=m*p;
                vec3 sx=vec3(dot(m[0],m[0]),dot(m[1],m[1]),dot(m[2],m[2]));
                N=normalize(m*(aNormal/sx));
                vCoord=aUv;
                vMode=aInfo;
              }
              vP=root+local;
              vN=N;
              gl_Position=uMVP*vec4(vP,1.);
            }
            """;

    // Ported from vegetation.js natureFrag main pass (passId branches and
    // the soil-tile groundContact term dropped; see class notes).
    private static final String FRAG = """
            uniform sampler2D uBark,uBotany,uTreeline,uFields;
            uniform float uDamp;
            in vec3 vP;
            in vec3 vN;
            in vec3 vColor;
            in vec2 vCoord;
            in vec4 vMode;
            in float vKeep;
            out vec4 fragColor;
            float sunShaft(vec3 v){float k=max(0.,dot(v,uLightDir));return k*k*k*k;}
            void main(){
              vec3 col;
              if(abs(vKeep)<.99999){
                float coverage=abs(vKeep);
                float noise=fract(52.9829189*fract(dot(gl_FragCoord.xy,vec2(.06711056,.00583715))));
                if((vKeep<0.?noise:1.-noise)>=coverage)discard;
              }
              if(vMode.x>4.5){
                vec4 leaf=texture(uTreeline,vCoord);
                if(leaf.a<.395)discard;
                float tf=smoothstep(.15,.927,vMode.y);
                vec3 V=normalize(uEye-vP);
                float over=sunShaft(-V);
                vec2 sideAxis=vec2(vN.z,-vN.x);
                vec2 bulb=(vMode.zy-vec2(.5,.621))*vec2(2.12,2.7);
                vec2 lightUV=(vP.xz+vP.y*vec2(.367,.543))*.029;
                vec2 grove=textureLod(uFields,lightUV,2.).gb;
                float tissue=sat((leaf.g-leaf.b)*5.31);
                float radial=sqrt(max(0.,1.-dot(bulb,bulb)));
                vec3 surface=vec3(sideAxis.x*bulb.x,bulb.y,sideAxis.y*bulb.x)+vN*radial;
                float face=dot(surface,uLightDir);
                float free=smoothstep(.253,.768,grove.x*.64+.36*grove.y+.189*face);
                float sh=(.232+.579*free)*(.117+.818*tf);
                float through=tissue*(.089+.255*over)*(.557+.537*tf);
                vec3 amb=uAmbient*(.582+.346*tf+.064*sh);
                vec3 lit=uSunColor*(.245+.193*tf+.342*sat(face)+through*vec3(1.13,1.05,.683))*sh;
                col=leaf.rgb*(amb+lit);
                col+=uSunColor*(.041*tf*over*over*sh*tissue);
              }else if(vMode.x>1.5){
                vec2 dx=dFdx(vCoord),dy=dFdy(vCoord);
                float aspect=2.*abs(dx.x*dy.y-dx.y*dy.x)/max(1.e-10,dot(dx,dx)+dot(dy,dy));
                float edge=1.-smoothstep(.038,.342,aspect);
                vec4 leaf=texture(uBotany,vCoord);
                if(leaf.a<.401+.286*edge)discard;
                vec3 n=normalize(vN);
                vec3 V=normalize(uEye-vP);
                float over=sunShaft(-V);
                float sh=surfaceLight(vP,n*.321+vec3(0.,.646,0.));
                float incidence=dot(n,uLightDir);
                float ao=vMode.y;
                float tissue=sat((leaf.g-leaf.b)*5.31);
                float front=sat(incidence),back=sat(-incidence);
                float lamina=tissue*(.494+.506*ao);
                float through=(.177*back+over*(.299+.397*back))*lamina;
                vec3 amb=uAmbient*(.906+.198*n.y+.069*sh)*(.413+.608*ao);
                vec3 key=uSunColor*(.201+.626*front+.169*back+through*vec3(1.26,1.057,.469))*sh*ao;
                col=leaf.rgb*(amb+key)*vMode.z;
                col+=uSunColor*(sh*over*over*lamina*.064);
              }else{
                vec2 wood=vCoord+vec2(.317,2.251)*vMode.z;
                vec4 tex=texture(uBark,wood);
                bool birch=vMode.x>.5;
                vec4 fine=tex;
                vec2 pore=birch?wood.yx*vec2(6.32,2.):wood*vec2(4.,4.18);
                fine=texture(uBark,pore+(tex.ab-.5)*vec2(.034,.12));
                vec3 n=normalize(vN);
                vec3 tangent=safeNorm(vec3(n.z,0.,-n.x));
                vec2 grooves=birch?(tex.rg-.5)*.49+(fine.gr-.5)*.687:
                                  (tex.rg-.5)*1.287+(fine.rg-.5)*.612;
                n=normalize(n+tangent*grooves.x+cross(n,tangent)*grooves.y);
                float sh=surfaceLight(vP,n);
                float root=sat(1.67*(1.-vMode.y));
                float relief=1.+.791*(tex.b-.48)+.684*(fine.b-.48);
                vec3 c=mix(vec3(.213,.179,.146),vec3(.393,.346,.281),tex.a);
                if(birch){
                  float paper=smoothstep(.217,.441,fine.b+.307*(tex.a-.55)-.263*root);
                  c=mix(vec3(.169,.146,.136),vec3(.702,.681,.637),paper);
                  relief=mix(relief,1.,.41);
                }
                float lichen=smoothstep(.596,.821,.64*fine.a+.36*tex.b+.207*root);
                c=mix(c,vec3(.347,.368,.236),lichen*.641);
                c*=relief*(1.-root*uDamp*.16)*vMode.y*vMode.z;
                col=c*(ambientLight(n,vP)+uSunColor*(sat(dot(n,uLightDir))+.094)*sh);
              }
              col*=vColor;
              float peak=max(col.r,max(col.g,col.b));
              float high=max(0.,peak-.591);
              col*=(min(peak,.591)+high/(1.+high*2.85))/max(peak,.0001);
              fragColor=vec4(aerial(col,vP),1.);
            }
            """;
}
