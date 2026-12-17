package com.strada.game.world;

import android.content.res.AssetManager;
import android.util.Log;

import com.strada.game.graphics.Mesh;
import com.strada.game.graphics.Pnt5Data;

import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.List;
import java.util.zip.GZIPInputStream;

/**
 * The eleven Passo Sera viaducts from the original PNT5 survey
 * (models/bridges.bin, gzip-compressed). Each section is drawn only near
 * the player, switching between the survey's low/medium/full index prefixes
 * by distance, mirroring bridges.js. Materials are simplified to the
 * survey's finish colours lit by the world shader; the original dressed
 * masonry atlas and weathering shader are not ported.
 */
public final class BridgeSystem {
    private static final String TAG = "StradaBridges";
    private static final double CULL_DISTANCE = 1300;

    private static final class SectionMesh {
        final Mesh mesh;
        final double start, end;
        final int low, medium, full;

        SectionMesh(Mesh mesh, double start, double end, int low, int medium, int full) {
            this.mesh = mesh;
            this.start = start;
            this.end = end;
            this.low = low;
            this.medium = medium;
            this.full = full;
        }
    }

    private final List<SectionMesh> sections = new ArrayList<>();

    public void init(AssetManager assets) {
        dispose();
        byte[] bytes;
        try (InputStream in = new GZIPInputStream(assets.open("models/bridges.bin"))) {
            bytes = in.readAllBytes();
        } catch (IOException | RuntimeException e) {
            Log.e(TAG, "Bridges unavailable", e);
            return;
        }
        Pnt5Data.Section[] parsed;
        try {
            parsed = Pnt5Data.parse(bytes);
        } catch (IOException | RuntimeException e) {
            Log.e(TAG, "Bridge parse failed", e);
            return;
        }
        for (Pnt5Data.Section s : parsed) {
            int vc = s.vertexCount();
            float[] verts = new float[vc * 9];
            for (int k = 0; k < vc; k++) {
                int v = k * 9;
                verts[v] = s.positions[k * 3] + s.cx;
                verts[v + 1] = s.positions[k * 3 + 1] + s.cy;
                verts[v + 2] = s.positions[k * 3 + 2] + s.cz;
                float nx = s.normals[k * 4] / 127f;
                float ny = s.normals[k * 4 + 1] / 127f;
                float nz = s.normals[k * 4 + 2] / 127f;
                verts[v + 3] = nx;
                verts[v + 4] = ny;
                verts[v + 5] = nz;
                int kind = ((s.normals[k * 4 + 3] % 32) + 32) % 32;
                float r = (s.finish[k * 4] & 0xff) / 255f;
                float g = (s.finish[k * 4 + 1] & 0xff) / 255f;
                float b = (s.finish[k * 4 + 2] & 0xff) / 255f;
                if (kind == 24) {
                    r = 1f; g = .817f; b = .513f;
                } else if (kind > 24) {
                    r = Math.min(1.6f, r * 1.6f);
                    g = Math.min(1.6f, g * 1.6f);
                    b = Math.min(1.6f, b * 1.6f);
                }
                verts[v + 6] = r;
                verts[v + 7] = g;
                verts[v + 8] = b;
            }
            Mesh mesh = new Mesh(verts, s.indices, new int[]{0, 1, 2}, new int[]{3, 3, 3});
            sections.add(new SectionMesh(mesh, s.spanStart, s.spanEnd,
                    s.lowCount, s.mediumCount, s.indices.length));
        }
        Log.i(TAG, "Loaded " + sections.size() + " bridge sections");
    }

    public void draw(double focusD) {
        for (SectionMesh s : sections) {
            double dist = focusD < s.start ? s.start - focusD
                    : focusD > s.end ? focusD - s.end : 0;
            if (dist > CULL_DISTANCE) continue;
            int count = dist > 420 ? s.low : dist > 200 ? s.medium : s.full;
            if (count > 0) s.mesh.drawRange(count);
        }
    }

    public void dispose() {
        for (SectionMesh s : sections) s.mesh.dispose();
        sections.clear();
    }
}
