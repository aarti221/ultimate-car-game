package com.strada.game.world;

import android.content.res.AssetManager;
import android.util.Log;

import com.strada.game.graphics.LightingSystem;
import com.strada.game.graphics.Mesh;
import com.strada.game.graphics.ShaderProgram;
import com.strada.game.graphics.TextureManager;
import com.strada.game.vehicle.VehicleState;

import java.util.List;

/**
 * Tyre contact effects (contact-trails.js): rubber deposit ribbons
 * between successive wheel prints, plus the tyre-mist particle pool —
 * water spray, bright ballistic drops and slip smoke — for the player
 * and nearby traffic. Two circular instanced pools (1040 ribbon
 * segments, 1056 puffs) reused for the whole drive; expired instances
 * are culled in the vertex shaders by age.
 *
 * <p>Ported: print deposition with the travel threshold, lock-up marks
 * (28 s) vs rolling prints (2.9 s), spray/smoke/drop emission rates and
 * velocities, both shaders (chip-grain rubber, view-space haze billboards
 * stretched along drop velocity). Simplified: whole-buffer uploads
 * instead of partial ranges, scalar sun/ambient uniforms.
 */
public final class ContactTrailsSystem {
    private static final String TAG = "StradaTrails";
    private static final int TRACK_CAP = 1040, SPRAY_CAP = 1056;

    private Mesh tracksMesh, sprayMesh;
    private int[] trackBufs, sprayBufs;
    private ShaderProgram tracesProgram, hazeProgram;
    private TextureManager textures;
    private int chipTex, fieldsTex;
    private boolean ready;

    private final float[] startEdge = new float[TRACK_CAP * 4];
    private final float[] endEdge = new float[TRACK_CAP * 4];
    private final float[] sideways = new float[TRACK_CAP * 4];
    private final float[] density = new float[TRACK_CAP * 4];
    private final float[] origin = new float[SPRAY_CAP * 4];
    private final float[] impulse = new float[SPRAY_CAP * 4];
    private final float[] profile = new float[SPRAY_CAP * 4];

    private int trackCursor, trackSaved, trackExpire = -1;
    private int sprayCursor, spraySaved, sprayExpire = -1;
    private int trackCount, sprayCount;

    private static final class Footprint {
        double px, py, pz, across, depth, strength, d;
        boolean valid;
    }

    private final Footprint[] prints = {new Footprint(), new Footprint(), new Footprint(), new Footprint()};
    private final Route.Rand rnd = Route.random(75422);
    private double previousTime = -1, lastD;
    private int lastCarId = Integer.MIN_VALUE;

    /** Minimal traffic-car view used for spray emission. */
    public static final class TrafficView {
        public double d, l, speed, yaw;
        public int sign;
        public double offset, rear, front;
    }

    // ------------------------------------------------------------------ init

    public void init(AssetManager assets) {
        dispose();
        try {
            tracksMesh = buildQuad();
            trackBufs = new int[4];
            for (int i = 0; i < 4; i++) trackBufs[i] = tracksMesh.attachVec4Stream(TRACK_CAP, 1 + i);
            sprayMesh = buildQuad();
            sprayBufs = new int[3];
            for (int i = 0; i < 3; i++) sprayBufs[i] = sprayMesh.attachVec4Stream(SPRAY_CAP, 1 + i);
            tracesProgram = new ShaderProgram(TRACES_VERT, TRACES_FRAG);
            hazeProgram = new ShaderProgram(HAZE_VERT, HAZE_FRAG);
            textures = new TextureManager(assets);
            chipTex = textures.load("textures/chip.png");
            fieldsTex = textures.load("textures/fields.png");
            ready = true;
        } catch (RuntimeException e) {
            Log.e(TAG, "Contact trails unavailable", e);
            ready = false;
        }
    }

    private static Mesh buildQuad() {
        float[] verts = {-1, -1, 0, 1, -1, 0, 1, 1, 0, -1, 1, 0};
        int[] idx = {0, 1, 2, 2, 3, 0};
        return new Mesh(verts, idx, new int[]{0}, new int[]{3});
    }

    public void dispose() {
        if (tracksMesh != null) tracksMesh.dispose();
        tracksMesh = null;
        if (sprayMesh != null) sprayMesh.dispose();
        sprayMesh = null;
        try {
            if (tracesProgram != null) tracesProgram.dispose();
            if (hazeProgram != null) hazeProgram.dispose();
        } catch (RuntimeException ignored) { }
        tracesProgram = hazeProgram = null;
        try {
            if (textures != null) textures.dispose();
        } catch (RuntimeException ignored) { }
        textures = null;
        chipTex = fieldsTex = 0;
        reset();
        ready = false;
    }

    private void reset() {
        for (Footprint f : prints) f.valid = false;
        trackCursor = trackSaved = 0;
        trackExpire = -1;
        trackCount = 0;
        sprayCursor = spraySaved = 0;
        sprayExpire = -1;
        sprayCount = 0;
        previousTime = -1;
    }

    // ---------------------------------------------------------------- update

    private int allocateTrack(double time) {
        trackExpire = (int) Math.max(trackExpire, time);
        return (trackCursor++) % TRACK_CAP;
    }

    private int allocateSpray(double time) {
        sprayExpire = (int) Math.max(sprayExpire, time);
        return (sprayCursor++) % SPRAY_CAP;
    }

    private void puff(double time, double px, double py, double pz,
                      double vx, double vy, double vz, double size, double lifetime,
                      double alpha, double type) {
        int i = allocateSpray(time + lifetime);
        origin[i * 4] = (float) px;
        origin[i * 4 + 1] = (float) (py + .046);
        origin[i * 4 + 2] = (float) pz;
        origin[i * 4 + 3] = (float) time;
        impulse[i * 4] = (float) vx;
        impulse[i * 4 + 1] = (float) vy;
        impulse[i * 4 + 2] = (float) vz;
        impulse[i * 4 + 3] = (float) lifetime;
        profile[i * 4] = (float) size;
        profile[i * 4 + 1] = (float) type;
        profile[i * 4 + 2] = (float) rnd.next();
        profile[i * 4 + 3] = (float) alpha;
    }

    private void mark(double t, Footprint old, double[] p, double dx, double dz,
                      double weight, double d, double life) {
        int i = allocateTrack(t + life);
        startEdge[i * 4] = (float) old.px;
        startEdge[i * 4 + 1] = (float) old.py;
        startEdge[i * 4 + 2] = (float) old.pz;
        startEdge[i * 4 + 3] = (float) t;
        endEdge[i * 4] = (float) p[0];
        endEdge[i * 4 + 1] = (float) p[1];
        endEdge[i * 4 + 2] = (float) p[2];
        endEdge[i * 4 + 3] = (float) life;
        sideways[i * 4] = (float) old.across;
        sideways[i * 4 + 1] = (float) old.depth;
        sideways[i * 4 + 2] = (float) dx;
        sideways[i * 4 + 3] = (float) dz;
        density[i * 4] = (float) old.strength;
        density[i * 4 + 1] = (float) weight;
        density[i * 4 + 2] = (float) old.d;
        density[i * 4 + 3] = (float) d;
    }

    private void wheelPlayer(VehicleState s, double offset, double rearZ, double frontZ,
                             Footprint f, int sign, boolean rear, double t, double dt,
                             double damp, double rain) {
        double vel = s.vel;
        double speed = Math.abs(vel);
        double x = (offset + .034) * sign;
        double z = rear ? rearZ : frontZ;
        double a = Math.cos(s.yaw), b = Math.sin(s.yaw);
        double d = s.d - (z * a + x * b);
        double l = s.l + (x * a - z * b);
        double[] p = Route.roadPoint(d, l, .015 - .00117 * l * l);
        double h = Route.heading(d) + s.yaw;
        double c = Math.cos(h), v = Math.sin(h);
        double wet = s.wetness * (1 - .64 * Route.tunnelShade(d));
        double puddle = wet * (s.sampleWater != null ? s.sampleWater.sample(l, d) : .28);
        double slip = Math.max(Math.max(s.hand * (rear ? 1 : 0),
                Route.smooth(.084, .278, Math.abs(rear ? s.rearSlip : s.frontSlip))), s.scrape * .56);
        double rolling = Route.smooth(2, 15, speed);
        double lock = slip * rolling;
        double spray = rolling * (.173 * wet + .637 * puddle + .153 * rain) * Route.smooth(1, 31, speed);
        double smoke = lock * (1 - .84 * wet);
        double amount = Math.min(.89, (.087 + .176 * puddle) * wet * rolling + lock * (.76 - wet * .314));
        double steering = rear ? 0 : s.steer;
        double w = rear ? .15 : .128;
        double dx = Math.cos(h + steering) * w, dz = Math.sin(h + steering) * w;
        double reach = (p[0] - f.px) * (p[0] - f.px) + (p[1] - f.py) * (p[1] - f.py)
                + (p[2] - f.pz) * (p[2] - f.pz);
        if (!f.valid || reach >= .046 || amount <= .02 && f.strength > .02) {
            if (f.valid && reach < 36 && reach > .00018 && (amount > .02 || f.strength > .02)) {
                mark(t, f, p, dx, dz, amount, d, lock > .103 ? 28 : 2.931);
            }
            f.across = dx; f.depth = dz; f.strength = amount; f.d = d;
            f.valid = true; f.px = p[0]; f.py = p[1]; f.pz = p[2];
        }
        emit(s.vel, s.sideVel, t, dt, p, c, v, sign, rear ? 1.0 : .595, true, spray, smoke, speed);
    }

    private void wheelTraffic(TrafficView s, double t, double dt, int sign,
                              double damp, double rain, double traffic) {
        double vel = s.speed;
        double speed = Math.abs(vel);
        double x = (s.offset + .034) * sign;
        double z = s.rear;
        double a = Math.cos(s.yaw), b = Math.sin(s.yaw);
        double d = s.d - sign * (z * a + x * b);
        double l = s.l + sign * (x * a - z * b);
        double[] p = Route.roadPoint(d, l, .015 - .00117 * l * l);
        double h = Route.heading(d) + s.yaw;
        double c = Math.cos(h) * sign, v = Math.sin(h) * sign;
        double wet = damp * (1 - .64 * Route.tunnelShade(d));
        double puddle = wet * .28;
        double slip = 0;
        double rolling = Route.smooth(2, 15, speed);
        double lock = slip * rolling;
        double spray = rolling * (.173 * wet + .637 * puddle + .153 * rain) * Route.smooth(1, 31, speed);
        double smoke = lock * (1 - .84 * wet);
        emit(vel, 0, t, dt, p, c, v, sign, traffic, false, spray, smoke, speed);
    }

    private void emit(double vel, double sideVel, double t, double dt, double[] p,
                      double c, double v, int sign, double traffic, boolean player,
                      double spray, double smoke, double speed) {
        if (dt <= 0 || spray < .012 && smoke < .053) return;
        int emissions = (int) (traffic * dt * (45 + 95 * spray + 57 * smoke) + rnd.next());
        if (emissions <= 0) return;
        double back = vel > 0 ? 1 : -1;
        for (int i = 0; i < emissions; i++) {
            double lateral = sign * (.39 + rnd.next() * 2.38 + spray * 1.36) + sideVel * .16;
            double drift = back * (.911 + speed * .059 + rnd.next() * 2.46);
            double vx = c * lateral - v * drift;
            double vz = c * drift + v * lateral;
            double delay = rnd.next() * dt;
            double jitter = vel * delay;
            double ox = p[0] + sign * c * .086 - v * jitter;
            double oz = p[2] + sign * v * .086 + c * jitter;
            if (spray > .011) {
                double scale = .124 + spray * .163 + rnd.next() * .113;
                double rise = .483 + rnd.next() * 1.34 + .87 * spray;
                puff(t - delay, ox, p[1], oz, vx, rise, vz, scale,
                        .324 + .32 * rnd.next(), (.093 + spray * .187) * (player ? 1 : 1.55), 0);
                if (player && rnd.next() < .17 + spray * .847) {
                    puff(t - delay, ox, p[1], oz, vx * 1.3, 1.23 + rnd.next() * 2.67, vz * 1.32,
                            .006 + rnd.next() * .007, .23 + rnd.next() * .276,
                            Math.min(.68, .21 + spray), 2);
                }
            }
            if (smoke > .053) {
                puff(t - delay, ox, p[1], oz, vx * .43, .47 + rnd.next() * .973, vz * .428,
                        .154 + rnd.next() * .176, .791 + .68 * rnd.next(), .35 * smoke, 1);
            }
        }
    }

    public void update(VehicleState s, double offset, double rearZ, double frontZ,
                       List<TrafficView> traffic, double damp, double rain) {
        double t = s.time;
        if (t < previousTime || t - previousTime > 1.3 || lastCarId != s.carId
                || Math.abs(s.d - lastD) > 39) {
            reset();
        }
        double dt = previousTime < 0 ? 0 : Route.clamp(t - previousTime, 0, .117);
        previousTime = t;
        lastD = s.d;
        lastCarId = s.carId;
        boolean driving = Math.abs(s.vel) > 1.11 || Math.abs(s.sideVel) > 1;
        if (!driving) for (Footprint f : prints) f.valid = false;
        if (dt > 0) {
            if (driving) {
                for (int i = 0; i < 4; i++) {
                    wheelPlayer(s, offset, rearZ, frontZ, prints[i], (i & 1) != 0 ? 1 : -1,
                            i < 2, t, dt, damp, rain);
                }
            }
            for (TrafficView a : traffic) {
                if (Math.abs(a.speed) < 3 || Math.abs(a.d - s.d) > 85) continue;
                double n = .847 - .436 * Route.smooth(22, 76, Math.abs(a.d - s.d));
                for (int sign = -1; sign <= 1; sign += 2) {
                    wheelTraffic(a, t, dt, sign, damp, rain, n);
                }
            }
        }
        trackCount = Math.min(TRACK_CAP, trackCursor);
        sprayCount = Math.min(SPRAY_CAP, sprayCursor);
        trackSaved = trackCursor;
        spraySaved = sprayCursor;
    }

    // ------------------------------------------------------------------ draw

    public void draw(float[] vp, float[] view, float[] proj, LightingSystem light,
                     double seconds, float under) {
        if (!ready) return;
        boolean tracksOn = trackExpire > seconds && trackCount > 0;
        boolean sprayOn = sprayExpire > seconds && sprayCount > 0;
        if (!tracksOn && !sprayOn) return;
        android.opengl.GLES30.glEnable(android.opengl.GLES30.GL_BLEND);
        android.opengl.GLES30.glBlendFunc(android.opengl.GLES30.GL_SRC_ALPHA,
                android.opengl.GLES30.GL_ONE_MINUS_SRC_ALPHA);
        android.opengl.GLES30.glDepthMask(false);
        if (tracksOn) {
            tracksMesh.uploadVec4Stream(trackBufs[0], startEdge, trackCount);
            tracksMesh.uploadVec4Stream(trackBufs[1], endEdge, trackCount);
            tracksMesh.uploadVec4Stream(trackBufs[2], sideways, trackCount);
            tracksMesh.uploadVec4Stream(trackBufs[3], density, trackCount);
            tracesProgram.use();
            tracesProgram.setMatrix4("uVP", vp);
            tracesProgram.setFloat("uSeconds", (float) seconds);
            tracesProgram.setInt("uChip", 0);
            android.opengl.GLES30.glActiveTexture(android.opengl.GLES30.GL_TEXTURE0);
            android.opengl.GLES30.glBindTexture(android.opengl.GLES30.GL_TEXTURE_2D, chipTex);
            tracksMesh.drawInstanced(trackCount);
            android.opengl.GLES30.glBindTexture(android.opengl.GLES30.GL_TEXTURE_2D, 0);
        }
        if (sprayOn) {
            sprayMesh.uploadVec4Stream(sprayBufs[0], origin, sprayCount);
            sprayMesh.uploadVec4Stream(sprayBufs[1], impulse, sprayCount);
            sprayMesh.uploadVec4Stream(sprayBufs[2], profile, sprayCount);
            hazeProgram.use();
            hazeProgram.setMatrix4("uProj", proj);
            hazeProgram.setMatrix4("uView", view);
            hazeProgram.setFloat("uSeconds", (float) seconds);
            hazeProgram.setFloat("uUnder", under);
            hazeProgram.setVec3("uSunColor", light.sunColor[0], light.sunColor[1], light.sunColor[2]);
            hazeProgram.setVec3("uAmbient", light.ambient[0], light.ambient[1], light.ambient[2]);
            hazeProgram.setInt("uFields", 0);
            android.opengl.GLES30.glActiveTexture(android.opengl.GLES30.GL_TEXTURE0);
            android.opengl.GLES30.glBindTexture(android.opengl.GLES30.GL_TEXTURE_2D, fieldsTex);
            sprayMesh.drawInstanced(sprayCount);
            android.opengl.GLES30.glBindTexture(android.opengl.GLES30.GL_TEXTURE_2D, 0);
        }
        android.opengl.GLES30.glDisable(android.opengl.GLES30.GL_BLEND);
        android.opengl.GLES30.glDepthMask(true);
    }

    // ---------------------------------------------------------------- shaders

    private static final String TRACES_VERT = """
            #version 300 es
            layout(location=0) in vec3 aPos;
            layout(location=1) in vec4 aStart;
            layout(location=2) in vec4 aEnd;
            layout(location=3) in vec4 aSide;
            layout(location=4) in vec4 aDensity;
            uniform mat4 uVP;
            uniform float uSeconds;
            out vec3 vRubber;
            void main(){
              float r=aPos.x;
              float f=aPos.y*.5+.5;
              float age=uSeconds-aStart.w;
              if(age<0.||age>aEnd.w||aEnd.w<.01){
                gl_Position=vec4(2.,2.,2.,1.);
                vRubber=vec3(0.);
                return;
              }
              vec3 p=mix(aStart.xyz,aEnd.xyz,f);
              p.xz+=mix(aSide.xy,aSide.zw,f)*r;
              float a=mix(aDensity.x,aDensity.y,f)*(1.-smoothstep(.12,1.,age/aEnd.w));
              vRubber=vec3(r,mix(aDensity.z,aDensity.w,f),a);
              gl_Position=uVP*vec4(p,1.);
            }
            """;

    private static final String TRACES_FRAG = """
            #version 300 es
            precision highp float;
            uniform sampler2D uChip;
            in vec3 vRubber;
            out vec4 fragColor;
            void main(){
              float x=vRubber.x;
              float s=abs(x);
              float seam=sin(14.86*x);
              float channel=smoothstep(.72,.989,seam)*.319;
              float edge=1.-smoothstep(.71,.99,s);
              float grain=texture(uChip,vRubber.xy*vec2(.117,.149)).b;
              fragColor=vec4(.036,.039,.045,vRubber.z*edge*(1.-channel)*(.76+grain*.415));
            }
            """;

    private static final String HAZE_VERT = """
            #version 300 es
            layout(location=0) in vec3 aPos;
            layout(location=1) in vec4 aOrigin;
            layout(location=2) in vec4 aImpulse;
            layout(location=3) in vec4 aProfile;
            uniform mat4 uProj,uView;
            uniform float uSeconds,uUnder;
            uniform vec3 uSunColor,uAmbient;
            out vec2 vUv0;
            out vec2 vNoiseUV;
            out vec4 vPigment;
            out float vType;
            void main(){
              float t=uSeconds-aOrigin.w;
              float life=t/max(.01,aImpulse.w);
              vUv0=aPos.xy;
              vNoiseUV=vec2(0.);
              vPigment=vec4(0.);
              vType=aProfile.y;
              if(life<0.||life>=1.||aImpulse.w<.01){
                gl_Position=vec4(3.,3.,3.,1.);
                return;
              }
              float size=aProfile.x;
              float type=aProfile.y;
              float seed=aProfile.z;
              vec3 translation=aImpulse.xyz*t;
              float drag=1.-life*.34;
              vec3 center=aOrigin.xyz+translation*drag;
              float fade=(1.-life)*(1.-life*.84);
              if(type==2.)center.y-=4.9*t*t;
              if(type==1.)center.y+=t*t*.36;
              vec4 P=uView*vec4(center,1.);
              float radius=size*(1.+life*(type==1.?4.1:2.62));
              vec2 p=aPos.xy;
              float ang=seed*117.2+(seed-.5)*life*1.73;
              float s=sin(ang),c=cos(ang);
              vNoiseUV=mat2(c,s,-s,c)*p*(.079+seed*.062)+vec2(seed,.123*seed);
              vec3 light=(uAmbient*.918+.223*uSunColor+.033)*mix(1.,.674,uUnder);
              if(type==2.){
                vec3 velocity=aImpulse.xyz;
                velocity.y-=t*9.81;
                vec2 dir=normalize((mat3(uView)*velocity).xy+vec2(.0001));
                P.xy+=vec2(dir.y,-dir.x)*p.x*radius*.63+dir*p.y*size*4.4;
                vPigment=vec4(light*1.62,aProfile.w*fade);
              }else{
                P.xy+=p*radius*vec2(1.13,.887);
                vec3 shade=mix(vec3(.947,1.,1.077),vec3(.846,.861,.867),type);
                vPigment=vec4(light*shade,aProfile.w*fade);
              }
              vPigment.a*=smoothstep(.475,1.311,-P.z)*(1.-smoothstep(54.,88.,-P.z));
              gl_Position=uProj*P;
            }
            """;

    private static final String HAZE_FRAG = """
            #version 300 es
            precision highp float;
            uniform sampler2D uFields;
            in vec2 vUv0;
            in vec2 vNoiseUV;
            in vec4 vPigment;
            in float vType;
            out vec4 fragColor;
            void main(){
              float shape=1.-dot(vUv0,vUv0);
              if(shape<=0.)discard;
              float n=1.;
              if(vType!=2.){
                vec4 field=texture(uFields,vNoiseUV);
                n=.18+.86*field.r+.83*field.b;
                shape*=shape;
              }
              fragColor=vec4(vPigment.rgb,vPigment.a*n*shape);
            }
            """;
}
