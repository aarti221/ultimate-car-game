package com.strada.game.world;

import android.content.res.AssetManager;
import android.opengl.GLES30;
import android.util.Log;

import com.strada.game.graphics.LampGlassShader;
import com.strada.game.graphics.LightingSystem;
import com.strada.game.graphics.Mesh;
import com.strada.game.graphics.ShaderCommon;
import com.strada.game.graphics.ShaderProgram;
import com.strada.game.graphics.TextureManager;

import java.io.IOException;
import java.io.InputStream;

/**
 * Hero-car lamp hardcoat covers (lamp-glass.js): the three VLG1 cover
 * meshes drawn over the opaque optical stack with premultiplied blending
 * (ONE, ONE_MINUS_SRC_ALPHA; alpha ZERO/ONE), depth write off. The chase
 * view drops the front-lamp prefix so the cabin does not reveal covers
 * hidden behind it; wrecked or damaged cars and lite traffic have no
 * covers, matching the original visibility rule.
 */
public final class LampGlassSystem {
    private static final String TAG = "StradaLampGlass";

    private Mesh[] meshes;
    private int[] splits;   // front-split index per car
    private int[] counts;   // index count per car
    private ShaderProgram program;
    private TextureManager textures;
    private int beadsTexture;
    private boolean ready;

    public void init(AssetManager assets) {
        dispose();
        try {
            LampGlassData.Cover[] covers =
                    LampGlassData.parse(read(assets, "models/lampglass.bin"));
            meshes = new Mesh[covers.length];
            splits = new int[covers.length];
            counts = new int[covers.length];
            for (int i = 0; i < covers.length; i++) {
                meshes[i] = build(covers[i]);
                splits[i] = covers[i].frontSplit;
                counts[i] = covers[i].indexCount();
            }
            program = new ShaderProgram(LampGlassShader.VERTEX, ShaderCommon.HEAD + LampGlassShader.FRAGMENT);
            textures = new TextureManager(assets);
            beadsTexture = textures.load("textures/beads.png");
            ready = true;
        } catch (IOException | RuntimeException e) {
            Log.e(TAG, "Lamp cover archive unavailable", e);
            ready = false;
        }
    }

    private static byte[] read(AssetManager assets, String path) throws IOException {
        try (InputStream in = assets.open(path)) {
            return in.readAllBytes();
        }
    }

    /** position3 + normal3 + finish4 interleaved (finish kept as 0..255 floats). */
    private static Mesh build(LampGlassData.Cover c) {
        int n = c.vertexCount();
        float[] v = new float[n * 10];
        for (int i = 0; i < n; i++) {
            int o = i * 10;
            v[o] = c.positions[i * 3];
            v[o + 1] = c.positions[i * 3 + 1];
            v[o + 2] = c.positions[i * 3 + 2];
            v[o + 3] = c.normals[i * 3];
            v[o + 4] = c.normals[i * 3 + 1];
            v[o + 5] = c.normals[i * 3 + 2];
            v[o + 6] = c.finish[i * 4];
            v[o + 7] = c.finish[i * 4 + 1];
            v[o + 8] = c.finish[i * 4 + 2];
            v[o + 9] = c.finish[i * 4 + 3];
        }
        return new Mesh(v, c.indices, new int[]{0, 1, 2}, new int[]{3, 3, 4});
    }

    public void dispose() {
        if (meshes != null) {
            for (Mesh m : meshes) if (m != null) m.dispose();
            meshes = null;
        }
        try {
            if (program != null) program.dispose();
        } catch (RuntimeException ignored) { }
        program = null;
        try {
            if (textures != null) textures.dispose();
        } catch (RuntimeException ignored) { }
        textures = null;
        beadsTexture = 0;
        splits = null;
        counts = null;
        ready = false;
    }

    /**
     * Draws the covers for the hero car in its body matrix.
     *
     * @param viewProjection camera view-projection
     * @param model          body world matrix (rigid: T * Ry * Rx * Rz)
     * @param eye            camera world position
     * @param playerPos      car position (uPlayerPos)
     * @param playerDir      car heading vector on the road plane
     * @param odometer       car station d
     * @param under          tunnel shade 0..1
     * @param moisture       lens moisture 0..1
     * @param light          active light rig
     * @param shadowVP       sun shadow view-projection, or null
     */
    public void draw(int carId, float[] viewProjection, float[] model, float[] eye,
                     float[] playerPos, float[] playerDir, double odometer, float under,
                     float moisture, LightingSystem light, float[] shadowVP,
                     boolean shadowEnabled) {
        if (!ready || program == null || carId < 0 || carId >= meshes.length) return;
        Mesh mesh = meshes[carId];
        if (mesh == null) return;
        int split = splits[carId];
        int total = counts[carId];

        // Chase view: the cabin hides the front lamps; test in car local space.
        float dx = eye[0] - model[12], dy = eye[1] - model[13], dz = eye[2] - model[14];
        float lx = model[0] * dx + model[1] * dy + model[2] * dz;
        float ly = model[4] * dx + model[5] * dy + model[6] * dz;
        float lz = model[8] * dx + model[9] * dy + model[10] * dz;
        boolean chase = lz > 3f && Math.abs(lx) < .22f * lz && ly < .51f * lz;
        int offset = chase ? split : 0;
        int count = chase ? total - split : total;
        if (count <= 0) return;

        program.use();
        program.setMatrix4("uModel", model);
        program.setMatrix4("uViewProj", viewProjection);
        program.setVec3("uEye", eye[0], eye[1], eye[2]);
        program.setVec3("uPlayerPos", playerPos[0], playerPos[1], playerPos[2]);
        program.setVec3("uPlayerDir", playerDir[0], playerDir[1], playerDir[2]);
        program.setFloat("uOdometer", (float) odometer);
        program.setFloat("uLensMoisture", moisture);
        program.setFloat("uUnder", under);
        program.setVec3("uTunnelHue", .9f, .75f, .55f);
        program.setVec3("uLightDir", light.sunDir[0], light.sunDir[1], light.sunDir[2]);
        program.setVec3("uSunColor", light.sunColor[0], light.sunColor[1], light.sunColor[2]);
        program.setVec3("uAmbient", light.ambient[0], light.ambient[1], light.ambient[2]);
        program.setVec3("uFogColor", light.fogColor[0], light.fogColor[1], light.fogColor[2]);
        program.setFloat("uFogStart", light.fogStart);
        program.setFloat("uFogEnd", light.fogEnd);
        program.setFloat("uClock", 0f);
        program.setFloat("uDusk", light.dusk);
        program.setFloat("uRain", 0f);
        if (shadowVP != null) {
            program.setMatrix4("uLightVP", shadowVP);
            program.setInt("uShadowMap", 2);
            program.setFloat("uShadowEnabled", shadowEnabled ? 1f : 0f);
        } else {
            program.setFloat("uShadowEnabled", 0f);
        }
        program.setInt("uBeads", 1);
        GLES30.glActiveTexture(GLES30.GL_TEXTURE1);
        GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, beadsTexture);
        GLES30.glActiveTexture(GLES30.GL_TEXTURE0);

        GLES30.glEnable(GLES30.GL_BLEND);
        GLES30.glBlendFuncSeparate(GLES30.GL_ONE, GLES30.GL_ONE_MINUS_SRC_ALPHA,
                GLES30.GL_ZERO, GLES30.GL_ONE);
        GLES30.glDepthMask(false);
        mesh.drawRange(offset, count);
        GLES30.glDepthMask(true);
        GLES30.glDisable(GLES30.GL_BLEND);
        GLES30.glBlendFunc(GLES30.GL_SRC_ALPHA, GLES30.GL_ONE_MINUS_SRC_ALPHA);
        GLES30.glActiveTexture(GLES30.GL_TEXTURE1);
        GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, 0);
        GLES30.glActiveTexture(GLES30.GL_TEXTURE0);
    }
}
