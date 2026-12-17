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

    public GameEngine(GameConfig config, InputManager input, AudioEngine audio) {
        this.config = config;
        this.input = input;
        this.audio = audio;
        this.vehicles = new VehicleManager();
        this.world = new WorldManager();
        this.player = vehicles.createPlayer(0);
        this.player.assistTour = true;
        this.physics.reset(player);
        this.world.update(player.d);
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
        world.update(player.d, com.strada.game.world.Route.heading(player.d) + player.yaw,
                player.vel, dt);
        audio.drive(player);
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
