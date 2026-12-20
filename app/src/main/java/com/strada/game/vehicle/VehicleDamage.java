package com.strada.game.vehicle;

import com.strada.game.vehicle.VehicleState;

/**
 * Damage bookkeeping. Panel deformation and glass/lamp damage of the original
 * crash system are not ported yet; this tracks the mechanical consequences
 * that the physics already consumes (body wear, engine damage, tyre damage).
 */
public final class VehicleDamage {
    public static void impact(VehicleState s, double deltaV, int wheel) {
        double severity = Math.min(1, Math.max(0, (deltaV - 1.65) / 17.8));
        s.bodyWear = Math.min(1, s.bodyWear + (1 - s.bodyWear) * severity * .65);
        if (deltaV > 12) s.engineDamage = Math.min(1, s.engineDamage + (deltaV - 12) * .03);
        if (wheel >= 0 && wheel < 4 && deltaV > 9) {
            s.tyreDamage[wheel] = Math.min(1, s.tyreDamage[wheel] + (deltaV - 9) * .05);
        }
    }

    public static void repair(VehicleState s) {
        s.bodyWear = s.damage = s.engineDamage = s.alignment = 0;
        java.util.Arrays.fill(s.tyreDamage, 0);
        s.wrecked = false;
        s.wreckTime = 0;
        if (s.ride != null) {
            s.ride.burstMask = 0;
            for (VehicleState.Wheel w : s.ride.wheels) {
                w.burst = false;
                w.pressure = 1;
                w.leak = 0;
                w.fatigue = 0;
                w.abrasion = 0;
                w.treadHeat = 0;
            }
        }
    }
}
