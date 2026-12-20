package com.strada.game.world;

import android.content.res.AssetManager;
import android.util.Log;

import com.strada.game.graphics.ForteShader;
import com.strada.game.graphics.LightingSystem;
import com.strada.game.graphics.Mat4;
import com.strada.game.graphics.Mesh;
import com.strada.game.graphics.ShaderProgram;
import com.strada.game.graphics.TextureManager;

import java.io.IOException;
import java.io.InputStream;

/**
 * Rocca dell'Airone (forte.js): the FOR1 island survey in local space
 * drawn with the hand-drawn masonry/shutter/planting atlas (forte.webp),
 * metric course projection, clock hands, moored-boat heave, pennant
 * billow and the three-tier distance coverage. Visible in its
 * [1688, 4992] route window; the lake's separate reflection pass is not
 * ported.
 */
public final class ForteSystem {
    private static final String TAG = "StradaForte";
    private static final double CENTRE_Y = 38;

    private Mesh mesh;
    private ShaderProgram program;
    private TextureManager textures;
    private int fortesTex, fieldsTex;
    private float[] model = Mat4.identity();
    private float siteX, siteY;
    private float dialX, dialY, uvScale;
    private int nearCount, midCount, fullCount;
    private boolean ready;

    /** Shadow camera set by WorldManager each frame, like VillageSystem. */
    public float[] shadowVP;
    public boolean shadowEnabled;

    public void init(AssetManager assets) {
        dispose();
        byte[] bytes;
        try (InputStream in = assets.open("models/forte.bin")) {
            bytes = in.readAllBytes();
        } catch (IOException | RuntimeException e) {
            Log.e(TAG, "Island survey unavailable", e);
            return;
        }
        SiteData.Forte forte;
        try {
            forte = SiteData.parseForte(bytes);
        } catch (IOException | RuntimeException e) {
            Log.e(TAG, "Island parse failed", e);
            return;
        }
        try {
            int n = forte.vertexCount();
            float[] verts = new float[n * 14];
            for (int i = 0; i < n; i++) {
                int o = i * 14;
                verts[o] = forte.positions[i * 3];
                verts[o + 1] = forte.positions[i * 3 + 1];
                verts[o + 2] = forte.positions[i * 3 + 2];
                for (int j = 0; j < 4; j++) {
                    verts[o + 3 + j] = forte.profile[i * 4 + j];
                    verts[o + 7 + j] = forte.finish[i * 4 + j] & 0xff;
                }
                verts[o + 11] = forte.course[i * 2];
                verts[o + 12] = forte.course[i * 2 + 1];
                verts[o + 13] = forte.tier[i];
            }
            mesh = new Mesh(verts, forte.indices, new int[]{0, 1, 2, 3, 4}, new int[]{3, 4, 4, 2, 1});
            model = Mat4.identity();
            Mat4.translate(model, forte.siteX, 0, -forte.siteY);
            Mat4.rotateY(model, forte.siteAngle);
            siteX = forte.siteX;
            siteY = forte.siteY;
            dialX = forte.dialX;
            dialY = forte.dialY;
            uvScale = forte.uvScale;
            nearCount = forte.nearCount;
            midCount = forte.midCount;
            fullCount = forte.fullCount;
            program = new ShaderProgram(ForteShader.VERTEX, ForteShader.FRAGMENT);
            textures = new TextureManager(assets);
            fortesTex = textures.load("textures/forte.webp");
            fieldsTex = textures.load("textures/fields.png");
            ready = true;
        } catch (RuntimeException e) {
            Log.e(TAG, "Island material unavailable", e);
            ready = false;
        }
        Log.i(TAG, "Loaded Rocca dell'Airone (" + nearCount + "/" + midCount + "/" + fullCount + " indices)");
    }

    public void draw(float[] vp, float[] eye, LightingSystem light, double focusD,
                     float clock, float dusk, float rain) {
        if (!ready || program == null) return;
        if (focusD < 1688 || focusD > 4992) return;
        double cx = siteX, cy = CENTRE_Y, cz = -siteY;
        double dist = Math.sqrt(sq(eye[0] - cx) + sq(eye[1] - cy) + sq(eye[2] - cz));
        // forte.js onBeforeRender: level 0 far, 1 mid, 2 near; coverage fades.
        int level = dist >= 699 ? 0 : dist >= 395 ? 1 : 2;
        float[] coverage = {fade(1224, 1510, (float) dist), fade(627, 699, (float) dist),
                fade(328, 395, (float) dist)};
        int count = level == 0 ? nearCount : level == 1 ? midCount : fullCount;
        if (count <= 0) return;
        // Clock hands: minutes = (time/60 + 120*dusk) % 720, angle = pi*minutes/360.
        double minutes = (clock / 60.0 + 120 * dusk) % 720;
        double angle = Math.PI * minutes / 360;
        float[] mvp = new float[16];
        Mat4.multiply(mvp, model, vp);
        program.use();
        program.setMatrix4("uMVP", mvp);
        program.setMatrix4("uModel", model);
        program.setFloat("uClock", clock);
        program.setFloat("uDusk", dusk);
        program.setFloat("uRain", rain);
        program.setFloat("uUvScale", uvScale);
        program.setVec2("uDial", dialX, dialY);
        program.setVec4("uHands", (float) Math.cos(angle), (float) Math.sin(angle),
                (float) Math.cos(12 * angle), (float) Math.sin(12 * angle));
        program.setVec3("uCoverage", coverage[0], coverage[1], coverage[2]);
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
        program.setInt("uFortes", 0);
        program.setInt("uFields", 1);
        bindTex(0, fortesTex);
        bindTex(1, fieldsTex);
        mesh.drawRange(count);
        bindTex(0, 0);
        bindTex(1, 0);
    }

    /** Depth draw for the shadow pass with the section model folded in. */
    public void drawDepth(ShaderProgram depth, float[] lightVp, double focusD) {
        if (!ready || mesh == null) return;
        if (focusD < 1688 || focusD > 4992) return;
        float[] mvp = new float[16];
        Mat4.multiply(mvp, model, lightVp);
        depth.setMatrix4("uLightVP", mvp);
        mesh.drawRange(fullCount);
        depth.setMatrix4("uLightVP", lightVp);
    }

    private static float fade(float a, float b, float x) {
        float t = Math.max(0f, Math.min(1f, (x - a) / (b - a)));
        return 1f - t * t * (3 - 2 * t);
    }

    private static double sq(double x) { return x * x; }

    private static void bindTex(int unit, int tex) {
        android.opengl.GLES30.glActiveTexture(android.opengl.GLES30.GL_TEXTURE0 + unit);
        android.opengl.GLES30.glBindTexture(android.opengl.GLES30.GL_TEXTURE_2D, tex);
        android.opengl.GLES30.glActiveTexture(android.opengl.GLES30.GL_TEXTURE0);
    }

    public void dispose() {
        if (mesh != null) mesh.dispose();
        mesh = null;
        try {
            if (program != null) program.dispose();
        } catch (RuntimeException ignored) { }
        program = null;
        try {
            if (textures != null) textures.dispose();
        } catch (RuntimeException ignored) { }
        textures = null;
        fortesTex = fieldsTex = 0;
        ready = false;
    }
}
