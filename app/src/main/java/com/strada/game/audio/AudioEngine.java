package com.strada.game.audio;

import android.content.Context;

import com.strada.game.vehicle.VehicleState;

/** Coordinates engine synthesis, music and lifecycle for the game. */
public final class AudioEngine {
    private final VehicleAudio vehicle = new VehicleAudio();
    private final EnvironmentAudio environment;
    private boolean musicWanted;
    private boolean muted;

    public AudioEngine(Context context) {
        environment = new EnvironmentAudio(context);
    }

    public void start() {
        vehicle.start();
        if (musicWanted) environment.play(0);
    }

    public void pause() {
        vehicle.stop();
        environment.pause();
    }

    public void resume() {
        vehicle.start();
        environment.resume();
    }

    public void release() {
        vehicle.stop();
        environment.stop();
    }

    /** Called once per simulation step with the player's state. */
    public void drive(VehicleState s) {
        vehicle.update(s.rpm, s.throttle, Math.abs(s.vel), s.carId);
    }

    public void reset(VehicleState s) { drive(s); }

    public void toggleMusic() {
        musicWanted = !musicWanted;
        if (musicWanted) environment.play(0);
        else environment.stop();
    }

    public void nextTrack() { environment.next(); }

    public void setMuted(boolean muted) {
        this.muted = muted;
        vehicle.setMuted(muted);
        if (muted) environment.pause();
        else environment.resume();
    }

    public boolean muted() { return muted; }
}
