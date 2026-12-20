package com.strada.game.world;

import android.content.res.AssetManager;
import android.util.Log;

import com.strada.game.graphics.LightingSystem;
import com.strada.game.graphics.Mesh;
import com.strada.game.graphics.RoadShader;
import com.strada.game.graphics.ShaderProgram;
import com.strada.game.graphics.TextureManager;

/**
 * The road ribbon (road.js strip): 7 vertices across at the original
 * lane offsets, sampled every 2 m, with crown normals and tunnel-lamp
 * vertex tone; markings, wear, wetness and puddles are drawn by
 * {@link RoadShader} from the (lateral, station) UVs.
 */
public final class RoadSystem {
    private static final String TAG = "StradaRoad";
    private static final double[] OFFSETS = {-4.585, -3.96, -2.36, 0, 2.36, 3.96, 4.585};
    private static final double STEP = 2;
    private static final float[][] TUNNEL_LAMPS = {
            {.98f, .90f, .76f}, {1, .69f, .38f}, {.81f, .925f, 1}, {1, .805f, .535f},
            {.884f, .954f, 1}, {1, .73f, .426f}, {.829f, .938f, 1}, {1, .688f, .391f},
            {1, .888f, .73f}, {.85f, .942f, 1}};

    private Mesh mesh;
    private ShaderProgram program;
    private TextureManager textures;
    private int chipTex, weatherTex, fieldsTex;
    private boolean ready;

    /** Shadow camera set by WorldManager each frame, like VillageSystem. */
    public float[] shadowVP;
    public boolean shadowEnabled;
    /** Mirror capture fed by the renderer each frame (R6). */
    public int mirrorTex;
    public float[] mirrorVP;
    public boolean mirrorReady;

    public void init(AssetManager assets) {
        dispose();
        try {
            mesh = buildStrip();
            program = new ShaderProgram(RoadShader.VERTEX, RoadShader.FRAGMENT);
            textures = new TextureManager(assets);
            chipTex = textures.load("textures/chip.png");
            weatherTex = textures.load("textures/weather.png");
            fieldsTex = textures.load("textures/fields.png");
            ready = true;
        } catch (RuntimeException e) {
            Log.e(TAG, "Road surface unavailable", e);
            ready = false;
        }
    }

    private static Mesh buildStrip() {
        int rows = (int) (Route.LENGTH / STEP) + 1;
        int cols = OFFSETS.length;
        int nv = rows * cols;
        float[] v = new float[nv * 11];
        int[] idx = new int[(rows - 1) * (cols - 1) * 6];
        double[] p = new double[3], p0 = new double[3], p1 = new double[3];
        int vi = 0;
        for (int r = 0; r < rows; r++) {
            double d = Math.min(Route.LENGTH, r * STEP);
            double[] span = Route.ranges(d, Route.TUNNELS, 3);
            float tr = 0, tg = 0, tb = 0;
            if (span != null) {
                int ti = -1;
                for (int i = 0; i < Route.TUNNELS.length; i++) {
                    if (Route.TUNNELS[i] == span) { ti = i; break; }
                }
                if (ti >= 0) {
                    double w = Route.smooth(-3, 4, Math.min(d - span[0], span[1] - d));
                    float[] rgb = TUNNEL_LAMPS[ti];
                    tr = (float) (rgb[0] * w);
                    tg = (float) (rgb[1] * w);
                    tb = (float) (rgb[2] * w);
                }
            }
            double a = Route.heading(d);
            double bank = Route.bank(d);
            for (int c = 0; c < cols; c++) {
                double l = OFFSETS[c];
                Route.roadPoint(d, l, -.00117 * l * l, p);
                Route.roadPoint(d - 1, l, 0, p0);
                Route.roadPoint(d + 1, l, 0, p1);
                double qx = p1[0] - p0[0], qy = p1[1] - p0[1], qz = p1[2] - p0[2];
                double ex = Math.cos(a), ey = bank - .00234 * l, ez = Math.sin(a);
                double nx = ey * qz - ez * qy, ny = ez * qx - ex * qz, nz = ex * qy - ey * qx;
                double len = Math.sqrt(nx * nx + ny * ny + nz * nz);
                if (len < 1e-9) { nx = 0; ny = 1; nz = 0; }
                else { nx /= len; ny /= len; nz /= len; }
                int o = vi * 11;
                v[o] = (float) p[0];
                v[o + 1] = (float) p[1];
                v[o + 2] = (float) p[2];
                v[o + 3] = (float) nx;
                v[o + 4] = (float) ny;
                v[o + 5] = (float) nz;
                v[o + 6] = (float) l;
                v[o + 7] = (float) d;
                v[o + 8] = tr;
                v[o + 9] = tg;
                v[o + 10] = tb;
                vi++;
            }
        }
        int k = 0;
        for (int r = 1; r < rows; r++) {
            for (int c = 1; c < cols; c++) {
                int j = r * cols + c;
                int a = j - cols - 1, b = j - cols, cc = j, dd = j - 1;
                idx[k++] = a; idx[k++] = b; idx[k++] = dd;
                idx[k++] = b; idx[k++] = cc; idx[k++] = dd;
            }
        }
        return new Mesh(v, idx, new int[]{0, 1, 2, 3}, new int[]{3, 3, 2, 3});
    }

    public void draw(float[] vp, float[] eye, LightingSystem light, double focusD, float clock,
                     float damp, float rain, float under, float timedRun,
                     float brake, float lamps, float[] playerPos, float[] playerDir,
                     float odometer) {
        if (!ready || mesh == null) return;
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
        program.setFloat("uRain", rain);
        program.setFloat("uUnder", under);
        program.setFloat("uTimedRun", timedRun);
        program.setFloat("uBrakePower", brake);
        program.setFloat("uLampsOn", lamps);
        program.setFloat("uOdometer", odometer);
        program.setVec4("uLampOut", lamps, lamps, brake, brake);
        if (shadowVP != null) {
            program.setMatrix4("uLightVP", shadowVP);
            program.setInt("uShadowMap", 2);
            program.setFloat("uShadowEnabled", shadowEnabled ? 1f : 0f);
        } else {
            program.setFloat("uShadowEnabled", 0f);
        }
        program.setInt("uChip", 0);
        program.setInt("uWeather", 1);
        program.setInt("uFields", 4);
        program.setInt("uMirrorMap", 6);
        program.setFloat("uMirrorReady", mirrorReady ? 1f : 0f);
        if (mirrorVP != null) program.setMatrix4("uMirrorVP", mirrorVP);
        bindTex(0, chipTex);
        bindTex(1, weatherTex);
        bindTex(4, fieldsTex);
        bindTex(6, mirrorReady ? mirrorTex : 0);
        mesh.draw();
        bindTex(0, 0);
        bindTex(1, 0);
        bindTex(4, 0);
        bindTex(6, 0);
    }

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
        chipTex = weatherTex = fieldsTex = 0;
        ready = false;
    }
}
