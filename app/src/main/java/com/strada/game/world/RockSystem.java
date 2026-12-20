package com.strada.game.world;

import android.content.res.AssetManager;
import android.util.Log;

import com.strada.game.graphics.CliffShader;
import com.strada.game.graphics.Frustum;
import com.strada.game.graphics.LightingSystem;
import com.strada.game.graphics.Mat4;
import com.strada.game.graphics.Mesh;
import com.strada.game.graphics.ShaderProgram;
import com.strada.game.graphics.TextureManager;

import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.Map;

/**
 * Passo habitat rocks (scatter.js outcrop + nature.js sets 5–10): the
 * four boulders (Rock A–D) and two scree beds from pass.bin, instanced
 * along the road banks with the original outcrop footprint/terrain
 * settling rules, plaza/creek/cascade/sight-line pocket clearance, and
 * drawn with the ported cliff material ({@link CliffShader}) at the
 * Medium-profile ranges (stone 188 m, scree 36 m × verge 1.16 =
 * 41.76 m, with the original trailing bury span).
 *
 * <p>Placement keeps the original draws of the rock/outcrop section in
 * order but uses its own per-chunk stream (seed index*359+7878): the
 * original consumes one shared worker stream for rocks, trees and
 * plants too, so exact positions differ while footprints and rules
 * match (same approach as TreeSystem/UnderstorySystem). Ground uses the
 * analytic terrainHeight/groundPoint; the low stone-cluster taper branch
 * is never used by rock species. Live instance transforms are exposed
 * for the ivy host rigs (ivy.js).
 */
public final class RockSystem {
    private static final String TAG = "StradaRocks";
    private static final int SPECIES = 6; // ids 5..10: Rock A-D, Scree A-B
    private static final int MAX_INSTANCES = 932; // nature.js per-species budget
    private static final double STONE_RANGE = 188;   // Medium profile stone
    private static final double VERGE_SCALE = 1.16;  // Medium profile verge
    private static final double SCREE_SPAN = 36 * VERGE_SCALE;

    private static final class ChunkRocks {
        int count;
        int[] species;
        float[] mat;   // 16 per instance (model with fade span in m[3])
        float[] color; // 3 per instance
    }

    private static final class Builder {
        final ArrayList<Integer> species = new ArrayList<>();
        final ArrayList<Float> mat = new ArrayList<>();
        final ArrayList<Float> color = new ArrayList<>();

        ChunkRocks build() {
            ChunkRocks c = new ChunkRocks();
            c.count = species.size();
            c.species = new int[c.count];
            for (int i = 0; i < c.count; i++) c.species[i] = species.get(i);
            c.mat = new float[c.count * 16];
            for (int i = 0; i < c.mat.length; i++) c.mat[i] = mat.get(i);
            c.color = new float[c.count * 3];
            for (int i = 0; i < c.color.length; i++) c.color[i] = color.get(i);
            return c;
        }
    }

    private final Mesh[] meshes = new Mesh[SPECIES];
    private ShaderProgram program, depthProgram;
    private TextureManager textures;
    private int schistTex, slateTex, fieldsTex;
    private boolean ready;

    private final Map<Integer, ChunkRocks> cache = new HashMap<>();
    private final float[][] instMat = new float[SPECIES][MAX_INSTANCES * 16];
    private final float[][] instColor = new float[SPECIES][MAX_INSTANCES * 3];
    private final int[] instCount = new int[SPECIES];
    private int lastCenter = Integer.MIN_VALUE;
    private double lastFocus = Double.NaN;
    private long revision;
    private final float[] cullVp = new float[16];
    private boolean cullVpValid;

    /** Shadow camera + shared bosco array texture, set by WorldManager. */
    public float[] shadowVP;
    public boolean shadowEnabled;
    public int boscoTexture;

    // ------------------------------------------------------------------ init

    public void init(AssetManager assets) {
        dispose();
        try {
            PassData.Geo[] geos = PassData.parse(read(assets, "models/pass.bin"));
            for (int i = 0; i < SPECIES; i++) {
                meshes[i] = buildRock(geos[i + 5]);
                meshes[i].attachInstances(MAX_INSTANCES, 4);
                meshes[i].attachInstanceColors(MAX_INSTANCES, 8);
            }
            program = new ShaderProgram(CliffShader.VERTEX, CliffShader.FRAGMENT);
            depthProgram = new ShaderProgram(CliffShader.DEPTH_VERTEX, CliffShader.DEPTH_FRAGMENT);
            textures = new TextureManager(assets);
            schistTex = textures.load("textures/schist.png");
            slateTex = textures.load("textures/slate.png");
            fieldsTex = textures.load("textures/fields.png");
            ready = true;
        } catch (IOException | RuntimeException e) {
            Log.e(TAG, "Rock survey unavailable", e);
            ready = false;
        }
        Log.i(TAG, "Loaded pass rocks (" + SPECIES + " species, 4 boulders + 2 scree beds)");
    }

    private static byte[] read(AssetManager assets, String path) throws IOException {
        try (InputStream in = assets.open(path)) {
            return in.readAllBytes();
        }
    }

    /** Rock specimen: position3 normal3 uv2 info4 (instanced). */
    private static Mesh buildRock(PassData.Geo g) {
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

    public void dispose() {
        for (int i = 0; i < SPECIES; i++) {
            if (meshes[i] != null) meshes[i].dispose();
            meshes[i] = null;
        }
        try {
            if (program != null) program.dispose();
            if (depthProgram != null) depthProgram.dispose();
        } catch (RuntimeException ignored) { }
        program = depthProgram = null;
        try {
            if (textures != null) textures.dispose();
        } catch (RuntimeException ignored) { }
        textures = null;
        schistTex = slateTex = fieldsTex = 0;
        cache.clear();
        lastCenter = Integer.MIN_VALUE;
        lastFocus = Double.NaN;
        ready = false;
    }

    // ------------------------------------------------------------------ draw

    public void draw(float[] viewProjection, float[] eye, LightingSystem light, double focusD,
                     float clock, float damp, float forest, float cover) {
        if (!ready || program == null || boscoTexture == 0) return;
        double[] pp = Route.roadPoint(focusD, 0, 0);
        float[] playerPos = {(float) pp[0], (float) pp[1], (float) pp[2]};
        updateInstances(focusD, playerPos, viewProjection);
        program.use();
        program.setMatrix4("uMVP", viewProjection);
        program.setVec3("uPlayerPos", playerPos[0], playerPos[1], playerPos[2]);
        program.setVec3("uEye", eye[0], eye[1], eye[2]);
        program.setFloat("uClock", clock);
        program.setFloat("uDamp", damp);
        program.setFloat("uForest", forest);
        program.setFloat("uRainCloud", cover);
        program.setFloat("uShadePixel", 1f / 2048f);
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
        program.setInt("uSchist", 0);
        program.setInt("uSlate", 1);
        program.setInt("uFields", 4);
        program.setInt("uBosco", 5);
        bindTex(0, schistTex);
        bindTex(1, slateTex);
        bindTex(4, fieldsTex);
        android.opengl.GLES30.glActiveTexture(android.opengl.GLES30.GL_TEXTURE5);
        android.opengl.GLES30.glBindTexture(android.opengl.GLES30.GL_TEXTURE_2D_ARRAY, boscoTexture);
        android.opengl.GLES30.glActiveTexture(android.opengl.GLES30.GL_TEXTURE0);
        for (int s = 0; s < SPECIES; s++) {
            if (instCount[s] > 0) meshes[s].drawInstanced(instCount[s]);
        }
        unbindTex(0, 1, 4);
        android.opengl.GLES30.glActiveTexture(android.opengl.GLES30.GL_TEXTURE5);
        android.opengl.GLES30.glBindTexture(android.opengl.GLES30.GL_TEXTURE_2D_ARRAY, 0);
        android.opengl.GLES30.glActiveTexture(android.opengl.GLES30.GL_TEXTURE0);
    }

    /**
     * Instanced depth-only draw for the shadow map (original nature rocks sit
     * on cast layer 3, so they cast sun shadows). Uses its own instanced
     * depth program, then restores the renderer's shared depth program.
     */
    public void drawDepth(ShaderProgram depth, float[] lightVp, double focusD) {
        if (!ready || depthProgram == null) return;
        double[] pp = Route.roadPoint(focusD, 0, 0);
        float[] playerPos = {(float) pp[0], (float) pp[1], (float) pp[2]};
        updateInstances(focusD, playerPos, lightVp);
        depthProgram.use();
        depthProgram.setMatrix4("uLightVP", lightVp);
        for (int s = 0; s < SPECIES; s++) {
            if (instCount[s] > 0) meshes[s].drawInstanced(instCount[s]);
        }
        if (depth != null) depth.use();
    }

    private static void bindTex(int unit, int tex) {
        android.opengl.GLES30.glActiveTexture(android.opengl.GLES30.GL_TEXTURE0 + unit);
        android.opengl.GLES30.glBindTexture(android.opengl.GLES30.GL_TEXTURE_2D, tex);
        android.opengl.GLES30.glActiveTexture(android.opengl.GLES30.GL_TEXTURE0);
    }

    private static void unbindTex(int... units) {
        for (int u : units) {
            android.opengl.GLES30.glActiveTexture(android.opengl.GLES30.GL_TEXTURE0 + u);
            android.opengl.GLES30.glBindTexture(android.opengl.GLES30.GL_TEXTURE_2D, 0);
        }
        android.opengl.GLES30.glActiveTexture(android.opengl.GLES30.GL_TEXTURE0);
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
        for (int s = 0; s < SPECIES; s++) instCount[s] = 0;
        double eyeX = playerPos[0], eyeZ = playerPos[2];
        double a = Route.heading(focusD), fx = Math.sin(a), fz = -Math.cos(a);
        for (int ci = center - 3; ci <= center + 3; ci++) {
            ChunkRocks cp = chunkRocks(ci);
            if (cp == null) continue;
            for (int i = 0; i < cp.count; i++) {
                int s = cp.species[i];
                int base = i * 16;
                double dx = cp.mat[base + 12] - eyeX;
                double dz = cp.mat[base + 14] - eyeZ;
                double range = Math.sqrt(dx * dx + dz * dz);
                double depth = dx * fx + dz * fz;
                if (s <= 3) {
                    if (range > STONE_RANGE + 9 || depth < -29) continue;
                } else {
                    if (range > SCREE_SPAN + 9 || depth < -14) continue;
                }
                if (viewProjection != null && !Frustum.visible(viewProjection,
                        cp.mat[base + 12], cp.mat[base + 13], cp.mat[base + 14], 15)) continue;
                int n = instCount[s];
                if (n >= MAX_INSTANCES) continue;
                System.arraycopy(cp.mat, base, instMat[s], n * 16, 16);
                System.arraycopy(cp.color, i * 3, instColor[s], n * 3, 3);
                instCount[s] = n + 1;
            }
        }
        cache.keySet().removeIf(k -> k < center - 4 || k > center + 4);
        if (meshes[0] != null) {
            for (int s = 0; s < SPECIES; s++) {
                meshes[s].uploadInstances(instMat[s], instCount[s]);
                meshes[s].uploadInstanceColors(instColor[s], instCount[s]);
            }
        }
    }

    private ChunkRocks chunkRocks(int index) {
        ChunkRocks cp = cache.get(index);
        if (cp != null) return cp;
        if (index < 0 || index * Route.CHUNK >= Route.LENGTH) return null;
        cp = generateChunk(index);
        cache.put(index, cp);
        return cp;
    }

    // ------------------------------------------------------------ ivy hosts

    /** Monotonic counter incremented whenever the live rock lists change. */
    public long revision() { return revision; }

    /** Live rock host count for species 0–3 (Rock A–D) at the last update. */
    public int hostCount(int species) {
        return ready && species >= 0 && species < 4 ? instCount[species] : 0;
    }

    /** Live rock host matrices (16 floats each) for ivy.js rigs. */
    public float[] hostMatrices(int species) {
        return species >= 0 && species < 4 ? instMat[species] : null;
    }

    /** Live rock host colours (3 floats each) for ivy.js rigs. */
    public float[] hostColors(int species) {
        return species >= 0 && species < 4 ? instColor[species] : null;
    }

    /** Ensures the rock host list is fresh for this focus distance. */
    public void refreshHosts(double focusD) {
        if (!ready) return;
        double[] pp = Route.roadPoint(focusD, 0, 0);
        float[] playerPos = {(float) pp[0], (float) pp[1], (float) pp[2]};
        updateInstances(focusD, playerPos, null);
    }

    // ------------------------------------------------------------- placement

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

    /** scatter.js scatter(index) rock/outcrop section. */
    private ChunkRocks generateChunk(int index) {
        Builder b = new Builder();
        Route.Rand rng = Route.random(index * 359 + 7878);
        double start = index * Route.CHUNK, end = start + Route.CHUNK;
        for (int si = 0; si < 2; si++) {
            double s = si == 0 ? -1 : 1;
            boolean near = s > 0;
            for (double d = start + rng.next() * 2.5; d < end; d += u(rng, 1.52, 3.72)) {
                if (Route.ranges(d, Route.BRIDGES, 27) != null
                        || Route.ranges(d, Route.TUNNELS, 12) != null
                        || Route.ranges(d, Route.TOWNS, 5) != null) continue;
                double wood = Route.blend(d, Route.FORESTS, 65);
                double village = Route.blend(d, Route.TOWNS, 9);
                double rocks = near ? .92 : .4 + wood * .48;
                if (rng.next() < rocks && village < .1) {
                    double w = u(rng, .556, 1.989) * (near ? 1 : .687);
                    double height = (near ? u(rng, .813, 2.833) + w * .614 : u(rng, .541, 1.791))
                            * (1 - wood * .428);
                    int id = 5 + (int) Math.floor(rng.next() * 4);
                    double depth = u(rng, 1.49, 3.39);
                    double yaw = u(rng, -.326, .31);
                    double offset = u(rng, 4.73, 5.435);
                    double tilt = u(rng, -.21, .26);
                    double roll = u(rng, -.26, .131);
                    double bri = u(rng, .731, 1.181);
                    double g = u(rng, .933, 1.094);
                    outcrop(b, d, s, id, w, height, depth, yaw, offset, tilt, roll, bri, g);
                }
                if (near && village < .25 && rng.next() < .87 - wood * .266) {
                    double w = u(rng, 2.237, 4.611);
                    double hh = u(rng, 2.61, 6.859);
                    int id = 5 + (int) Math.floor(rng.next() * 4);
                    double depth = u(rng, 2.83, 6.12);
                    double yaw = u(rng, -.48, .346);
                    double offset = u(rng, 5.376, 7.167);
                    double tilt = u(rng, -.36, .346);
                    double roll = u(rng, -.29, .061);
                    double bri = u(rng, .728, 1.17);
                    double g = u(rng, .913, 1.061);
                    outcrop(b, d, s, id, w, hh, depth, yaw, offset, tilt, roll, bri, g);
                }
                if (village < .21) {
                    for (int i = 0; i < 5; i++) {
                        double bb = u(rng, .267, 1.25);
                        double dd = d + u(rng, -.927, .87);
                        int id = 9 + (int) Math.floor(rng.next() * 2);
                        double w = bb * u(rng, .36, .879);
                        double hh = bb * u(rng, .228, .589);
                        double depth = bb * .661;
                        double yaw = u(rng, -.895, .75);
                        double offset = u(rng, 4.627, 5.56);
                        double tilt = u(rng, -.28, .246);
                        double roll = u(rng, -.275, .319);
                        double bri = u(rng, .66, 1.173);
                        outcrop(b, dd, s, id, w, hh, depth, yaw, offset, tilt, roll, bri, 1);
                    }
                }
            }
        }
        return b.build();
    }

    /** scatter.js outcrop(): footprint fit, clearing tests and settling. */
    private static void outcrop(Builder b, double d, double s, int id, double w, double h,
                                double depth, double yaw, double offset, double tilt, double roll,
                                double bri, double g) {
        double a = Route.heading(d);
        double footprint = w * 1.14 * Math.cos(yaw) + depth * 1.073 * Math.abs(Math.sin(yaw))
                + 1.26 * h * Math.abs(Math.sin(roll)) * Math.cos(yaw)
                + 1.21 * h * Math.abs(Math.sin(tilt) * Math.sin(yaw));
        double l = s * (offset + footprint)
                + (s > 0 && id < 9 ? Route.creekExtent(d) * (Route.creekWidth(d) - 4.993) : 0);
        if (h > .25) {
            l += s * SignSites.signPocket(d, l, 1.24 * depth + .6 * w, footprint * .937);
        }
        if (cascadeClearing(d, l, Math.min(5.5, depth))) return;
        if (plaza(d, l) || s > 0 && d > 17269 && d < 17286 && id < 9) return;
        if (s < 0 && d > 17060 && d < 17220 && h > 1.14) return;
        double[] base = ground(d, l, -h * (s > 0 ? .48 : .411));
        double[] lower = ground(d, s * Math.max(4.619, Math.abs(l) - footprint * .679), 0);
        if (base[1] - lower[1] > h * .823) base[1] = lower[1] + h * .716;
        if (base[1] + h < 0) return;
        put(b, id, base, w, h, depth, -a + yaw, bri, g, tilt, roll);
    }

    private static void put(Builder b, int id, double[] p, double w, double h, double depth,
                            double rot, double bri, double g, double tilt, double roll) {
        float[] m = Mat4.identity();
        Mat4.translate(m, (float) p[0], (float) p[1], (float) p[2]);
        Mat4.rotateY(m, (float) rot);
        Mat4.rotateX(m, (float) tilt);
        Mat4.rotateZ(m, (float) roll);
        Mat4.scale(m, (float) w, (float) h, (float) depth);
        m[3] = (float) -(id <= 8 ? STONE_RANGE : SCREE_SPAN);
        b.species.add(id - 5);
        for (float f : m) b.mat.add(f);
        b.color.add((float) (bri * g));
        b.color.add((float) (bri * (1.025 - g * .025)));
        b.color.add((float) (bri * (1.18 - g * .18)));
    }
}
