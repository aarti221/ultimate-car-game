package com.strada.game.world;

import android.content.res.AssetManager;
import android.util.Log;

import com.strada.game.graphics.BridgeShader;
import com.strada.game.graphics.LightingSystem;
import com.strada.game.graphics.Mat4;
import com.strada.game.graphics.Mesh;
import com.strada.game.graphics.Pnt5Data;
import com.strada.game.graphics.ShaderProgram;
import com.strada.game.graphics.TextureManager;

import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.List;
import java.util.zip.GZIPInputStream;

/**
 * The eleven Passo Sera viaducts (bridges.js): PNT5 sections in local
 * space drawn with the dressed-masonry atlas material (bridges.webp),
 * LOD index prefixes by distance, stay-cable coverage inflation, and
 * the player's passing-light pools. Crash light omitted.
 */
public final class BridgeSystem {
    private static final String TAG = "StradaBridges";
    private static final double CULL_DISTANCE = 1300;

    private static final class SectionMesh {
        final Mesh mesh;
        final double start, end;
        final int low, medium, full;
        final float[] model;

        SectionMesh(Mesh mesh, double start, double end, int low, int medium, int full, float[] model) {
            this.mesh = mesh;
            this.start = start;
            this.end = end;
            this.low = low;
            this.medium = medium;
            this.full = full;
            this.model = model;
        }
    }

    private final List<SectionMesh> sections = new ArrayList<>();
    private ShaderProgram program;
    private TextureManager textures;
    private int crossingsTex, chipTex, fieldsTex;
    private boolean ready;

    /** Shadow camera set by WorldManager each frame, like VillageSystem. */
    public float[] shadowVP;
    public boolean shadowEnabled;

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
        try {
            for (Pnt5Data.Section s : parsed) {
                int vc = s.vertexCount();
                float[] verts = new float[vc * 11];
                for (int k = 0; k < vc; k++) {
                    int v = k * 11;
                    verts[v] = s.positions[k * 3];
                    verts[v + 1] = s.positions[k * 3 + 1];
                    verts[v + 2] = s.positions[k * 3 + 2];
                    for (int j = 0; j < 4; j++) {
                        verts[v + 3 + j] = s.normals[k * 4 + j];
                        verts[v + 7 + j] = (s.finish[k * 4 + j] & 0xff) / 255f;
                    }
                }
                Mesh mesh = new Mesh(verts, s.indices, new int[]{0, 1, 2}, new int[]{3, 4, 4});
                float[] model = Mat4.identity();
                Mat4.translate(model, s.cx, s.cy, s.cz);
                sections.add(new SectionMesh(mesh, s.spanStart, s.spanEnd,
                        s.lowCount, s.mediumCount, s.indices.length, model));
            }
            program = new ShaderProgram(BridgeShader.VERTEX, BridgeShader.FRAGMENT);
            textures = new TextureManager(assets);
            crossingsTex = textures.load("textures/bridges.webp");
            chipTex = textures.load("textures/chip.png");
            fieldsTex = textures.load("textures/fields.png");
            ready = true;
        } catch (RuntimeException e) {
            Log.e(TAG, "Bridge material unavailable", e);
            ready = false;
        }
        Log.i(TAG, "Loaded " + sections.size() + " bridge sections");
    }

    public void draw(float[] vp, float[] view, float[] proj, float[] eye, LightingSystem light,
                     double focusD, float damp, float lamps, float brake,
                     float[] playerPos, float[] playerDir) {
        if (!ready || program == null) return;
        program.use();
        program.setMatrix4("uView", view);
        program.setFloat("uProj11", proj[5]);
        program.setVec3("uLightDir", light.sunDir[0], light.sunDir[1], light.sunDir[2]);
        program.setVec3("uSunColor", light.sunColor[0], light.sunColor[1], light.sunColor[2]);
        program.setVec3("uAmbient", light.ambient[0], light.ambient[1], light.ambient[2]);
        program.setVec3("uFogColor", light.fogColor[0], light.fogColor[1], light.fogColor[2]);
        program.setVec3("uEye", eye[0], eye[1], eye[2]);
        program.setVec3("uPlayerPos", playerPos[0], playerPos[1], playerPos[2]);
        program.setVec3("uPlayerDir", playerDir[0], playerDir[1], playerDir[2]);
        program.setFloat("uFogStart", light.fogStart);
        program.setFloat("uFogEnd", light.fogEnd);
        program.setFloat("uDamp", damp);
        program.setFloat("uLampsOn", lamps);
        program.setFloat("uBrakePower", brake);
        if (shadowVP != null) {
            program.setMatrix4("uLightVP", shadowVP);
            program.setInt("uShadowMap", 2);
            program.setFloat("uShadowEnabled", shadowEnabled ? 1f : 0f);
        } else {
            program.setFloat("uShadowEnabled", 0f);
        }
        program.setInt("uCrossings", 0);
        program.setInt("uChip", 1);
        program.setInt("uFields", 4);
        bindTex(0, crossingsTex);
        bindTex(1, chipTex);
        bindTex(4, fieldsTex);
        float[] mvp = new float[16];
        for (SectionMesh s : sections) {
            double dist = focusD < s.start ? s.start - focusD
                    : focusD > s.end ? focusD - s.end : 0;
            if (dist > CULL_DISTANCE) continue;
            int count = dist > 420 ? s.low : dist > 200 ? s.medium : s.full;
            if (count <= 0) continue;
            Mat4.multiply(mvp, s.model, vp);
            program.setMatrix4("uMVP", mvp);
            program.setMatrix4("uModel", s.model);
            s.mesh.drawRange(count);
        }
        bindTex(0, 0);
        bindTex(1, 0);
        bindTex(4, 0);
    }

    /** Raw range draw for the depth pass with per-section light VP. */
    public void drawDepth(ShaderProgram depth, float[] lightVp, double focusD) {
        float[] mvp = new float[16];
        for (SectionMesh s : sections) {
            double dist = focusD < s.start ? s.start - focusD
                    : focusD > s.end ? focusD - s.end : 0;
            if (dist > CULL_DISTANCE) continue;
            int count = dist > 420 ? s.low : dist > 200 ? s.medium : s.full;
            if (count <= 0) continue;
            Mat4.multiply(mvp, s.model, lightVp);
            depth.setMatrix4("uLightVP", mvp);
            s.mesh.drawRange(count);
        }
        depth.setMatrix4("uLightVP", lightVp);
    }

    private static void bindTex(int unit, int tex) {
        android.opengl.GLES30.glActiveTexture(android.opengl.GLES30.GL_TEXTURE0 + unit);
        android.opengl.GLES30.glBindTexture(android.opengl.GLES30.GL_TEXTURE_2D, tex);
        android.opengl.GLES30.glActiveTexture(android.opengl.GLES30.GL_TEXTURE0);
    }

    public void dispose() {
        for (SectionMesh s : sections) s.mesh.dispose();
        sections.clear();
        try {
            if (program != null) program.dispose();
        } catch (RuntimeException ignored) { }
        program = null;
        try {
            if (textures != null) textures.dispose();
        } catch (RuntimeException ignored) { }
        textures = null;
        crossingsTex = chipTex = fieldsTex = 0;
        ready = false;
    }
}
