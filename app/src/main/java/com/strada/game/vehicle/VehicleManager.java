package com.strada.game.vehicle;

import com.strada.game.physics.VehiclePhysics;

/** Creates and switches the player's car, mirroring Drive.select. */
public final class VehicleManager {
    public VehicleState createPlayer(int carId) {
        VehicleState s = new VehicleState(carId);
        s.mode = "drive";
        return s;
    }

    public void select(VehicleState s, int carId) {
        int id = Math.max(0, Math.min(VehicleData.LINEUP.length - 1, carId));
        if (id == s.carId) return;
        s.carId = id;
        s.bodyWear = s.alignment = s.damage = s.hitTimer = s.scrape = s.grinding = 0;
        s.engineDamage = 0;
        java.util.Arrays.fill(s.tyreDamage, 0);
        s.wrecked = false;
        s.wreckTime = 0;
        s.incident = null;
        s.contact = null;
        s.gear = 1;
        s.shift = 0;
        com.strada.game.physics.SuspensionSystem.resetRide(s);
        s.rpm = Math.max(955, Math.min(s.maxRPM(), VehiclePhysics.setRatio(s, true)));
    }

    public String[] names() {
        String[] names = new String[VehicleData.LINEUP.length];
        for (int i = 0; i < names.length; i++) names[i] = VehicleData.LINEUP[i].name;
        return names;
    }
}
