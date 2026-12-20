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
    // Glance state (glance.js Glance class).
    private double glanceAngle, glanceRequested, pendingLook;
    private boolean glanceRear, glanceEnabled, pendingBack;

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

    /** Feeds the glance axis/rear button (called by the renderer each frame). */
    public void setGlanceInput(double look, boolean back) {
        pendingLook = look;
        pendingBack = back;
    }

    public boolean glanceEnabled() { return glanceEnabled; }

    /** Glance.update port: eased look angle with rear-view snapping. */
    private void updateGlance(double dt) {
        double was = glanceAngle;
        boolean lastRear = glanceRear;
        glanceRear = pendingBack;
        double requested = Route.clamp(pendingLook, -1, 1) * 1.235;
        if (glanceRear) requested = (was < 0 ? -1 : 1) * Math.PI - .51 * Route.clamp(pendingLook, -1, 1);
        boolean cut = lastRear != glanceRear;
        double clampedDt = Route.clamp(dt, 0, .081);
        glanceAngle = cut ? requested
                : Route.mix(was, requested, 1 - Math.exp(-(requested == 0 ? 14.84 : 11.77) * clampedDt));
        if (Math.abs(glanceAngle - requested) < .0025) glanceAngle = requested;
        glanceEnabled = glanceAngle != 0;
        glanceRequested = requested;
    }

    /** Rolls the up vector about the view forward axis by {@code angle}. */
    private float[] rolledUp(float[] fwd, double angle) {
        float fx = fwd[0], fy = fwd[1], fz = fwd[2];
        double dot = fy; // up0=(0,1,0)
        float ux = -(float) (fx * dot), uy = (float) (1 - fy * dot), uz = -(float) (fz * dot);
        double len = Math.sqrt(ux * ux + uy * uy + uz * uz);
        if (len < 1e-6) return new float[]{0, 1, 0};
        ux /= len; uy /= len; uz /= len;
        double c = Math.cos(angle), s = Math.sin(angle);
        float cx = fy * uz - fz * uy, cy = fz * ux - fx * uz, cz = fx * uy - fy * ux;
        return new float[]{(float) (ux * c + cx * s), (float) (uy * c + cy * s), (float) (uz * c + cz * s)};
    }

    /** Follows the vehicle, smoothing the eye to avoid jitter. */
    public void update(VehicleState s, double dt) {
        updateGlance(dt);
        double[] v = VIEWS[mode];
        double a = Route.heading(s.d) + s.yaw;
        double speed = Math.abs(s.vel);
        double back = v[0] + speed * .012;
        double height = v[1];
        Route.roadPoint(s.d, s.l, 0, scratch);
        float px = (float) scratch[0], py = (float) scratch[1], pz = (float) scratch[2];
        // Free-drive impact cutaway (incident.js + orbit.js placement);
        // an active glance takes precedence, as in the original.
        if (!glanceEnabled && s.wrecked && s.incident instanceof com.strada.game.engine.Incident.Capture) {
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
        // Glance orbit (glance.js position), all views except driver/photo.
        if (glanceEnabled && mode != 4 && mode != PHOTO_ORBIT) {
            double ha = Route.heading(s.d), g = Route.grade(s.d), bk = Route.bank(s.d);
            double t = Route.smooth(0, .94, Math.abs(glanceAngle));
            double spd = Route.smooth(2, 70, Math.abs(s.vel));
            boolean wide = mode == 1;
            double rel = Route.clamp(1.57 / aspect, 1, 2.4) - 1;
            double lead = Route.heading(s.d + 12 + spd * 8) - ha;
            double z = (wide ? 7.8 : 5.39) + rel * 1.13 + spd * .28;
            double y = (wide ? 3.34 : 2.067) + rel * .52;
            double rot = s.camYaw * .42;
            double ang = glanceAngle + rot;
            double cross = Math.sin(ang), along = Math.cos(ang);
            double gap = Math.max(.24, 4.023 + s.l * Math.signum(cross));
            double radius = Math.min(z, gap / Math.max(.001, Math.abs(cross)));
            double lift = Math.sqrt(Math.max(0, 4.02 * 4.02 - radius * radius));
            double gHeight = Route.clamp(Math.max(y, lift + .69), y, 4.76);
            eye[0] = (float) (px - Math.sin(ha + ang) * radius);
            eye[1] = (float) (py + gHeight - g * radius * along - bk * cross * radius + s.shake);
            eye[2] = (float) (pz + Math.cos(ha + ang) * radius);
            double incline = Math.atan(g) - (wide ? .204 : .147) + s.pitch * .32;
            target[0] = px;
            target[1] = (float) (py + Route.mix(y - g * z + Math.tan(incline) * z, glanceRear ? 1.19 : .899, t));
            target[2] = pz;
            target[0] += (float) (Math.cos(ha + ang) * lead * .196 * radius * (1 - t));
            target[2] += (float) (Math.sin(ha + ang) * lead * .196 * radius * (1 - t));
            double fovBase = (wide ? 54 : 49.4) + rel * 14 + spd * 6;
            double ddx = eye[0] - target[0], ddy = eye[1] - target[1], ddz = eye[2] - target[2];
            double ratio = Route.clamp(z / Math.max(3, Math.sqrt(ddx * ddx + ddy * ddy + ddz * ddz)), 1, 1.58);
            double fov = Route.clamp(2 * Math.atan(Math.tan(Math.toRadians(fovBase) / 2)
                    * Route.mix(1, ratio, t)) * 180 / Math.PI, 31, 89);
            Mat4.perspective(projection, (float) Math.toRadians(fov), aspect, NEAR, FAR);
            initialized = true;
            float[] fwd = {target[0] - eye[0], target[1] - eye[1], target[2] - eye[2]};
            double fl = Math.sqrt(fwd[0] * fwd[0] + fwd[1] * fwd[1] + fwd[2] * fwd[2]);
            if (fl > 1e-6) { fwd[0] /= fl; fwd[1] /= fl; fwd[2] /= fl; }
            Mat4.lookAt(view, eye, target, rolledUp(fwd, (s.camRoll + bk * .48) * along));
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
        if (mode == 4) {
            // Driver seat (cockpit.js update): eye rides the car frame
            // with accel/heave/shake offsets; view Euler YXZ from the
            // camYaw lag, curve bend, glance and body roll.
            float[] carM = Mat4.identity();
            Mat4.translate(carM, px, py, pz);
            Mat4.rotateY(carM, (float) -a);
            Mat4.rotateX(carM, (float) s.pitch);
            Mat4.rotateZ(carM, (float) s.roll);
            double lat = Route.clamp(s.ay, -14, 14);
            double acc = Route.clamp(s.ax, -14, 14);
            double exL = -.345 - lat * .00054;
            double eyL = 1.105 - s.heave * .24 + s.shake * .45;
            double ezL = .18 + acc * .00094;
            eye[0] = (float) (carM[0] * exL + carM[4] * eyL + carM[8] * ezL + carM[12]);
            eye[1] = (float) (carM[1] * exL + carM[5] * eyL + carM[9] * ezL + carM[13]);
            eye[2] = (float) (carM[2] * exL + carM[6] * eyL + carM[10] * ezL + carM[14]);
            double bend = Route.heading(s.d + 12) - Route.heading(s.d);
            double turn = Route.clamp(s.camYaw - s.yaw, -.22, .22);
            double lx = -.065 - s.pitch * .59 - .04 * Math.abs(glanceAngle);
            double ly = -turn * .33 - Route.clamp(.19 * bend, -.046, .046) - glanceAngle * .789;
            double lz = -.58 * s.roll;
            float[] local = Mat4.identity();
            Mat4.rotateY(local, (float) ly);
            Mat4.rotateX(local, (float) lx);
            Mat4.rotateZ(local, (float) lz);
            double dxl = -local[8], dyl = -local[9], dzl = -local[10];
            double dirx = carM[0] * dxl + carM[4] * dyl + carM[8] * dzl;
            double diry = carM[1] * dxl + carM[5] * dyl + carM[9] * dzl;
            double dirz = carM[2] * dxl + carM[6] * dyl + carM[10] * dzl;
            target[0] = (float) (eye[0] + dirx * 10);
            target[1] = (float) (eye[1] + diry * 10);
            target[2] = (float) (eye[2] + dirz * 10);
            double spd = Route.smooth(2, 70, Math.abs(s.vel));
            double relA = Route.clamp(1.57 / aspect, 1, 2.4);
            double fov = 64 + (relA - 1) * 8 + spd * 6;
            Mat4.perspective(projection, (float) Math.toRadians(fov), aspect, .05f, FAR);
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
        if (mode <= 1) {
            // renderer.js default chase/wide: camYaw lag, curve lead,
            // aspect/speed pullback, grade-compensated height.
            double ha = Route.heading(s.d), g = Route.grade(s.d);
            double spd = Route.smooth(2, 70, Math.abs(s.vel));
            double relA = Route.clamp(1.57 / aspect, 1, 2.4);
            double leadA = Route.heading(s.d + 12 + spd * 8) - ha;
            double rot = ha + s.camYaw * .42;
            double zz = v[0] + (relA - 1) * 1.13 + spd * .28;
            double yy = v[1] + (relA - 1) * .52;
            double da = rot + .196 * leadA;
            ex = (float) (px - Math.sin(rot) * zz);
            ez = (float) (pz + Math.cos(rot) * zz);
            ey = (float) (py + yy - g * zz);
            double pitchE = Math.atan(g) - v[2] + s.pitch * .32;
            tx = (float) (ex + Math.sin(da) * Math.cos(pitchE) * look);
            ty = (float) (ey + Math.sin(pitchE) * look);
            tz = (float) (ez - Math.cos(da) * Math.cos(pitchE) * look);
        }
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
        float[] lookEye = {eye[0], (float) (eye[1] + s.shake), eye[2]};
        float[] fwd = {target[0] - lookEye[0], target[1] - lookEye[1], target[2] - lookEye[2]};
        double fl = Math.sqrt(fwd[0] * fwd[0] + fwd[1] * fwd[1] + fwd[2] * fwd[2]);
        if (fl > 1e-6) { fwd[0] /= fl; fwd[1] /= fl; fwd[2] /= fl; }
        Mat4.lookAt(view, lookEye, target, rolledUp(fwd, s.camRoll + Route.bank(s.d) * .48));
        Mat4.multiply(viewProjection, projection, view);
    }

    // Capture-pass override (mirror/probe renders swap the active camera).
    private float[] overrideVP, overrideView, overrideProj, overrideEye;

    public void setCaptureOverride(float[] vp, float[] view, float[] proj, float[] eye) {
        overrideVP = vp;
        overrideView = view;
        overrideProj = proj;
        overrideEye = eye;
    }

    public void clearCaptureOverride() {
        overrideVP = overrideView = overrideProj = overrideEye = null;
    }

    public float[] view() { return overrideView != null ? overrideView : view; }
    public float[] projection() { return overrideProj != null ? overrideProj : projection; }
    public float[] viewProjection() { return overrideVP != null ? overrideVP : viewProjection; }
    public float[] eye() { return overrideEye != null ? overrideEye : eye; }
    public float aspect() { return aspect; }
}
