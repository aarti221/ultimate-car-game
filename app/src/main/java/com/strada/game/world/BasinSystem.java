package com.strada.game.world;

import android.content.res.AssetManager;
import android.util.Log;

import com.strada.game.graphics.Mesh;
import com.strada.game.graphics.ShaderProgram;

import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.List;
import java.util.zip.GZIPInputStream;

/**
 * Shores of Lago di Sera (lago.bin + promontorio.bin, LAGO survey tiles),
 * world-baked. Simplified native port of basin.js: tiles drawn with the
 * world shader using their survey colours; the planar-reflection render
 * target and atmospheric water shader of the original are not ported.
 * Tiles only exist around the first section, so drawing is gated to it.
 */
public final class BasinSystem {
    private static final String TAG = "StradaBasin";
    private static final double ACTIVE_UNTIL = 8000;

    private final List<Mesh> tiles = new ArrayList<>();

    public void init(AssetManager assets) {
        dispose();
        load(assets, "models/lago.bin");
        load(assets, "models/promontorio.bin");
        Log.i(TAG, "Loaded " + tiles.size() + " basin tiles");
    }

    private void load(AssetManager assets, String path) {
        byte[] bytes;
        try (InputStream in = new GZIPInputStream(assets.open(path))) {
            bytes = in.readAllBytes();
        } catch (IOException | RuntimeException e) {
            Log.e(TAG, "Basin tiles unavailable: " + path, e);
            return;
        }
        LagoData.Tile[] parsed;
        try {
            parsed = LagoData.parse(bytes);
        } catch (IOException | RuntimeException e) {
            Log.e(TAG, "Basin parse failed: " + path, e);
            return;
        }
        for (LagoData.Tile tile : parsed) {
            int vc = tile.vertexCount();
            float[] verts = new float[vc * 9];
            for (int k = 0; k < vc; k++) {
                int v = k * 9;
                verts[v] = tile.positions[k * 3];
                verts[v + 1] = tile.positions[k * 3 + 1];
                verts[v + 2] = tile.positions[k * 3 + 2];
                verts[v + 3] = tile.normals[k * 3] / 127f;
                verts[v + 4] = tile.normals[k * 3 + 1] / 127f;
                verts[v + 5] = tile.normals[k * 3 + 2] / 127f;
                verts[v + 6] = (tile.colours[k * 4] & 0xff) / 255f;
                verts[v + 7] = (tile.colours[k * 4 + 1] & 0xff) / 255f;
                verts[v + 8] = (tile.colours[k * 4 + 2] & 0xff) / 255f;
            }
            tiles.add(new Mesh(verts, tile.indices, new int[]{0, 1, 2}, new int[]{3, 3, 3}));
        }
    }

    public void draw(ShaderProgram color, float[] viewProjection, float[] eye,
                     com.strada.game.graphics.LightingSystem light, double focusD) {
        if (focusD > ACTIVE_UNTIL || tiles.isEmpty()) return;
        color.use();
        color.setMatrix4("uMVP", viewProjection);
        color.setFloat("uUnlit", 0f);
        color.setVec3("uLightDir", light.sunDir[0], light.sunDir[1], light.sunDir[2]);
        color.setVec3("uSunColor", light.sunColor[0], light.sunColor[1], light.sunColor[2]);
        color.setVec3("uAmbient", light.ambient[0], light.ambient[1], light.ambient[2]);
        color.setVec3("uFogColor", light.fogColor[0], light.fogColor[1], light.fogColor[2]);
        color.setFloat("uFogStart", light.fogStart);
        color.setFloat("uFogEnd", light.fogEnd);
        color.setVec3("uEye", eye[0], eye[1], eye[2]);
        color.setFloat("uWetness", 0f);
        for (Mesh tile : tiles) tile.draw();
    }

    public void dispose() {
        for (Mesh tile : tiles) tile.dispose();
        tiles.clear();
    }
}
