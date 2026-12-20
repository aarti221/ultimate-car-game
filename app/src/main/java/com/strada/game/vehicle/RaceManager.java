package com.strada.game.vehicle;

import static com.strada.game.physics.VehiclePhysics.damp;

import com.strada.game.physics.CollisionSystem;
import com.strada.game.physics.PhysicsWorld;
import com.strada.game.physics.VehiclePhysics;
import com.strada.game.world.Route;

/**
 * Road-race opponents (race.js): five full-physics cars on the same
 * chassis/tyre/gearbox simulation as the player, driven by the original
 * pace/planning/navigation AI. Difficulty level 0 = Club, 1 = Pro.
 */
public final class RaceManager {
    /** reaction s, throttle limit, grip, braking m/s², top speed m/s, phase. */
    private static final float[][] DRIVERS = {
            {.24f, .693f, 7.18f, 5.11f, 48.6f, 1.6f},
            {.17f, .757f, 7.37f, 5.36f, 48.1f, 5.8f},
            {.32f, .859f, 7.27f, 5.22f, 46.5f, 3.3f},
            {.36f, .769f, 7.48f, 5.47f, 50.1f, 4.7f},
            {.41f, .708f, 7.15f, 5.31f, 49.3f, .1f}};
    public static final int[] GRID_CAR_ID = {1, 0, 2, 1, 0};
    public static final int[] GRID_TINT = {1, 4, 3, 2, 6};
    public static final String[] GRID_NAME = {"G. Serra", "L. Riva", "N. Bellini", "M. Gallo", "A. Costa"};

    private final VehicleState[] rivals = new VehicleState[5];
    private final PhysicsWorld physics = new PhysicsWorld();
    private final VehiclePhysics.Controls controls = new VehiclePhysics.Controls();
    private int level;
    private double nextPlan;
    public double elapsed;

    public VehicleState[] rivals() { return rivals; }

    public void resetRace(VehicleState player, int level) {
        this.level = level;
        elapsed = 0;
        nextPlan = 0;
        player.l = 1.67;
        for (int i = 0; i < 5; i++) {
            VehicleState t = new VehicleState(GRID_CAR_ID[i]);
            t.mode = "race";
            t.assistTour = true;
            t.autopilot = true;
            int side = i % 2 != 0 ? 1 : -1;
            t.aiSide = side;
            t.l = side * 1.67;
            t.aiLane = t.l;
            t.aiTargetLane = t.l;
            t.d = (2 - (i >> 1)) * 17.5;
            VehiclePhysics.resetChassis(t);
            copyWeather(player, t);
            rivals[i] = t;
        }
    }

    private static void copyWeather(VehicleState s, VehicleState t) {
        t.rain = s.rain;
        t.wetness = s.wetness;
        t.cover = s.cover;
    }

    /** Look ahead far enough to brake for the next turn (race.js pace). */
    private double pace(VehicleState t, int i) {
        float[] p = DRIVERS[i];
        double u = Math.max(0, t.vel);
        double dampness = t.wetness * (1 - .53 * t.lamps);
        double grip = (p[2] + 2.18 * level) * (1.077 - .085 * dampness - .025 * t.rain);
        double decel = (p[3] + 2.12 * level) * (1.06 - .078 * dampness);
        double margin = 9.7 + u * .247;
        double desired = p[4] + 12.6 * level;
        double limit = desired * desired;
        for (int k = 0; k <= 246; k += 6) {
            double curve = Math.abs(Route.curve(t.d + k));
            if (curve < .001) continue;
            double style = 1 + .049 * Math.sin(p[5] + (t.d + k) * .00634) + .031 * Math.sin(p[5] * 2.7 + (t.d + k) * .0184);
            limit = Math.min(limit, grip * style / curve + 2 * decel * Math.max(0, k - margin));
        }
        return Math.sqrt(limit);
    }

    private static double leadingSpeed(VehicleState b) {
        return b.vel * Math.cos(b.yaw) - b.sideVel * Math.sin(b.yaw);
    }

    private static double clearance(VehicleState other) {
        return 2.26 + Math.min(.95, 1.58 * Math.abs(Math.sin(other.yaw)));
    }

    private boolean openSide(VehicleState player, VehicleState t, int side, double gap, VehicleState leader) {
        for (VehicleState b : bodies(player)) {
            if (b == t || b == leader || b.finished) continue;
            double dz = b.d - t.d;
            if (dz < -12 - Math.max(0, b.vel - t.vel) * 1.3 || dz > Math.min(86, gap + 14)) continue;
            if (dz < -5.3 && b.vel < 2 && b.l * side < .4) continue;
            if (b.l * side < -.68 && (b == player || b.aiSide != side)) continue;
            if (Math.abs(b.l) < .68 && dz > 5.6 && Math.abs(b.l - t.l) < 2.78) continue;
            return false;
        }
        return true;
    }

    private VehicleState[] bodies(VehicleState player) {
        VehicleState[] all = new VehicleState[6];
        all[0] = player;
        System.arraycopy(rivals, 0, all, 1, 5);
        return all;
    }

    private void plan(VehicleState player, VehicleState t, int i) {
        copyWeather(player, t);
        double u = Math.max(0, t.vel);
        double free = pace(t, i);
        double target = free;
        int side = t.aiSide;
        VehicleState leader = null;
        double gap = Double.POSITIVE_INFINITY;
        boolean close = false;
        for (VehicleState b : bodies(player)) {
            if (b == t || b.finished) continue;
            double dz = b.d - t.d;
            if (dz < -45 || dz > 132) continue;
            double margin = clearance(b);
            if (dz > -21 && dz < 44) close = true;
            if (dz > 0 && dz < gap && Math.abs(t.l - b.l) < margin + .21) {
                leader = b;
                gap = dz;
            }
        }

        // Commit before drawing alongside.
        if (leader != null && t.time > t.aiCommit && t.d > 34 && gap > 5.7) {
            double v = leadingSpeed(leader);
            double closure = Math.max(0, u - v);
            if (gap < Math.min(125, 40 + closure * 2.07)
                    && (v < free - .86 || closure > 1.2 || leader.wrecked || leader.delay > .12)) {
                int choice = Math.abs(leader.l) > .56 ? (leader.l > 0 ? -1 : 1) : side;
                if (openSide(player, t, choice, gap, leader)) {
                    side = choice;
                    t.aiCommit = t.time + 2.42;
                }
            }
        }

        double apex = Route.curve(t.d + 9) * 144 - Route.curve(t.d + 69) * 78;
        double line = Route.clamp(apex, -1, 1) * 1.39 + .29 * side;
        boolean paired = close || t.d < 72 || t.time < t.aiCommit;
        double lane = paired ? 1.87 * side : line;
        if (!paired && Math.abs(t.l) > .83) side = t.l > 0 ? 1 : -1;
        double low = -2.87, high = 2.87;
        for (VehicleState b : bodies(player)) {
            if (b == t || b.finished) continue;
            double dz = b.d - t.d;
            if (dz < -10 || dz > 96) continue;
            double v = leadingSpeed(b);
            double margin = clearance(b);
            double overlap = Math.abs(t.l - b.l);
            if (dz < 8 && dz > -9.8 && overlap > .69) {
                side = t.l - b.l > 0 ? 1 : -1;
                lane = side * 1.9;
                t.aiCommit = Math.max(t.aiCommit, t.time + .64);
                if (side > 0) low = Math.max(low, b.l + margin + .3);
                else high = Math.min(high, b.l - margin - .3);
            } else if (dz > 0 && Math.abs(b.l) < .79 && v < free - 1) {
                if (side > 0) low = Math.max(low, b.l + margin + .34);
                else high = Math.min(high, b.l - margin - .34);
            }
        }
        if (low <= high) lane = Route.clamp(lane, low, high);
        lane = Route.clamp(lane, -2.87, 2.87);

        for (VehicleState b : bodies(player)) {
            if (b == t || b.finished) continue;
            double dz = b.d - t.d;
            if (dz <= 0 || dz > 139) continue;
            double v = leadingSpeed(b);
            double margin = clearance(b);
            double overlap = Math.abs(t.l - b.l);
            boolean onLine = Math.abs(lane - b.l) < margin;
            if (overlap > margin + .08 && !onLine) continue;
            double parked = 1 - Route.smooth(1.6, 6, v);
            double delta = dz - 5.67 - 8.12 * parked;
            double stop = Math.sqrt(Math.max(0, Math.max(0, v) * Math.max(0, v) + 15.2 * Math.max(0, delta - u * .28)));
            double follow = Math.max(0, v + (delta - .275 * u) * .986);
            double room = dz - 5.25 - 2.37 * Math.max(0, margin + .08 - overlap);
            double creep = v >= 0 && !onLine && parked > 0 ? Route.clamp(room * .93, 0, 4.35) * parked : 0;
            target = Math.min(target, Math.max(creep, Math.min(stop, follow)));
        }
        t.aiSide = side;
        t.aiTargetSpeed = target;
        t.aiTargetLane = lane;
    }

    private void navigate(VehicleState t, int i, double dt) {
        t.delay = Math.max(0, t.delay - dt);
        double u = t.vel;
        t.aiLane = damp(t.aiLane, t.aiTargetLane, 3.8, dt);
        if (t.wrecked) {
            // wreckTime is advanced by PhysicsWorld.step below.
            if (t.wreckTime > 3.1 && Math.abs(u) < 2) t.yaw = damp(t.yaw, 0, 3.14, dt);
            // Repairs happen at rest where the car actually came to a stop.
            if (t.wreckTime >= 5 && Math.abs(u) < .55) {
                VehiclePhysics.resetChassis(t);
                t.lastImpactTime = -1e9;
                t.lastImpactDeltaV = 0;
                t.delay = .25;
                t.aiCommit = t.time + .91;
            }
        }
        boolean lost = Math.abs(t.yaw) > .42 || Math.abs(t.sideVel) > 3.42;
        double want = lost ? Math.min(8.9, t.aiTargetSpeed) : t.aiTargetSpeed;
        double deficit = want - u;
        double reaction = DRIVERS[i][0] * (level == 1 ? .52 : .71);
        boolean waiting = t.time < reaction || t.delay > 0 || t.wrecked;
        double turn = Route.clamp((t.aiLane - t.l) * .466 - t.lat * .108, -.963, .963);
        // Launch at the traction limit, then settle into the driver's pace.
        double power = Math.min(1, DRIVERS[i][1] + .217 * level);
        double throttleCap = power + (1 - power) * (1 - Route.smooth(42, 104, t.d));
        double throttle = waiting ? 0 : Route.clamp(.19 + deficit * .364, 0, throttleCap);
        double brake = waiting ? (u > .1 ? .44 : .25)
                : (want < .4 && u < 1 ? .36 : Route.clamp(-deficit * .173, 0, .91));
        controls.set(throttle, brake, turn, 0);
        physics.step(t, controls, dt);
        if (!t.finished && !t.wrecked && t.d >= Route.LENGTH) {
            t.finished = true;
            t.finishTime = elapsed;
        }
    }

    private void runOff(VehicleState t, double dt) {
        // Coast out of the finish chute; the official time is locked.
        t.d += Math.max(1, t.vel) * dt;
        t.yaw = damp(t.yaw, 0, 3.6, dt);
        t.roll = damp(t.roll, 0, 5.2, dt);
        t.steer = damp(t.steer, 0, 5.2, dt);
    }

    public void step(VehicleState player, double dt) {
        if (dt <= 0) return;
        elapsed += dt;
        if (elapsed >= nextPlan) {
            nextPlan = elapsed + .078;
            for (int i = 0; i < 5; i++) {
                if (!rivals[i].finished) plan(player, rivals[i], i);
            }
        }
        for (int i = 0; i < 5; i++) {
            VehicleState t = rivals[i];
            if (t.finished) runOff(t, dt);
            else navigate(t, i, dt);
        }
        for (int i = 0; i < 5; i++) {
            VehicleState t = rivals[i];
            if (t.finished) continue;
            for (int j = 0; j < i; j++) {
                VehicleState b = rivals[j];
                if (!b.finished && Math.abs(t.d - b.d) < 5.5) {
                    CollisionSystem.vehicleContactState(b, t, false);
                }
            }
        }
    }

    /** Player place (1..6): finishers by time, then distance. */
    public int place(VehicleState player) {
        boolean playerFinished = player.d >= Route.LENGTH - 10;
        int place = 1;
        for (VehicleState t : rivals) {
            boolean ahead;
            if (t.finished && !playerFinished) ahead = true;
            else if (t.finished && playerFinished) ahead = t.finishTime < elapsed;
            else ahead = t.d > player.d;
            if (ahead) place++;
        }
        return place;
    }
}
