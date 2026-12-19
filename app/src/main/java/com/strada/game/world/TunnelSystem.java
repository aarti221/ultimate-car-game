package com.strada.game.world;

import android.content.res.AssetManager;
import android.util.Log;

import com.strada.game.graphics.LightingSystem;
import com.strada.game.graphics.Mesh;
import com.strada.game.graphics.ShaderProgram;
import com.strada.game.graphics.TextureManager;
import com.strada.game.graphics.TunnelShader;

import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.List;
import java.util.zip.GZIPInputStream;

/**
 * The ten Passo Sera tunnels (tunnels.js): GAL1 survey blocks placed on
 * the route frame with far/mid/full LOD prefixes, drawn with the
 * enamel-atlas tunnel material (tunnels.webp): finish-coded layers,
 * grime/runoff ageing, luminaire pools with lens traces, emergency
 * washes and in-bore haze. Traffic lamp pools are player-only.
 */
public final class TunnelSystem {
    private static final String TAG = "StradaTunnels";
    private static final double CULL_DISTANCE = 1200;
    private static final float[][] TUNNEL_LAMPS = {
            {.98f, .90f, .76f}, {1, .69f, .38f}, {.81f, .925f, 1}, {1, .805f, .535f},
            {.884f, .954f, 1}, {1, .73f, .426f}, {.829f, .938f, 1}, {1, .688f, .391f},
            {1, .888f, .73f}, {.85f, .942f, 1}};

    private static final class BlockMesh {
        final Mesh mesh;
        final double start, end, lengthM;
        final int far, mid, full;
        final float[] lampTint;

        BlockMesh(Mesh mesh, double start, double end, int far, int mid, int full, float[] lampTint) {
            this.mesh = mesh;
            this.start = start;
            this.end = end;
            this.lengthM = end - start;
            this.far = far;
            this.mid = mid;
            this.full = full;
            this.lampTint = lampTint;
        }
    }

    private final List<BlockMesh> blocks = new ArrayList<>();
    private ShaderProgram program;
    private TextureManager textures;
    private int gallerieTex, chipTex, fieldsTex;
    private boolean ready;

    /** Shadow camera set by WorldManager each frame, like VillageSystem. */
    public float[] shadowVP;
    public boolean shadowEnabled;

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
        try {
            for (Gal1Data.Block t : parsed) {
                int vc = t.vertexCount();
                float[] verts = new float[vc * 20];
                for (int k = 0; k < vc; k++) {
                    int v = k * 20;
                    verts[v] = t.positions[k * 3];
                    verts[v + 1] = t.positions[k * 3 + 1];
                    verts[v + 2] = t.positions[k * 3 + 2];
                    for (int j = 0; j < 4; j++) {
                        verts[v + 3 + j] = t.normals[k * 4 + j];
                        verts[v + 7 + j] = (t.tint[k * 4 + j] & 0xff) / 255f;
                        verts[v + 11 + j] = t.survey[k * 4 + j];
                    }
                    verts[v + 15] = t.rake[k * 2];
                    verts[v + 16] = t.rake[k * 2 + 1];
                    verts[v + 17] = t.metres[k * 2];
                    verts[v + 18] = t.metres[k * 2 + 1];
                }
                Mesh mesh = new Mesh(verts, t.indices, new int[]{0, 1, 2, 3, 4, 5},
                        new int[]{3, 4, 4, 4, 2, 2});
                float[] tint = TUNNEL_LAMPS[0];
                for (int i = 0; i < Route.TUNNELS.length; i++) {
                    if (t.spanStart >= Route.TUNNELS[i][0] - 1 && t.spanStart <= Route.TUNNELS[i][1]) {
                        tint = TUNNEL_LAMPS[i];
                        break;
                    }
                }
                blocks.add(new BlockMesh(mesh, t.spanStart, t.spanEnd,
                        t.farCount, t.midCount, t.indices.length, tint));
            }
            program = new ShaderProgram(TunnelShader.VERTEX, TunnelShader.FRAGMENT);
            textures = new TextureManager(assets);
            gallerieTex = textures.load("textures/tunnels.webp");
            chipTex = textures.load("textures/chip.png");
            fieldsTex = textures.load("textures/fields.png");
            ready = true;
        } catch (RuntimeException e) {
            Log.e(TAG, "Tunnel material unavailable", e);
            ready = false;
        }
        Log.i(TAG, "Loaded " + blocks.size() + " tunnel blocks");
    }

    public void draw(float[] vp, float[] eye, LightingSystem light, double focusD, float clock,
                     float damp, float lamps, float brake, float[] playerPos, float[] playerDir,
                     float under) {
        if (!ready || program == null) return;
        program.use();
        program.setMatrix4("uMVP", vp);
        program.setVec3("uLightDir", light.sunDir[0], light.sunDir[1], light.sunDir[2]);
        program.setVec3("uSunColor", light.sunColor[0], light.sunColor[1], light.sunColor[2]);
        program.setVec3("uAmbient", light.ambient[0], light.ambient[1], light.ambient[2]);
        program.setVec3("uFogColor", light.fogColor[0], light.fogColor[1], light.fogColor[2]);
        program.setVec3("uEye", eye[0], eye[1], eye[2]);
        program.setVec3("uPlayerPos", playerPos[0], playerPos[1], playerPos[2]);
        program.setVec3("uPlayerDir", playerDir[0], playerDir[1], playerDir[2]);
        program.setFloat("uFogStart", light.fogStart);
        program.setFloat("uFogEnd", light.fogEnd);
        program.setFloat("uClock", clock);
        program.setFloat("uDamp", damp);
        program.setFloat("uLampsOn", lamps);
        program.setFloat("uBrakePower", brake);
        program.setFloat("uUnder", under);
        if (shadowVP != null) {
            program.setMatrix4("uLightVP", shadowVP);
            program.setInt("uShadowMap", 2);
            program.setFloat("uShadowEnabled", shadowEnabled ? 1f : 0f);
        } else {
            program.setFloat("uShadowEnabled", 0f);
        }
        program.setInt("uGallerie", 0);
        program.setInt("uChip", 1);
        program.setInt("uFields", 4);
        bindTex(0, gallerieTex);
        bindTex(1, chipTex);
        bindTex(4, fieldsTex);
        for (BlockMesh t : blocks) {
            double dist = focusD < t.start ? t.start - focusD
                    : focusD > t.end ? focusD - t.end : 0;
            if (dist > CULL_DISTANCE) continue;
            int count = dist > 180 ? t.far : dist > 70 ? t.mid : t.full;
            if (count <= 0) continue;
            program.setVec3("uLampTint", t.lampTint[0], t.lampTint[1], t.lampTint[2]);
            program.setFloat("uLengthM", (float) t.lengthM);
            t.mesh.drawRange(count);
        }
        bindTex(0, 0);
        bindTex(1, 0);
        bindTex(4, 0);
    }

    /** Raw range draw for the depth pass (renderer binds the depth program). */
    public void draw(double focusD) {
        for (BlockMesh t : blocks) {
            double dist = focusD < t.start ? t.start - focusD
                    : focusD > t.end ? focusD - t.end : 0;
            if (dist > CULL_DISTANCE) continue;
            int count = dist > 180 ? t.far : dist > 70 ? t.mid : t.full;
            if (count > 0) t.mesh.drawRange(count);
        }
    }

    private static void bindTex(int unit, int tex) {
        android.opengl.GLES30.glActiveTexture(android.opengl.GLES30.GL_TEXTURE0 + unit);
        android.opengl.GLES30.glBindTexture(android.opengl.GLES30.GL_TEXTURE_2D, tex);
        android.opengl.GLES30.glActiveTexture(android.opengl.GLES30.GL_TEXTURE0);
    }

    public void dispose() {
        for (BlockMesh t : blocks) t.mesh.dispose();
        blocks.clear();
        try {
            if (program != null) program.dispose();
        } catch (RuntimeException ignored) { }
        program = null;
        try {
            if (textures != null) textures.dispose();
        } catch (RuntimeException ignored) { }
        textures = null;
        gallerieTex = chipTex = fieldsTex = 0;
        ready = false;
    }
}
