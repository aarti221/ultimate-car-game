package com.strada.game.audio;

import android.media.AudioAttributes;
import android.media.AudioFormat;
import android.media.AudioTrack;

/**
 * Real-time engine and wind synthesis on an AudioTrack. A native replacement
 * for the original AudioWorklet MotorSynth: the same parameters (rpm,
 * throttle, speed, car) drive a harmonic engine model and tyre/wind noise.
 */
public final class VehicleAudio implements Runnable {
    private static final int RATE = 44100;
    private static final int FRAMES = 512;

    private volatile boolean running;
    private volatile boolean muted;
    private volatile double rpm = 900, throttle = 0, speed = 0;
    private volatile int carId = 0;

    private AudioTrack track;
    private Thread thread;
    private double phase;
    private double lp1, lp2;
    private double windLp;
    private long noiseState = 0x2545F4914F6CDD1DL;

    public boolean start() {
        if (running) return true;
        int min = AudioTrack.getMinBufferSize(RATE,
                AudioFormat.CHANNEL_OUT_STEREO, AudioFormat.ENCODING_PCM_FLOAT);
        if (min <= 0) return false;
        try {
            track = new AudioTrack.Builder()
                    .setAudioAttributes(new AudioAttributes.Builder()
                            .setUsage(AudioAttributes.USAGE_GAME)
                            .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                            .build())
                    .setAudioFormat(new AudioFormat.Builder()
                            .setEncoding(AudioFormat.ENCODING_PCM_FLOAT)
                            .setSampleRate(RATE)
                            .setChannelMask(AudioFormat.CHANNEL_OUT_STEREO)
                            .build())
                    .setBufferSizeInBytes(Math.max(min, FRAMES * 8))
                    .setTransferMode(AudioTrack.MODE_STREAM)
                    .build();
            track.play();
        } catch (Exception e) {
            android.util.Log.w("StradaAudio", "Engine synth unavailable", e);
            track = null;
            return false;
        }
        running = true;
        thread = new Thread(this, "strada-audio");
        thread.start();
        return true;
    }

    public void stop() {
        running = false;
        Thread t = thread;
        thread = null;
        if (t != null) {
            try { t.join(400); } catch (InterruptedException ignored) { Thread.currentThread().interrupt(); }
        }
        AudioTrack at = track;
        track = null;
        if (at != null) {
            try { at.stop(); } catch (Exception ignored) { }
            try { at.release(); } catch (Exception ignored) { }
        }
    }

    public void update(double rpm, double throttle, double speed, int carId) {
        this.rpm = Math.max(0, rpm);
        this.throttle = Math.max(0, Math.min(1, throttle));
        this.speed = Math.max(0, speed);
        this.carId = carId;
    }

    public void setMuted(boolean muted) { this.muted = muted; }

    @Override
    public void run() {
        float[] buffer = new float[FRAMES * 2];
        double cylinders = carId == 1 ? 10 : 6;
        while (running) {
            double f = rpm / 60 * cylinders / 2;
            double gain = muted ? 0 : (.045 + .16 * throttle) * (.35 + .65 * Math.min(1, rpm / 2500));
            double windGain = muted ? 0 : Math.min(.05, speed / 90 * .05);
            for (int i = 0; i < FRAMES; i++) {
                phase += 2 * Math.PI * f / RATE;
                if (phase > 2 * Math.PI) phase -= 2 * Math.PI;
                double engine = Math.sin(phase) + .5 * Math.sin(2 * phase) + .32 * Math.sin(3 * phase)
                        + .18 * Math.sin(4 * phase) + .08 * Math.sin(6 * phase);
                // Resonant low-pass around 420 Hz for the cabin body.
                lp1 += (engine - lp1) * .18;
                lp2 += (lp1 - lp2) * .18;
                noiseState ^= noiseState << 13;
                noiseState ^= noiseState >>> 7;
                noiseState ^= noiseState << 17;
                double noise = ((noiseState & 0xffff) / 32768.0 - 1);
                windLp += (noise - windLp) * .06;
                double sample = lp2 * gain + windLp * windGain;
                sample = Math.tanh(sample * 1.4);
                buffer[i * 2] = (float) sample;
                buffer[i * 2 + 1] = (float) (sample * .96);
            }
            AudioTrack t = track;
            if (t == null) break;
            try {
                t.write(buffer, 0, buffer.length, AudioTrack.WRITE_BLOCKING);
            } catch (IllegalStateException e) {
                break;
            }
        }
    }
}
