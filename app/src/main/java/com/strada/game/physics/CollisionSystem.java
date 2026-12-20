package com.strada.game.physics;

import com.strada.game.engine.Incident;
import com.strada.game.vehicle.VehicleData;
import com.strada.game.vehicle.VehicleDamage;
import com.strada.game.vehicle.VehicleState;
import com.strada.game.world.Route;

/**
 * Contact handling. The original uses a full separating-axis solver for
 * car-to-car and car-to-rail contacts (contact.js). This class currently
 * implements the road-corridor barrier limit, which keeps the car between the
 * guard rails with a damped impulse and feeds the scrape/damage channels.
 */
public final class CollisionSystem {
    private CollisionSystem() {}

    /** Half-width of the drivable corridor to the rail centre line. */
    private static final double HALF_WIDTH_SLACK = .02;

    public static void barrierContact(VehicleState s) {
        double edge = VehicleData.LINEUP[s.carId].edge;
        double limit = Route.RAIL - edge + HALF_WIDTH_SLACK;
        double side = Math.signum(s.l);
        if (Math.abs(s.l) <= limit) return;

        double overshoot = Math.abs(s.l) - limit;
        s.l = side * limit;
        double closing = s.lat * side;
        if (closing > 0) {
            // Damped rail impulse: kill most of the lateral velocity and
            // transfer the rest into a small yaw disturbance.
            s.lat -= closing * 1.42;
            s.sideVel -= closing * 1.18 * Math.cos(s.yaw);
            s.rot += side * Math.min(1.1, closing * .07);
            s.scrape = Math.min(1, Math.max(s.scrape, closing * .16 + overshoot * .4));
            s.damage = Math.min(1, Math.max(s.damage, closing * .045));
            s.bodyWear = Math.min(1, s.bodyWear + closing * .004);
            s.hitTimer = Math.max(s.hitTimer, .2);
            // Critical rail hits (deltaV >= 15) wreck the car: time dilation
            // and the impact camera engage in free drive; race/trial charge
            // the original 8 s critical / 1 s barrier penalty (P14).
            boolean critical = closing >= 15 && !s.wrecked;
            boolean racing = "race".equals(s.mode) || "trial".equals(s.mode);
            if (critical) {
                s.wrecked = true;
                s.wreckTime = 0;
                s.incident = Incident.capture(s.l, s.yaw, side * edge, 0,
                        "drive".equals(s.mode), racing, false, true);
                VehicleDamage.impact(s, closing, -1);
            }
            if (racing && closing >= 1 && !s.wrecked || racing && critical) {
                s.penalty += critical ? 8 : 1;
            }
            if (s.event != null && closing > 1.6) {
                s.event.on("barrier", new double[]{closing, side, s.d, s.l});
            }
        }
        s.vel *= (1 - Math.min(.35, overshoot * .2));
    }

    // ------------------------------------------------------- SAT car-to-car

    /** Chamfered coachwork hulls (contact.js hulls): local (forward, right). */
    private static final double[][][] HULLS = buildHulls();

    private static double[][][] buildHulls() {
        double[][][] out = new double[VehicleData.LINEUP.length][][];
        for (int i = 0; i < out.length; i++) {
            double w = VehicleData.LINEUP[i].edge - .011;
            double n = VehicleData.SETUP[i].nose - .028;
            double b = VehicleData.SETUP[i].tail - .018;
            double shoulder = i == 0 ? .178 : i == 1 ? .137 : .091;
            out[i] = new double[][]{
                    {n, -w + shoulder}, {n, w - shoulder}, {n - .298, w}, {-b + .232, w},
                    {-b, w - shoulder}, {-b, -w + shoulder}, {-b + .232, -w}, {n - .298, -w}};
        }
        return out;
    }

    private static final class Proxy {
        VehicleState player; // player or rival state when isState
        VehicleState state;
        boolean isState;
        com.strada.game.vehicle.TrafficSystem.Car traffic;
        int id;
        boolean isPlayer;
        double x, y, c, r, im, ii, vx, vy, omega;
    }

    private static Proxy proxyPlayer(VehicleState s) {
        return proxyState(s, true);
    }

    private static Proxy proxyState(VehicleState s, boolean isPlayer) {
        double[] pos = Route.roadPoint(s.d, s.l, 0);
        Proxy a = new Proxy();
        a.player = s;
        a.state = s;
        a.isState = true;
        a.isPlayer = isPlayer;
        a.id = s.carId;
        double angle = Route.heading(s.d) + s.yaw;
        a.c = Math.cos(angle);
        a.r = Math.sin(angle);
        a.x = -pos[2];
        a.y = pos[0];
        double mass = VehicleData.LINEUP[a.id].weight;
        a.im = 1 / mass;
        a.ii = 1 / (mass * VehicleData.SETUP[a.id].inertia);
        a.vx = a.c * s.vel - a.r * s.sideVel;
        a.vy = a.r * s.vel + a.c * s.sideVel;
        a.omega = s.rot;
        return a;
    }

    private static Proxy proxyTraffic(com.strada.game.vehicle.TrafficSystem.Car s) {
        double[] pos = Route.roadPoint(s.d, s.l, 0);
        Proxy a = new Proxy();
        a.traffic = s;
        a.isPlayer = false;
        a.id = s.model;
        double angle = Route.heading(s.d) + (s.oncoming ? Math.PI : 0);
        a.c = Math.cos(angle);
        a.r = Math.sin(angle);
        a.x = -pos[2];
        a.y = pos[0];
        double mass = VehicleData.LINEUP[a.id].weight;
        a.im = 1 / mass;
        a.ii = 1 / (mass * VehicleData.SETUP[a.id].inertia);
        a.vx = a.c * s.speed - a.r * s.sideVel;
        a.vy = a.r * s.speed + a.c * s.sideVel;
        a.omega = s.rot;
        return a;
    }

    private static void move(Proxy a, double x, double y) {
        double dStation = a.isState ? a.state.d : a.traffic.d;
        double lNow = a.isState ? a.state.l : a.traffic.l;
        double theta = Route.heading(dStation), cs = Math.cos(theta), sn = Math.sin(theta);
        double dd = (cs * x + sn * y) / Math.max(.8, 1 - lNow * Route.curve(dStation));
        double nl = lNow + (-sn * x + cs * y);
        double nd = a.isState ? Route.clamp(dStation + dd, 0, Route.LENGTH)
                : Route.clamp(dStation + dd, -96, Route.LENGTH + 42);
        if (a.isState) {
            a.state.l = nl;
            a.state.d = nd;
            a.state.yaw += theta - Route.heading(nd);
        } else {
            a.traffic.l = nl;
            a.traffic.d = nd;
        }
    }

    /** SAT overlap of two hulls; returns {nx, ny, depth, x, y} or null. */
    private static double[] faceContact(Proxy a, Proxy b) {
        double[][] shapeA = new double[8][];
        double[][] shapeB = new double[8][];
        for (int i = 0; i < 8; i++) {
            double[] p = HULLS[a.id][i];
            shapeA[i] = new double[]{a.c * p[0] - a.r * p[1], a.r * p[0] + a.c * p[1]};
            double[] q = HULLS[b.id][i];
            shapeB[i] = new double[]{b.c * q[0] - b.r * q[1] + b.x - a.x, b.r * q[0] + b.c * q[1] + b.y - a.y};
        }
        double depth = Double.POSITIVE_INFINITY, nx = 0, ny = 0, borderA = 0, borderB = 0;
        for (int shapeIdx = 0; shapeIdx < 2; shapeIdx++) {
            double[][] shape = shapeIdx == 0 ? shapeA : shapeB;
            double orientation = shapeIdx == 0 ? 1 : -1;
            for (int i = 0; i < shape.length; i++) {
                double[] p = shape[i], q = shape[(i + 1) % shape.length];
                double dx = q[0] - p[0], dy = q[1] - p[1];
                double len = Math.hypot(dx, dy);
                if (len < 1e-9) continue;
                double ax = orientation * dy / len, ay = -orientation * dx / len;
                double hi = Double.NEGATIVE_INFINITY, lo = Double.POSITIVE_INFINITY;
                for (double[] u : shapeA) hi = Math.max(hi, u[0] * ax + u[1] * ay);
                for (double[] u : shapeB) lo = Math.min(lo, u[0] * ax + u[1] * ay);
                if (hi <= lo) return null;
                if (hi - lo < depth) {
                    depth = hi - lo; nx = ax; ny = ay; borderA = hi; borderB = lo;
                }
            }
        }
        double skin = .047 + depth * .113;
        double loA = Double.POSITIVE_INFINITY, hiA = Double.NEGATIVE_INFINITY;
        double loB = Double.POSITIVE_INFINITY, hiB = Double.NEGATIVE_INFINITY;
        for (double[] p : shapeA) {
            if (p[0] * nx + p[1] * ny < borderA - skin) continue;
            double t = -ny * p[0] + nx * p[1];
            loA = Math.min(loA, t);
            hiA = Math.max(hiA, t);
        }
        for (double[] p : shapeB) {
            if (p[0] * nx + p[1] * ny > borderB + skin) continue;
            double t = -ny * p[0] + nx * p[1];
            loB = Math.min(loB, t);
            hiB = Math.max(hiB, t);
        }
        double along = (Math.max(loA, loB) + Math.min(hiA, hiB)) * .5;
        double across = (borderA + borderB) * .5;
        return new double[]{nx, ny, depth, across * nx - along * ny, across * ny + along * nx};
    }

    private static double[] localPoint(Proxy a, double x, double y, double nx, double ny) {
        double px = -a.r * x + a.c * y;
        double pz = -(a.c * x + a.r * y);
        double nnx = -a.r * nx + a.c * ny;
        double nnz = -(a.c * nx + a.r * ny);
        return new double[]{px, .549 + (a.id == 2 ? .013 : 0), pz, nnx, nnz};
    }

    /** mechanicalDamage port (contact.js): tyre + engine damage by hit zone. */
    private static void mechanicalDamage(VehicleState s, int id, double px, double pz, double dv) {
        if (dv <= 1.35) return;
        double edge = VehicleData.LINEUP[id].edge;
        double corner = Route.smooth(.29, .91, Math.abs(px) / edge);
        double severity = Route.smooth(1.35, 13.4, dv);
        for (int i = px > 0 ? 1 : 0; i < 4; i += 2) {
            double axle = s.ride != null ? s.ride.wheels[i].z : (i < 2 ? -1.24 : 1.36);
            double crush = Math.signum(pz) == Math.signum(axle)
                    ? .67 * Route.smooth(5.2, 12.25, dv) * Route.smooth(.56, 1.58, Math.abs(pz)) : 0;
            double proximity = 1 - Route.smooth(.22, 1.61, Math.abs(pz - axle) - crush);
            double hit = Route.clamp(corner * severity * 1.154 * proximity, 0, 1);
            s.tyreDamage[i] += (1 - s.tyreDamage[i]) * hit;
        }
        double zone = .284 + .716 * Route.smooth(-.86, id == 1 ? .71 : 1.15, pz);
        double damage = Route.smooth(2.85, 17.2, dv) * zone * (1 - .231 * corner);
        s.engineDamage = 1 - (1 - s.engineDamage) * (1 - damage);
    }

    private static void applyImpulse(Proxy a, double x, double y, double jx, double jy) {
        double u = (a.c * jx + a.r * jy) * a.im;
        double v = (-a.r * jx + a.c * jy) * a.im;
        double lateral = -a.r * x + a.c * y;
        double fore = a.c * x + a.r * y;
        double cfgH = VehicleData.SETUP[a.id].height;
        double sideN = Route.clamp(lateral / VehicleData.LINEUP[a.id].edge, -1, 1);
        double endN = Route.clamp(fore / (fore < 0 ? VehicleData.SETUP[a.id].tail : VehicleData.SETUP[a.id].nose), -1, 1);
        double rollI = (v * .123 - Math.abs(u) * sideN * .038) * (cfgH / .465);
        double pitchI = (u * .061 - Math.abs(v) * endN * .037) * (cfgH / .465);
        if (a.isState) {
            VehicleState s = a.state;
            s.vel += u;
            s.sideVel += v;
            s.rollRate = Route.clamp(s.rollRate + rollI, -1.96, 1.96);
            s.pitchRate = Route.clamp(s.pitchRate + pitchI, -1.29, 1.29);
            s.heaveRate = Route.clamp(s.heaveRate + Math.abs(v) * .038 + Math.abs(u) * .019, -.79, .79);
            mechanicalDamage(s, a.id, lateral, -fore, Math.hypot(u, v));
            s.rot = Route.clamp(s.rot + (x * jy - y * jx) * a.ii, -3.36, 3.36);
        } else {
            com.strada.game.vehicle.TrafficSystem.Car s = a.traffic;
            s.speed += u;
            s.sideVel += v;
            s.pitch = Route.clamp(s.pitch + pitchI * .046, -.062, .062);
            s.roll = Route.clamp(s.roll + rollI * .043, -.093, .093);
            s.rot = Route.clamp(s.rot + (x * jy - y * jx) * a.ii, -3.36, 3.36);
        }
    }

    /** contact.js recordsImpact for a traffic car (uses the player's clock). */
    private static boolean recordsImpactTraffic(com.strada.game.vehicle.TrafficSystem.Car s, double dv, boolean scrape, double time) {
        if (s.wrecked || dv < (scrape ? .836 : 1.946)) return false;
        return s.lastImpactTime < -1e8 || s.lastImpactTime + .369 < time
                || dv > s.lastImpactDeltaV * 1.38 || dv >= WRECK_DELTA_V;
    }

    /** contact.js recordsImpact for a full-physics body (player/rival). */
    private static boolean recordsImpactState(VehicleState s, double dv, boolean scrape, double time) {
        if (s.wrecked || s.finished || dv < (scrape ? .836 : 1.946)) return false;
        return s.lastImpactTime < -1e8 || s.lastImpactTime + .369 < time
                || dv > s.lastImpactDeltaV * 1.38 || dv >= WRECK_DELTA_V;
    }

    private static final double WRECK_DELTA_V = 15;

    /** Full-physics contact (player vs rival, or rival vs rival). */
    public static void vehicleContactState(VehicleState a, VehicleState b, boolean notifyA) {
        if (Math.abs(a.d - b.d) > 5.49 || Math.abs(a.l - b.l) > 5.07) return;
        Proxy pa = proxyState(a, notifyA);
        Proxy pb = proxyState(b, false);
        double[] hit = faceContact(pa, pb);
        if (hit == null) return;
        solveVehicle(pa, pb, hit);
    }

    /** Player-vs-traffic SAT contact (contact.js vehicleContact). */
    public static void vehicleContact(VehicleState player, com.strada.game.vehicle.TrafficSystem.Car traffic) {
        if (Math.abs(player.d - traffic.d) > 5.49 || Math.abs(player.l - traffic.l) > 5.07) return;
        Proxy a = proxyPlayer(player);
        Proxy b = proxyTraffic(traffic);
        double[] hit = faceContact(a, b);
        if (hit == null) return;
        solveVehicle(a, b, hit);
    }

    private static void solveVehicle(Proxy a, Proxy b, double[] hit) {
        double nx = hit[0], ny = hit[1], depth = hit[2], x = hit[3], y = hit[4];
        double mb = b.im, ib = b.ii;
        double im = a.im + mb;
        double bx = x + a.x - b.x, by = y + a.y - b.y;
        double shift = Math.min(.325, depth + .00057);
        move(a, -nx * shift * a.im / im, -ny * shift * a.im / im);
        move(b, nx * shift * mb / im, ny * shift * mb / im);
        double vx = a.vx - y * a.omega - (b.vx - by * b.omega);
        double vy = a.vy + x * a.omega - (b.vy + bx * b.omega);
        double closing = vx * nx + vy * ny;
        if (closing <= .001) return;
        double crossA = x * ny - y * nx, crossB = bx * ny - by * nx;
        double kN = im + crossA * crossA * a.ii + crossB * crossB * ib;
        double e = .168 * Route.smooth(.34, 2.52, closing) * (1 - .69 * Route.smooth(4, 23, closing));
        double targetN = (1 + e) * closing;
        double alongA = x * nx + y * ny, alongB = bx * nx + by * ny;
        double kT = im + alongA * alongA * a.ii + alongB * alongB * ib;
        double kNT = crossA * alongA * a.ii + crossB * alongB * ib;
        double mu = .367;
        double speedTangent = -vx * ny + vy * nx;
        double impulse = (targetN * kT - speedTangent * kNT) / (kN * kT - kNT * kNT);
        double friction = (speedTangent - kNT * impulse) / kT;
        if (Math.abs(friction) > mu * impulse) {
            double ratio = Math.signum(speedTangent - kNT * targetN / kN) * mu;
            impulse = targetN / (kN + kNT * ratio);
            friction = impulse * ratio;
        }
        double jx = impulse * nx - friction * ny;
        double jy = impulse * ny + friction * nx;
        double deltaV = Math.hypot(jx, jy) * a.im;
        double otherDeltaV = Math.hypot(jx, jy) * mb;
        boolean scrape = Math.abs(speedTangent) > 3.26 && closing < .365 * Math.abs(speedTangent);
        if (b.isState) {
            if (recordsImpactState(b.state, otherDeltaV, scrape, a.state.time)) {
                b.state.lastImpactTime = a.state.time;
                b.state.lastImpactDeltaV = otherDeltaV;
            }
        } else if (recordsImpactTraffic(b.traffic, otherDeltaV, scrape, a.player.time)) {
            b.traffic.lastImpactTime = a.player.time;
            b.traffic.lastImpactDeltaV = otherDeltaV;
        }
        applyImpulse(a, x, y, -jx, -jy);
        applyImpulse(b, bx, by, jx, jy);
        if (b.isState) {
            b.state.delay = Math.max(b.state.delay, 1.14 * Route.smooth(2.65, 13.2, otherDeltaV));
            if (otherDeltaV >= WRECK_DELTA_V) { b.state.wrecked = true; b.state.wreckTime = 0; }
        } else {
            b.traffic.delay = Math.max(b.traffic.delay, Math.max(.21, Math.min(1.72, otherDeltaV * .059)));
            if (otherDeltaV >= WRECK_DELTA_V) b.traffic.wrecked = true;
        }
        if (!a.isPlayer) return;
        VehicleState s = a.state;
        if (scrape) s.scrape = Math.max(s.scrape, Route.clamp(Math.abs(speedTangent) * .046, 0, 1));
        if (deltaV < .145 && !scrape) return;
        double dx = nx * depth * .5, dy = ny * depth * .5;
        double[] lp = localPoint(a, x + dx, y + dy, nx, ny);
        double[] lq = localPoint(b, bx - dx, by - dy, -nx, -ny);
        double pointX = lp[0], pointZ = lp[2];
        double side = Math.abs(lp[3]) > .34 ? Math.signum(lp[3]) : (Math.signum(pointX) != 0 ? Math.signum(pointX) : 1);
        notifyPlayerContact(s, deltaV, side, pointX, pointZ, true, scrape);
        if (otherDeltaV >= WRECK_DELTA_V) {
            // Traffic wreck state is recorded on the car; repair is on recycle.
        }
        s.contact = new double[]{deltaV, side, pointX, pointZ, otherDeltaV};
    }

    /** drive.js notifyContact (simplified: cooldown, damage, wear, penalty, wreck). */
    private static void notifyPlayerContact(VehicleState s, double deltaV, double side,
                                            double pointX, double pointZ, boolean traffic, boolean scrape) {
        boolean critical = deltaV >= WRECK_DELTA_V && !s.wrecked;
        if (s.hitTimer > 0 && !critical && deltaV < Math.max(1.3, s.lastImpactDeltaV * 1.6)) return;
        boolean racing = "race".equals(s.mode) || "trial".equals(s.mode);
        boolean wasWrecked = s.wrecked;
        if (critical) {
            if (s.autopilot) { s.autopilot = false; s.passing = null; s.nextPlan = 0; }
            s.wrecked = true;
            s.wreckTime = 0;
            s.shift = 0;
            s.driveLoad = 0;
            s.throttle = 0;
            s.incident = Incident.capture(s.l, s.yaw, pointX, pointZ,
                    "drive".equals(s.mode), racing, false, true);
        }
        s.hitTimer = traffic ? .42 : .364;
        s.lastImpactDeltaV = deltaV;
        double force = Route.clamp(.065 + deltaV / 12.3, .065, 1);
        s.damage = Math.max(s.damage, force);
        double severity = Route.clamp((deltaV - 1.65) / 17.8, 0, .65);
        s.bodyWear += (1 - s.bodyWear) * severity;
        if (pointZ < -.48 && Math.abs(pointX) > .48) {
            s.alignment = Route.clamp(s.alignment + side * severity * .071, -.05, .05);
        }
        if (!wasWrecked && racing && deltaV >= 1) {
            s.penalty += critical ? 8 : traffic ? 3 : 1;
        }
        if (s.event != null) {
            s.event.on("impact", new double[]{deltaV, side, pointX, pointZ, critical ? 1 : 0, scrape ? 1 : 0});
        }
    }
}
