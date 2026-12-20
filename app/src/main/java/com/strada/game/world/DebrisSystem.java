package com.strada.game.world;

import android.util.Log;

import com.strada.game.graphics.Frustum;
import com.strada.game.graphics.LightingSystem;
import com.strada.game.graphics.Mesh;
import com.strada.game.graphics.ShaderCommon;
import com.strada.game.graphics.ShaderProgram;

import java.util.ArrayList;

/**
 * Impact debris (debris.js ballistic core, simplified): paint chips,
 * glass slivers and dark trim burst from hard hits and critical
 * wrecks, flying under closed-form drag/gravity, tumbling, bouncing
 * on the terrain surface (restitution from land()), and settling.
 * The full crash-fx panel deformation, verge/barrier ground contact
 * and car-roof supports are not ported — grounding uses the terrain
 * height at the particle's projected road station.
 */
public final class DebrisSystem {
    private static final String TAG = "StradaDebris";
    private static final int CAP = 240;
    private static final double GRAVITY = 9.81;

    /** Bent-chip support outline (debris.js chipVertices). */
    private static final float[] CHIP = {
            -.975f, 0, -.619f, .277f, .131f, -1, .928f, -.106f, -.071f, .279f, .11f, .853f,
            -.725f, -.083f, .424f, -.197f, -.017f, .992f, .67f, .067f, -.635f, -.826f, -.01f, -.164f,
            .051f, .163f, .019f};

    private Mesh mesh;
    private ShaderProgram program;
    private boolean ready;

    /** Shadow camera set by WorldManager each frame, like VillageSystem. */
    public float[] shadowVP;
    public boolean shadowEnabled;

    private static final class Particle {
        double px, py, pz, vx, vy, vz;
        double qx, qy, qz, qw = 1;
        double ax, ay, az, spin;
        double drag, life, age, width, length, bend;
        double pd;
        int bounces;
        boolean settled;
        float r, g, b;
    }

    private final ArrayList<Particle> particles = new ArrayList<>();
    private final Route.Rand rnd = Route.random(987654);
    private final float[] stagingMat = new float[CAP * 16];
    private final float[] stagingColor = new float[CAP * 3];

    public void init() {
        dispose();
        try {
            mesh = buildChipMesh();
            mesh.attachInstances(CAP, 4);
            mesh.attachInstanceColors(CAP, 8);
            program = new ShaderProgram(VERT, ShaderCommon.HEAD + FRAG);
            ready = true;
        } catch (RuntimeException e) {
            Log.e(TAG, "Debris unavailable", e);
            ready = false;
        }
    }

    private static Mesh buildChipMesh() {
        int[] idx = new int[24];
        for (int i = 0; i < 8; i++) {
            idx[i * 3] = 8;
            idx[i * 3 + 1] = i;
            idx[i * 3 + 2] = (i + 1) % 8;
        }
        float[] normals = new float[CHIP.length];
        for (int t = 0; t < idx.length; t += 3) {
            int a = idx[t] * 3, b = idx[t + 1] * 3, c = idx[t + 2] * 3;
            float cbx = CHIP[c] - CHIP[b], cby = CHIP[c + 1] - CHIP[b + 1], cbz = CHIP[c + 2] - CHIP[b + 2];
            float abx = CHIP[a] - CHIP[b], aby = CHIP[a + 1] - CHIP[b + 1], abz = CHIP[a + 2] - CHIP[b + 2];
            float nx = cby * abz - cbz * aby, ny = cbz * abx - cbx * abz, nz = cbx * aby - cby * abx;
            normals[a] += nx; normals[a + 1] += ny; normals[a + 2] += nz;
            normals[b] += nx; normals[b + 1] += ny; normals[b + 2] += nz;
            normals[c] += nx; normals[c + 1] += ny; normals[c + 2] += nz;
        }
        for (int i = 0; i < normals.length; i += 3) {
            double len = Math.sqrt(normals[i] * normals[i] + normals[i + 1] * normals[i + 1] + normals[i + 2] * normals[i + 2]);
            if (len > 1e-9) { normals[i] /= len; normals[i + 1] /= len; normals[i + 2] /= len; }
            else normals[i + 1] = 1;
        }
        int n = 9;
        float[] v = new float[n * 6];
        for (int i = 0; i < n; i++) {
            v[i * 6] = CHIP[i * 3];
            v[i * 6 + 1] = CHIP[i * 3 + 1];
            v[i * 6 + 2] = CHIP[i * 3 + 2];
            v[i * 6 + 3] = normals[i * 3];
            v[i * 6 + 4] = normals[i * 3 + 1];
            v[i * 6 + 5] = normals[i * 3 + 2];
        }
        return new Mesh(v, idx, new int[]{0, 1}, new int[]{3, 3});
    }

    public void dispose() {
        if (mesh != null) mesh.dispose();
        mesh = null;
        try {
            if (program != null) program.dispose();
        } catch (RuntimeException ignored) { }
        program = null;
        particles.clear();
        ready = false;
    }

    /**
     * Burst of chips from an impact at (cx,cy,cz). side is the lateral
     * push direction (+1 right of travel), end -1..1 along the car
     * (positive toward the front), strength scales count/speed.
     * stationD seeds the road-projection grounding.
     */
    public void burst(double cx, double cy, double cz, double yaw, double side, double end,
                      double strength, float[] paintRgb, double stationD) {
        int count = Math.min(90, 24 + (int) (strength * 40));
        double fx = Math.sin(yaw), fz = -Math.cos(yaw);
        double rx = Math.cos(yaw), rz = Math.sin(yaw);
        for (int i = 0; i < count && particles.size() < CAP; i++) {
            Particle p = new Particle();
            double along = -end * 1.4 + (rnd.next() - .5) * 2.2;
            double lat = side * (.4 + rnd.next() * .7) + (rnd.next() - .5) * .6;
            p.px = cx + fx * along + rx * lat;
            p.pz = cz + fz * along + rz * lat;
            p.py = cy + rnd.next() * .8;
            double push = (1.2 + rnd.next() * 3.8) * (.5 + strength * .5);
            double alongV = (rnd.next() - .5) * 4 - end * 1.5;
            p.vx = rx * side * push + fx * alongV;
            p.vz = rz * side * push + fz * alongV;
            p.vy = .8 + rnd.next() * 3.4 * (.5 + strength * .4);
            double t = rnd.next();
            double shade = .7 + rnd.next() * .35;
            if (t < .55) {
                p.r = (float) (paintRgb[0] * shade);
                p.g = (float) (paintRgb[1] * shade);
                p.b = (float) (paintRgb[2] * shade);
                p.width = .02 + rnd.next() * .07;
            } else if (t < .8) {
                p.r = (float) (.55 * shade); p.g = (float) (.7 * shade); p.b = (float) (.8 * shade);
                p.width = .015 + rnd.next() * .04;
            } else {
                p.r = (float) (.07 * shade); p.g = (float) (.07 * shade); p.b = (float) (.08 * shade);
                p.width = .03 + rnd.next() * .08;
            }
            p.length = p.width * (1.5 + rnd.next() * 2);
            p.bend = .3 + rnd.next() * .7;
            p.drag = .35 + rnd.next() * .8;
            p.life = 2.5 + rnd.next() * 3.5;
            double ax, ay, az;
            do {
                ax = rnd.next() * 2 - 1; ay = rnd.next() * 2 - 1; az = rnd.next() * 2 - 1;
            } while (ax * ax + ay * ay + az * az < .1);
            double al = Math.sqrt(ax * ax + ay * ay + az * az);
            p.ax = ax / al; p.ay = ay / al; p.az = az / al;
            p.spin = (rnd.next() - .5) * 22;
            double half = (rnd.next() - .5) * Math.PI;
            double s = Math.sin(half);
            p.qx = p.ax * s; p.qy = p.ay * s; p.qz = p.az * s; p.qw = Math.cos(half);
            p.pd = stationD;
            particles.add(p);
        }
    }

    public void update(double dt) {
        if (dt <= 0) return;
        for (int i = particles.size() - 1; i >= 0; i--) {
            Particle p = particles.get(i);
            p.age += dt;
            if (p.age > p.life) {
                int last = particles.size() - 1;
                particles.set(i, particles.get(last));
                particles.remove(last);
                continue;
            }
            if (!p.settled) {
                double k = p.drag;
                double decay = Math.exp(-k * dt);
                double travel = (1 - decay) / k;
                p.px += p.vx * travel;
                p.pz += p.vz * travel;
                p.py += p.vy * travel - GRAVITY * (dt - travel) / k;
                p.vx *= decay;
                p.vz *= decay;
                p.vy = p.vy * decay - GRAVITY * travel;
                // Spin about the fixed axis (quaternion q <- q * dq).
                double ang = p.spin * dt;
                double s = Math.sin(ang * .5), cq = Math.cos(ang * .5);
                double dx = p.ax * s, dy = p.ay * s, dz = p.az * s, dw = cq;
                double nqx = p.qw * dx + p.qx * dw + p.qy * dz - p.qz * dy;
                double nqy = p.qw * dy - p.qx * dz + p.qy * dw + p.qz * dx;
                double nqz = p.qw * dz + p.qx * dy - p.qy * dx + p.qz * dw;
                double nqw = p.qw * dw - p.qx * dx - p.qy * dy - p.qz * dz;
                double nl = Math.sqrt(nqx * nqx + nqy * nqy + nqz * nqz + nqw * nqw);
                p.qx = nqx / nl; p.qy = nqy / nl; p.qz = nqz / nl; p.qw = nqw / nl;
                p.spin *= Math.exp(-1.2 * dt);
            }
            double[] gl = groundAt(p);
            double support = .0013 + .17 * p.width * p.bend;
            double gy = gl[0] + support;
            if (p.py < gy) {
                p.py = gy;
                if (p.vy < 0 && !p.settled) {
                    p.vy = -p.vy * .504;
                    p.vx *= .737;
                    p.vz *= .737;
                    p.spin *= .45;
                    p.bounces++;
                    if (p.bounces >= 3) p.age = Math.max(p.age, p.life * .865);
                    if (Math.abs(p.vy) < .25 && p.bounces >= 1) {
                        p.settled = true;
                        p.vy = 0;
                        p.vx = 0;
                        p.vz = 0;
                    }
                }
            }
            if (p.settled) p.py = gy;
        }
    }

    /** Returns {terrainY, stationD, lateral} by projecting onto the road. */
    private double[] groundAt(Particle p) {
        double d = Route.clamp(p.pd, 0, Route.LENGTH);
        double l = 0;
        for (int iter = 0; iter < 3; iter++) {
            double[] rp = Route.roadPoint(d, l, 0);
            double h = Route.heading(d);
            double fx = Math.sin(h), fz = -Math.cos(h);
            double rx = Math.cos(h), rz = Math.sin(h);
            double relx = p.px - rp[0], relz = p.pz - rp[2];
            d += relx * fx + relz * fz;
            l += relx * rx + relz * rz;
            d = Route.clamp(d, 0, Route.LENGTH);
        }
        p.pd = d;
        return new double[]{Route.terrainHeight(d, l), d, l};
    }

    public void draw(float[] vp, float[] eye, LightingSystem light) {
        if (!ready || mesh == null || particles.isEmpty()) return;
        int total = Math.min(CAP, particles.size());
        int n = 0;
        for (int i = 0; i < total; i++) {
            Particle p = particles.get(i);
            double reach = Math.max(p.width, p.length) + 1;
            if (!Frustum.visible(vp, p.px, p.py, p.pz, reach)) continue;
            float fade = p.settled ? 1f : (float) Math.max(.25, 1 - p.age / p.life * .6);
            float[] m = new float[16];
            double x = p.qx, y = p.qy, z = p.qz, w = p.qw;
            m[0] = (float) ((1 - 2 * (y * y + z * z)) * p.width);
            m[1] = (float) ((2 * (x * y + z * w)) * p.width);
            m[2] = (float) ((2 * (x * z - y * w)) * p.width);
            m[4] = (float) ((2 * (x * y - z * w)) * p.width * p.bend);
            m[5] = (float) ((1 - 2 * (x * x + z * z)) * p.width * p.bend);
            m[6] = (float) ((2 * (y * z + x * w)) * p.width * p.bend);
            m[8] = (float) ((2 * (x * z + y * w)) * p.length);
            m[9] = (float) ((2 * (y * z - x * w)) * p.length);
            m[10] = (float) ((1 - 2 * (x * x + y * y)) * p.length);
            m[12] = (float) p.px;
            m[13] = (float) p.py;
            m[14] = (float) p.pz;
            m[15] = 1;
            System.arraycopy(m, 0, stagingMat, n * 16, 16);
            stagingColor[n * 3] = p.r * fade;
            stagingColor[n * 3 + 1] = p.g * fade;
            stagingColor[n * 3 + 2] = p.b * fade;
            n++;
        }
        if (n <= 0) return;
        mesh.uploadInstances(stagingMat, n);
        mesh.uploadInstanceColors(stagingColor, n);
        program.use();
        program.setMatrix4("uMVP", vp);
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
        mesh.drawInstanced(n);
    }

    // ---------------------------------------------------------------- shaders

    private static final String VERT = """
            #version 300 es
            layout(location=0) in vec3 aPos;
            layout(location=1) in vec3 aNormal;
            layout(location=4) in mat4 iMatrix;
            layout(location=8) in vec3 aColor;
            uniform mat4 uMVP;
            out vec3 vP;
            out vec3 vN;
            out vec3 vC;
            void main(){
              vP=(iMatrix*vec4(aPos,1.)).xyz;
              vN=mat3(iMatrix)*aNormal;
              vC=aColor;
              gl_Position=uMVP*vec4(aPos,1.);
            }
            """;

    private static final String FRAG = """
            in vec3 vP;
            in vec3 vN;
            in vec3 vC;
            out vec4 fragColor;
            void main(){
              vec3 n=safeNorm(vN);
              vec3 V=safeNorm(uEye-vP);
              if(dot(n,V)<0.)n=-n;
              float sh=surfaceLight(vP,n);
              float ndl=sat(dot(n,uLightDir));
              vec3 col=vC*(ambientLight(n,vP)+uSunColor*(ndl+.08)*sh);
              col+=uSunColor*sh*pow(sat(dot(n,safeNorm(uLightDir+V))),48.)*.35;
              fragColor=vec4(aerial(col,vP),1.);
            }
            """;
}
