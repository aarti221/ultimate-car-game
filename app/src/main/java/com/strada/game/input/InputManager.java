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

    public double throttle() { return throttle; }
    public double brake() { return brake; }
    public double hand() { return hand; }

    public double turn() {
        if (sensorActive && Math.abs(turn) < .02) return sensorSteer;
        return turn;
    }

    /** Glance axis (-1..1, positive looks right) and momentary rear view. */
    public void setLook(double look, boolean back) {
        this.look = Route.clamp(look, -1, 1);
        this.back = back;
    }

    public double look() { return look; }
    public boolean back() { return back; }

    /** One-shot cruise toggle request from the touch CRUISE button. */
    public void pressCruise() { cruisePress = true; }
    public boolean consumeCruisePress() { boolean v = cruisePress; cruisePress = false; return v; }
    public void setCruiseActive(boolean v) { cruiseActive = v; }
    public boolean cruiseActive() { return cruiseActive; }

    public void clear() { setTouch(0, 0, 0, 0); look = 0; back = false; }
}
