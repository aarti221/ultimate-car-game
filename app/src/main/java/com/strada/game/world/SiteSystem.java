package com.strada.game.world;

import android.content.res.AssetManager;
import android.util.Log;

import com.strada.game.graphics.LightingSystem;
import com.strada.game.graphics.Mat4;
import com.strada.game.graphics.Mesh;
import com.strada.game.graphics.MeshBuilder;
import com.strada.game.graphics.ShaderCommon;
import com.strada.game.graphics.ShaderProgram;
import com.strada.game.graphics.TextureManager;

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
 * -1.52 + (time % 10.8) * 2pi/10.8) with its own small program. Porto and
 * the observatory keep local coordinates with their full original
 * vertex/fragment programs: moored boats heave on per-boat rigs and the
 * dome/shutter/lens drive follows obsDrive, both clock-driven.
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

    /** Porto + observatory: local meshes with their own programs/roots. */
    private Mesh portoMesh, obsMesh;
    private ShaderProgram portoProgram, obsProgram;
    private TextureManager textures;
    private int fieldsTex, schistTex;
    private float[] portoRoot = Mat4.identity(), obsRoot = Mat4.identity();
    private float obsBase, obsEquator, obsPitch;

    public void init(AssetManager assets) {
        dispose();
        try {
            // --- Porto di San Luca: window [8380, 9320], local + rig program.
            SiteData.Placed porto = SiteData.parsePorto(read(assets, "models/porto.bin"));
            portoMesh = buildPorto(porto);
            portoRoot = Mat4.identity();
            Mat4.translate(portoRoot, porto.east, 0, -porto.north);
            Mat4.rotateY(portoRoot, porto.angle);
            portoProgram = new ShaderProgram(PORTO_VERT, ShaderCommon.HEAD + PORTO_FRAG);

            // --- Observatory: window [17720, 18720), local + drive program.
            SiteData.Placed obs = SiteData.parseObservatory(read(assets, "models/osservatorio.bin"));
            obsMesh = buildObs(obs);
            obsBase = obs.base;
            obsEquator = obs.equator;
            obsPitch = obs.pitch;
            obsRoot = Mat4.identity();
            Mat4.translate(obsRoot, obs.east, obs.elevation, -obs.north);
            Mat4.rotateY(obsRoot, obs.angle);
            obsProgram = new ShaderProgram(OBS_VERT, ShaderCommon.HEAD + OBS_FRAG);

            textures = new TextureManager(assets);
            fieldsTex = textures.load("textures/fields.png");
            schistTex = textures.load("textures/schist.png");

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

    private void setCommon(ShaderProgram p, float[] vp, float[] eye, LightingSystem light,
                           float[] root, float clock, float dusk, float rain) {
        float[] mvp = new float[16];
        Mat4.multiply(mvp, vp, root);
        p.setMatrix4("uMVP", mvp);
        p.setMatrix4("uModel", root);
        p.setVec3("uLightDir", light.sunDir[0], light.sunDir[1], light.sunDir[2]);
        p.setVec3("uSunColor", light.sunColor[0], light.sunColor[1], light.sunColor[2]);
        p.setVec3("uAmbient", light.ambient[0], light.ambient[1], light.ambient[2]);
        p.setVec3("uFogColor", light.fogColor[0], light.fogColor[1], light.fogColor[2]);
        p.setVec3("uEye", eye[0], eye[1], eye[2]);
        p.setFloat("uFogStart", light.fogStart);
        p.setFloat("uFogEnd", light.fogEnd);
        p.setFloat("uClock", clock);
        p.setFloat("uDusk", dusk);
        p.setFloat("uRain", rain);
        if (shadowVP != null) {
            p.setMatrix4("uLightVP", shadowVP);
            p.setInt("uShadowMap", 2);
            p.setFloat("uShadowEnabled", shadowEnabled ? 1f : 0f);
        } else {
            p.setFloat("uShadowEnabled", 0f);
        }
        p.setInt("uFields", 0);
        p.setInt("uSchist", 1);
        android.opengl.GLES30.glActiveTexture(android.opengl.GLES30.GL_TEXTURE0);
        android.opengl.GLES30.glBindTexture(android.opengl.GLES30.GL_TEXTURE_2D, fieldsTex);
        android.opengl.GLES30.glActiveTexture(android.opengl.GLES30.GL_TEXTURE1);
        android.opengl.GLES30.glBindTexture(android.opengl.GLES30.GL_TEXTURE_2D, schistTex);
        android.opengl.GLES30.glActiveTexture(android.opengl.GLES30.GL_TEXTURE0);
    }

    private void unbindSiteTextures() {
        android.opengl.GLES30.glActiveTexture(android.opengl.GLES30.GL_TEXTURE1);
        android.opengl.GLES30.glBindTexture(android.opengl.GLES30.GL_TEXTURE_2D, 0);
        android.opengl.GLES30.glActiveTexture(android.opengl.GLES30.GL_TEXTURE0);
        android.opengl.GLES30.glBindTexture(android.opengl.GLES30.GL_TEXTURE_2D, 0);
    }

    /** Porto di San Luca with moored-boat heave (porto.js update). */
    public void drawPorto(float[] vp, float[] eye, LightingSystem light, double focusD,
                          float time, float dusk, float rain) {
        if (portoMesh == null || portoProgram == null) return;
        if (focusD < 8380 || focusD > 9320) return;
        float[] motions = new float[27];
        for (int i = 1; i <= 8; i++) {
            double a = i * 2.38 + time * (1.296 + i * .049);
            double b = i * .931 - time * (.921 + i * .057);
            double k = i >= 7 ? 1.57 : i == 3 ? .69 : 1;
            motions[i * 3] = (float) (k * (.065 * Math.sin(a) + .018 * Math.cos(b)));
            motions[i * 3 + 1] = (float) (k * .009 * Math.cos(a + .44));
            motions[i * 3 + 2] = (float) (k * .013 * Math.sin(b));
        }
        portoProgram.use();
        setCommon(portoProgram, vp, eye, light, portoRoot, time, dusk, rain);
        portoProgram.setVec3Array("moorings", motions, 9);
        portoMesh.draw();
        unbindSiteTextures();
    }

    /** Observatory dome/shutter/lens drive (osservatorio.js update). */
    public void drawObservatory(float[] vp, float[] eye, LightingSystem light, double focusD,
                                float time, float dusk, float rain) {
        if (obsMesh == null || obsProgram == null) return;
        if (focusD < 17720 || focusD >= 18720) return;
        double a = time * Math.PI / 15;
        double yaw = obsBase + .292 * Math.sin(a);
        double tilt = .174 * Math.sin(2 * a);
        obsProgram.use();
        setCommon(obsProgram, vp, eye, light, obsRoot, time, dusk, rain);
        obsProgram.setVec3("obsRest",
                (float) Math.cos(obsBase), (float) Math.sin(obsBase), obsEquator);
        obsProgram.setVec2("obsLens",
                (float) Math.cos(obsPitch), (float) -Math.sin(obsPitch));
        obsProgram.setVec4("obsDrive",
                (float) Math.cos(yaw), (float) Math.sin(yaw),
                (float) Math.cos(tilt), (float) Math.sin(tilt));
        obsProgram.setFloat("obsShutter", (float) (.176 * (1 - Math.cos(2 * a))));
        obsMesh.draw();
        unbindSiteTextures();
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
        if (portoMesh != null) portoMesh.dispose();
        portoMesh = null;
        if (obsMesh != null) obsMesh.dispose();
        obsMesh = null;
        try {
            if (portoProgram != null) portoProgram.dispose();
            if (obsProgram != null) obsProgram.dispose();
        } catch (RuntimeException ignored) { }
        portoProgram = obsProgram = null;
        try {
            if (textures != null) textures.dispose();
        } catch (RuntimeException ignored) { }
        textures = null;
        fieldsTex = schistTex = 0;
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

    /** Porto in local space: position3 + normal3 + finish4 + rig4. */
    private static Mesh buildPorto(SiteData.Placed src) {
        int n = src.vertexCount();
        float[] v = new float[n * 14];
        for (int i = 0; i < n; i++) {
            int o = i * 14;
            v[o] = src.positions[i * 3];
            v[o + 1] = src.positions[i * 3 + 1];
            v[o + 2] = src.positions[i * 3 + 2];
            v[o + 3] = src.normals[i * 3] / 127f;
            v[o + 4] = src.normals[i * 3 + 1] / 127f;
            v[o + 5] = src.normals[i * 3 + 2] / 127f;
            for (int j = 0; j < 4; j++) {
                v[o + 6 + j] = (src.colours[i * 4 + j] & 0xff) / 255f;
                v[o + 10 + j] = src.rig[i * 4 + j];
            }
        }
        return new Mesh(v, src.indices, new int[]{0, 1, 2, 3}, new int[]{3, 3, 4, 4});
    }

    /** Observatory in local space: position3 + normal3 + finish4. */
    private static Mesh buildObs(SiteData.Placed src) {
        int n = src.vertexCount();
        float[] v = new float[n * 10];
        for (int i = 0; i < n; i++) {
            int o = i * 10;
            v[o] = src.positions[i * 3];
            v[o + 1] = src.positions[i * 3 + 1];
            v[o + 2] = src.positions[i * 3 + 2];
            v[o + 3] = src.normals[i * 3] / 127f;
            v[o + 4] = src.normals[i * 3 + 1] / 127f;
            v[o + 5] = src.normals[i * 3 + 2] / 127f;
            for (int j = 0; j < 4; j++) {
                v[o + 6 + j] = (src.colours[i * 4 + j] & 0xff) / 255f;
            }
        }
        return new Mesh(v, src.indices, new int[]{0, 1, 2}, new int[]{3, 3, 4});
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

    // Ported from porto.js (common renamed to this renderer's uniforms;
    // texture bias arguments dropped, dusk from sun elevation).
    private static final String PORTO_VERT = """
            #version 300 es
            layout(location=0) in vec3 aPos;
            layout(location=1) in vec3 aNormal;
            layout(location=2) in vec4 aFinish;
            layout(location=3) in vec4 aRig;
            uniform mat4 uMVP,uModel;
            uniform float uClock;
            uniform vec3 moorings[9];
            out vec3 vP;
            out vec3 vN;
            out vec3 vQ;
            out vec3 vPaint;
            out float vKind;
            void main(){
              vPaint=aFinish.rgb;
              vKind=aFinish.w*255.;
              vec3 tide=moorings[int(aRig.z+.5)];
              bool pennant=abs(vKind-10.)<.1;
              float weight=aRig.w/255.;
              float follow=pennant?1.:weight;
              vec2 tilt=tide.yz*follow;
              vec3 p=aPos;
              p.y+=tide.x*follow+dot(aRig.xy/256.,tilt);
              p.xz-=tilt*(aPos.y-.26);
              if(pennant){
                float wave=aPos.x*2.7-aPos.z+uClock*4.48;
                p.z+=weight*(.144*sin(wave)+.074*sin(wave*1.63));
                p.y+=weight*.053*cos(wave);
              }
              vec3 n=aNormal;
              n.y+=dot(aNormal.xz,tilt);
              n.xz-=aNormal.y*tilt;
              vN=mat3(uModel)*n;
              vP=(uModel*vec4(p,1.)).xyz;
              vQ=aPos;
              gl_Position=uMVP*vec4(p,1.);
            }
            """;

    private static final String PORTO_FRAG = """
            uniform sampler2D uSchist,uFields;
            in vec3 vP;
            in vec3 vN;
            in vec3 vQ;
            in vec3 vPaint;
            in float vKind;
            out vec4 fragColor;
            float sq(float x){return x*x;}
            void main(){
              if(vP.y<.012)discard;
              vec3 V=safeNorm(uEye-vP);
              vec3 n=safeNorm(vN);
              if(dot(n,V)<0.)n=-n;
              int id=int(vKind+.5);
              vec2 uv=vQ.xz+vQ.y*vec2(.747,-.692);
              vec4 wear=texture(uFields,uv*.0843);
              vec3 col=vPaint*(.936+.108*wear.y+.024*wear.a);
              float dry=smoothstep(.02,.63,vP.y+wear.a*.232-.22);
              float shine=0.;
              if(id==1){
                float grain=texture(uFields,uv*vec2(.038,.344)).g;
                col*=mix(.45,1.,dry)*(.876+.219*grain);
              }else if(id==2){
                vec4 stone=texture(uSchist,uv*.189);
                col*=mix(.426,1.,dry)*(.689+.535*stone.b+.139*wear.b);
                n=safeNorm(n+vec3(stone.x-.5,0.,stone.y-.5)*.381);
              }else if(id==3){
                vec2 ridge=(vQ.x>7.72?vQ.zx:vQ.xz)*vec2(1.69,2.52);
                float lod=1.-smoothstep(.247,.846,max(fwidth(ridge.x),fwidth(ridge.y)));
                float roll=.5+.5*cos(ridge.y*6.2832);
                float bands=1.-smoothstep(.02,.21,fract(ridge.x));
                col*=mix(.95,.804+.236*roll-.129*bands+.115*wear.r,lod);
              }else if(id==4){
                shine=.927;
              }else if(id==5){
                shine=.596;
                col*=mix(.661,1.,dry);
              }else if(id==7){
                vec3 reflected=reflect(-V,n);
                float sky=smoothstep(-.223,.32,reflected.y);
                col=mix(col*.321,uFogColor*.77,sky);
                shine=1.278;
              }else if(id==9){
                col*=.828+.319*wear.g;
              }
              float direct=max(0.,dot(n,uLightDir));
              float face=max(0.,dot(n,V));
              vec3 result=col*(uAmbient*(1.119+.237*n.y)+uSunColor*(.041+.536*direct));
              result+=col*vec3(.034,.079,.096)*(1.-n.y)*exp(-.397*max(vP.y,0.));
              if(shine>.01){
                float spec=pow(sat(dot(n,safeNorm(uLightDir+V))),72.);
                float grazing=sq(1.-face);
                result+=shine*(.731*spec*uSunColor+.344*grazing*uFogColor);
              }
              if(id==8)result+=vec3(1.,.559,.194)*(.299+.952*uDusk+.143*uRain);
              if(id==7)result+=vec3(.786,.389,.136)*uDusk*(.282+.213*wear.r);
              if(id==9||id==10){
                float k=max(0.,dot(-V,uLightDir));
                result+=col*uSunColor*(.13+.277*k*k*k*k);
              }
              fragColor=vec4(aerial(result,vP),1.);
            }
            """;

    // Ported from osservatorio.js (common renamed; texture biases dropped).
    private static final String OBS_VERT = """
            #version 300 es
            layout(location=0) in vec3 aPos;
            layout(location=1) in vec3 aNormal;
            layout(location=2) in vec4 aFinish;
            uniform mat4 uMVP,uModel;
            uniform vec3 obsRest;
            uniform vec2 obsLens;
            uniform vec4 obsDrive;
            uniform float obsShutter;
            out vec3 vP;
            out vec3 vN;
            out vec3 vQ;
            out vec3 vPigment;
            out float vSurface;
            vec2 turn(vec2 v,vec2 cs){
              return vec2(dot(v,cs),v.y*cs.x-v.x*cs.y);
            }
            void main(){
              vPigment=aFinish.rgb;
              vSurface=aFinish.w*255.;
              int joint=int(vSurface+.5)/16;
              vec3 p=aPos,n=aNormal;
              vQ=p;
              if(joint>0){
                vec2 back=vec2(obsRest.x,-obsRest.y);
                p.xz=turn(p.xz,back);
                n.xz=turn(n.xz,back);
                p.y-=obsRest.z;
                vQ=p;
                if(joint==2){
                  vQ.yz=turn(vQ.yz,obsLens);
                  p.yz=turn(p.yz,obsDrive.zw);
                  n.yz=turn(n.yz,obsDrive.zw);
                }
                if(joint==3)p.x+=obsShutter;
                if(joint==4)p.x-=obsShutter;
                p.xz=turn(p.xz,obsDrive.xy);
                n.xz=turn(n.xz,obsDrive.xy);
                p.y+=obsRest.z;
              }
              vP=(uModel*vec4(p,1.)).xyz;
              vN=mat3(uModel)*n;
              gl_Position=uMVP*vec4(p,1.);
            }
            """;

    private static final String OBS_FRAG = """
            uniform sampler2D uSchist,uFields;
            in vec3 vP;
            in vec3 vN;
            in vec3 vQ;
            in vec3 vPigment;
            in float vSurface;
            out vec4 fragColor;
            float sq(float x){return x*x;}
            float joints(vec2 uv){
              vec2 gap=abs(fract(uv)-.5);
              float aa=max(fwidth(uv.x),fwidth(uv.y));
              return smoothstep(.436-aa*.5,.485+aa*.5,max(gap.x,gap.y))*(1.-smoothstep(.221,.772,aa));
            }
            void main(){
              int code=int(vSurface+.5);
              int joint=code/16;
              int id=code-16*joint;
              vec3 V=safeNorm(uEye-vP);
              vec3 n=safeNorm(vN);
              bool inner=dot(n,V)<0.;
              if(inner)n=-n;
              vec2 uv=vQ.xz+vQ.y*vec2(.749,-.488);
              vec4 wear=texture(uFields,uv*.149);
              vec3 c=vPigment*(.947+.067*wear.a+.041*wear.g);
              float ao=1.;
              if(joint==0){
                float footprint=min(length(vQ.xz)-6.319,
                                    length(max(abs(vQ.xz-vec2(8.037,-1.451))-vec2(3.588,5.271),vec2(0.))));
                vec2 porch=vec2(dot(vQ.xz,vec2(.92388,-.382683)),dot(vQ.xz,vec2(.382683,.92388)));
                footprint=min(footprint,max(abs(porch.x)-2.226,abs(porch.y-8.096)-1.38));
                ao*=.714+.286*smoothstep(.02,1.44,max(vQ.y,footprint));
                ao*=1.-.235*(1.-smoothstep(.014,.655,abs(vQ.y-7.81)))*(1.-smoothstep(6.766,7.613,length(vQ.xz)));
              }
              if(joint==2)ao*=.392+.608*smoothstep(4.964,7.052,vQ.z);
              if(joint>0&&joint!=2&&id==5&&inner)ao*=.189;
              float gloss=0.;
              if(id==1){
                vec4 stone=texture(uSchist,uv*.189);
                n=safeNorm(n+vec3(stone.r-.5,0.,stone.g-.5)*.241);
                c*=.775+.339*stone.b+.113*wear.g;
                if(vQ.y<1.108){
                  vec2 cell=vec2(vQ.x*.771+vQ.z*.516,vQ.y*2.174);
                  cell.x+=.5*mod(floor(cell.y),2.);
                  c*=.864+.206*hash21(floor(cell))-.213*joints(cell);
                }
              }
              if(id==2||id==3||id==7)gloss=id==3?.414:.671;
              if(id==5){
                gloss=.597;
                if(joint==1&&vQ.y>.289){
                  float seam=atan(vQ.y,vQ.z)*3.18310;
                  float aa=abs(fwidth(seam));
                  c*=1.-.183*(1.-smoothstep(.004,.033+aa*.51,abs(fract(seam+.5)-.5)))*(1.-smoothstep(.071,.274,aa));
                }
              }
              if(id==8){
                vec2 tile=vQ.xz*vec2(2.34,3.015);
                c*=.972-.212*joints(tile)+.099*cos(tile.y*6.283)*(1.-smoothstep(.163,.714,abs(fwidth(tile.y))));
                c=mix(c,vec3(.809,.843,.871),.64*smoothstep(.815,.971,wear.r+n.y*.236));
              }
              if(id==10)c*=.893+.174*texture(uFields,uv*vec2(.376,.053)).r;
              if(id==11)ao*=.579;
              float sh=joint>0?1.:surfaceLight(vP,n);
              float lit=max(0.,dot(n,uLightDir))*sh;
              float face=max(0.,dot(n,V));
              float edge=sq(1.-face);
              vec3 reflected=reflect(-V,n);
              vec3 sky=mix(vec3(.184,.212,.235),uFogColor,smoothstep(-.152,.249,reflected.y));
              vec3 direct=uSunColor*(.033+.687*lit);
              vec3 color=c*(uAmbient*(1.042+.261*n.y)+direct);
              if(gloss>.001){
                float shine=sat(dot(n,safeNorm(uLightDir+V)));
                float gleam=.326*pow(shine,32.)+.751*pow(shine,186.);
                float k=max(0.,dot(-V,uLightDir));
                float rim=.196*edge*k*k*k*k;
                color+=gloss*(uSunColor*(gleam+rim)*sh+sky*(.081+.41*edge));
              }
              if(id==4){
                color=mix(c*.427,sky,.263+.44*edge);
                color+=vec3(.882,.544,.236)*uDusk*(.134+.313*wear.r);
              }
              if(id==6){
                float radius=length(vQ.xy);
                vec2 offset=vQ.xy-vec2(-.217+.135*V.x,.236+.18*V.y);
                color=mix(vec3(.147,.398,.531),vec3(.031,.041,.134),smoothstep(.043,.859,radius));
                color+=vec3(.608,.801,.947)*exp(-dot(offset,offset)*14.4);
                color+=sky*(.113+.381*edge);
              }
              if(id==9){
                float beacon=vQ.y>11.19&&vPigment.g<.5?smoothstep(.843,.997,cos(uClock*2.521)):0.;
                color+=vPigment*(.489+.706*uDusk+.167*uRain+beacon);
              }
              fragColor=vec4(aerial(color*ao,vP),1.);
            }
            """;
}
