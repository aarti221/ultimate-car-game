package com.strada.game.input;

import com.strada.game.world.Route;

/**
 * Unified control state. Touch controls and the optional sensor controller
 * write here from the UI thread; the simulation reads it from the GL thread.
 * Values are single doubles, so volatile access is sufficient.
 */
public final class InputManager {
    private volatile double throttle, brake, turn, hand;
    private volatile double sensorSteer;
    private volatile boolean sensorActive;
    private volatile double look;
    private volatile boolean back;
    private volatile boolean cruisePress;
    private volatile boolean cruiseActive;
    // Keyboard (GameActivity) and gamepad channels, merged over touch.
    private volatile double kbTurn, kbThrottle, kbBrake, kbHand, kbLook;
    private volatile boolean kbBack;
    private volatile double gpTurn, gpThrottle, gpBrake, gpHand, gpLook;
    private volatile boolean gpBack;

    public void setTouch(double throttle, double brake, double turn, double hand) {
        this.throttle = Route.clamp(throttle, 0, 1);
        this.brake = Route.clamp(brake, 0, 1);
        this.turn = Route.clamp(turn, -1, 1);
        this.hand = Route.clamp(hand, 0, 1);
    }

    public void setSensorSteer(double steer) {
        sensorSteer = Route.clamp(steer, -1, 1);
        sensorActive = true;
    }

    public void clearSensor() { sensorActive = false; }

    public double throttle() { return Math.max(throttle, Math.max(gpThrottle, kbThrottle)); }
    public double brake() { return Math.max(brake, Math.max(gpBrake, kbBrake)); }
    public double hand() { return Math.max(hand, Math.max(gpHand, kbHand)); }

    public double turn() {
        double merged = Route.clamp(turn + kbTurn + gpTurn, -1, 1);
        if (sensorActive && Math.abs(merged) < .02) return sensorSteer;
        return merged;
    }

    /** Keyboard/d-pad driving channel (input.js directions). */
    public void setKeyboard(double turn, double throttle, double brake, double hand, double look, boolean back) {
        kbTurn = Route.clamp(turn, -1, 1);
        kbThrottle = Route.clamp(throttle, 0, 1);
        kbBrake = Route.clamp(brake, 0, 1);
        kbHand = Route.clamp(hand, 0, 1);
        kbLook = Route.clamp(look, -1, 1);
        kbBack = back;
    }

    /** Gamepad channel (input.js standard-mapping pad reads). */
    public void setGamepad(double turn, double throttle, double brake, double hand, double look, boolean back) {
        gpTurn = Route.clamp(turn, -1, 1);
        gpThrottle = Route.clamp(throttle, 0, 1);
        gpBrake = Route.clamp(brake, 0, 1);
        gpHand = Route.clamp(hand, 0, 1);
        gpLook = Route.clamp(look, -1, 1);
        gpBack = back;
    }

    /** Glance axis (-1..1, positive looks right) and momentary rear view. */
    public void setLook(double look, boolean back) {
        this.look = Route.clamp(look, -1, 1);
        this.back = back;
    }

    public double look() { return Route.clamp(look + kbLook + gpLook, -1, 1); }
    public boolean back() { return back || kbBack || gpBack; }

    /** One-shot cruise toggle request from the touch CRUISE button. */
    public void pressCruise() { cruisePress = true; }
    public boolean consumeCruisePress() { boolean v = cruisePress; cruisePress = false; return v; }
    public void setCruiseActive(boolean v) { cruiseActive = v; }
    public boolean cruiseActive() { return cruiseActive; }

    public void clear() {
        setTouch(0, 0, 0, 0); look = 0; back = false;
        setKeyboard(0, 0, 0, 0, 0, false);
        setGamepad(0, 0, 0, 0, 0, false);
    }
}
