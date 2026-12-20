package com.strada.game.world;

import android.opengl.GLES30;
import android.util.Log;

import com.strada.game.graphics.Frustum;
import com.strada.game.graphics.LightingSystem;
import com.strada.game.graphics.Mat4;
import com.strada.game.graphics.Mesh;
import com.strada.game.graphics.ShaderCommon;
import com.strada.game.graphics.ShaderProgram;

import java.nio.ByteBuffer;
import java.util.Arrays;

/**
 * Airborne leaves, resting verge litter and wake flutter
 * (leaves.js + leaf-drift.js + leaf-blade.js): one instanced cutout draw
 * (capacity 860) fed by rolling 8 m cells — airborne leaves cycle down
 * through the canopy column near the camera, litter rests combed along
 * the kerbs, and leaves in the car's path lift on a station-timed
 * flutter to a new rest pose.
 *
 * <p>Ported: blade geometry/cuticle texture (LeafBladeData), air and
 * litter pool generation with the original seeded streams, restPose
 * road-strip fitting, lift timing, the camera-anchored update, and the
 * lamina fragment (translucency, wet gleam, settled contact shade).
 * Simplified: the settled contact lamp pools use scalar lamps/brake
 * uniforms instead of the shared lampOutput array; dusk/rain come from
 * the port's approximations.
 */
public final class LeavesSystem {
    private static final String TAG = "StradaLeaves";
    private static final int N_AIR = 16, N_LITTER = 11;
    private static final int AIR_LIMIT = 7, LITTER_LIMIT = 68;
    private static final int CAPACITY = N_AIR * AIR_LIMIT + N_LITTER * LITTER_LIMIT;
    private static final double STRIDE = 8;

    private static final float[][] COLORS = {
            {0xa6 / 255f, 0x60 / 255f, 0x38 / 255f}, {0x89 / 255f, 0x60 / 255f, 0x3b / 255f},
            {0xb5 / 255f, 0x80 / 255f, 0x43 / 255f}, {0x95 / 255f, 0x80 / 255f, 0x47 / 255f},
            {0x90 / 255f, 0x49 / 255f, 0x33 / 255f}, {0x77 / 255f, 0x63 / 255f, 0x3f / 255f},
            {0xb3 / 255f, 0x88 / 255f, 0x47 / 255f}, {0x82 / 255f, 0x61 / 255f, 0x2e / 255f},
            {0x78 / 255f, 0x74 / 255f, 0x39 / 255f}};

    private Mesh mesh;
    private ShaderProgram program;
    private int cuticleTex;
    private boolean ready;

    /** Shadow camera set by WorldManager each frame, like VillageSystem. */
    public float[] shadowVP;
    public boolean shadowEnabled;

    private final float[] stagingMat = new float[CAPACITY * 16];
    private final float[] stagingPigment = new float[CAPACITY * 4];
    private int instCount;
    private float[] cullVp;

    private static final class Stream {
        int seed;
        double next() {
            seed = seed + 0x6d2b79f5;
            int t = seed;
            t = (t ^ (t >>> 15)) * (1 | t);
            t = (t ^ (t >>> 7)) * (61 | t) ^ t;
            return ((long) (t ^ (t >>> 14)) & 0xffffffffL) / 4294967296.0;
        }
    }

    private static final class AirItem {
        double d, l, h, rate, start, size, p, swirl, shade;
        int kind, tone;
    }

    private static final class LitterItem {
        double d, l, size, shade, p, curl, release, energy, skew;
        double start = Double.POSITIVE_INFINITY, duration, height, d0, l0, turn;
        int kind, tone;
        final float[] matrix = new float[16];
    }

    private static final class AirPool {
        int id; boolean filled; int count;
        final AirItem[] items = new AirItem[AIR_LIMIT];
        AirPool() { for (int i = 0; i < AIR_LIMIT; i++) items[i] = new AirItem(); }
    }

    private static final class LitterPool {
        int id; boolean filled; int count;
        final LitterItem[] items = new LitterItem[LITTER_LIMIT];
        LitterPool() { for (int i = 0; i < LITTER_LIMIT; i++) items[i] = new LitterItem(); }
    }

    private final AirPool[] airPools = new AirPool[N_AIR];
    private final LitterPool[] litterPools = new LitterPool[N_LITTER];
    private final Stream stream = new Stream();
    private double last = Double.NaN, time = Double.NaN, lateral;

    public LeavesSystem() {
        for (int i = 0; i < N_AIR; i++) airPools[i] = new AirPool();
        for (int i = 0; i < N_LITTER; i++) litterPools[i] = new LitterPool();
        reset();
    }

    // ------------------------------------------------------------------ init

    public void init() {
        dispose();
        try {
            LeafBladeData.Blade blade = LeafBladeData.foldedBlade();
            int n = blade.positions.length / 3;
            float[] v = new float[n * 8];
            for (int i = 0; i < n; i++) {
                v[i * 8] = blade.positions[i * 3];
                v[i * 8 + 1] = blade.positions[i * 3 + 1];
                v[i * 8 + 2] = blade.positions[i * 3 + 2];
                v[i * 8 + 3] = blade.normals[i * 3];
                v[i * 8 + 4] = blade.normals[i * 3 + 1];
                v[i * 8 + 5] = blade.normals[i * 3 + 2];
                v[i * 8 + 6] = blade.uv[i * 2];
                v[i * 8 + 7] = blade.uv[i * 2 + 1];
            }
            mesh = new Mesh(v, blade.indices, new int[]{0, 1, 2}, new int[]{3, 3, 2});
            mesh.attachInstances(CAPACITY, 4);
            mesh.attachInstanceVec4(CAPACITY, 3);
            cuticleTex = uploadCuticle(LeafBladeData.cuticleRgba());
            program = new ShaderProgram(VERT, ShaderCommon.HEAD + FRAG);
            ready = true;
        } catch (RuntimeException e) {
            Log.e(TAG, "Leaf survey unavailable", e);
            ready = false;
        }
    }

    private static int uploadCuticle(byte[] rgba) {
        int[] ids = new int[1];
        GLES30.glGenTextures(1, ids, 0);
        GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, ids[0]);
        GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_MIN_FILTER, GLES30.GL_LINEAR_MIPMAP_LINEAR);
        GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_MAG_FILTER, GLES30.GL_LINEAR);
        GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_WRAP_S, GLES30.GL_REPEAT);
        GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_WRAP_T, GLES30.GL_REPEAT);
        GLES30.glTexImage2D(GLES30.GL_TEXTURE_2D, 0, GLES30.GL_RGBA8, 256, 256, 0,
                GLES30.GL_RGBA, GLES30.GL_UNSIGNED_BYTE, ByteBuffer.wrap(rgba));
        GLES30.glGenerateMipmap(GLES30.GL_TEXTURE_2D);
        GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, 0);
        return ids[0];
    }

    public void dispose() {
        if (mesh != null) mesh.dispose();
        mesh = null;
        try {
            if (program != null) program.dispose();
        } catch (RuntimeException ignored) { }
        program = null;
        if (cuticleTex != 0) GLES30.glDeleteTextures(1, new int[]{cuticleTex}, 0);
        cuticleTex = 0;
        ready = false;
    }

    // ------------------------------------------------------------------ draw

    public void draw(float[] vp, float[] eye, float[] playerPos, float[] playerDir,
                     LightingSystem light, double time, double d, double lat, double vel,
                     double wetCar, double rain, boolean wrecked,
                     float brake, float lamps, float dusk, float damp) {
        if (!ready || mesh == null) return;
        update(time, d, lat, vel, wetCar, rain, wrecked, eye, vp);
        if (instCount <= 0) return;
        mesh.uploadInstances(stagingMat, instCount);
        mesh.uploadInstanceVec4(stagingPigment, instCount);
        program.use();
        program.setMatrix4("uMVP", vp);
        program.setFloat("uDamp", damp);
        program.setFloat("uBrakePower", brake);
        program.setFloat("uLampsOn", lamps);
        program.setVec3("uPlayerPos", playerPos[0], playerPos[1], playerPos[2]);
        program.setVec3("uPlayerDir", playerDir[0], playerDir[1], playerDir[2]);
        program.setVec3("uLightDir", light.sunDir[0], light.sunDir[1], light.sunDir[2]);
        program.setVec3("uSunColor", light.sunColor[0], light.sunColor[1], light.sunColor[2]);
        program.setVec3("uAmbient", light.ambient[0], light.ambient[1], light.ambient[2]);
        program.setVec3("uFogColor", light.fogColor[0], light.fogColor[1], light.fogColor[2]);
        program.setVec3("uEye", eye[0], eye[1], eye[2]);
        program.setFloat("uFogStart", light.fogStart);
        program.setFloat("uFogEnd", light.fogEnd);
        program.setFloat("uDusk", dusk);
        program.setFloat("uRain", (float) rain);
        if (shadowVP != null) {
            program.setMatrix4("uLightVP", shadowVP);
            program.setInt("uShadowMap", 2);
            program.setFloat("uShadowEnabled", shadowEnabled ? 1f : 0f);
        } else {
            program.setFloat("uShadowEnabled", 0f);
        }
        program.setInt("uCuticle", 0);
        GLES30.glActiveTexture(GLES30.GL_TEXTURE0);
        GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, cuticleTex);
        mesh.drawInstanced(instCount);
        GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, 0);
    }

    // ---------------------------------------------------------------- update

    private void reset() {
        last = Double.NaN;
        time = Double.NaN;
        lateral = 0;
        for (LitterPool p : litterPools) p.filled = false;
    }

    private void update(double t, double d, double lat, double vel, double wetCar,
                        double rain, boolean wrecked, float[] cam, float[] vp) {
        cullVp = vp;
        if (t < time || Math.abs(last - d) > 13) reset();
        instCount = 0;
        double station = d;
        double[] anchor = new double[3];
        for (int i = 0; i < 2; i++) {
            Route.roadPoint(station, 0, 0, anchor);
            double a = Route.heading(station);
            double along = (cam[0] - anchor[0]) * Math.sin(a) - (cam[2] - anchor[2]) * Math.cos(a);
            station += along;
            if (Math.abs(along) < 8) break;
        }
        double dry = 1 - Route.smooth(.16, .88, rain);
        if (dry > .01) {
            double base = Math.min(station, d);
            int cell = (int) Math.floor(base / STRIDE);
            for (int j = cell - 3; j <= cell + 12; j++) {
                AirPool list = airPools[j & (N_AIR - 1)];
                if (!list.filled || list.id != j) fillAir(list, j);
                for (int i = 0; i < list.count; i++) {
                    AirItem q = list.items[i];
                    double z = q.d - base;
                    double att = dry * Route.smooth(-19, -8, z) * (1 - Route.smooth(62, 95, z));
                    if (att > .05) fall(q, t, att, cam);
                }
            }
        }
        double strength = d > last && t > time && !wrecked
                ? Route.smooth(8, 31, vel) * (1 - .59 * wetCar) * (1 - Route.smooth(.075, .43, rain)) : 0;
        int cell = (int) Math.floor(station / STRIDE);
        for (int j = cell - 5; j <= cell + 5; j++) {
            LitterPool list = litterPools[((j % N_LITTER) + N_LITTER) % N_LITTER];
            if (!list.filled || list.id != j) fillLitter(list, j);
            for (int i = 0; i < list.count; i++) {
                LitterItem q = list.items[i];
                if (strength > 0 && q.start == Double.POSITIVE_INFINITY
                        && q.d > last + 2.18 && q.d <= d + 2.18) {
                    lift(q, t, d, lat, strength);
                }
                float[] e = q.matrix;
                double dx = e[12] - cam[0], dy = e[13] - cam[1], dz = e[14] - cam[2];
                double range = dx * dx + dy * dy + dz * dz;
                if (range >= 729) continue;
                double scale = 1 - Route.smooth(256, 729, range);
                if (scale < .077) continue;
                if (t - q.start >= 0 && t - q.start < q.duration) {
                    flutter(q, (t - q.start) / q.duration, scale);
                } else if (scale >= 1) {
                    place(q, q.matrix, 1);
                } else {
                    float[] m = q.matrix.clone();
                    for (int k2 = 0; k2 < 12; k2++) m[k2] *= (float) scale;
                    place(q, m, 1);
                }
            }
        }
        last = d;
        lateral = lat;
        time = t;
    }

    private void place(AirItem q, float[] m, double rest) {
        if (instCount >= CAPACITY) return;
        if (cullVp != null && !Frustum.visible(cullVp, m[12], m[13], m[14], 1.5)) return;
        float[] c = COLORS[q.tone];
        System.arraycopy(m, 0, stagingMat, instCount * 16, 16);
        int o = instCount * 4;
        stagingPigment[o] = (float) (c[0] * q.shade);
        stagingPigment[o + 1] = (float) (c[1] * q.shade);
        stagingPigment[o + 2] = (float) (c[2] * q.shade);
        stagingPigment[o + 3] = (float) (q.kind + .5 * rest);
        instCount++;
    }

    private void place(LitterItem q, float[] m, double rest) {
        if (instCount >= CAPACITY) return;
        if (cullVp != null && !Frustum.visible(cullVp, m[12], m[13], m[14], 1.5)) return;
        float[] c = COLORS[q.tone];
        System.arraycopy(m, 0, stagingMat, instCount * 16, 16);
        int o = instCount * 4;
        stagingPigment[o] = (float) (c[0] * q.shade);
        stagingPigment[o + 1] = (float) (c[1] * q.shade);
        stagingPigment[o + 2] = (float) (c[2] * q.shade);
        stagingPigment[o + 3] = (float) (q.kind + .5 * rest);
        instCount++;
    }

    private void fall(AirItem q, double t, double strength, float[] cam) {
        double cycle = t * q.rate + q.start;
        double life = cycle - Math.floor(cycle);
        double a = q.p + t * q.swirl;
        double flutter = Math.sin(a) * .394 + .28 * Math.cos(a * .535);
        double b = q.p + t * 1.72;
        double h = q.h * (1 - life) + .17 * flutter;
        double l = q.l + 1.14 * Math.cos(b) + flutter * .527;
        double d = q.d + .737 * Math.sin(b) + .633 * Math.cos(a * .571);
        double[] p = Route.roadPoint(d, l, h - .00117 * l * l);
        double cam2 = (p[0] - cam[0]) * (p[0] - cam[0]) + (p[1] - cam[1]) * (p[1] - cam[1])
                + (p[2] - cam[2]) * (p[2] - cam[2]);
        double size = strength * q.size * Route.smooth(0, .15, life)
                * Route.smooth(.08, .526, h) * Route.smooth(1.69, 5.64, cam2);
        if (size < .007) return;
        float[] m = Mat4.identity();
        Mat4.rotateX(m, (float) flutter);
        Mat4.rotateY(m, (float) (2.4 * b));
        Mat4.rotateZ(m, (float) (1.43 * Math.sin(a * .69)));
        Mat4.scale(m, (float) (size * LeafBladeData.BLADE_WIDTHS[q.kind]), (float) size, (float) size);
        m[12] = (float) p[0]; m[13] = (float) p[1]; m[14] = (float) p[2];
        place(q, m, 0);
    }

    private void flutter(LitterItem q, double phase, double scaleMul) {
        double f = phase * (2 - phase);
        double lifted = 4 * phase * (1 - phase);
        double d = q.d0 + (q.d - q.d0) * f;
        double l = q.l0 + (q.l - q.l0) * f;
        double h = q.height * lifted * (.908 + .092 * Math.sin(phase * 13.8 + q.turn));
        double[] p = Route.roadPoint(d, l, h - .00117 * l * l + .002);
        double yaw = q.p - (1 - f) * q.turn;
        double spread = Route.smooth(.001, .069, h);
        float[] slope = Mat4.identity();
        Mat4.rotateY(slope, (float) -Route.heading(d));
        Mat4.rotateX(slope, (float) Math.atan(Route.grade(d)));
        Mat4.rotateZ(slope, (float) Math.atan(Route.bank(d) - .00234 * l));
        float[] spin = Mat4.identity();
        Mat4.rotateY(spin, (float) yaw);
        Mat4.rotateX(spin, (float) (1.15 * Math.sin(phase * 13.8) * spread));
        Mat4.rotateZ(spin, (float) (spread * Math.cos(phase * 9.67)));
        float[] m = Mat4.identity();
        Mat4.multiply(m, slope, spin);
        double size = scaleMul * q.size;
        Mat4.scale(m, (float) (size * LeafBladeData.BLADE_WIDTHS[q.kind]),
                (float) (size * (q.curl + (1 - q.curl) * spread)), (float) size);
        m[12] = (float) p[0]; m[13] = (float) p[1]; m[14] = (float) p[2];
        place(q, m, 1 - spread);
    }

    // ------------------------------------------------------------- leaf-drift

    private static double density(double d) {
        if (d > 15900 && d < 18600 || Route.ranges(d, Route.TUNNELS, 16) != null
                || Route.ranges(d, Route.BRIDGES, 24) != null
                || Route.ranges(d, Route.TOWNS, 6) != null) return 0;
        return Math.max(Route.blend(d, Route.FORESTS, 47), d < 115 ? .57 : .04);
    }

    private void fillAir(AirPool cell, int i) {
        cell.id = i;
        cell.filled = true;
        cell.count = 0;
        stream.seed = 0x73c1 ^ (i * 38873);
        for (int k = 0; k < AIR_LIMIT; k++) {
            double d = (i + stream.next()) * STRIDE;
            if (stream.next() >= density(d) * .838) continue;
            AirItem q = cell.items[cell.count++];
            q.d = d;
            q.l = (stream.next() - .5) * 8.6;
            q.h = 7.06 + stream.next() * 5.13;
            q.rate = (.751 + stream.next() * .676) / q.h;
            q.start = stream.next();
            q.size = .067 + stream.next() * .079;
            q.p = stream.next() * Route.TAU;
            q.swirl = 4.96 + stream.next() * 3.21;
            q.kind = ((int) (q.p * 4)) & 3;
            q.tone = (int) (stream.next() * 9);
            q.shade = .94 + .085 * q.start;
        }
    }

    private void fillLitter(LitterPool cell, int i) {
        cell.id = i;
        cell.filled = true;
        cell.count = 0;
        double[] sizeBySpecies = {1.14, 1.086, .976, 1.14};
        for (int side = -1; side <= 1; side += 2) {
            stream.seed = (i * 29761) ^ (side * 13673) ^ 0x456ba;
            double d0 = (i + .18 + .64 * stream.next()) * STRIDE;
            double woods = density(d0);
            if (woods == 0 || stream.next() >= Math.pow(woods, .69)) continue;
            int species = (int) (stream.next() * 4);
            boolean outer = stream.next() < .39;
            double x0 = outer ? 4.183 + stream.next() * .135 : 3.156 + stream.next() * .49;
            double radius = .49 + 1.53 * stream.next();
            double reach = .65 + 2.32 * stream.next();
            int direction = stream.next() < .5 ? -1 : 1;
            int count = (int) Math.floor((17 + 18 * stream.next()) * (.62 + .38 * woods));
            double spin = stream.next() * Route.TAU;
            int hue = (int) (stream.next() * 9);
            for (int n = 0; n < count && cell.count < LITTER_LIMIT; n++) {
                double along = stream.next() + stream.next() - 1;
                double across = stream.next() + stream.next() - 1;
                double tail = n > count * .625 ? Math.pow(stream.next(), 1.5) : 0;
                boolean fan = outer && n < count * .217;
                double drift = fan ? .586 + .34 * radius + .491 * direction
                        : direction * tail * (1.9 + radius * .42);
                double depth = fan ? reach - .15 + .27 * along : reach * tail;
                double width = fan ? .516 : outer ? .24 : .42;
                double d = d0 + along * radius + drift;
                double l = side * (x0 + across * width + .107 * Math.sin(along * 4) - depth);
                if (!clearPaint(l) || timedStripe(d) || density(d) == 0 || hardware(d, l)) continue;
                LitterItem q = cell.items[cell.count++];
                q.d = d;
                q.l = l;
                q.p = spin + (stream.next() - .5) * (fan ? 2.16 : 4.7) + tail * .56;
                q.kind = stream.next() > .71 ? (int) (stream.next() * 4) : species;
                q.size = (.067 + .096 * stream.next()) * sizeBySpecies[q.kind];
                q.tone = stream.next() < .42 ? hue : (int) (stream.next() * 9);
                q.shade = .778 + stream.next() * .318;
                q.curl = .235 + stream.next() * .426;
                q.release = stream.next();
                q.energy = stream.next();
                q.skew = stream.next() - .5;
                q.start = Double.POSITIVE_INFINITY;
                restPose(q);
            }
        }
    }

    private static boolean clearPaint(double l) {
        double x = Math.abs(l);
        return x >= .28 && x < 3.765 || x >= 4.105 && x <= 4.409;
    }

    private static boolean hardware(double d, double l) {
        if (Math.abs(l) < 4) return false;
        double mark = Math.round(d), gap = Math.abs(d - mark);
        return l > 4 && gap < .432 && com.strada.game.physics.RoadDetail.drainAt(mark)
                || Math.abs(l) < 4.248 && gap < .193 && com.strada.game.physics.RoadDetail.studAt(mark);
    }

    private static boolean timedStripe(double d) {
        return Math.abs(d - Math.round(d / 4000) * 4000) < .685;
    }

    private static final double[] LANES = {-4.585, -3.96, -2.36, 0, 2.36, 3.96, 4.585};

    private static void restPose(LitterItem q) {
        int j = 0;
        while (j < LANES.length - 2 && q.l > LANES[j + 1]) j++;
        double a = LANES[j], b = LANES[j + 1], dd = 2 * Math.floor(q.d * .5);
        double u = (q.l - a) / (b - a), v = (q.d - dd) * .5;
        double[] origin = new double[3], lateralV = new double[3], forwardV = new double[3];
        if (u + v <= 1) {
            Route.roadPoint(dd, a, -.00117 * a * a, origin);
            double[] tmp = Route.roadPoint(dd, b, -.00117 * b * b);
            for (int i = 0; i < 3; i++) lateralV[i] = tmp[i] - origin[i];
            tmp = Route.roadPoint(dd + 2, a, -.00117 * a * a);
            for (int i = 0; i < 3; i++) forwardV[i] = tmp[i] - origin[i];
            for (int i = 0; i < 3; i++) origin[i] += lateralV[i] * u + forwardV[i] * v;
        } else {
            Route.roadPoint(dd + 2, b, -.00117 * b * b, origin);
            double[] tmp = Route.roadPoint(dd + 2, a, -.00117 * a * a);
            for (int i = 0; i < 3; i++) lateralV[i] = origin[i] - tmp[i];
            tmp = Route.roadPoint(dd, b, -.00117 * b * b);
            for (int i = 0; i < 3; i++) forwardV[i] = origin[i] - tmp[i];
            for (int i = 0; i < 3; i++) origin[i] += lateralV[i] * (u - 1) + forwardV[i] * (v - 1);
        }
        normalize(lateralV);
        double[] up = cross(lateralV, forwardV);
        normalize(up);
        double[] fwd = cross(up, lateralV);
        double width = LeafBladeData.BLADE_WIDTHS[q.kind];
        double a0 = Math.cos(q.p) * q.size, b0 = Math.sin(q.p) * q.size;
        float[] e = q.matrix;
        Arrays.fill(e, 0f);
        e[15] = 1;
        for (int i = 0; i < 3; i++) {
            e[i] = (float) ((lateralV[i] * a0 + fwd[i] * b0) * width);
            e[i + 4] = (float) (up[i] * q.size * q.curl);
            e[i + 8] = (float) (lateralV[i] * b0 - fwd[i] * a0);
            e[i + 12] = (float) (origin[i] + up[i] * (.0017 + .0014 * q.energy));
        }
    }

    private static double[] cross(double[] a, double[] b) {
        return new double[]{a[1] * b[2] - a[2] * b[1], a[2] * b[0] - a[0] * b[2], a[0] * b[1] - a[1] * b[0]};
    }

    private static void normalize(double[] v) {
        double len = Math.sqrt(v[0] * v[0] + v[1] * v[1] + v[2] * v[2]);
        if (len > 1e-12) { v[0] /= len; v[1] /= len; v[2] /= len; }
    }

    private void lift(LitterItem q, double tNow, double dNow, double lNow, double strength) {
        double denom = dNow - last;
        double t = denom != 0 ? (q.d - 2.18 - last) / denom : 0;
        double x = q.l - (lateral + (lNow - lateral) * t);
        double force = strength * (1 - Route.smooth(.71, 3.03, Math.abs(x)));
        if (force < .09 || q.release >= force * .695) return;
        double speed = Math.sqrt(force);
        double dd = q.d + speed * (.58 + 1.76 * q.energy);
        double target = q.l + speed * ((x < 0 ? -.44 : .44) + q.skew * .75);
        double l = clearPaint(target) ? target : q.l;
        if (timedStripe(dd) || density(dd) == 0 || hardware(dd, l)) return;
        q.start = time + (tNow - time) * t;
        q.duration = (.36 + .513 * q.energy) * speed;
        q.height = (.12 + .54 * q.energy) * force;
        q.turn = (x < 0 ? -1 : 1) * (2.64 + q.energy * 6.5);
        q.p += q.turn;
        q.d0 = q.d;
        q.l0 = q.l;
        q.d = dd;
        q.l = l;
        restPose(q);
    }

    // ---------------------------------------------------------------- shaders

    private static final String VERT = """
            #version 300 es
            layout(location=0) in vec3 aPos;
            layout(location=1) in vec3 aNormal;
            layout(location=2) in vec2 aUv;
            layout(location=3) in vec4 aPigment;
            layout(location=4) in mat4 iMatrix;
            uniform mat4 uMVP;
            uniform float uDamp;
            out vec3 vP;
            out vec3 vC;
            out vec3 vN;
            out vec3 vBlade;
            void main(){
              float kind=floor(aPigment.w);
              float still=2.*(aPigment.w-kind);
              vBlade=vec3(.5*(aUv+vec2(mod(kind,2.),floor(.5*kind))),still);
              vC=aPigment.rgb;
              vec3 local=aPos;
              float flatten=1.-.42*still*uDamp;
              local.y*=flatten;
              vP=(iMatrix*vec4(local,1.)).xyz;
              vec3 a=iMatrix[0].xyz,b=iMatrix[1].xyz*flatten,c=iMatrix[2].xyz;
              vN=normalize(cross(b,c)*aNormal.x+cross(c,a)*aNormal.y+cross(a,b)*aNormal.z);
              gl_Position=uMVP*vec4(vP,1.);
            }
            """;

    private static final String FRAG = """
            uniform sampler2D uCuticle;
            uniform vec3 uPlayerPos,uPlayerDir;
            uniform float uBrakePower,uLampsOn,uDamp;
            in vec3 vP;
            in vec3 vC;
            in vec3 vN;
            in vec3 vBlade;
            out vec4 fragColor;
            float sq(float x){return x*x;}
            void main(){
              vec2 dx=dFdx(vBlade.xy)*256.,dy=dFdy(vBlade.xy)*256.;
              float area=abs(dx.x*dy.y-dx.y*dy.x);
              vec4 leaf=textureLod(uCuticle,vBlade.xy,min(3.21,.5*log2(max(1.,.61*area))));
              if(leaf.a<.424)discard;
              vec3 n=normalize(vN)*(gl_FrontFacing?1.:-1.);
              vec3 eye=safeNorm(uEye-vP);
              float key=surfaceLight(vP,vec3(0.,1.,0.));
              float settled=vBlade.z;
              float wet=uDamp*mix(.36,1.,settled);
              float back=max(0.,dot(-n,uLightDir))*(1.-settled);
              float leafLight=.29+.55*max(0.,dot(n,uLightDir));
              float ambient=mix(.89,1.017,settled)*(.91+.14*n.y);
              vec3 transmitted=vec3(.468,.58,.673)*back*(1.-.874*leaf.g);
              vec3 direct=uSunColor*(vec3(leafLight)+transmitted)*key;
              direct.r*=1.-.106*uDusk*back;
              float fold=2.*fract(vBlade.x*2.)-1.;
              vec3 vein=vec3(.189,.172,.095)*leaf.g*(1.-1.14*back);
              vec3 lamina=vC*(.49+.93*leaf.r)*(.997-.069*abs(fold)+.038*fold)+vein;
              lamina*=vec3(1.,.818+.33*leaf.r,.872+.226*leaf.r);
              lamina*=1.-.106*wet;
              vec3 c=lamina*(uAmbient*ambient+direct);
              float bead=smoothstep(.33,.9,leaf.b);
              float fres=sq(1.-sat(dot(n,eye)));
              float gleam=pow(sat(dot(n,safeNorm(eye+uLightDir))),51.);
              c+=wet*(uAmbient*(.022+.077*fres+.118*bead)+uSunColor*key*(.091*gleam+.14*bead));
              vec2 delta=vP.xz-uPlayerPos.xz;
              if(settled>.01&&dot(delta,delta)<256.){
                vec2 side=vec2(-uPlayerDir.z,uPlayerDir.x);
                vec2 q=vec2(dot(delta,side),dot(delta,uPlayerDir.xz));
                vec2 edge=max(abs(q)-vec2(.17,1.21),vec2(0.));
                float contact=1.-smoothstep(.54,1.31,length(edge));
                vec2 projected=abs(q+1.66*vec2(dot(uLightDir.xz,side),dot(uLightDir.xz,uPlayerDir.xz)));
                float body=(1.-smoothstep(.73,1.28,projected.x))*(1.-smoothstep(1.37,2.38,projected.y));
                float r=sq(abs(q.x)-.724);
                float rear=exp(-abs(q.y+2.25)*1.46-r*4.)*(.187+.591*uBrakePower);
                float head=smoothstep(1.1,3.8,q.y)*(1.-smoothstep(6.,16.,q.y))*exp(-r/(.27+sq(q.y)*.037))*(.088+.56*uLampsOn);
                c+=settled*lamina*(vec3(.94,.081,.033)*rear+vec3(1.,.94,.79)*head);
                c*=mix(1.,(1.-.927*contact)*(1.-.488*body*(1.-uRain)),settled);
              }
              fragColor=vec4(aerial(c,vP),settled>.998?1.:.62);
            }
            """;
}
