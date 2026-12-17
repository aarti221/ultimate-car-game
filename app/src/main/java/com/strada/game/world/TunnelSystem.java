package com.strada.game.world;

import android.content.res.AssetManager;
import android.util.Log;

import com.strada.game.graphics.Mesh;

import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.List;
import java.util.zip.GZIPInputStream;

/**
 * The ten Passo Sera tunnels from the original GAL1 survey
 * (models/tunnels.bin, gzip-compressed). Blocks are placed onto the route
 * survey by {@link Gal1Data} and drawn near the player with the survey's
 * far/mid/full index prefixes, mirroring tunnels.js. Materials are
 * simplified to the survey tint colours lit by the world shader; the
 * per-tunnel enamel atlas, lamp tints and signage are not ported.
 */
public final class TunnelSystem {
    private static final String TAG = "StradaTunnels";
    private static final double CULL_DISTANCE = 1200;

    private static final class BlockMesh {
        final Mesh mesh;
        final double start, end;
        final int far, mid, full;

        BlockMesh(Mesh mesh, double start, double end, int far, int mid, int full) {
            this.mesh = mesh;
            this.start = start;
            this.end = end;
            this.far = far;
            this.mid = mid;
            this.full = full;
        }
    }

    private final List<BlockMesh> blocks = new ArrayList<>();

    public void init(AssetManager assets) {
        dispose();
        byte[] bytes;
        try (InputStream in = new GZIPInputStream(assets.open("models/tunnels.bin"))) {
            bytes = in.readAllBytes();
        } catch (IOException | RuntimeException e) {
            Log.e(TAG, "Tunnels unavailable", e);
            return;
        }
        Gal1Data.Block[] parsed;
        try {
            parsed = Gal1Data.parse(bytes);
        } catch (IOException | RuntimeException e) {
            Log.e(TAG, "Tunnel parse failed", e);
            return;
        }
        for (Gal1Data.Block t : parsed) {
            int vc = t.vertexCount();
            float[] verts = new float[vc * 9];
            for (int k = 0; k < vc; k++) {
                int v = k * 9;
                verts[v] = t.positions[k * 3];
                verts[v + 1] = t.positions[k * 3 + 1];
                verts[v + 2] = t.positions[k * 3 + 2];
                verts[v + 3] = t.normals[k * 4] / 127f;
                verts[v + 4] = t.normals[k * 4 + 1] / 127f;
                verts[v + 5] = t.normals[k * 4 + 2] / 127f;
                verts[v + 6] = (t.tint[k * 4] & 0xff) / 255f;
                verts[v + 7] = (t.tint[k * 4 + 1] & 0xff) / 255f;
                verts[v + 8] = (t.tint[k * 4 + 2] & 0xff) / 255f;
            }
            Mesh mesh = new Mesh(verts, t.indices, new int[]{0, 1, 2}, new int[]{3, 3, 3});
            blocks.add(new BlockMesh(mesh, t.spanStart, t.spanEnd,
                    t.farCount, t.midCount, t.indices.length));
        }
        Log.i(TAG, "Loaded " + blocks.size() + " tunnel blocks");
    }

    public void draw(double focusD) {
        for (BlockMesh t : blocks) {
            double dist = focusD < t.start ? t.start - focusD
                    : focusD > t.end ? focusD - t.end : 0;
            if (dist > CULL_DISTANCE) continue;
            int count = dist > 180 ? t.far : dist > 70 ? t.mid : t.full;
            if (count > 0) t.mesh.drawRange(count);
        }
    }

    public void dispose() {
        for (BlockMesh t : blocks) t.mesh.dispose();
        blocks.clear();
    }
}
