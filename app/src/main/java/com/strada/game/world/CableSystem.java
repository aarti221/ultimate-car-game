package com.strada.game.world;

import android.content.res.AssetManager;
import android.util.Log;

import com.strada.game.graphics.LightingSystem;
import com.strada.game.graphics.Mesh;
import com.strada.game.graphics.Mat4;
import com.strada.game.graphics.ShaderCommon;
import com.strada.game.graphics.ShaderProgram;
import com.strada.game.graphics.TextureManager;

import java.io.IOException;
import java.io.InputStream;

/**
 * Funivia delle Aquile (funivia.js): the detachable gondola line at Passo
 * delle Aquile. The rope, pylons and both stations are static meshes hung
 * off the root transform roadPoint(origin) + yaw; the 34 cabins ride the
 * shared arc-length table through a full port of sampleCarrier (station
 * turnarounds, friction-tyre runout, saddle pitch impulses, wind sway).
 *
 * <p>Original LOD rules kept: pylon far/medium/full by line range, summit
 * by its own sphere, valley by radius 678, cabins by cabin-to-eye distance
 * (near tier capped at 7 carriers). Livery colour (finish 8) comes from
 * the 8 survey liveries, one per cabin index. The haul rope draws with
 * camera-facing width coverage and the odometer fade of the original.
 * Simplified: glass reflects a fog/zenith gradient instead of the shared
 * sky panoramas, and the cabin distance dither is dropped (the window
 * gate plus LOD covers it); dusk comes from sun elevation — see
 * FEATURE_PARITY W10.
 */
public final class CableSystem {
    private static final String TAG = "StradaCable";

    private double origin, yaw, radius, stationSpeed, speed, runout, phase;
    private double length, ramp, line, turn, cycle;
    private int cabins;
    private float[] path;
    private double[][] supports;
    private int[][] colours;
    private float[] root = Mat4.identity();
    private double rootX, rootY, rootZ;

    private Part pylon, summit, valley, rope;
    private Part carNear, carMiddle, carFar;
    private ShaderProgram solid, ropeProgram;
    private TextureManager textures;
    private int fieldsTexture;
    private boolean ready;

    /** Eye in root-local (x across, t along, h up) plus per-frame LOD. */
    private double lodX, lodT, lodH;
    private int pylonCount, summitCount;
    private boolean summitVisible, valleyVisible;

    /** Shadow camera set by WorldManager each frame, like VillageSystem. */
    public float[] shadowVP;
    public boolean shadowEnabled;

    private static final class Part {
        final Mesh mesh;
        final int far, medium, full;
        Part(Mesh mesh, int far, int medium, int full) {
            this.mesh = mesh;
            this.far = far;
            this.medium = medium;
            this.full = full;
        }
    }

    private static final class Carrier {
        double q, t, h, grip, yaw, roll, pitch;
    }

    private final Carrier carrier = new Carrier();

    public void init(AssetManager assets) {
        dispose();
        root = Mat4.identity();
        try {
            MotionData.Funivia f = MotionData.parseFunivia(read(assets, "models/funivia.bin"));
            origin = f.origin;
            yaw = f.yaw;
            radius = f.radius;
            stationSpeed = f.stationSpeed;
            speed = f.speed;
            runout = f.runout;
            phase = f.phase;
            cabins = f.cabins;
            path = f.path;
            supports = f.supports;
            colours = (f.colours != null && f.colours.length > 0)
                    ? f.colours : new int[][]{{244, 44, 21}};
            // motion(): the arc-length schedule from the path tail.
            length = path[path.length - 4];
            ramp = 2 * runout / (speed + stationSpeed);
            line = 2 * ramp + (length - 2 * runout) / speed;
            turn = Math.PI * radius / stationSpeed;
            cycle = 2 * (line + turn);

            double[] p = Route.roadPoint(origin, 0, 0);
            rootX = p[0];
            rootY = p[1];
            rootZ = p[2];
            Mat4.translate(root, (float) rootX, (float) rootY, (float) rootZ);
            Mat4.rotateY(root, (float) yaw);

            for (MotionData.Block b : f.blocks) {
                Part part = new Part(build(b), b.far, b.medium, b.full);
                switch (b.name) {
                    case "rope": rope = part; break;
                    case "pylons": pylon = part; break;
                    case "summit": summit = part; break;
                    case "valley": valley = part; break;
                    case "car.near": carNear = part; break;
                    case "car.middle": carMiddle = part; break;
                    case "car.far": carFar = part; break;
                    default:
                        part.mesh.dispose();
                        Log.w(TAG, "Unknown funivia block " + b.name);
                }
            }
            solid = new ShaderProgram(SOLID_VERT, ShaderCommon.HEAD + SURFACE_FRAG);
            ropeProgram = new ShaderProgram(ROPE_VERT, ShaderCommon.HEAD + ROPE_FRAG);
            textures = new TextureManager(assets);
            fieldsTexture = textures.load("textures/fields.png");
            ready = pylon != null && summit != null && valley != null && rope != null
                    && carNear != null && carMiddle != null && carFar != null;
        } catch (IOException | RuntimeException e) {
            Log.e(TAG, "Cable car survey unavailable", e);
            ready = false;
        }
    }

    /** Opaque pass: stations, pylons and every cabin in range. */
    public void draw(float[] viewProjection, float[] eye, LightingSystem light,
                     double focusD, float time, float dusk) {
        if (!ready || !inWindow(focusD)) return;
        updateLod(focusD);
        solid.use();
        setCommon(solid, viewProjection, eye, light, time, dusk);
        solid.setInt("uFields", 0);
        android.opengl.GLES30.glActiveTexture(android.opengl.GLES30.GL_TEXTURE0);
        android.opengl.GLES30.glBindTexture(android.opengl.GLES30.GL_TEXTURE_2D, fieldsTexture);

        // Static children of the root: one shared model matrix.
        float[] mvp = new float[16];
        Mat4.multiply(mvp, viewProjection, root);
        solid.setMatrix4("uMVP", mvp);
        solid.setMatrix4("uModel", root);
        solid.setFloat("uGrip", 0f);
        solid.setFloat("uPitch", 0f);
        solid.setFloat("uRoll", 0f);
        solid.setFloat("uNumber", 0f);
        if (pylonCount > 0) pylon.mesh.drawRange(pylonCount);
        if (summitVisible && summitCount > 0) summit.mesh.drawRange(summitCount);
        if (valleyVisible) valley.mesh.draw();

        int nearUsed = 0;
        for (int i = 0; i < cabins; i++) {
            Carrier p = sampleCarrier(i, time);
            double dq = p.q - lodX, dt = p.t - lodT, dh = p.h - lodH;
            double r2 = dq * dq + dt * dt + dh * dh;
            if (r2 >= 669 * 669) continue;
            Part part;
            if (r2 < 72 * 72 && nearUsed < 7) {
                part = carNear;
                nearUsed++;
            } else if (r2 < 208 * 208) {
                part = carMiddle;
            } else {
                part = carFar;
            }
            float[] cabin = Mat4.identity();
            Mat4.translate(cabin, (float) p.q, (float) p.h, (float) -p.t);
            Mat4.rotateY(cabin, (float) p.yaw);
            float[] model = Mat4.identity();
            Mat4.multiply(model, root, cabin);
            float[] cmvp = new float[16];
            Mat4.multiply(cmvp, viewProjection, model);
            solid.setMatrix4("uMVP", cmvp);
            solid.setMatrix4("uModel", model);
            solid.setFloat("uGrip", (float) p.grip);
            solid.setFloat("uPitch", (float) p.pitch);
            solid.setFloat("uRoll", (float) p.roll);
            solid.setFloat("uNumber", i + 1);
            int[] rgb = colours[i % colours.length];
            solid.setVec3("uLivery", rgb[0] / 255f, rgb[1] / 255f, rgb[2] / 255f);
            // Carriers always draw their block's full index list; the LOD is
            // the near/middle/far block choice (as in the original).
            part.mesh.drawRange(part.full);
        }
        android.opengl.GLES30.glBindTexture(android.opengl.GLES30.GL_TEXTURE_2D, 0);
    }

    /**
     * The haul rope: camera-facing width coverage over the 68 mm wire and
     * the original odometer/distance fades, blended like the other
     * translucent world passes.
     */
    public void drawRope(float[] viewProjection, float[] eye, LightingSystem light,
                         double focusD, float ropePixel, float proj11) {
        if (!ready || !inWindow(focusD)) return;
        ropeProgram.use();
        setCommon(ropeProgram, viewProjection, eye, light, 0f, 0f);
        float[] mvp = new float[16];
        Mat4.multiply(mvp, viewProjection, root);
        ropeProgram.setMatrix4("uMVP", mvp);
        ropeProgram.setMatrix4("uModel", root);
        ropeProgram.setFloat("uRopePixel", ropePixel);
        ropeProgram.setFloat("uProj11", proj11);
        ropeProgram.setFloat("uOdometer", (float) focusD);
        android.opengl.GLES30.glDepthMask(false);
        android.opengl.GLES30.glEnable(android.opengl.GLES30.GL_BLEND);
        android.opengl.GLES30.glBlendFunc(android.opengl.GLES30.GL_SRC_ALPHA,
                android.opengl.GLES30.GL_ONE_MINUS_SRC_ALPHA);
        rope.mesh.draw();
        android.opengl.GLES30.glDisable(android.opengl.GLES30.GL_BLEND);
        android.opengl.GLES30.glDepthMask(true);
    }

    /** Static line furniture into the sun's depth map (carriers excluded). */
    public void drawDepth(ShaderProgram depth, float[] lightVp, double focusD) {
        if (!ready || !inWindow(focusD)) return;
        updateLod(focusD);
        depth.use();
        float[] mvp = new float[16];
        Mat4.multiply(mvp, lightVp, root);
        depth.setMatrix4("uLightVP", mvp);
        if (pylonCount > 0) pylon.mesh.drawRange(pylonCount);
        if (summitVisible && summitCount > 0) summit.mesh.drawRange(summitCount);
        if (valleyVisible) valley.mesh.draw();
        depth.setMatrix4("uLightVP", lightVp);
    }

    public void dispose() {
        disposePart(pylon); pylon = null;
        disposePart(summit); summit = null;
        disposePart(valley); valley = null;
        disposePart(rope); rope = null;
        disposePart(carNear); carNear = null;
        disposePart(carMiddle); carMiddle = null;
        disposePart(carFar); carFar = null;
        try {
            if (solid != null) solid.dispose();
            if (ropeProgram != null) ropeProgram.dispose();
        } catch (RuntimeException ignored) { }
        solid = ropeProgram = null;
        try {
            if (textures != null) textures.dispose();
        } catch (RuntimeException ignored) { }
        textures = null;
        fieldsTexture = 0;
        ready = false;
    }

    private static void disposePart(Part p) {
        if (p != null && p.mesh != null) p.mesh.dispose();
    }

    // ------------------------------------------------------------------ build

    private static byte[] read(AssetManager assets, String path) throws IOException {
        try (InputStream in = assets.open(path)) {
            return in.readAllBytes();
        }
    }

    /**
     * position(3) + normal(3, from coat.xyz int8) + tint rgba(4, /255) +
     * raw coat.w(1, finish + axle flag). Local space: the root transform
     * lives in uModel so L (the shader's local coordinate) stays exact.
     */
    private static Mesh build(MotionData.Block b) {
        int n = b.vertexCount();
        float[] v = new float[n * 11];
        for (int i = 0; i < n; i++) {
            int o = i * 11;
            v[o] = b.positions[i * 3];
            v[o + 1] = b.positions[i * 3 + 1];
            v[o + 2] = b.positions[i * 3 + 2];
            v[o + 3] = b.coat[i * 4] / 127f;
            v[o + 4] = b.coat[i * 4 + 1] / 127f;
            v[o + 5] = b.coat[i * 4 + 2] / 127f;
            v[o + 6] = (b.tint[i * 4] & 0xff) / 255f;
            v[o + 7] = (b.tint[i * 4 + 1] & 0xff) / 255f;
            v[o + 8] = (b.tint[i * 4 + 2] & 0xff) / 255f;
            v[o + 9] = (b.tint[i * 4 + 3] & 0xff) / 255f;
            v[o + 10] = b.coat[i * 4 + 3];
        }
        return new Mesh(v, b.indices, new int[]{0, 1, 2, 3}, new int[]{3, 3, 4, 1});
    }

    private boolean inWindow(double d) {
        return d > origin - 792 && d < origin + 532;
    }

    private static int detail(Part p, double dist, double near, double medium) {
        return dist < near ? p.full : dist < medium ? p.medium : p.far;
    }

    /** Eye in root-local coordinates + the original's LOD decisions. */
    private void updateLod(double focusD) {
        double[] e = new double[3];
        Route.roadPoint(focusD, 0, 2.1, e);
        double c = Math.cos(yaw), s = Math.sin(yaw);
        double cx = e[0] - rootX, cy = e[1] - rootY, cz = e[2] - rootZ;
        lodX = cx * c - cz * s;
        lodT = -cx * s - cz * c;
        lodH = cy;
        double range = Math.hypot(lodX, Math.max(-25 - lodT, Math.max(lodT - 108, 0)));
        pylonCount = detail(pylon, range, 92, 233);
        double upper = Math.sqrt(lodX * lodX + (lodT - 214) * (lodT - 214)
                + (lodH - 54.8) * (lodH - 54.8));
        summitCount = detail(summit, upper, 113, 323);
        summitVisible = upper < 678;
        valleyVisible = lodX * lodX + (lodT + 488) * (lodT + 488)
                + (lodH + 336) * (lodH + 336) < 678 * 678;
    }

    // -------------------------------------------------------- sampleCarrier

    /**
     * Port of funivia.js sampleCarrier: where cabin {@code id} hangs after
     * {@code seconds}. q is across the line, t the horizontal chainage, h
     * relative to the first road crossing; positive yaw turns the carrier
     * left around a terminal wheel.
     */
    private Carrier sampleCarrier(int id, double seconds) {
        double u = (seconds + phase + id * cycle / cabins) % cycle;
        if (u < 0) u += cycle;
        boolean down = u >= line + turn;
        if (down) u -= line + turn;
        double side = down ? -1 : 1;
        double bank = 0, pitch = 0, wind = 0;
        Carrier p = carrier;
        if (u >= line) {
            // Terminal wheel: half a circle through the station.
            double theta = (u - line) * Math.PI / turn + (down ? Math.PI : 0);
            int start = down ? 0 : path.length - 4;
            p.q = radius * Math.cos(theta);
            p.t = path[start + 1] + radius * Math.sin(theta);
            p.h = path[start + 2];
            p.grip = 0;
            p.yaw = theta;
            double blend = Math.min(1, Math.min((u - line) * 1.74, (line + turn - u) * 1.74));
            bank = blend * stationSpeed * stationSpeed / (9.81 * radius);
        } else {
            // Friction tyres slow each carrier inside the station; the line
            // itself runs continuously, including over the roller trains.
            double k = Math.min(u, line - u);
            double distance = runout + (k - ramp) * speed;
            if (k < ramp) {
                double a = (speed - stationSpeed) / ramp;
                distance = k * (stationSpeed + .5 * k * a);
                pitch = (u > line * .5 ? 1 : -1)
                        * .067 * Math.min(1, Math.min(k * 1.86, (ramp - k) * 1.48));
            }
            if ((u > line * .5) != down) distance = length - distance;
            int lo = 0, hi = path.length - 4;
            while (hi - lo > 4) {
                int i = ((hi + lo) >> 3) * 4;
                if (path[i] > distance) hi = i;
                else lo = i;
            }
            float f = (float) ((distance - path[lo]) / (path[hi] - path[lo]));
            float g = 1 - f;
            p.q = radius * side;
            p.t = path[lo + 1] * g + path[hi + 1] * f;
            p.h = path[lo + 2] * g + path[hi + 2] * f;
            p.grip = side * (path[lo + 3] * g + path[hi + 3] * f);
            p.yaw = down ? Math.PI : 0;
            wind = Math.min(1, k * .17);
            // The rope pitches as it passes over a support; the hanging
            // cabin answers with a damped pendulum after each saddle.
            for (int i = 1; i < supports.length - 1; i++) {
                double dt = side * (p.t - supports[i][0]) / speed;
                if (dt > 0 && dt < 10) {
                    pitch += .023 * Math.sin(2.16 * dt) * Math.exp(-dt * .482);
                }
            }
        }
        p.roll = bank + wind * (.013 * Math.sin(seconds * 1.16 + id * 2.7)
                + .008 * Math.cos(seconds * .803 + p.t * .071));
        p.pitch = pitch + .008 * wind * Math.cos(seconds * 1.954 + .851 * id);
        return p;
    }

    // ---------------------------------------------------------------- shared

    private void setCommon(ShaderProgram p, float[] vp, float[] eye, LightingSystem light,
                           float clock, float dusk) {
        p.setVec3("uLightDir", light.sunDir[0], light.sunDir[1], light.sunDir[2]);
        p.setVec3("uSunColor", light.sunColor[0], light.sunColor[1], light.sunColor[2]);
        p.setVec3("uAmbient", light.ambient[0], light.ambient[1], light.ambient[2]);
        p.setVec3("uFogColor", light.fogColor[0], light.fogColor[1], light.fogColor[2]);
        p.setVec3("uEye", eye[0], eye[1], eye[2]);
        p.setFloat("uFogStart", light.fogStart);
        p.setFloat("uFogEnd", light.fogEnd);
        p.setFloat("uClock", clock);
        p.setFloat("uDusk", dusk);
        if (shadowVP != null) {
            p.setMatrix4("uLightVP", shadowVP);
            p.setInt("uShadowMap", 2);
            p.setFloat("uShadowEnabled", shadowEnabled ? 1f : 0f);
        } else {
            p.setFloat("uShadowEnabled", 0f);
        }
    }

    // ---------------------------------------------------------------- shaders

    private static final String SOLID_VERT = """
            #version 300 es
            layout(location=0) in vec3 aPos;
            layout(location=1) in vec3 aNormal;
            layout(location=2) in vec4 aColor;
            layout(location=3) in float aCoat;
            uniform mat4 uMVP,uModel;
            uniform float uClock,uGrip,uPitch,uRoll,uNumber;
            uniform vec3 uLivery;
            out vec3 vP;
            out vec3 vN;
            out vec3 vAlbedo;
            out vec3 vL;
            flat out float vFinish;
            flat out float vNumber;
            mat2 spin(float a){
              float c=cos(a),s=sin(a);
              return mat2(c,s,-s,c);
            }
            void main(){
              vec3 n=normalize(aNormal);
              float finish=mod(aCoat,64.);
              vec3 Albedo=aColor.rgb;
              vec3 p=aPos;
              if(finish==13.||finish==14.){
                // Painted witness marks rotate on the sheaves at haul speed.
                float spd=5.85/(finish==13.?.259:3.35);
                float a=aColor.a*6.283185307+spd*uClock;
                Albedo=vec3(cos(a),sin(a),0.);
              }else if(finish==15.){
                float end=smoothstep(.71,4.13,-p.x);
                float ph=uClock*2.824+p.x*1.418;
                p.y+=end*(.147*sin(ph)+.083*sin(uClock*.933));
                p.z+=end*.182*sin(ph*.751);
              }
              vFinish=finish;
              vNumber=uNumber;
              vAlbedo=Albedo;
              vL=aPos;
              if(uNumber>.5){
                if(finish==8.)vAlbedo=uLivery;
                if(aCoat>=64.){
                  mat2 axle=spin(uGrip);
                  p.yz=axle*p.yz;
                  n.yz=axle*n.yz;
                }else{
                  mat2 pitch=spin(uPitch),roll=spin(uRoll);
                  p.x-=.48;
                  p.yz=pitch*p.yz;
                  n.yz=pitch*n.yz;
                  p.xy=roll*p.xy;
                  n.xy=roll*n.xy;
                  p.x+=.48;
                }
              }
              vP=(uModel*vec4(p,1.)).xyz;
              vN=mat3(uModel)*n;
              gl_Position=uMVP*vec4(p,1.);
            }
            """;

    // Ported from funivia.js 'surface': finish-coded materials (zinc,
    // enamel, glass, tile, wood, lamps) with wear grime from fields.png.
    // Substitutions: glassSky uses a fog/zenith gradient instead of the
    // shared sky panoramas; the odometer distance dither is dropped (the
    // window gate and cabin LOD do that job).
    private static final String SURFACE_FRAG = """
            uniform sampler2D uFields;
            in vec3 vP;
            in vec3 vN;
            in vec3 vAlbedo;
            in vec3 vL;
            flat in float vFinish;
            flat in float vNumber;
            out vec4 fragColor;
            vec3 glassSky(vec3 r){
              vec3 horizon=uFogColor;
              vec3 zenith=mix(uAmbient*1.6,uSunColor*.35,.35);
              vec3 s=mix(horizon,zenith,smoothstep(.46,.98,r.y*.5+.5));
              return mix(vec3(.267,.297,.257)*uAmbient,s,smoothstep(-.196,.042,r.y));
            }
            float serial(vec2 q){
              if(abs(q.x)>.205||abs(q.y)>.136)return 0.;
              int k=int(q.x<0.?floor(vNumber*.1):mod(vNumber,10.));
              const int glyphs[10]=int[10](63,6,91,79,102,109,125,7,127,111);
              vec2 p=vec2(q.x-sign(q.x)*.089,q.y);
              int segment;
              float dts;
              if(abs(p.x)-.051>abs(abs(p.y)-.049)-.049){
                segment=p.x>0.?(p.y>0.?1:2):(p.y>0.?5:4);
                dts=max(abs(abs(p.x)-.051),abs(abs(p.y)-.049)-.049);
              }else{
                segment=abs(p.y)<.049?6:(p.y>0.?0:3);
                dts=max(min(abs(p.y),abs(abs(p.y)-.098)),abs(p.x)-.051);
              }
              if((glyphs[k]&(1<<segment))==0)return 0.;
              return 1.-smoothstep(.007,.019,dts);
            }
            void main(){
              vec3 toCamera=uEye-vP;
              float dist=length(toCamera);
              vec3 v=toCamera/max(.001,dist);
              vec3 n=safeNorm(vN);
              if(dot(n,v)<0.)n=-n;
              vec3 r=reflect(-v,n);
              float grazing=pow(1.-sat(dot(v,n)),4.);
              float facing=sat(dot(n,uLightDir));
              float vis=dist<138.?surfaceLight(vP,n):1.;
              vec3 direct=uSunColor*(.056+.763*facing)*vis;
              vec3 fill=ambientLight(n,vP)+vec3(.049,.041,.035);
              vec3 col=vAlbedo;
              vec3 light=vec3(0.);
              vec2 axes=vec2(vL.x+.683*vL.z,vL.y+.073*vL.x);
              vec3 wear=texture(uFields,axes*vec2(.242,.187)).rgb;
              float gloss=.027,shine=49.,shelter=1.;
              if(vNumber>.5){
                // Dust on the rubber tray and contact shadow under the suspension.
                float floorShade=.66+.34*smoothstep(-4.66,-4.279,vL.y);
                float armShade=1.-.313*exp2(-2.898*dot(vL.xz,vL.xz))*step(-2.03,vL.y);
                shelter=floorShade*armShade;
              }else{
                shelter*=1.-.121*(wear.y-.31);
                // The unlit interior of the station sits deep under the pitched roof.
                float head=abs(vL.z+212.64);
                float lintel=1.-smoothstep(6.6,8.923,abs(vL.x));
                float side=1.-smoothstep(6.,9.2,head);
                float room=1.-smoothstep(55.8,58.4,vL.y);
                shelter*=1.-.613*side*lintel*room;
              }
              float finish=vFinish;
              if(finish==1.){
                // Zinc wash and narrow edge lights on the armature.
                col*=.887+.141*wear.z+.032*wear.x;
                gloss=.253;
                shine=78.;
                light+=uAmbient*(.054+.178*grazing)*smoothstep(-.13,.416,r.y);
                light+=uSunColor*.066*vis*smoothstep(.945,.999,dot(uLightDir,r));
              }else if(finish==2.||finish==8.){
                gloss=.296;
                shine=117.;
                light+=uAmbient*(.052+.236*grazing)*smoothstep(-.09,.61,r.y);
                if(finish==8.&&abs(vL.z)>1.096&&dist<81.){
                  float ink=serial(vec2(vL.x*sign(vL.z)-.447,vL.y+4.16));
                  col=mix(col,vec3(.956,.957,.932),ink);
                }
              }else if(finish==3.||finish==12.){
                gloss=.613;
                shine=136.;
                vec3 sky=glassSky(r);
                float strength=.253+.327*grazing;
                if(finish==3.){
                  float edge=smoothstep(0.,.144,min(-2.237-vL.y,vL.y+3.683));
                  float angle=max(abs(vL.z)*1.13,abs(vL.x));
                  float interior=.521+.479*sat((-2.416-vL.y)*1.573);
                  float bench=1.-smoothstep(-3.42,-3.36,
                          vL.y+.166*(1.-smoothstep(.419,.773,angle)));
                  col*=edge*interior;
                  strength*=.66+.34*edge;
                  light+=vec3(.042,.065,.069)*bench;
                  light+=vec3(.861,.545,.264)*smoothstep(.45,1.,uDusk)*edge*.178;
                }else{
                  float blind=smoothstep(.817,.964,fract(vL.y*3.13));
                  col*=1.-.246*blind;
                  light+=vec3(.778,.482,.256)*(.065+.48*uDusk);
                }
                light+=sky*strength;
              }else if(finish==4.||finish==10.){
                vec2 course=vec2(vL.x+vL.z,vL.y);
                if(finish==10.){
                  course*=vec2(1.165,2.452);
                  course.x+=.5*mod(floor(course.y),2.);
                  vec2 mortar=abs(fract(course)-.5);
                  float join=smoothstep(.439,.498,max(mortar.x,mortar.y));
                  col*=.842+.271*hash21(floor(course))-.289*join;
                }else{
                  vec2 seam=abs(fract(course*vec2(.821,1.73))-.5);
                  col*=1.-.121*smoothstep(.482,.50,max(seam.x,seam.y));
                }
                col*=.775+.229*wear.z+.136*wear.y;
              }else if(finish==5.){
                float a=fract((vL.x+vL.z)*4.761);
                float grain=texture(uFields,vec2((vL.x+vL.z)*2.481,vL.y*.238)).x;
                col*=.739+.478*grain-.235*smoothstep(.871,.992,a)+.073*wear.y;
                gloss=.081;
              }else if(finish==6.){
                light+=col*(.76+.467*uDusk);
              }else if(finish==7.){
                float cyc=fract(uClock*.631+.007*vL.z);
                float blink=smoothstep(.761,.97,cyc)*(1.-smoothstep(.973,1.,cyc));
                light+=col*(.497+1.62*blink);
              }else if(finish==11.){
                fill+=uAmbient*.316;
                col*=.946+.093*wear.x;
                gloss=.039;
              }else if(finish==13.){
                float r2=dot(vAlbedo.xy,vAlbedo.xy);
                col=mix(vec3(.113,.122,.128),vec3(.692,.724,.731),smoothstep(.083,.137,r2));
                float stripe=step(.31,vAlbedo.x)*(1.-smoothstep(.087,.156,abs(vAlbedo.y)));
                col=mix(col,vec3(.881,.226,.103),stripe*(1.-smoothstep(24.,65.,dist)));
                gloss=.183;
              }else if(finish==14.){
                float r2=dot(vAlbedo.xy,vAlbedo.xy);
                float ray=cos(10.*atan(vAlbedo.y,vAlbedo.x));
                float paint=max(smoothstep(.669,.739,r2),smoothstep(.814,.936,ray));
                col=mix(vec3(.104,.137,.15),vec3(.762,.151,.093),paint);
              }
              vec3 reflected=uSunColor*vis*gloss*pow(sat(dot(r,uLightDir)),shine);
              vec3 finalColour=col*(fill+direct)*shelter+light+reflected;
              fragColor=vec4(aerial(finalColour,vP),1.);
            }
            """;

    // Camera-facing width compensation keeps the subpixel wire covered;
    // gl_Position.w is the view-space depth the original measured.
    private static final String ROPE_VERT = """
            #version 300 es
            layout(location=0) in vec3 aPos;
            layout(location=1) in vec3 aNormal;
            layout(location=2) in vec4 aColor;
            layout(location=3) in float aCoat;
            uniform mat4 uMVP,uModel;
            uniform float uRopePixel,uProj11;
            out vec3 vP;
            out vec3 vN;
            out float vCoverage;
            void main(){
              vec3 n=normalize(aNormal);
              vec3 p=aPos;
              vec4 clip=uMVP*vec4(p,1.);
              float depth=max(.01,clip.w);
              float radius=max(.034,2.13*depth*uRopePixel/max(.42,uProj11));
              vCoverage=clamp(pow(.034/radius,.68),.217,1.);
              p+=n*(radius-.034);
              vP=(uModel*vec4(p,1.)).xyz;
              vN=mat3(uModel)*n;
              gl_Position=uMVP*vec4(p,1.);
            }
            """;

    private static final String ROPE_FRAG = """
            in vec3 vP;
            in vec3 vN;
            in float vCoverage;
            uniform float uOdometer;
            out vec4 fragColor;
            void main(){
              vec3 v=uEye-vP;
              float dist=length(v);
              vec3 n=safeNorm(vN);
              float edge=abs(dot(n,v/max(dist,.001)));
              float a=vCoverage*(.368+.632*smoothstep(.13,.817,edge));
              a*=1.-smoothstep(432.,655.,dist);
              a*=smoothstep(16455.,16652.,uOdometer)
                 *(1.-smoothstep(17606.,17761.,uOdometer));
              vec3 c=vec3(.118,.133,.137)
                      *(uAmbient+uSunColor*(.118+.831*sat(dot(n,uLightDir))));
              c+=uSunColor*.233*pow(sat(dot(reflect(-v/max(.001,dist),n),uLightDir)),69.);
              fragColor=vec4(aerial(c,vP),a);
            }
            """;
}
