package com.strada.game.world;

import android.content.res.AssetManager;
import android.util.Log;

import com.strada.game.graphics.LightingSystem;
import com.strada.game.graphics.Mat4;
import com.strada.game.graphics.Mesh;
import com.strada.game.graphics.ShaderProgram;
import com.strada.game.graphics.StellaShader;
import com.strada.game.graphics.TextureManager;

import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.List;

/**
 * Belvedere di Punta Stella (stella.js): the STL1 batches on the finish
 * tangent with the hand-drawn masonry/limewash/enamel atlas (stella.webp),
 * cypress/oleander boughs, schist/slate outcrops, the 128 x 1024 RG
 * contact-shade paving with lamp pools, and the rotating Fresnel lantern
 * with its additive twin beams and halo. Near/far swap at FINISH-248;
 * the rotor spins at -1.52 + (time % 10.8) * 2pi/10.8.
 */
public final class StellaSystem {
    private static final String TAG = "StradaStella";
    private static final double FINISH = 24000;
    private static final double NEAR_SWITCH = FINISH - 248;
    private static final double FIRST_VISIBLE = FINISH - 773;
    private static final double ROTATION_RATE = 2 * Math.PI / 10.8;

    private static final class BatchMesh {
        final Mesh mesh;
        final boolean boughs;

        BatchMesh(Mesh mesh, boolean boughs) {
            this.mesh = mesh;
            this.boughs = boughs;
        }
    }

    private final List<BatchMesh> near = new ArrayList<>();
    private final List<BatchMesh> far = new ArrayList<>();
    private Mesh rotorMesh;
    private Mesh glowMesh;
    private ShaderProgram program, glowProgram;
    private TextureManager textures;
    private int stellaTex, contactTex, schistTex, slateTex, fieldsTex;
    private float[] root = Mat4.identity();
    private float[] rotorBase = Mat4.identity();
    private boolean ready;

    /** Shadow camera set by WorldManager each frame, like VillageSystem. */
    public float[] shadowVP;
    public boolean shadowEnabled;

    public void init(AssetManager assets) {
        dispose();
        byte[] bytes;
        try (InputStream in = assets.open("models/stella.bin")) {
            bytes = in.readAllBytes();
        } catch (IOException | RuntimeException e) {
            Log.e(TAG, "Punta Stella survey unavailable", e);
            return;
        }
        SiteData.Stella stella;
        try {
            stella = SiteData.parseStella(bytes);
        } catch (IOException | RuntimeException e) {
            Log.e(TAG, "Punta Stella parse failed", e);
            return;
        }
        try {
            double[] finish = Route.roadPoint(FINISH, 0, 0);
            float heading = (float) Route.heading(FINISH);
            root = Mat4.identity();
            Mat4.translate(root, (float) finish[0], (float) finish[1], (float) finish[2]);
            Mat4.rotateY(root, -heading);
            rotorBase = root.clone();
            Mat4.translate(rotorBase, stella.pivotX, stella.pivotY, stella.pivotZ);
            for (SiteData.StellaBatch b : stella.batches) {
                Mesh mesh = build(b, false);
                if ("Rotor".equals(b.name)) {
                    rotorMesh = mesh;
                } else if ("Far".equals(b.name)) {
                    far.add(new BatchMesh(mesh, false));
                } else {
                    near.add(new BatchMesh(mesh, "Green".equals(b.name)));
                }
            }
            glowMesh = buildGlow();
            program = new ShaderProgram(StellaShader.VERTEX, StellaShader.FRAGMENT);
            glowProgram = new ShaderProgram(StellaShader.GLOW_VERTEX, StellaShader.GLOW_FRAGMENT);
            textures = new TextureManager(assets);
            stellaTex = textures.load("textures/stella.webp");
            schistTex = textures.load("textures/schist.png");
            slateTex = textures.load("textures/slate.png");
            fieldsTex = textures.load("textures/fields.png");
            contactTex = textures.createRg8("stella-paving", stella.paving, 128, 1024);
            ready = true;
        } catch (RuntimeException e) {
            Log.e(TAG, "Punta Stella material unavailable", e);
            ready = false;
        }
        Log.i(TAG, "Loaded Punta Stella (" + near.size() + " near / " + far.size() + " far batches)");
    }

    public void draw(float[] vp, float[] view, float[] eye, LightingSystem light, double focusD,
                     float clock, float dusk, float rain, float damp) {
        if (!ready || program == null) return;
        if (focusD < FIRST_VISIBLE) return;
        boolean nearSide = focusD >= NEAR_SWITCH;
        List<BatchMesh> list = nearSide ? near : far;
        if (list.isEmpty()) return;
        program.use();
        program.setFloat("uClock", clock);
        program.setFloat("uWind", 0f);
        program.setFloat("uDamp", damp);
        program.setFloat("uDusk", dusk);
        program.setFloat("uRain", rain);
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
        program.setInt("uStella", 0);
        program.setInt("uContact", 1);
        program.setInt("uSchist", 2);
        program.setInt("uSlate", 3);
        program.setInt("uFields", 4);
        bindTex(0, stellaTex);
        bindTex(1, contactTex);
        bindTex(2, schistTex);
        bindTex(3, slateTex);
        bindTex(4, fieldsTex);
        float[] mvp = new float[16];
        for (BatchMesh b : list) {
            Mat4.multiply(mvp, root, vp);
            program.setMatrix4("uMVP", mvp);
            program.setMatrix4("uModel", root);
            program.setFloat("uBoughs", b.boughs ? 1f : 0f);
            b.mesh.draw();
        }
        if (nearSide && rotorMesh != null) {
            float[] model = rotorModel(clock);
            Mat4.multiply(mvp, model, vp);
            program.setMatrix4("uMVP", mvp);
            program.setMatrix4("uModel", model);
            program.setFloat("uBoughs", 0f);
            rotorMesh.draw();
            drawGlow(vp, view, eye, model, dusk, rain);
        }
        for (int i = 0; i < 5; i++) bindTex(i, 0);
    }

    private void drawGlow(float[] vp, float[] view, float[] eye, float[] model, float dusk, float rain) {
        if (glowProgram == null || glowMesh == null) return;
        glowProgram.use();
        glowProgram.setMatrix4("uModel", model);
        glowProgram.setMatrix4("uVP", vp);
        glowProgram.setMatrix4("uView", view);
        glowProgram.setVec3("uEye", eye[0], eye[1], eye[2]);
        glowProgram.setFloat("uDusk", dusk);
        glowProgram.setFloat("uRain", rain);
        android.opengl.GLES30.glEnable(android.opengl.GLES30.GL_BLEND);
        android.opengl.GLES30.glBlendFunc(android.opengl.GLES30.GL_SRC_ALPHA,
                android.opengl.GLES30.GL_ONE);
        android.opengl.GLES30.glDepthMask(false);
        glowMesh.draw();
        android.opengl.GLES30.glDepthMask(true);
        android.opengl.GLES30.glDisable(android.opengl.GLES30.GL_BLEND);
    }

    private float[] rotorModel(float clock) {
        float[] model = rotorBase.clone();
        float angle = (float) (-1.52 + (clock % 10.8f) * ROTATION_RATE);
        Mat4.rotateY(model, angle);
        return model;
    }

    /** Depth draw for the shadow pass (near/far swap kept). */
    public void drawDepth(ShaderProgram depth, float[] lightVp, double focusD, float clock) {
        if (!ready) return;
        if (focusD < FIRST_VISIBLE) return;
        boolean nearSide = focusD >= NEAR_SWITCH;
        float[] mvp = new float[16];
        for (BatchMesh b : nearSide ? near : far) {
            Mat4.multiply(mvp, root, lightVp);
            depth.setMatrix4("uLightVP", mvp);
            b.mesh.draw();
        }
        if (nearSide && rotorMesh != null) {
            Mat4.multiply(mvp, rotorModel(clock), lightVp);
            depth.setMatrix4("uLightVP", mvp);
            rotorMesh.draw();
        }
        depth.setMatrix4("uLightVP", lightVp);
    }

    // ------------------------------------------------------------------ build

    private static Mesh build(SiteData.StellaBatch src, boolean boughs) {
        int n = src.vertexCount();
        float[] v = new float[n * 12];
        for (int i = 0; i < n; i++) {
            int o = i * 12;
            v[o] = src.positions[i * 3];
            v[o + 1] = src.positions[i * 3 + 1];
            v[o + 2] = src.positions[i * 3 + 2];
            v[o + 3] = src.normals[i * 3] / 127f;
            v[o + 4] = src.normals[i * 3 + 1] / 127f;
            v[o + 5] = src.normals[i * 3 + 2] / 127f;
            v[o + 6] = src.uv[i * 2];
            v[o + 7] = src.uv[i * 2 + 1];
            for (int j = 0; j < 4; j++) v[o + 8 + j] = src.colours[i * 4 + j] & 0xff;
        }
        return new Mesh(v, src.indices, new int[]{0, 1, 2, 3}, new int[]{3, 3, 2, 4});
    }

    private static Mesh buildGlow() {
        float[] corners = {
                0, -1, -1, 1, -1, -1, 1, 1, -1, 0, 1, -1,
                0, -1, 1, 1, -1, 1, 1, 1, 1, 0, 1, 1,
                0, -1, 0, 1, -1, 0, 1, 1, 0, 0, 1, 0};
        int[] indices = new int[18];
        for (int q = 0; q < 3; q++) {
            int i = q * 4, o = q * 6;
            indices[o] = i;
            indices[o + 1] = i + 1;
            indices[o + 2] = i + 2;
            indices[o + 3] = i;
            indices[o + 4] = i + 2;
            indices[o + 5] = i + 3;
        }
        return new Mesh(corners, indices, new int[]{0}, new int[]{3});
    }

    private static void bindTex(int unit, int tex) {
        android.opengl.GLES30.glActiveTexture(android.opengl.GLES30.GL_TEXTURE0 + unit);
        android.opengl.GLES30.glBindTexture(android.opengl.GLES30.GL_TEXTURE_2D, tex);
        android.opengl.GLES30.glActiveTexture(android.opengl.GLES30.GL_TEXTURE0);
    }

    public void dispose() {
        for (BatchMesh b : near) b.mesh.dispose();
        for (BatchMesh b : far) b.mesh.dispose();
        near.clear();
        far.clear();
        if (rotorMesh != null) rotorMesh.dispose();
        rotorMesh = null;
        if (glowMesh != null) glowMesh.dispose();
        glowMesh = null;
        try {
            if (program != null) program.dispose();
            if (glowProgram != null) glowProgram.dispose();
        } catch (RuntimeException ignored) { }
        program = glowProgram = null;
        try {
            if (textures != null) textures.dispose();
        } catch (RuntimeException ignored) { }
        textures = null;
        stellaTex = contactTex = schistTex = slateTex = fieldsTex = 0;
        ready = false;
    }
}
