package com.strada.game.world;

import android.content.res.AssetManager;
import android.graphics.Bitmap;
import android.opengl.GLES30;
import android.opengl.GLUtils;
import android.util.Log;

import com.strada.game.graphics.LightingSystem;
import com.strada.game.graphics.Mesh;
import com.strada.game.graphics.ShaderProgram;
import com.strada.game.graphics.SignShader;
import com.strada.game.graphics.TextureManager;

import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.Map;

/**
 * Road signage (sign-sites.js + placards.js kits + signage.js atlas):
 * every surveyed station erected from the Blender kit geometry
 * (boards, posts stretched to socket height, bases) with atlas face
 * UVs and material codes, drawn with the reflective sign shader.
 * Main (near) indices precede the far detail range in one buffer;
 * both ranges are drawn (the original toggles by distance pass).
 */
public final class SignSystem {
    private static final String TAG = "StradaSigns";

    private Mesh mesh;
    private ShaderProgram program;
    private TextureManager textures;
    private int signsTex, fieldsTex;
    private boolean ready;

    /** Shadow camera set by WorldManager each frame, like VillageSystem. */
    public float[] shadowVP;
    public boolean shadowEnabled;

    public void init(AssetManager assets) {
        dispose();
        try {
            Map<String, SignKitsData.Kit> kits =
                    SignKitsData.parse(read(assets, "models/signkits.bin"));
            mesh = buildMesh(kits);
            program = new ShaderProgram(SignShader.VERTEX, SignShader.FRAGMENT);
            Bitmap atlas = SignAtlas.bake();
            signsTex = uploadAtlas(atlas);
            atlas.recycle();
            textures = new TextureManager(assets);
            fieldsTex = textures.load("textures/fields.png");
            ready = true;
        } catch (IOException | RuntimeException e) {
            Log.e(TAG, "Signage unavailable", e);
            ready = false;
        }
    }

    private static byte[] read(AssetManager assets, String path) throws IOException {
        try (InputStream in = assets.open(path)) {
            return in.readAllBytes();
        }
    }

    private static int uploadAtlas(Bitmap bitmap) {
        int[] ids = new int[1];
        GLES30.glGenTextures(1, ids, 0);
        GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, ids[0]);
        GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_MIN_FILTER, GLES30.GL_LINEAR_MIPMAP_LINEAR);
        GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_MAG_FILTER, GLES30.GL_LINEAR);
        GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_WRAP_S, GLES30.GL_CLAMP_TO_EDGE);
        GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_WRAP_T, GLES30.GL_CLAMP_TO_EDGE);
        GLUtils.texImage2D(GLES30.GL_TEXTURE_2D, 0, bitmap, 0);
        GLES30.glGenerateMipmap(GLES30.GL_TEXTURE_2D);
        GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, 0);
        return ids[0];
    }

    private static final class Builder {
        final ArrayList<Float> pos = new ArrayList<>();
        final ArrayList<Float> uv = new ArrayList<>();
        final ArrayList<Float> tone = new ArrayList<>();
        final ArrayList<Integer> main = new ArrayList<>();
        final ArrayList<Integer> detail = new ArrayList<>();
        /** Per-board main-index ranges for the plane-normal overwrite. */
        final ArrayList<float[]> planes = new ArrayList<>();
    }

    private static Mesh buildMesh(Map<String, SignKitsData.Kit> kits) {
        Builder b = new Builder();
        for (SignSites.Site site : SignSites.roadSigns()) {
            erect(b, kits, site);
        }
        int nv = b.pos.size() / 3;
        int[] indices = new int[b.main.size() + b.detail.size()];
        for (int i = 0; i < b.main.size(); i++) indices[i] = b.main.get(i);
        for (int i = 0; i < b.detail.size(); i++) indices[b.main.size() + i] = b.detail.get(i);
        float[] normals = computeVertexNormals(b.pos, indices);
        // finishKit plane-normal overwrite for board faces.
        for (float[] plane : b.planes) {
            int first = (int) plane[0], count = (int) plane[1];
            float si = plane[2], co = plane[3];
            for (int k = first; k < first + count; k++) {
                int j = indices[k];
                float code = b.tone.get(j * 3 + 2);
                float sign = code == 0 ? 1 : -1;
                normals[j * 3] = -sign * si;
                normals[j * 3 + 1] = 0;
                normals[j * 3 + 2] = sign * co;
            }
        }
        float[] v = new float[nv * 11];
        for (int i = 0; i < nv; i++) {
            int o = i * 11;
            v[o] = b.pos.get(i * 3);
            v[o + 1] = b.pos.get(i * 3 + 1);
            v[o + 2] = b.pos.get(i * 3 + 2);
            v[o + 3] = normals[i * 3];
            v[o + 4] = normals[i * 3 + 1];
            v[o + 5] = normals[i * 3 + 2];
            v[o + 6] = b.uv.get(i * 2);
            v[o + 7] = b.uv.get(i * 2 + 1);
            v[o + 8] = b.tone.get(i * 3);
            v[o + 9] = b.tone.get(i * 3 + 1);
            v[o + 10] = b.tone.get(i * 3 + 2);
        }
        return new Mesh(v, indices, new int[]{0, 1, 2, 3}, new int[]{3, 3, 2, 3});
    }

    private static float[] computeVertexNormals(ArrayList<Float> posList, int[] indices) {
        int nv = posList.size();
        float[] n = new float[nv];
        float[] pos = new float[nv];
        for (int i = 0; i < nv; i++) pos[i] = posList.get(i);
        for (int t = 0; t < indices.length; t += 3) {
            int a = indices[t] * 3, b = indices[t + 1] * 3, c = indices[t + 2] * 3;
            float cbx = pos[c] - pos[b], cby = pos[c + 1] - pos[b + 1], cbz = pos[c + 2] - pos[b + 2];
            float abx = pos[a] - pos[b], aby = pos[a + 1] - pos[b + 1], abz = pos[a + 2] - pos[b + 2];
            float nx = cby * abz - cbz * aby, ny = cbz * abx - cbx * abz, nz = cbx * aby - cby * abx;
            n[a] += nx; n[a + 1] += ny; n[a + 2] += nz;
            n[b] += nx; n[b + 1] += ny; n[b + 2] += nz;
            n[c] += nx; n[c + 1] += ny; n[c + 2] += nz;
        }
        for (int i = 0; i < n.length; i += 3) {
            double len = Math.sqrt(n[i] * n[i] + n[i + 1] * n[i + 1] + n[i + 2] * n[i + 2]);
            if (len > 1e-12) { n[i] /= len; n[i + 1] /= len; n[i + 2] /= len; }
            else n[i + 1] = 1;
        }
        return n;
    }

    private static void erect(Builder b, Map<String, SignKitsData.Kit> kits, SignSites.Site site) {
        double[] p = Route.roadPoint(site.d, site.x, 0);
        double co = Math.cos(site.yaw), si = Math.sin(site.yaw);
        for (SignSites.Board board : site.boards) {
            addKit(b, kits, board.kind, 0, board.h, board, 1, p, co, si);
        }
        double top = site.h + ("warning".equals(site.boards.get(0).kind) ? .185 : .257);
        double[] dxs = "direction".equals(site.boards.get(0).kind) ? new double[]{- .88, .88} : new double[]{0};
        for (double dx : dxs) {
            double base = SignSites.mountingHeight(site, dx);
            addKit(b, kits, "post", dx, top, null, top - base + .178, p, co, si);
            addKit(b, kits, "base", dx, base, null, 1, p, co, si);
        }
    }

    private static void addKit(Builder b, Map<String, SignKitsData.Kit> kits, String name,
                               double dx, double dy, SignSites.Board board, double length,
                               double[] p, double co, double si) {
        SignKitsData.Kit kit = kits.get(name);
        if (kit == null) return;
        int start = b.pos.size() / 3;
        float u = 0, v = 0, du = 0, dv = 0;
        if (board != null) {
            SignAtlas.Face face = SignAtlas.FACES[board.cell];
            u = (face.x + face.pad) / (float) SignAtlas.SIZE;
            v = 1f - (face.y + face.height - face.pad) / (float) SignAtlas.SIZE;
            du = (face.width - 2 * face.pad) / (float) SignAtlas.SIZE;
            dv = (face.height - 2 * face.pad) / (float) SignAtlas.SIZE;
            if (board.mirror) {
                u += du;
                du = -du;
            }
        }
        int mainStart = b.main.size();
        for (int k = 0; k < kit.vertexCount(); k++) {
            float ax = kit.verts[k * 4] * .0001f;
            float ay = kit.verts[k * 4 + 1] * .0001f;
            float az = kit.verts[k * 4 + 2] * .0001f;
            float code = kit.verts[k * 4 + 3];
            float au = .5f + ax / kit.w;
            float at = .5f + ay / kit.h;
            float vx = (float) dx + ax;
            float yy = name.equals("post") && ay < -.95f ? -(float) length : ay;
            b.pos.add((float) (p[0] + co * vx + si * az));
            b.pos.add((float) (p[1] + dy + yy));
            b.pos.add((float) (p[2] + si * vx - co * az));
            b.uv.add(u + au * du);
            b.uv.add(v + at * dv);
            b.tone.add(ax);
            b.tone.add(ay);
            b.tone.add(code);
        }
        for (int i = 0; i < kit.far; i++) b.main.add(kit.indices[i] + start);
        for (int i = kit.far; i < kit.indices.length; i++) b.detail.add(kit.indices[i] + start);
        if (board != null) {
            b.planes.add(new float[]{mainStart, b.main.size() - mainStart, (float) si, (float) co});
        }
    }

    public void draw(float[] vp, float[] eye, LightingSystem light, float lamps, float damp,
                     float[] playerPos, float[] playerDir) {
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
        program.setFloat("uLampsOn", lamps);
        program.setFloat("uDamp", damp);
        program.setFloat("uShadePixel", 1f / 2048f);
        if (shadowVP != null) {
            program.setMatrix4("uLightVP", shadowVP);
            program.setInt("uShadowMap", 2);
            program.setFloat("uShadowEnabled", shadowEnabled ? 1f : 0f);
        } else {
            program.setFloat("uShadowEnabled", 0f);
        }
        program.setInt("uSigns", 0);
        program.setInt("uFields", 1);
        GLES30.glActiveTexture(GLES30.GL_TEXTURE0);
        GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, signsTex);
        GLES30.glActiveTexture(GLES30.GL_TEXTURE1);
        GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, fieldsTex);
        GLES30.glActiveTexture(GLES30.GL_TEXTURE0);
        mesh.draw();
        GLES30.glActiveTexture(GLES30.GL_TEXTURE1);
        GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, 0);
        GLES30.glActiveTexture(GLES30.GL_TEXTURE0);
        GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, 0);
    }

    /** Raw mesh draw for the depth pass (renderer binds the depth program). */
    public void draw() {
        if (mesh != null) mesh.draw();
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
        if (signsTex != 0) GLES30.glDeleteTextures(1, new int[]{signsTex}, 0);
        signsTex = 0;
        fieldsTex = 0;
        ready = false;
    }
}
