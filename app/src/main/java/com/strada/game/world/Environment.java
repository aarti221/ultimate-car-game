package com.strada.game.world;

import android.content.res.AssetManager;
import android.util.Log;

import com.strada.game.graphics.LightingSystem;
import com.strada.game.graphics.Mesh;
import com.strada.game.graphics.ShaderProgram;
import com.strada.game.graphics.SkyShader;
import com.strada.game.graphics.TextureManager;

/**
 * Sky and atmosphere (light.js sky mesh): panorama dome with cloud
 * volumes, mountain skyline and aerial fog tint, driven by the
 * LightRig values on {@link LightingSystem}. Drawn first with depth
 * testing disabled by the renderer; the box is projected to the far
 * plane (xyww) so it never clips.
 */
public final class Environment {
    private static final String TAG = "StradaSky";
    public final LightingSystem light = new LightingSystem();
    private Mesh sky;
    private ShaderProgram skyProgram;
    private TextureManager textures;
    private int luceTex, tramontoTex, aretesTex, fieldsTex;
    private boolean ready;

    public void init(AssetManager assets) {
        dispose();
        try {
            sky = buildBox();
            skyProgram = new ShaderProgram(SkyShader.VERTEX, SkyShader.FRAGMENT);
            textures = new TextureManager(assets);
            luceTex = textures.load("textures/luce.webp");
            tramontoTex = textures.load("textures/tramonto.webp");
            aretesTex = textures.load("textures/aretes.webp");
            fieldsTex = textures.load("textures/fields.png");
            ready = true;
        } catch (RuntimeException e) {
            Log.e(TAG, "Sky panoramas unavailable", e);
            ready = false;
        }
    }

    private static Mesh buildBox() {
        float[][] corners = {
                {-1, -1, -1}, {1, -1, -1}, {1, 1, -1}, {-1, 1, -1},
                {-1, -1, 1}, {1, -1, 1}, {1, 1, 1}, {-1, 1, 1}};
        float[] v = new float[corners.length * 3];
        for (int i = 0; i < corners.length; i++) {
            v[i * 3] = corners[i][0];
            v[i * 3 + 1] = corners[i][1];
            v[i * 3 + 2] = corners[i][2];
        }
        int[] idx = {4, 5, 6, 4, 6, 7, 1, 0, 3, 1, 3, 2, 5, 1, 2, 5, 2, 6,
                0, 4, 7, 0, 7, 3, 7, 6, 2, 7, 2, 3, 0, 1, 5, 0, 5, 4};
        return new Mesh(v, idx, new int[]{0}, new int[]{3});
    }

    public void update(double d) { }

    public void setStyle(int style) { light.setStyle(style); }

    /** Draws the panorama sky dome (depth test handled by the caller). */
    public void drawSky(float[] view, float[] projection, float[] eye, float clock) {
        if (!ready || sky == null) return;
        skyProgram.use();
        skyProgram.setMatrix4("uView", view);
        skyProgram.setMatrix4("uProj", projection);
        skyProgram.setVec3("uLightDir", light.sunDir[0], light.sunDir[1], light.sunDir[2]);
        skyProgram.setVec3("uSunColor", light.sunColor[0], light.sunColor[1], light.sunColor[2]);
        skyProgram.setVec3("uAmbient", light.ambient[0], light.ambient[1], light.ambient[2]);
        skyProgram.setVec3("uFogColor", light.fogColor[0], light.fogColor[1], light.fogColor[2]);
        skyProgram.setVec3("uEye", eye[0], eye[1], eye[2]);
        skyProgram.setFloat("uFogStart", light.fogStart);
        skyProgram.setFloat("uFogEnd", light.fogEnd);
        skyProgram.setFloat("uClock", clock);
        skyProgram.setFloat("uDusk", light.dusk);
        skyProgram.setFloat("uRainCloud", light.rainCloud);
        skyProgram.setFloat("uSeaGate", light.seaGate);
        skyProgram.setFloat("uRangeShift", light.rangeShift);
        skyProgram.setFloat("uShadowEnabled", 0f);
        skyProgram.setInt("uLuce", 0);
        skyProgram.setInt("uTramonto", 1);
        skyProgram.setInt("uShadowMap", 2);
        skyProgram.setInt("uAretes", 3);
        skyProgram.setInt("uFields", 4);
        bindTex(0, luceTex);
        bindTex(1, tramontoTex);
        bindTex(3, aretesTex);
        bindTex(4, fieldsTex);
        sky.draw();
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

    public void dispose() {
        if (sky != null) sky.dispose();
        sky = null;
        try {
            if (skyProgram != null) skyProgram.dispose();
        } catch (RuntimeException ignored) { }
        skyProgram = null;
        try {
            if (textures != null) textures.dispose();
        } catch (RuntimeException ignored) { }
        textures = null;
        luceTex = tramontoTex = aretesTex = fieldsTex = 0;
        ready = false;
    }
}
