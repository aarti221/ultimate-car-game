package com.strada.game.engine;

import com.strada.game.audio.AudioEngine;
import com.strada.game.input.InputManager;
import com.strada.game.physics.PhysicsWorld;
import com.strada.game.physics.VehiclePhysics;
import com.strada.game.vehicle.VehicleController;
import com.strada.game.vehicle.TrafficSystem;
import com.strada.game.vehicle.VehicleManager;
import com.strada.game.vehicle.VehicleState;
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
    public final AudioEngine audio;

    private final VehicleState player;
    private final VehiclePhysics.Controls controls = new VehiclePhysics.Controls();
    private final VehicleController controller = new VehicleController();

    // Time-trial state (sectors from Route.SECTIONS).
    public final boolean trial;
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
        this.vehicles = new VehicleManager();
        this.world = new WorldManager();
        this.player = vehicles.createPlayer(0);
        this.player.assistTour = true;
        this.trial = config.trial;
        if (trial) {
            this.player.mode = "trial";
            resetTrial();
        }
        this.physics.reset(player);
        this.world.update(player.d);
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
    }

    public VehicleState player() { return player; }

    /** Runs exactly one fixed simulation step. */
    public void update(double dt) {
        controller.read(input, controls);
        player.wetness = world.weather.wetness;
        player.rain = world.weather.rain;
        player.cover = world.weather.cover;
        physics.step(player, controls, dt);
        traffic.update(player, dt);
        if (trial) stepTrial(dt);
        world.update(player.d, com.strada.game.world.Route.heading(player.d) + player.yaw,
                player.vel, dt);
        audio.drive(player);
    }

    private void stepTrial(double dt) {
        splitAge += dt;
        if (trialFinished) return;
        trialTime += dt;
        com.strada.game.world.Route.Section[] sections = com.strada.game.world.Route.SECTIONS;
        while (trialSector < sections.length - 1 && player.d >= sections[trialSector + 1].start) {
            trialSector++;
            lastSplitSeconds = trialTime - sectorStartTime;
            lastSplitName = sections[trialSector].name;
            sectorStartTime = trialTime;
            splitAge = 0;
        }
        if (player.d >= com.strada.game.world.Route.LENGTH - 10) {
            trialFinished = true;
            finishTime = trialTime;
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
        return loop.advance(nowNanos, this::update);
    }

    public void restart() {
        player.d = 0;
        player.l = 1.38;
        player.mode = "drive";
        physics.reset(player);
        traffic.reset(player.d);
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
