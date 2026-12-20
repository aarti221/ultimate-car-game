package com.strada.game.engine;

import com.strada.game.audio.AudioEngine;
import com.strada.game.input.InputManager;
import com.strada.game.physics.PhysicsWorld;
import com.strada.game.physics.VehiclePhysics;
import com.strada.game.vehicle.VehicleController;
import com.strada.game.vehicle.TrafficSystem;
import com.strada.game.vehicle.VehicleManager;
import com.strada.game.vehicle.VehicleState;
import com.strada.game.world.Route;
import com.strada.game.world.WorldManager;

/**
 * Owns the running game: the player's vehicle state, the physics world, the
 * streamed world, input and audio. Updated from the GL thread inside the fixed
 * timestep loop; the UI reads immutable snapshots.
 */
public final class GameEngine {
    public final GameConfig config;
    public final InputManager input;
    public final VehicleManager vehicles;
    public final WorldManager world;
    public final GameLoop loop = new GameLoop();
    public final PhysicsWorld physics = new PhysicsWorld();
    public final TrafficSystem traffic = new TrafficSystem();
    /** Physics-driven race opponents (race.js), active in race mode. */
    public final com.strada.game.vehicle.RaceManager raceManager = new com.strada.game.vehicle.RaceManager();
    /** Remote car of the private two-driver drive (duo.js). */
    public final com.strada.game.vehicle.PairManager pair = new com.strada.game.vehicle.PairManager();
    public final AudioEngine audio;
    /** Haptic levels (feedback.js), sampled per step and flushed per frame. */
    public final com.strada.game.input.Feedback feedback = new com.strada.game.input.Feedback();
    /** Free-drive road bookmark (journey.js); store attached by GameView. */
    public final com.strada.game.save.Journey journey = new com.strada.game.save.Journey(null);
    private int prevBurstMask;

    private final VehicleState player;
    private final VehiclePhysics.Controls controls = new VehiclePhysics.Controls();
    private final VehicleController controller = new VehicleController();

    // Time-trial state (sectors from Route.SECTIONS).
    public final boolean trial;
    public final boolean race;
    public double raceTime;
    public int racePosition = 6;
    public int lastRacePosition = 6;
    public double raceAge = 999;
    public boolean raceFinished;
    public int finishPosition = 6;

    // Ghost recording/replay for time trial (samples: t, d, l, heading).
    private final java.util.ArrayList<double[]> ghostRecording = new java.util.ArrayList<>();
    private java.util.List<double[]> ghostSamples = java.util.Collections.emptyList();
    private double ghostRecordAcc;
    public double trialTime;
    public int trialSector;
    public double sectorStartTime;
    public double lastSplitSeconds = -1;
    public String lastSplitName;
    public double splitAge = 999;
    public boolean trialFinished;
    public double finishTime;

    public GameEngine(GameConfig config, InputManager input, AudioEngine audio) {
        this.config = config;
        this.input = input;
        this.audio = audio;
        audio.setMix(config.volEngine, config.volRoad, config.volMusic, config.volMaster);
        this.vehicles = new VehicleManager();
        this.world = new WorldManager();
        this.player = vehicles.createPlayer(0);
        this.player.assistTour = true;
        this.trial = config.trial;
        this.race = config.race;
        if (trial) {
            this.player.mode = "trial";
            resetTrial();
        }
        if (race) {
            this.player.mode = "race";
            raceManager.resetRace(player, config.difficulty);
            for (com.strada.game.vehicle.TrafficSystem.Car c : traffic.cars()) c.d = -1000;
            resetRace();
        }
        if (!trial && !race && config.startD > 0) {
            player.d = config.startD;
            player.l = 1.786;
            traffic.reset(player.d);
        }
        this.physics.reset(player);
        this.world.update(player.d);
        journey.begin(player);
        player.event = (name, data) -> {
            if (("barrier".equals(name) || "impact".equals(name)) && data instanceof double[]) {
                double[] a = (double[]) data;
                pendingHitClosing = a[0];
                pendingHitSide = a[1];
                if ("impact".equals(name)) {
                    feedback.impact(a[0], a.length > 5 && a[5] > 0);
                }
            }
        };
    }

    private double pendingHitClosing, pendingHitSide;
    private boolean wasWrecked;

    public void resetRace() {
        raceTime = 0;
        racePosition = 6;
        lastRacePosition = 6;
        raceAge = 999;
        raceFinished = false;
        finishPosition = 6;
    }

    public void resetTrial() {
        trialTime = 0;
        trialSector = 0;
        sectorStartTime = 0;
        lastSplitSeconds = -1;
        lastSplitName = null;
        splitAge = 999;
        trialFinished = false;
        finishTime = 0;
        ghostRecording.clear();
        ghostRecordAcc = 0;
        recordGhostSample();
    }

    public VehicleState player() { return player; }

    /** Vibration amplitude to play now (0..255), or -1 (feedback.js flush). */
    public int flushFeedback(long nowMs) { return feedback.flush(nowMs); }

    /** drive.js toggleCruise: refused in race/trial, while wrecked or finished. */
    public boolean toggleCruise() {
        if (race || trial || raceFinished || player.wrecked) return false;
        player.autopilot = !player.autopilot;
        player.passing = null;
        player.nextPlan = 0;
        player.cruiseLane = player.l;
        if (player.event != null) player.event.on("pilot", player.autopilot);
        return player.autopilot;
    }

    /** Runs exactly one fixed simulation step. */
    public void update(double dt) {
        controller.read(input, controls);
        if (input.consumeCruisePress()) toggleCruise();
        if (player.autopilot) {
            boolean active = controls.throttle > .01 || controls.brake > .01 || controls.hand > .01
                    || Math.abs(controls.turn) > .12;
            if (active || player.wrecked) {
                player.autopilot = false;
                player.passing = null;
                player.nextPlan = 0;
            } else {
                com.strada.game.vehicle.CruiseControl.apply(player, traffic.cars(), dt, controls);
            }
        }
        input.setCruiseActive(player.autopilot);
        player.wetness = world.weather.wetness;
        player.rain = world.weather.rain;
        player.cover = world.weather.cover;
        physics.step(player, controls, dt);
        feedback.sample(player, dt);
        int burstMask = player.ride != null ? player.ride.burstMask : 0;
        if ((burstMask & ~prevBurstMask) != 0) feedback.blowout();
        prevBurstMask = burstMask;
        if (player.penalty > 0) {
            if (race) raceTime += player.penalty;
            else if (trial) trialTime += player.penalty;
            player.penalty = 0;
        }
        if (pendingHitClosing > 6) {
            audio.cueImpact((float) Math.min(1, pendingHitClosing / 20));
            world.cockpit.glassImpact(pendingHitSide * .9, 0, pendingHitClosing, pendingHitSide);
            double[] cp = com.strada.game.world.Route.roadPoint(player.d, player.l, .6);
            world.debris.burst(cp[0], cp[1], cp[2], Route.heading(player.d) + player.yaw,
                    pendingHitSide, 0, pendingHitClosing * .16, paintColor(player.carId), player.d);
            pendingHitClosing = 0;
        }
        if (player.wrecked && !wasWrecked) {
            double[] cp = com.strada.game.world.Route.roadPoint(player.d, player.l, .7);
            double side = player.incident instanceof Incident.Capture
                    ? ((Incident.Capture) player.incident).side : Math.signum(player.l);
            double end = player.incident instanceof Incident.Capture
                    ? ((Incident.Capture) player.incident).end : 0;
            world.debris.burst(cp[0], cp[1], cp[2], Route.heading(player.d) + player.yaw,
                    side, end, 1.6, paintColor(player.carId), player.d);
        }
        wasWrecked = player.wrecked;
        world.debris.update(dt);
        if (race) {
            raceManager.step(player, dt);
            for (VehicleState rival : raceManager.rivals()) {
                if (Math.abs(rival.d - player.d) <= 5.49) {
                    com.strada.game.physics.CollisionSystem.vehicleContactState(player, rival, true);
                }
            }
            stepRace(dt);
        } else {
            traffic.update(player, dt);
        }
        if (config.pair) {
            long now = System.currentTimeMillis();
            pair.pump(now);
            pair.step(player, dt);
            pair.publish(player, now, false);
            if (Math.abs(pair.remote().d - player.d) <= 5.49) {
                com.strada.game.physics.CollisionSystem.vehicleContactState(player, pair.remote(), true);
            }
        }
        for (com.strada.game.vehicle.TrafficSystem.Car c : traffic.cars()) {
            if (Math.abs(c.d - player.d) <= 5.49) {
                com.strada.game.physics.CollisionSystem.vehicleContact(player, c);
            }
        }
        if (player.wrecked && player.wreckTime > Incident.WRECK_DURATION) recover();
        if (trial) stepTrial(dt);
        if (!race && !trial) {
            journey.checkpoint(player);
            if (player.d >= com.strada.game.world.Route.LENGTH - 10) journey.finish(player);
        }
        world.update(player.d, com.strada.game.world.Route.heading(player.d) + player.yaw,
                player.vel, dt);
        audio.drive(player, traffic, world.weather.rain, world.weather.wetness);
    }

    /**
     * Wreck recovery (drive.js recover): place the car on the forward
     * lane at the nearest clear station searching backwards, reset the
     * chassis (clears wreck/damage/wear) and restore a clamped speed.
     * A manual recover during a time trial costs 3 s; invoked
     * automatically once the wreck duration (4.8 s) has elapsed.
     */
    public void recover() {
        if (raceFinished) return;
        if (trial && !player.wrecked) player.penalty += 3;
        double l = 1.786;
        double d = player.d;
        for (int i = 0; i < 21; i++) {
            boolean occupied = false;
            for (com.strada.game.vehicle.TrafficSystem.Car t : traffic.cars()) {
                if (Math.abs(t.l - l) > 2.57) continue;
                double sign = t.oncoming ? -1 : 1;
                double gap = (d - t.d) * sign;
                if (t.wrecked) {
                    if (Math.abs(gap) < 18) occupied = true;
                } else if (gap > -6.2 && gap < 7.4 + Math.max(0, t.speed) * 1.31) {
                    occupied = true;
                }
                if (occupied) break;
            }
            if (!occupied || d <= 0) break;
            d = Math.max(0, d - 2.65);
        }
        double speed = player.wrecked ? 0 : Math.max(0, Math.min(9, player.vel));
        player.d = d;
        player.l = l;
        physics.reset(player);
        player.vel = speed;
        player.rpm = Math.max(955, Math.min(player.setup().redline,
                com.strada.game.physics.VehiclePhysics.setRatio(player, true)));
        wasWrecked = false;
    }

    private void stepRace(double dt) {
        raceAge += dt;
        if (raceFinished) return;
        raceTime += dt;
        int pos = raceManager.place(player);
        racePosition = pos;
        if (pos != lastRacePosition) {
            lastRacePosition = pos;
            raceAge = 0;
        }
        if (player.d >= com.strada.game.world.Route.LENGTH - 10) {
            raceFinished = true;
            finishPosition = pos;
            raceAge = 0;
            audio.cueFinish();
        }
    }

    /** Short-lived HUD message for race position changes/finish, or null. */
    public String raceHudMessage() {
        if (!race) return null;
        if (raceFinished) return "FINISH  P" + finishPosition + "  " + com.strada.game.world.Route.timeStr(raceTime);
        if (raceAge < 4) return "P" + racePosition;
        return null;
    }

    // ---- ghost recording / replay (trial only) ----

    public void setGhost(java.util.List<double[]> samples) {
        ghostSamples = samples == null ? java.util.Collections.emptyList() : samples;
    }

    public boolean hasGhost() { return !ghostSamples.isEmpty(); }

    /** Interpolated ghost pose {d, l, heading} at trial time t, or null. */
    public double[] ghostPoseAt(double t) {
        if (ghostSamples.isEmpty()) return null;
        if (t <= ghostSamples.get(0)[0]) return ghostSamples.get(0);
        double[] last = ghostSamples.get(ghostSamples.size() - 1);
        if (t >= last[0]) return null;
        int idx = (int) (t / .25);
        if (idx < 0) idx = 0;
        if (idx >= ghostSamples.size() - 1) idx = ghostSamples.size() - 2;
        double[] a = ghostSamples.get(idx);
        double[] b = ghostSamples.get(idx + 1);
        double span = Math.max(1e-6, b[0] - a[0]);
        double f = (t - a[0]) / span;
        return new double[]{a[1] + (b[1] - a[1]) * f, a[2] + (b[2] - a[2]) * f, a[3] + (b[3] - a[3]) * f};
    }

    /** CSV of the current recording (t,d,l,heading per line), for saving a best run. */
    public String recordingCsv() {
        StringBuilder out = new StringBuilder(ghostRecording.size() * 24);
        for (double[] s : ghostRecording) {
            out.append(String.format(java.util.Locale.US, "%.3f,%.3f,%.3f,%.5f%n", s[0], s[1], s[2], s[3]));
        }
        return out.toString();
    }

    public java.util.List<double[]> recordingCopy() {
        return new java.util.ArrayList<>(ghostRecording);
    }

    private void recordGhostSample() {
        double heading = com.strada.game.world.Route.heading(player.d) + player.yaw;
        ghostRecording.add(new double[]{trialTime, player.d, player.l, heading});
    }

    private void stepTrial(double dt) {
        splitAge += dt;
        if (trialFinished) return;
        trialTime += dt;
        ghostRecordAcc += dt;
        if (ghostRecordAcc >= .25) {
            ghostRecordAcc = 0;
            recordGhostSample();
        }
        com.strada.game.world.Route.Section[] sections = com.strada.game.world.Route.SECTIONS;
        while (trialSector < sections.length - 1 && player.d >= sections[trialSector + 1].start) {
            trialSector++;
            lastSplitSeconds = trialTime - sectorStartTime;
            lastSplitName = sections[trialSector].name;
            sectorStartTime = trialTime;
            splitAge = 0;
            audio.cueSector();
        }
        if (player.d >= com.strada.game.world.Route.LENGTH - 10) {
            trialFinished = true;
            finishTime = trialTime;
            audio.cueFinish();
        }
    }

    /** Short-lived HUD message for sector splits and the finish, or null. */
    public String trialHudMessage() {
        if (!trial) return null;
        if (trialFinished) return "FINISH  " + com.strada.game.world.Route.timeStr(finishTime);
        if (splitAge < 4 && lastSplitName != null && lastSplitSeconds >= 0) {
            return lastSplitName + "  " + com.strada.game.world.Route.timeStr(lastSplitSeconds);
        }
        return null;
    }

    /** Advances the loop and runs due steps. Returns steps run. */
    public int advance(long nowNanos) {
        return loop.advance(nowNanos, this::update,
                () -> Incident.impactRate(player, trial, race));
    }

    private static final float[][] PAINTS = {
            {.384f, .416f, .463f}, {.671f, .118f, .039f}, {.055f, .318f, .282f},
            {.72f, .68f, .62f}, {.25f, .38f, .58f}, {.55f, .48f, .30f}};

    private static float[] paintColor(int carId) {
        return PAINTS[Math.max(0, Math.min(PAINTS.length - 1, carId))];
    }

    public void restart() {
        player.d = config.startD;
        player.l = config.startD > 0 && !race && !trial ? 1.786 : 1.38;
        player.mode = "drive";
        physics.reset(player);
        journey.begin(player);
        if (race) {
            raceManager.resetRace(player, config.difficulty);
            resetRace();
        } else {
            traffic.reset(player.d);
        }
        if (trial) resetTrial();
        world.update(player.d);
        audio.reset(player);
        loop.reset();
    }

    public void selectCar(int id) {
        if (id == player.carId) return;
        vehicles.select(player, id);
        physics.reset(player);
    }

    /** Compass heading of the car in radians, for the HUD. */
    public double heading() { return com.strada.game.world.Route.heading(player.d); }
}
