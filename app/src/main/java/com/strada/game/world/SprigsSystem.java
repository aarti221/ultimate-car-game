package com.strada.game.world;

import android.content.res.AssetManager;
import android.util.Log;

import com.strada.game.graphics.LightingSystem;
import com.strada.game.graphics.Mat4;
import com.strada.game.graphics.Mesh;
import com.strada.game.graphics.SprigsShader;
import com.strada.game.graphics.ShaderProgram;

import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.Comparator;

/**
 * Tree-host branchlets ({@code sprigs.js}): two RAM1 meshes (Acero broad
 * leaf, Abete needles) instanced from sockets extracted off the five
 * detailed tree specimens ({@link SprigsData#shootsOn}). Hosts are the
 * live detailed-tree lists of {@link TreeSystem} (species 0–4), so the
 * branchlets move with the trees through LOD changes. Each update walks
 * every socket within the density-scaled reach around the road point 2.1 m
 * above the player, scores by distance/priority/height, splits a shared
 * budget of {@code factor²×167} across two draw groups (broad-leaf trees
 * 0–2 vs fir/cypress), shrinks the outermost ranks into their parent spray
 * via a gain ramp, and packs the host frame×socket basis with phase in
 * m[0].w and host colour in m[1..3].w.
 *
 * <p>Substitutions (documented in FEATURE_PARITY W16): host transforms
 * come from TreeSystem's dedicated per-chunk seed (positions differ from
 * the original shared worker stream); no reflection pass (original
 * layer 7); shader built-ins use uMVP/uPlayerPos/uEye; linear fog
 * aerial() replaces exponential fogTint.
 */
public final class SprigsSystem {
    private static final String TAG = "StradaSprigs";
    private static final int[] LIMITS = {130, 109};

    private static final class HostFrame {
        final float[] e = new float[16];
    }

    private static final class Candidate {
        HostFrame frame;
        SprigsData.Socket tip;
        float[] colors;
        int offset;
        float score;
    }

    private final Mesh[] meshes = new Mesh[2];
    private SprigsData.Socket[][] sockets;
    private ShaderProgram program;
    private boolean ready;

    /** Fidelity density (nature.density in the original, 0..1). */
    public float density = 1f;

    private final float[][] matrices = new float[2][LIMITS[0] * 16];
    private final int[] counts = new int[2];
    @SuppressWarnings("unchecked")
    private final ArrayList<Candidate>[] groups = new ArrayList[]{new ArrayList<>(), new ArrayList<>()};
    @SuppressWarnings("unchecked")
    private final ArrayList<Candidate> candidatePool = new ArrayList<>();
    private final ArrayList<HostFrame> hostPool = new ArrayList<>();
    private int candidatesUsed, hostsUsed;
    private float shootRange = 1f;
    private double last = Double.NaN;
    private float lastDensity = -1f;
    private boolean lastOmni;

    // ------------------------------------------------------------------ init

    public void init(AssetManager assets) {
        dispose();
        try {
            byte[] raw;
            try (InputStream in = assets.open("models/rami.bin")) {
                raw = in.readAllBytes();
            }
            SprigsData.MeshData[] data = SprigsData.parse(raw);
            for (int i = 0; i < 2; i++) {
                SprigsData.MeshData md = data[i];
                meshes[i] = new Mesh(md.vertices, md.indices, new int[]{0, 1, 2, 3}, new int[]{3, 3, 2, 4});
                meshes[i].attachInstances(LIMITS[i], 4);
            }
            PassData.Geo[] geos = PassData.parse(read(assets, "models/pass.bin"));
            sockets = new SprigsData.Socket[5][];
            int total = 0;
            for (int id = 0; id < 5; id++) {
                sockets[id] = SprigsData.shootsOn(geos[id], id);
                total += sockets[id].length;
            }
            program = new ShaderProgram(SprigsShader.VERTEX, SprigsShader.FRAGMENT);
            ready = true;
            Log.i(TAG, "Loaded branchlets: " + data[0].vertexCount() + "/" + data[1].vertexCount()
                    + " verts, " + total + " tree sockets");
        } catch (IOException | RuntimeException e) {
            Log.e(TAG, "Branchlets unavailable", e);
            ready = false;
        }
    }

    private static byte[] read(AssetManager assets, String path) throws IOException {
        try (InputStream in = assets.open(path)) {
            return in.readAllBytes();
        }
    }

    public void dispose() {
        if (meshes[0] != null) meshes[0].dispose();
        if (meshes[1] != null) meshes[1].dispose();
        meshes[0] = meshes[1] = null;
        if (program != null) {
            try { program.dispose(); } catch (RuntimeException ignored) { }
        }
        program = null;
        sockets = null;
        counts[0] = counts[1] = 0;
        last = Double.NaN;
        lastDensity = -1f;
        lastOmni = false;
        ready = false;
    }

    // ------------------------------------------------------------------ draw

    public void draw(float[] viewProjection, float[] eye, float[] playerPos,
                     LightingSystem light, double focusD, float clock, float damp,
                     TreeSystem trees, boolean omni) {
        if (!ready || program == null || meshes[0] == null) return;
        trees.refreshHosts(focusD, viewProjection);
        update(trees, focusD, omni);
        if (counts[0] <= 0 && counts[1] <= 0) return;
        program.use();
        program.setMatrix4("uMVP", viewProjection);
        program.setVec3("uPlayerPos", playerPos[0], playerPos[1], playerPos[2]);
        program.setVec3("uEye", eye[0], eye[1], eye[2]);
        program.setFloat("uClock", clock);
        program.setFloat("uDamp", damp);
        program.setFloat("uShootRange", shootRange);
        program.setVec3("uLightDir", light.sunDir[0], light.sunDir[1], light.sunDir[2]);
        program.setVec3("uSunColor", light.sunColor[0], light.sunColor[1], light.sunColor[2]);
        program.setVec3("uAmbient", light.ambient[0], light.ambient[1], light.ambient[2]);
        program.setVec3("uFogColor", light.fogColor[0], light.fogColor[1], light.fogColor[2]);
        program.setFloat("uFogStart", light.fogStart);
        program.setFloat("uFogEnd", light.fogEnd);
        program.setFloat("uShadowEnabled", 0f);
        for (int i = 0; i < 2; i++) {
            if (counts[i] > 0) meshes[i].drawInstanced(counts[i]);
        }
    }

    // ---------------------------------------------------------------- update

    private void update(TreeSystem trees, double focusD, boolean all) {
        if (focusD == last && density == lastDensity && all == lastOmni) return;
        last = focusD;
        lastDensity = density;
        lastOmni = all;
        float factor = Math.min(1f, Math.max(.69f, density));
        double reach = 17.85 * factor + 6.65;
        shootRange = factor;
        double a = Route.heading(focusD), fx = Math.sin(a), fz = -Math.cos(a);
        double[] origin = Route.roadPoint(focusD, 0, 2.1);
        double ox = origin[0], oy = origin[1], oz = origin[2];
        groups[0].clear();
        groups[1].clear();
        candidatesUsed = 0;
        hostsUsed = 0;
        for (int id = 0; id < 5; id++) {
            float[] transforms = trees.hostMatrices(id);
            float[] color = trees.hostColors(id);
            int total = trees.hostCount(id);
            if (transforms == null || color == null) continue;
            ArrayList<Candidate> list = groups[id < 3 ? 0 : 1];
            SprigsData.Socket[] tips = sockets[id];
            for (int j = 0; j < total; j++) {
                int at = j * 16;
                if (Math.hypot(transforms[at + 12] - ox, transforms[at + 14] - oz) > reach + 9) continue;
                HostFrame frame;
                if (hostsUsed < hostPool.size()) frame = hostPool.get(hostsUsed);
                else { frame = new HostFrame(); hostPool.add(frame); }
                hostsUsed++;
                float[] e = frame.e;
                System.arraycopy(transforms, at, e, 0, 16);
                // The usual affine top three rows; the fourth column is plant variation.
                e[3] = 0;
                e[7] = 0;
                e[11] = 0;
                e[15] = 1;
                for (SprigsData.Socket tip : tips) {
                    double px = e[0] * tip.root[0] + e[4] * tip.root[1]
                            + e[8] * tip.root[2] + e[12] - ox;
                    double py = e[1] * tip.root[0] + e[5] * tip.root[1]
                            + e[9] * tip.root[2] + e[13] - oy;
                    double pz = e[2] * tip.root[0] + e[6] * tip.root[1]
                            + e[10] * tip.root[2] + e[14] - oz;
                    double ds = px * px + py * py + pz * pz;
                    if (ds > reach * reach || (!all && px * fx + pz * fz < -12)) continue;
                    Candidate c;
                    if (candidatesUsed < candidatePool.size()) c = candidatePool.get(candidatesUsed);
                    else { c = new Candidate(); candidatePool.add(c); }
                    candidatesUsed++;
                    c.frame = frame;
                    c.tip = tip;
                    c.colors = color;
                    c.offset = j * 3;
                    c.score = (float) (Math.sqrt(ds) + tip.priority * .591 + Math.max(0, py) * .481);
                    list.add(c);
                }
            }
        }
        int budget = (int) Math.floor(factor * factor * 167);
        int available = budget;
        Comparator<Candidate> order = (p, q) -> Float.compare(p.score, q.score);
        float[] assembly = new float[16];
        for (int i = 0; i < 2; i++) {
            ArrayList<Candidate> list = groups[i];
            int slots = i == 0
                    ? available - Math.min(groups[1].size(), Math.round(budget * .44f))
                    : available;
            if (list.size() > slots || list.size() > LIMITS[i]) list.sort(order);
            int count = Math.max(0, Math.min(LIMITS[i], Math.min(slots, list.size())));
            counts[i] = count;
            available -= count;
            if (count <= 0) continue;
            boolean limited = list.size() > count;
            float reachLimit = limited ? list.get(count - 1).score : Float.POSITIVE_INFINITY;
            float[] out = matrices[i];
            for (int j = 0; j < count; j++) {
                Candidate c = list.get(j);
                Mat4.multiply(assembly, c.frame.e, c.tip.local);
                // The last ranks shrink into the parent spray. This avoids
                // branches snapping in at full length when a dense grove fills
                // the pool.
                float gain = Math.min(1f, .125f + Math.max(0f, reachLimit - c.score) * .316f);
                if (gain < 1f) {
                    for (int k = 0; k < 12; k++) assembly[k] *= gain;
                }
                assembly[3] = c.tip.phase;
                assembly[7] = c.colors[c.offset];
                assembly[11] = c.colors[c.offset + 1];
                assembly[15] = c.colors[c.offset + 2];
                System.arraycopy(assembly, 0, out, j * 16, 16);
            }
            meshes[i].uploadInstances(out, count);
        }
    }
}
