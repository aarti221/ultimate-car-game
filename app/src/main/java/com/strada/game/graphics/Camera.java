package com.strada.game.graphics;

import com.strada.game.vehicle.VehicleState;
import com.strada.game.world.Route;

/** Driving cameras, ported from the original renderer view table. */
public final class Camera {
    public static final float NEAR = .22f, FAR = 6600f;

    // z (behind), y (height), tilt (look-down radians), fov - original defaultViews.
    private static final double[][] VIEWS = {
        {5.39, 2.067, .147, 49.4},
        {7.8, 3.34, .204, 54},
        {-.68, 1.137, .039, 64},
        {-2.34, .76, .038, 65},
        {.18, 1.105, .054, 64},
        {7.5, 2.4, .12, 55}, // photo orbit (mode 5, computed procedurally below)
    };

    public static final int PHOTO_ORBIT = 5;

    private final float[] view = Mat4.identity();
    private final float[] projection = Mat4.identity();
    private final float[] viewProjection = Mat4.identity();
    private final float[] eye = new float[3];
    private final float[] target = new float[3];
    private final float[] up = {0, 1, 0};
    private final double[] scratch = new double[3];
    private float aspect = 16f / 9f;
    private boolean initialized;
    private int mode = 0;
    private double orbitAngle;

    public Camera() { setAspect(aspect); }

    public int mode() { return mode; }
    public void setMode(int mode) {
        this.mode = ((mode % VIEWS.length) + VIEWS.length) % VIEWS.length;
        setAspect(aspect);
    }
    public void cycle() { setMode(mode + 1); }

    public void setAspect(float aspect) {
        if (aspect <= 0) return;
        this.aspect = aspect;
        Mat4.perspective(projection, (float) Math.toRadians(VIEWS[mode][3]), aspect, NEAR, FAR);
    }

    /** Follows the vehicle, smoothing the eye to avoid jitter. */
    public void update(VehicleState s, double dt) {
        double[] v = VIEWS[mode];
        double a = Route.heading(s.d) + s.yaw;
        double speed = Math.abs(s.vel);
        double back = v[0] + speed * .012;
        double height = v[1];
        Route.roadPoint(s.d, s.l, 0, scratch);
        float px = (float) scratch[0], py = (float) scratch[1], pz = (float) scratch[2];
        // Free-drive impact cutaway (incident.js + orbit.js placement).
        if (s.wrecked && s.incident instanceof com.strada.game.engine.Incident.Capture) {
            com.strada.game.engine.Incident.Capture cap =
                    com.strada.game.engine.Incident.impactView(
                            (com.strada.game.engine.Incident.Capture) s.incident, s.wreckTime, false, false);
            double az = cap.azimuth;
            double cross = Math.sin(az);
            double reach = cap.radius * Math.cos(cap.pitch);
            double available = Math.max(.182, 4.023 + s.l * Math.signum(cross));
            double length = Math.min(reach, available / Math.max(.001, Math.abs(cross)));
            double lift = cap.radius * Math.sin(cap.pitch);
            double above = Math.sqrt(Math.max(0, 3.8 * 3.8 - length * length));
            double station = s.d - length * Math.cos(az);
            double offset = s.l - length * cross;
            double roof = Route.ranges(station, Route.TUNNELS, 14) != null ? 4.69 : 9.25;
            double camHeight = .61 + Math.max(lift, above);
            Route.roadPoint(station, offset, Math.min(roof, camHeight), scratch);
            eye[0] = (float) scratch[0];
            eye[1] = (float) scratch[1];
            eye[2] = (float) scratch[2];
            target[0] = px;
            target[1] = py + (float) cap.height;
            target[2] = pz;
            double dx = eye[0] - target[0], dy = eye[1] - target[1], dz = eye[2] - target[2];
            double dist = Math.sqrt(dx * dx + dy * dy + dz * dz);
            double scale = cap.radius / Math.max(dist, 2.71);
            double vertical = Route.clamp(1.42 / aspect, 1, 2.4);
            double fov = Route.clamp(2 * Math.atan(Math.tan(Math.toRadians(cap.fov) / 2) * scale * vertical) * 180 / Math.PI, 17, 94);
            Mat4.perspective(projection, (float) Math.toRadians(fov), aspect, NEAR, FAR);
            initialized = true;
            Mat4.lookAt(view, eye, target, up);
            Mat4.multiply(viewProjection, projection, view);
            return;
        }
        setAspect(aspect);
        if (mode == PHOTO_ORBIT) {
            orbitAngle += dt * .3;
            double r = 7.5 + Math.sin(orbitAngle * .37) * 1.5;
            double fx2 = Math.sin(a), fz2 = -Math.cos(a);
            double rx2 = Math.cos(a), rz2 = Math.sin(a);
            double ox = fx2 * Math.cos(orbitAngle) + rx2 * Math.sin(orbitAngle);
            double oz = fz2 * Math.cos(orbitAngle) + rz2 * Math.sin(orbitAngle);
            eye[0] = (float) (px + ox * r);
            eye[1] = (float) (py + 2.2 + Math.sin(orbitAngle * .7) * .8);
            eye[2] = (float) (pz + oz * r);
            target[0] = px;
            target[1] = py + 1f;
            target[2] = pz;
            initialized = true;
            Mat4.lookAt(view, eye, target, up);
            Mat4.multiply(viewProjection, projection, view);
            return;
        }
        float fx = (float) Math.sin(a), fz = (float) -Math.cos(a);
        float ex = px - fx * (float) back;
        float ey = py + (float) height;
        float ez = pz - fz * (float) back;
        float look = 12f;
        float tx = ex + fx * look;
        float ty = ey - (float) (Math.tan(v[2]) * look);
        float tz = ez + fz * look;
        if (!initialized) {
            initialized = true;
            eye[0] = ex; eye[1] = ey; eye[2] = ez;
            target[0] = tx; target[1] = ty; target[2] = tz;
        } else {
            double k = 1 - Math.exp(-dt * (mode >= 2 ? 20 : 7));
            eye[0] += (float) ((ex - eye[0]) * k);
            eye[1] += (float) ((ey - eye[1]) * k);
            eye[2] += (float) ((ez - eye[2]) * k);
            target[0] += (float) ((tx - target[0]) * k);
            target[1] += (float) ((ty - target[1]) * k);
            target[2] += (float) ((tz - target[2]) * k);
        }
        Mat4.lookAt(view, eye, target, up);
        Mat4.multiply(viewProjection, projection, view);
    }

    public float[] view() { return view; }
    public float[] projection() { return projection; }
    public float[] viewProjection() { return viewProjection; }
    public float[] eye() { return eye; }
    public float aspect() { return aspect; }
}
