package com.strada.game.physics;

import com.strada.game.vehicle.VehicleState;
import com.strada.game.world.Route;

/**
 * Fixed-step driver for the vehicle simulation. Mirrors the per-tick order of
 * the original {@code Drive.tick}: decay of transient state, chassis substep,
 * barrier contact, suspension, then the derived slip quantities.
 */
public final class PhysicsWorld {
    private final VehiclePhysics physics = new VehiclePhysics();

    public void reset(VehicleState s) {
        VehiclePhysics.resetChassis(s);
    }

    public void step(VehicleState s, VehiclePhysics.Controls control, double dt) {
        if (dt <= 0) return;
        s.time += dt;
        s.hitTimer = Math.max(0, s.hitTimer - dt);
        s.damage *= Math.exp(-dt * 5.7);
        s.scrape *= Math.exp(-dt * 9.71);
        s.grinding = Route.clamp(s.grinding + (s.scrape > .33 ? 1.31 : -2.42) * dt, 0, 1);
        if (s.wrecked) s.wreckTime += dt;

        physics.stepChassis(s, control, dt);
        CollisionSystem.barrierContact(s);
        s.lat = s.vel * Math.sin(s.yaw) + s.sideVel * Math.cos(s.yaw);
        VehiclePhysics.suspension(s, dt);
    }
}
