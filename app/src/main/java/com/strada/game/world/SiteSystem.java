package com.strada.game.world;

import android.content.res.AssetManager;
import android.util.Log;

import com.strada.game.graphics.LightingSystem;
import com.strada.game.graphics.Mat4;
import com.strada.game.graphics.Mesh;
import com.strada.game.graphics.MeshBuilder;
import com.strada.game.graphics.ShaderCommon;
import com.strada.game.graphics.ShaderProgram;

import java.io.IOException;
import java.io.InputStream;

/**
 * The four single-site landmarks of the original: Porto di San Luca
 * (porto.js), the observatory (osservatorio.js), Belvedere di Punta Stella
 * with its Fresnel lantern (stella.js) and Rocca dell'Airone (forte.js).
 *
 * <p>Each survey is parsed by {@link SiteData} and baked into world space at
 * load time (the world shader has no model matrix), following the original
 * placement: porto/forte/observatory at their header east/north with the
 * header yaw, stella on the route finish tangent. Visibility windows match
 * the original update(d) gates. Vertex pigments drive colour; the original
 * hand-drawn atlases and contact-shade paving are not ported. The Stella
 * Fresnel lantern rotor is animated on its pivot (stella.js update:
 * -1.52 + (time % 10.8) * 2pi/10.8) with its own small program; the
 * observatory dome drive and harbour boat heave still await their rig
 * attributes (see FEATURE_PARITY W11/W13).
 */
public final class SiteSystem {
    private static final String TAG = "StradaSites";

    private static final class PlacedMesh {
        final Mesh mesh;
        final double from, to; // route-distance visibility window (m)

        PlacedMesh(Mesh mesh, double from, double to) {
            this.mesh = mesh;
            this.from = from;
            this.to = to;
        }

        boolean visible(double d) { return d >= from && d <= to; }
    }

    private final java.util.List<PlacedMesh> meshes = new java.util.ArrayList<>();
    private final java.util.List<PlacedMesh> stellaNear = new java.util.ArrayList<>();
    private final java.util.List<PlacedMesh> stellaFar = new java.util.ArrayList<>();

    /** Stella lantern rotor: pivot-relative mesh + its root transform. */
    private Mesh rotorMesh;
    private ShaderProgram rotorProgram;
    private float[] rotorBase = Mat4.identity();

    /** Shadow camera set by WorldManager each frame, like VillageSystem. */
    public float[] shadowVP;
    public boolean shadowEnabled;

    public void init(AssetManager assets) {
        dispose();
        try {
            // --- Porto di San Luca: window [8380, 9320].
            SiteData.Placed porto = SiteData.parsePorto(read(assets, "models/porto.bin"));
            add(meshes, bake(porto, porto.east, 0, -porto.north, porto.angle), 8380, 9320);

            // --- Observatory: window [17720, 18720), on its elevation.
            SiteData.Placed obs = SiteData.parseObservatory(read(assets, "models/osservatorio.bin"));
            add(meshes, bake(obs, obs.east, obs.elevation, -obs.north, obs.angle), 17720, 18720);

            // --- Punta Stella: visible from FINISH-773; near/far switch at FINISH-248.
            SiteData.Stella stella = SiteData.parseStella(read(assets, "models/stella.bin"));
            double[] finish = Route.roadPoint(24000, 0, 0);
            float heading = (float) Route.heading(24000);
            rotorProgram = new ShaderProgram(ROTOR_VERT, ShaderCommon.HEAD + ROTOR_FRAG);
            rotorBase = Mat4.identity();
            Mat4.translate(rotorBase, (float) finish[0], (float) finish[1], (float) finish[2]);
            Mat4.rotateY(rotorBase, -heading);
            Mat4.translate(rotorBase, stella.pivotX, stella.pivotY, stella.pivotZ);
            for (SiteData.StellaBatch b : stella.batches) {
                if ("Rotor".equals(b.name)) {
                    rotorMesh = buildRotor(b, stella);
                    continue;
                }
                Mesh m = bake(b, (float) finish[0], (float) finish[1], (float) finish[2], -heading);
                boolean far = "Far".equals(b.name);
                add(far ? stellaFar : stellaNear, m, 23227, 24000);
            }

            // --- Rocca dell'Airone: window [1688, 4992].
            SiteData.Forte forte = SiteData.parseForte(read(assets, "models/forte.bin"));
            add(meshes, bake(forte, forte.siteX, 0, -forte.siteY, forte.siteAngle), 1688, 4992);
        } catch (IOException | RuntimeException e) {
            Log.e(TAG, "Landmark surveys unavailable", e);
        }
    }

    /** Draws every landmark whose window contains the focus distance. */
    public void draw(double focusD) {
        for (PlacedMesh p : meshes) {
            if (p.visible(focusD)) p.mesh.draw();
        }
        if (focusD >= 23227 && focusD <= 24000) {
            boolean near = focusD >= 23752; // FINISH-248
            for (PlacedMesh p : near ? stellaNear : stellaFar) p.mesh.draw();
        }
    }

    /**
     * The rotating Fresnel lantern (near group only, FINISH-248..FINISH).
     * Angle matches stella.js: -1.52 + (time % 10.8) * (2pi/10.8).
     */
    public void drawRotor(float[] viewProjection, float[] eye, LightingSystem light,
                          double focusD, float clock) {
        if (rotorMesh == null || rotorProgram == null) return;
        if (focusD < 23752 || focusD > 24000) return;
        float[] model = rotorBase.clone();
        float angle = (float) (-1.52 + (clock % 10.8f) * (2 * Math.PI / 10.8));
        Mat4.rotateY(model, angle);
        float[] mvp = new float[16];
        Mat4.multiply(mvp, viewProjection, model);
        rotorProgram.use();
        rotorProgram.setMatrix4("uMVP", mvp);
        rotorProgram.setMatrix4("uModel", model);
        rotorProgram.setVec3("uLightDir", light.sunDir[0], light.sunDir[1], light.sunDir[2]);
        rotorProgram.setVec3("uSunColor", light.sunColor[0], light.sunColor[1], light.sunColor[2]);
        rotorProgram.setVec3("uAmbient", light.ambient[0], light.ambient[1], light.ambient[2]);
        rotorProgram.setVec3("uFogColor", light.fogColor[0], light.fogColor[1], light.fogColor[2]);
        rotorProgram.setVec3("uEye", eye[0], eye[1], eye[2]);
        rotorProgram.setFloat("uFogStart", light.fogStart);
        rotorProgram.setFloat("uFogEnd", light.fogEnd);
        if (shadowVP != null) {
            rotorProgram.setMatrix4("uLightVP", shadowVP);
            rotorProgram.setInt("uShadowMap", 2);
            rotorProgram.setFloat("uShadowEnabled", shadowEnabled ? 1f : 0f);
        } else {
            rotorProgram.setFloat("uShadowEnabled", 0f);
        }
        rotorMesh.draw();
    }

    public void dispose() {
        for (PlacedMesh p : meshes) p.mesh.dispose();
        for (PlacedMesh p : stellaNear) p.mesh.dispose();
        for (PlacedMesh p : stellaFar) p.mesh.dispose();
        meshes.clear();
        stellaNear.clear();
        stellaFar.clear();
        if (rotorMesh != null) rotorMesh.dispose();
        rotorMesh = null;
        try {
            if (rotorProgram != null) rotorProgram.dispose();
        } catch (RuntimeException ignored) { }
        rotorProgram = null;
    }

    // ------------------------------------------------------------------ build

    private static void add(java.util.List<PlacedMesh> list, Mesh mesh, double from, double to) {
        if (mesh != null) list.add(new PlacedMesh(mesh, from, to));
    }

    /**
     * Bakes translate(east, y, -north) × rotateY(angle) into a world-space
     * Mesh (position + normal rotated, pigment rgb → vertex colour).
     */
    private static Mesh bake(SiteData.SiteMesh src, float east, float y, float north, float angle) {
        if (src == null || src.vertexCount() == 0) return null;
        MeshBuilder b = new MeshBuilder();
        float c = (float) Math.cos(angle), s = (float) Math.sin(angle);
        int n = src.vertexCount();
        for (int i = 0; i < n; i++) {
            float x = src.positions[i * 3], py = src.positions[i * 3 + 1], z = src.positions[i * 3 + 2];
            // three.js rotation.y = angle: x' = x·cos + z·sin, z' = -x·sin + z·cos
            float wx = x * c + z * s + east;
            float wy = py + y;
            float wz = -x * s + z * c + north;
            float nx = src.normals[i * 3] / 127f;
            float ny = src.normals[i * 3 + 1] / 127f;
            float nz = src.normals[i * 3 + 2] / 127f;
            float rnx = nx * c + nz * s;
            float rnz = -nx * s + nz * c;
            float r = (src.colours[i * 4] & 0xff) / 255f;
            float g = (src.colours[i * 4 + 1] & 0xff) / 255f;
            float bl = (src.colours[i * 4 + 2] & 0xff) / 255f;
            b.add9(wx, wy, wz, rnx, ny, rnz, r, g, bl);
        }
        for (int idx : src.indices) b.addIndex(idx);
        return b.build();
    }

    /** Rotor batch in pivot-relative local space (position+normal+colour). */
    private static Mesh buildRotor(SiteData.StellaBatch src, SiteData.Stella stella) {
        int n = src.vertexCount();
        float[] v = new float[n * 9];
        for (int i = 0; i < n; i++) {
            int o = i * 9;
            v[o] = src.positions[i * 3] - stella.pivotX;
            v[o + 1] = src.positions[i * 3 + 1] - stella.pivotY;
            v[o + 2] = src.positions[i * 3 + 2] - stella.pivotZ;
            v[o + 3] = src.normals[i * 3] / 127f;
            v[o + 4] = src.normals[i * 3 + 1] / 127f;
            v[o + 5] = src.normals[i * 3 + 2] / 127f;
            v[o + 6] = (src.colours[i * 4] & 0xff) / 255f;
            v[o + 7] = (src.colours[i * 4 + 1] & 0xff) / 255f;
            v[o + 8] = (src.colours[i * 4 + 2] & 0xff) / 255f;
        }
        return new Mesh(v, src.indices, new int[]{0, 1, 2}, new int[]{3, 3, 3});
    }

    private static byte[] read(AssetManager assets, String path) throws IOException {
        try (InputStream in = assets.open(path)) {
            return in.readAllBytes();
        }
    }

    // ---------------------------------------------------------------- shaders

    private static final String ROTOR_VERT = """
            #version 300 es
            layout(location=0) in vec3 aPos;
            layout(location=1) in vec3 aNormal;
            layout(location=2) in vec3 aColour;
            uniform mat4 uMVP,uModel;
            out vec3 vP;
            out vec3 vN;
            out vec3 vC;
            void main(){
              vP=(uModel*vec4(aPos,1.)).xyz;
              vN=mat3(uModel)*aNormal;
              vC=aColour;
              gl_Position=uMVP*vec4(aPos,1.);
            }
            """;

    // Vertex-colour lantern glass lit like the rest of the world (the
    // original atlas/Fresnel-emissive finish material is not ported).
    private static final String ROTOR_FRAG = """
            in vec3 vP;
            in vec3 vN;
            in vec3 vC;
            out vec4 fragColor;
            void main(){
              vec3 n=safeNorm(vN);
              float sh=surfaceLight(vP,n);
              vec3 col=vC*(ambientLight(n,vP)+uSunColor*(sat(dot(n,uLightDir))+.043)*sh);
              fragColor=vec4(aerial(col,vP),1.);
            }
            """;
}
