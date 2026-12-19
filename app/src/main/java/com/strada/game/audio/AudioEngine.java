package com.strada.game.audio;

import android.content.Context;

import com.strada.game.vehicle.TrafficSystem;
import com.strada.game.vehicle.VehicleState;
import com.strada.game.world.Route;

/** Coordinates layered synthesis, music, cues and lifecycle for the game. */
public final class AudioEngine {
    private final VehicleAudio vehicle = new VehicleAudio();
    private final EnvironmentAudio environment;
    private boolean musicWanted;
    private boolean muted;
    private float volMusic = .6f;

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

    /** Mix volumes from settings (engine/road layers, music, master). */
    public void setMix(float engine, float road, float music, float master) {
        vehicle.setMix(engine, road, master);
        volMusic = music;
        environment.setVolume(music * master);
    }

    /** Called once per simulation step with the player's state and world context. */
    public void drive(VehicleState s, TrafficSystem traffic, double rain, double wetness) {
        double nearestDist = 1e9, nearestRel = 0, nearestSide = 0;
        for (TrafficSystem.Car c : traffic.cars()) {
            double dd = Math.abs(c.d - s.d);
            if (dd < nearestDist) {
                nearestDist = dd;
                nearestRel = c.speed - s.vel;
                nearestSide = c.l >= s.l ? 1 : -1;
            }
        }
        double slip = Math.max(Math.abs(s.frontSlip), Math.abs(s.rearSlip));
        vehicle.update(s.rpm, s.throttle, s.brake, s.vel, s.carId,
                slip, wetness, rain, Route.tunnelShade(s.d),
                Route.blend(s.d, Route.FORESTS, 76),
                nearestDist, nearestRel, nearestSide, Math.abs(s.d - 4114));
    }

    /** Backwards-compatible simple drive (no traffic/weather context). */
    public void drive(VehicleState s) {
        drive(s, new TrafficSystem(), s.rain, s.wetness);
    }

    public void reset(VehicleState s) { drive(s); }

    public void cueSector() { vehicle.cue(1, 1f); }
    public void cueFinish() { vehicle.cue(2, 1f); }
    public void cueImpact(float strength) { vehicle.cue(3, Math.max(0, Math.min(1, strength))); }
    public void cuePhoto() { vehicle.cue(4, 1f); }

    public void toggleMusic() {
        musicWanted = !musicWanted;
        if (musicWanted) environment.play(0);
        else environment.stop();
    }

    public boolean isMusicOn() { return musicWanted; }

    public void nextTrack() { environment.next(); }

    public void setMuted(boolean muted) {
        this.muted = muted;
        vehicle.setMuted(muted);
        if (muted) environment.pause();
        else if (musicWanted) environment.resume();
    }

    public boolean muted() { return muted; }
}
