package com.strada.game.world;

import android.content.res.AssetManager;
import android.util.Log;

import com.strada.game.graphics.LightingSystem;
import com.strada.game.graphics.Mesh;
import com.strada.game.graphics.Ser1Data;
import com.strada.game.graphics.ShaderProgram;
import com.strada.game.graphics.TextureManager;

import java.io.IOException;
import java.io.InputStream;
import java.util.HashMap;
import java.util.Map;
import java.util.Random;

/**
 * Lago di Sera towns from the original SER1 kit survey (models/villages.bin)
 * with the villages.webp atlas. Simplified native port of villages.js:
 * buildings from the original per-town kit lists are placed along both
 * street sides with the original side-heading transform, streamed one town
 * at a time (built when the player approaches, disposed when leaving).
 * Street furniture, paving bands, shelter/AO baking, pennants, lamps and
 * the full weathering shader are not ported.
 */
public final class VillageSystem {
    private static final String TAG = "StradaVillages";
    private static final double STREAM_RANGE = 280;

    private static final String[][] REGION = {
        {"Luna", "Rosa", "Gelato", "Belvedere", "Cicli", "Alba", "Sole", "Fiori", "Pane"},
        {"DuePini", "Bottega", "Castello", "Albergo", "Sole", "Rosa", "Belvedere", "Cicli", "Fiori"},
        {"Libri", "Fiori", "Luna", "SanLuca", "Albergo", "Castello", "Cicli", "Pane", "Sole", "Rosa", "Bottega", "Alba", "Gelato", "DuePini"},
        {"Stella", "Cicli", "Luna", "Belvedere", "Pineta", "Castello", "Fiori", "Rosa", "Libri"},
        {"Alba", "DuePini", "Libri", "Pineta", "Belvedere", "Stella", "Castello", "Rosa", "Fiori", "Sole"},
        {"Stella", "Castello", "Cicli", "Rocca", "Pineta", "Sole", "Rosa", "Pineta"},
        {"Rocca", "Stella", "Pineta", "Castello", "Rosa", "Stella", "Cicli", "Pineta"},
        {"Rocca", "Pineta", "Castello", "Stella", "Cicli", "Rosa", "Pineta"},
        {"Albergo", "Bottega", "Gelato", "Albergo", "Sole", "Castello", "Rosa", "Fiori", "Pane", "Belvedere"},
        {"Fiori", "Belvedere", "Rosa", "Alba", "DuePini", "Pane", "Luna", "Sole", "Gelato"},
    };

    private static final Map<String, Double> WIDTHS = new HashMap<>();
    static {
        WIDTHS.put("Luna", 12.15); WIDTHS.put("Fiori", 8.73); WIDTHS.put("Albergo", 16.7);
        WIDTHS.put("Stella", 11.15); WIDTHS.put("Belvedere", 14.12); WIDTHS.put("Cicli", 9.38);
        WIDTHS.put("Sole", 11.35); WIDTHS.put("Gelato", 10.61); WIDTHS.put("Pane", 8.91);
        WIDTHS.put("Castello", 10.28); WIDTHS.put("Rocca", 14.07); WIDTHS.put("Libri", 12.35);
        WIDTHS.put("Alba", 13.49); WIDTHS.put("Rosa", 9.56); WIDTHS.put("Pineta", 10.45);
        WIDTHS.put("SanLuca", 9.5); WIDTHS.put("Bottega", 10.28); WIDTHS.put("DuePini", 13.42);
    }

    private Map<String, Ser1Data.Kit> kits;
    public float[] shadowVP;
    public boolean shadowEnabled;
    private ShaderProgram program;
    private TextureManager textures;
    private int atlasTexture;
    private Mesh townMesh;
    private int builtTown = -1;

    public void init(AssetManager assets) {
        disposeGl();
        if (kits == null) {
            try (InputStream in = assets.open("models/villages.bin")) {
                kits = Ser1Data.parse(in.readAllBytes());
            } catch (IOException | RuntimeException e) {
                Log.e(TAG, "Village kits unavailable", e);
                kits = null;
                return;
            }
        }
        try {
            program = new ShaderProgram(VERTEX, FRAGMENT);
            textures = new TextureManager(assets);
            atlasTexture = textures.load("textures/villages.webp");
        } catch (RuntimeException e) {
            Log.e(TAG, "Village shader/atlas unavailable", e);
            program = null;
            atlasTexture = 0;
        }
        builtTown = -1;
    }

    private int townNear(double focusD) {
        int best = -1;
        double bestDist = Double.MAX_VALUE;
        for (int i = 0; i < Route.TOWNS.length; i++) {
            double start = Route.TOWNS[i][0], end = Route.TOWNS[i][1];
            double dist = focusD < start ? start - focusD : focusD > end ? focusD - end : 0;
            if (dist < bestDist) {
                bestDist = dist;
                best = i;
            }
        }
        return bestDist <= STREAM_RANGE ? best : -1;
    }

    private void ensureTown(double focusD) {
        if (kits == null || program == null) return;
        int target = townNear(focusD);
        if (target == builtTown) return;
        if (townMesh != null) townMesh.dispose();
        townMesh = null;
        builtTown = target;
        if (target < 0) return;
        townMesh = buildTown(target);
    }

    private Mesh buildTown(int townIndex) {
        double start = Route.TOWNS[townIndex][0];
        double end = Route.TOWNS[townIndex][1];
        String[] region = REGION[Math.min(townIndex, REGION.length - 1)];
        GrowableFloats verts = new GrowableFloats();
        GrowableInts indices = new GrowableInts();
        double[] origin = new double[3];
        Random rnd = new Random(7919L * (townIndex + 1) + 13);

        for (int side = -1; side <= 1; side += 2) {
            int pick = (townIndex * 3 + (side > 0 ? 1 : 0)) % region.length;
            double d = start + 10;
            while (d < end - 8) {
                String name = region[pick++ % region.length];
                Ser1Data.Kit kit = kits.get(name);
                double width = WIDTHS.getOrDefault(name, 11.0);
                if (kit != null) {
                    Route.groundPoint(d, side * 5.0, 0, origin);
                    double a = Route.heading(d) + side * Math.PI / 2;
                    double si = Math.sin(a), co = Math.cos(a);
                    int base = verts.vertexCount();
                    for (int k = 0; k < kit.vertexCount(); k++) {
                        double lx = kit.points[k * 3];
                        double ly = kit.points[k * 3 + 1];
                        double h = kit.points[k * 3 + 2];
                        verts.add((float) (origin[0] + co * lx + si * ly));
                        verts.add((float) (origin[1] + h));
                        verts.add((float) (origin[2] + si * lx - co * ly));
                        float nx = kit.normals[k * 3] / 127f;
                        float ny = kit.normals[k * 3 + 1] / 127f;
                        float nz = kit.normals[k * 3 + 2] / 127f;
                        verts.add((float) (co * nx + si * ny));
                        verts.add((float) nz);
                        verts.add((float) (si * nx - co * ny));
                        verts.add((float) kit.uv[k * 2]);
                        verts.add((float) kit.uv[k * 2 + 1]);
                        verts.add((float) kit.data[k * 4]);
                        verts.add((float) kit.data[k * 4 + 1]);
                        verts.add((float) kit.data[k * 4 + 2]);
                        verts.add((float) kit.data[k * 4 + 3]);
                    }
                    for (int idx : kit.indices) indices.add(base + idx);
                }
                d += width + 2.5 + rnd.nextDouble() * 3;
            }
        }
        if (verts.vertexCount() == 0) return null;
        return new Mesh(verts.toArray(), indices.toArray(),
                new int[]{0, 1, 2, 3}, new int[]{3, 3, 2, 4});
    }

    public void draw(float[] viewProjection, float[] eye, LightingSystem light, double focusD) {
        if (program == null || atlasTexture == 0) return;
        ensureTown(focusD);
        if (townMesh == null) return;
        program.use();
        program.setMatrix4("uMVP", viewProjection);
        program.setVec3("uLightDir", light.sunDir[0], light.sunDir[1], light.sunDir[2]);
        program.setVec3("uSunColor", light.sunColor[0], light.sunColor[1], light.sunColor[2]);
        program.setVec3("uAmbient", light.ambient[0], light.ambient[1], light.ambient[2]);
        program.setVec3("uFogColor", light.fogColor[0], light.fogColor[1], light.fogColor[2]);
        program.setFloat("uFogStart", light.fogStart);
        program.setFloat("uFogEnd", light.fogEnd);
        program.setVec3("uEye", eye[0], eye[1], eye[2]);
        program.setInt("uVillage", 0);
        if (shadowVP != null) {
            program.setMatrix4("uLightVP", shadowVP);
            program.setInt("uShadowMap", 2);
            program.setFloat("uShadowEnabled", shadowEnabled ? 1f : 0f);
        }
        android.opengl.GLES30.glActiveTexture(android.opengl.GLES30.GL_TEXTURE0);
        android.opengl.GLES30.glBindTexture(android.opengl.GLES30.GL_TEXTURE_2D, atlasTexture);
        townMesh.draw();
        android.opengl.GLES30.glBindTexture(android.opengl.GLES30.GL_TEXTURE_2D, 0);
    }

    /** Shadow caster pass for the currently built town. */
    public void drawDepth(ShaderProgram depth, float[] lightVp, double focusD) {
        if (program == null) return;
        ensureTown(focusD);
        if (townMesh == null) return;
        depth.use();
        depth.setMatrix4("uLightVP", lightVp);
        townMesh.draw();
    }

    private void disposeGl() {
        if (townMesh != null) townMesh.dispose();
        townMesh = null;
        builtTown = -1;
        try {
            if (program != null) program.dispose();
        } catch (RuntimeException ignored) { }
        program = null;
        try {
            if (textures != null) textures.dispose();
        } catch (RuntimeException ignored) { }
        textures = null;
        atlasTexture = 0;
    }

    public void dispose() {
        disposeGl();
    }

    /** Simple growable float buffer (12 floats per village vertex). */
    private static final class GrowableFloats {
        private float[] data = new float[1 << 16];
        private int size;

        void add(float v) {
            if (size >= data.length) {
                float[] grown = new float[data.length * 2];
                System.arraycopy(data, 0, grown, 0, size);
                data = grown;
            }
            data[size++] = v;
        }

        int vertexCount() { return size / 12; }

        float[] toArray() {
            float[] out = new float[size];
            System.arraycopy(data, 0, out, 0, size);
            return out;
        }
    }

    private static final class GrowableInts {
        private int[] data = new int[1 << 15];
        private int size;

        void add(int v) {
            if (size >= data.length) {
                int[] grown = new int[data.length * 2];
                System.arraycopy(data, 0, grown, 0, size);
                data = grown;
            }
            data[size++] = v;
        }

        int[] toArray() {
            int[] out = new int[size];
            System.arraycopy(data, 0, out, 0, size);
            return out;
        }
    }

    private static final String VERTEX = """
            #version 300 es
            layout(location=0) in vec3 aPos;
            layout(location=1) in vec3 aNormal;
            layout(location=2) in vec2 aUv;
            layout(location=3) in vec4 aInfo;
            uniform mat4 uMVP;
            out vec3 vNormal;
            out vec3 vWorld;
            out vec2 vRepeatUv;
            out vec4 vInfo;
            void main(){
              vWorld=aPos;
              vNormal=aNormal;
              vRepeatUv=aUv/512.;
              vInfo=aInfo;
              gl_Position=uMVP*vec4(aPos,1.0);
            }
            """;

    // Atlas tile mapping follows villages.js: tile = mod(info.a,64) on an
    // 8x8 atlas, sampled at (fract(repeatUV)*376+4)/3072 inside the tile.
    private static final String FRAGMENT = """
            #version 300 es
            precision highp float;
            in vec3 vNormal;
            in vec3 vWorld;
            in vec2 vRepeatUv;
            in vec4 vInfo;
            uniform vec3 uLightDir,uSunColor,uAmbient,uFogColor,uEye;
            uniform float uFogStart,uFogEnd;
            uniform sampler2D uVillage;
            uniform sampler2D uShadowMap;
            uniform mat4 uLightVP;
            uniform float uShadowEnabled;
            float shadowFactor(vec3 n){
              if(uShadowEnabled<.5) return 1.;
              vec4 lp=uLightVP*vec4(vWorld,1.);
              vec3 proj=lp.xyz/lp.w*.5+.5;
              if(proj.x<0.||proj.x>1.||proj.y<0.||proj.y>1.||proj.z>1.) return 1.;
              float depth=texture(uShadowMap,proj.xy).r;
              float bias=clamp(.002*(1.1-dot(n,uLightDir)),.0004,.004);
              return proj.z-bias>depth?.3:1.;
            }
            out vec4 outColor;
            void main(){
              float tile=mod(vInfo.a,64.);
              vec2 st=vec2(mod(tile,8.),7.-floor(tile*.125))*.125;
              vec2 f=clamp(fract(vRepeatUv),vec2(.004),vec2(.996));
              vec2 uv0=st+(f*376.+4.)/3072.;
              vec4 im=texture(uVillage,clamp(uv0,vec2(0.),vec2(1.)));
              vec3 tint=vInfo.rgb/220.;
              vec3 wall = tile==14. ? im.rgb*mix(vec3(1.),tint,1.-im.a) : im.rgb*tint;
              vec3 N=normalize(vNormal);
              float ndl=max(dot(N,uLightDir),0.0);
              vec3 color=wall*(uAmbient+uSunColor*ndl*shadowFactor(N));
              float fog=clamp((distance(vWorld,uEye)-uFogStart)/(uFogEnd-uFogStart),0.0,1.0);
              outColor=vec4(mix(color,uFogColor,fog),1.0);
            }
            """;
}
