package com.strada.game.vehicle;

import com.strada.game.input.InputManager;
import com.strada.game.physics.VehiclePhysics;

/** Turns raw input into the control values the chassis consumes. */
public final class VehicleController {
    public void read(InputManager input, VehiclePhysics.Controls out) {
        out.set(input.throttle(), input.brake(), input.turn(), input.hand());
    }
}
