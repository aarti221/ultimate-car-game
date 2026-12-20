package com.strada.game.input;

import com.strada.game.vehicle.VehicleState;
import com.strada.game.world.Route;

/**
 * Haptic feedback levels (feedback.js). Accumulates the sharpest part of
 * a contact between flushes so long pulses do not queue up behind one
 * another when the frame rate dips. The Android phone has a single
 * actuator, so the dual-rumble pair collapses to one amplitude:
 * {@link #flush(long)} returns a 0..255 amplitude, or -1 when there is
 * nothing to play at this time.
 */
public final class Feedback {
    private double weak, strong, weight;
    private long next, until;

    public void impact(double deltaV, boolean scrape) {
        if (scrape) return;
        double hit = Route.clamp(deltaV / 17, .02, 1);
        weight = Math.max(weight, hit);
        next = 0;
    }

    public void blowout() {
        weight = Math.max(weight, .76);
        next = 0;
    }

    public void stop() {
        weak = strong = weight = 0;
        next = until = 0;
    }

    /** Per-step level update from the vehicle state (feedback.js sample). */
    public void sample(VehicleState s, double dt) {
        if (s.ride == null) {
            weight *= Math.exp(-dt * 18.7);
            return;
        }
        double speed = Math.abs(s.vel);
        double running = Route.smooth(2, 14, speed);
        VehicleState.Ride r = s.ride;
        VehicleState.Wheel[] w = r.wheels;
        double joint = 0, hammer = 0;
        for (VehicleState.Wheel wheel : w) {
            if (wheel != null) {
                joint = Math.max(joint, wheel.joint);
                hammer = Math.max(hammer, wheel.hammer);
            }
        }
        double texture = Math.min(.136, Math.abs(r.vibration) * 42);
        double edge = Math.min(.44, r.shoulder * .27 + texture);
        double tire = Route.clamp(s.slip * .347 + s.scrape * .411, 0, .643);
        double absPulse = s.abs * (.26 + .23 * Math.cos(s.time * 84.21));
        double shift = s.shift > 0 && s.shiftLength > 0
                ? Route.smooth(.61, .92, s.shift / s.shiftLength) * s.driveLoad * .21 : 0;
        double flat = r.burstMask != 0 ? .54 * hammer : 0;
        double weakLevel = running * Math.max(Math.max(joint * .433, tire), Math.max(edge, Math.max(s.tcs * .38, Math.max(absPulse, flat))));
        double strongLevel = Math.max(shift, Math.max(weight * .82,
                running * Math.max(joint * .196, Math.max(tire * .361, edge * .463))));
        weak = Math.max(weak * Math.exp(-dt * 11.7), weakLevel);
        strong = Math.max(strong * Math.exp(-dt * 9.2), strongLevel);
        weight *= Math.exp(-dt * 18.7);
    }

    /** Returns a vibration amplitude (1..255) to play now, or -1. */
    public int flush(long nowMs) {
        if (nowMs < next || Math.max(weak, strong) < .046) return -1;
        double strongMagnitude = Math.min(.86, strong);
        double weakMagnitude = Math.min(.75, weak);
        next = nowMs + 46;
        until = nowMs + 63;
        int amp = (int) Math.round(255 * Math.max(weakMagnitude, strongMagnitude));
        return Math.max(1, Math.min(255, amp));
    }

    public double weak() { return weak; }
    public double strong() { return strong; }
    public double weight() { return weight; }
}
