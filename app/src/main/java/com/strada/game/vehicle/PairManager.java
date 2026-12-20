package com.strada.game.vehicle;

import com.strada.game.duo.Json;
import com.strada.game.world.Route;

import java.util.ArrayList;
import java.util.List;

/**
 * Remote car of the private two-driver drive: a port of the frame part of
 * road-pair.js RoadPair (frame/receive/advance/step) on top of the
 * {@link VehicleState} used by the rest of the game.
 *
 * <p>The wire frame is a JSON array of 21 numbers:
 * version, stamp, car id, tint, d, l, speed, sideVel, yaw, rot, steer,
 * pitch, roll, heave, brake, front wheel, rear wheel, flags, life, ack,
 * body wear. Flags: 1 paused, 2 wrecked, 4 finished. The original's
 * v2 running telemetry and contact-impulse acknowledgement rows are not
 * ported yet: contacts are resolved locally against the interpolated
 * remote car (see GameEngine), which is a documented simplification.
 */
public final class PairManager {
    public static final int VERSION = 1;
    private static final int FIELDS = 21;
    private static final int MAX_FRAME = 1800;

    private static final class Car {
        long stamp;
        int id, tint, flags;
        long life, ack;
        double d, l, speed, sideVel, yaw, rot, steer;
        double pitch, roll, heave, brake, frontWheel, rearWheel, damage;
    }

    private final VehicleState remote = new VehicleState(0);
    /** Network thread -> GL thread frames. */
    private final java.util.concurrent.ConcurrentLinkedQueue<String> inbox =
            new java.util.concurrent.ConcurrentLinkedQueue<>();
    /** GL thread -> network thread latest frame. */
    private volatile String outbox;
    private long lastPublished = Long.MIN_VALUE;
    private Car target;
    private long stamp;
    private long lastStamp;
    private double age = Double.POSITIVE_INFINITY;
    private long life;
    private long ack;
    private boolean active;

    public PairManager() {
        remote.mode = "drive";
        remote.assistTour = false;
    }

    /** The interpolated remote car (render + local contact). */
    public VehicleState remote() {
        return remote;
    }

    public boolean active() {
        return active;
    }

    public double age() {
        return age;
    }

    /** Local life counter, bumped when the session restarts. */
    public long life() {
        return life;
    }

    public void reset() {
        life++;
        lastStamp = 0;
        age = Double.POSITIVE_INFINITY;
        active = false;
        target = null;
        inbox.clear();
        outbox = null;
    }

    /** Network thread: queue an incoming frame for the GL thread. */
    public void offer(String frame) {
        inbox.add(frame);
    }

    /** Network thread: the latest outgoing frame, or null. */
    public String snapshot() {
        return outbox;
    }

    /** GL thread: applies every queued frame. */
    public void pump(long now) {
        String frame;
        while ((frame = inbox.poll()) != null) receive(frame, now);
    }

    /** GL thread: refreshes the outgoing frame at the 45 ms cadence. */
    public void publish(VehicleState s, long now, boolean paused) {
        if (lastPublished != Long.MIN_VALUE && now - lastPublished < 45) return;
        lastPublished = now;
        outbox = frame(s, now, paused);
    }

    /** Acknowledgement of the last remote frame seen (sent back in our frames). */
    public void acknowledge(String frame) {
        Car p = read(frame);
        if (p != null) ack = Math.max(ack, p.stamp);
    }

    /** Builds this side's frame (RoadPair.frame subset). */
    public String frame(VehicleState s, long now, boolean paused) {
        stamp = Math.max(stamp + 1, now);
        int flags = (paused ? 1 : 0) | (s.wrecked ? 2 : 0) | (s.finished ? 4 : 0);
        List<Object> row = new ArrayList<>();
        row.add((long) VERSION);
        row.add(stamp);
        row.add((long) s.carId);
        row.add((long) s.carId);
        row.add(q(s.d));
        row.add(q(s.l));
        row.add(q(s.vel));
        row.add(q(s.sideVel));
        row.add(q(wrap(s.yaw)));
        row.add(q(s.rot));
        row.add(q(s.steer));
        row.add(q(s.pitch));
        row.add(q(s.roll));
        row.add(q(s.heave));
        row.add(q(s.brakeLight));
        row.add(q(wrap(s.frontWheel)));
        row.add(q(wrap(s.rearWheel)));
        row.add((long) flags);
        row.add(life);
        row.add(ack);
        row.add(q(s.bodyWear));
        return Json.write(row);
    }

    /** Applies a peer frame (RoadPair.receive). Returns false when rejected. */
    public boolean receive(String data, long now) {
        Car p = read(data);
        if (p == null) return false;
        if (Math.abs(now - p.stamp) > 8000 || p.stamp <= lastStamp) return false;
        lastStamp = p.stamp;
        double nextAge = clamp((now - p.stamp) / 1000.0, 0, 1.3);
        boolean was = target != null;
        boolean replace = !was || target.id != p.id;
        boolean reset = replace || target.life != p.life;
        boolean paused = (p.flags & 1) != 0;
        boolean finished = (p.flags & 4) != 0;
        if (!paused && !finished) advance(p, Math.min(.225, nextAge));
        if (reset || age > 1.3 || Math.abs(remote.d - p.d) > 9 || Math.abs(remote.l - p.l) > 4.4
                || paused || finished) {
            snap(p);
        }
        target = p;
        remote.carId = Math.max(0, Math.min(2, p.id));
        remote.frontWheel = p.frontWheel;
        remote.rearWheel = p.rearWheel;
        remote.brakeLight = p.brake;
        remote.bodyWear = p.damage;
        remote.wrecked = (p.flags & 2) != 0;
        remote.finished = (p.flags & 4) != 0;
        age = nextAge;
        active = nextAge < 1.6;
        return true;
    }

    /** Smooths the remote car toward the latest target (RoadPair.step). */
    public void step(VehicleState player, double dt) {
        if (dt <= 0) return;
        age += dt;
        if (target == null) return;
        boolean paused = (target.flags & 1) != 0;
        boolean finished = (target.flags & 4) != 0;
        if (age > 1.55) {
            active = false;
            return;
        }
        if (age > .39 || paused || finished) return;
        advance(target, dt);
        double a = 1 - Math.exp(-dt * (age < .11 ? 31 : 16));
        remote.vel += (target.speed - remote.vel) * a;
        remote.sideVel += (target.sideVel - remote.sideVel) * a;
        remote.rot += (target.rot - remote.rot) * a;
        remote.steer += (target.steer - remote.steer) * a;
        remote.pitch += (target.pitch - remote.pitch) * a;
        remote.roll += (target.roll - remote.roll) * a;
        remote.heave += (target.heave - remote.heave) * a;
        remote.d += (target.d - remote.d) * a;
        remote.l += (target.l - remote.l) * a;
        remote.yaw = wrap(remote.yaw + wrap(target.yaw - remote.yaw) * a);
        remote.frontWheel += dt * remote.vel / .343;
        remote.rearWheel += dt * remote.vel / .351;
    }

    private void snap(Car p) {
        remote.d = p.d;
        remote.l = p.l;
        remote.vel = p.speed;
        remote.sideVel = p.sideVel;
        remote.yaw = p.yaw;
        remote.rot = p.rot;
        remote.steer = p.steer;
        remote.pitch = p.pitch;
        remote.roll = p.roll;
        remote.heave = p.heave;
        remote.brakeLight = p.brake;
        remote.frontWheel = p.frontWheel;
        remote.rearWheel = p.rearWheel;
    }

    /** road-pair.js advance(): dead reckoning along the curve. */
    private static void advance(Car p, double dt) {
        double dx = Math.cos(p.yaw) * p.speed - Math.sin(p.yaw) * p.sideVel;
        double dy = Math.sin(p.yaw) * p.speed + Math.cos(p.yaw) * p.sideVel;
        double k = Route.curve(p.d);
        double deltaD = dx * dt / Math.max(.75, 1 - k * p.l);
        p.d = clamp(p.d + deltaD, 0, Route.LENGTH);
        p.l = clamp(p.l + dy * dt, -4.7, 4.7);
        p.yaw = wrap(p.yaw + p.rot * dt - k * deltaD);
    }

    /** Validates and parses a frame (readFrame subset). */
    static Car read(String data) {
        if (data == null || data.length() > MAX_FRAME) return null;
        Object parsed;
        try {
            parsed = Json.parse(data);
        } catch (RuntimeException e) {
            return null;
        }
        if (!(parsed instanceof List)) return null;
        List<?> row = (List<?>) parsed;
        if (row.size() != FIELDS) return null;
        for (Object item : row) {
            if (!(item instanceof Number)) return null;
        }
        double[] v = new double[FIELDS];
        for (int i = 0; i < FIELDS; i++) v[i] = ((Number) row.get(i)).doubleValue();
        if (v[0] != VERSION) return null;
        if (!whole(v[1]) || !whole(v[2]) || v[2] < 0 || v[2] > 2 || !whole(v[3]) || v[3] < 0) return null;
        if (!inRange(v[4], 0, Route.LENGTH) || Math.abs(v[5]) > 6
                || Math.abs(v[6]) > 140 || Math.abs(v[7]) > 120 || Math.abs(v[8]) > 3.143
                || Math.abs(v[9]) > 5 || Math.abs(v[10]) > 1.4
                || Math.abs(v[11]) > 1 || Math.abs(v[12]) > 1 || Math.abs(v[13]) > 1
                || !inRange(v[14], 0, 1)
                || Math.abs(v[15]) > 3.143 || Math.abs(v[16]) > 3.143
                || !whole(v[17]) || v[17] > 7
                || !whole(v[18]) || !whole(v[19])
                || !inRange(v[20], 0, 1)) {
            return null;
        }
        Car p = new Car();
        p.stamp = (long) v[1];
        p.id = (int) v[2];
        p.tint = (int) v[3];
        p.d = v[4];
        p.l = v[5];
        p.speed = v[6];
        p.sideVel = v[7];
        p.yaw = v[8];
        p.rot = v[9];
        p.steer = v[10];
        p.pitch = v[11];
        p.roll = v[12];
        p.heave = v[13];
        p.brake = v[14];
        p.frontWheel = v[15];
        p.rearWheel = v[16];
        p.flags = (int) v[17];
        p.life = (long) v[18];
        p.ack = (long) v[19];
        p.damage = v[20];
        return p;
    }

    private static boolean inRange(double x, double lo, double hi) {
        return !Double.isNaN(x) && x >= lo && x <= hi;
    }

    private static boolean whole(double x) {
        return x == Math.floor(x) && !Double.isInfinite(x);
    }

    private static double q(double x) {
        return Math.round(x * 1000) / 1000.0;
    }

    private static double wrap(double x) {
        double tau = Math.PI * 2;
        return x - tau * Math.round(x / tau);
    }

    private static double clamp(double x, double lo, double hi) {
        return x < lo ? lo : x > hi ? hi : x;
    }
}
