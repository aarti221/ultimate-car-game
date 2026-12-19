package com.strada.game.audio;

import android.media.AudioAttributes;
import android.media.AudioFormat;
import android.media.AudioTrack;

/**
 * Layered real-time synthesis on an AudioTrack (native replacement for the
 * original AudioWorklet MotorSynth): per-car engine voice from the
 * sonic-power presets (cylinder counts, firing scale, turbo spool),
 * exhaust firing noise, road rumble/hiss with slip squeal, wind, cabin
 * rain, nearest-traffic pass-by, waterfall/lake ambience with birdsong,
 * UI cues, and the cabin glazing/low-pass master chain. The full
 * impulse-response power bank and worklet parameter slew are simplified;
 * gains follow the original layer balances.
 */
public final class VehicleAudio implements Runnable {
    private static final int RATE = 44100;
    private static final int FRAMES = 512;

    // sonic-power.js model presets (subset used by this synth).
    private static final int[] CYL = {6, 10, 6};
    private static final double[] SCALE = {1.042, .707, .967};
    private static final double[] TURBO = {.78, 0, 1.17};
    private static final double[] TORQUE = {.998, 1.79, 1.322};

    private volatile boolean running;
    private volatile boolean muted;
    private volatile double rpm = 900, throttle, brake, speed, slip, wetness = 1, rain;
    private volatile double tunnel, forest;
    private volatile int carId;
    private volatile double trafficDist = 1e9, trafficRel, trafficSide;
    private volatile double fallsDist = 1e9;
    private volatile float volEngine = .8f, volRoad = .8f, volMaster = 1f;
    private volatile int pendingCue;
    private volatile float cueGain;

    private AudioTrack track;
    private Thread thread;
    private long noiseState = 0x2545F4914F6CDD1DL;
    private long noiseState2 = 0x9E3779B97F4A7C15L;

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

    /** Rich state push from AudioEngine (once per simulation step). */
    public void update(double rpm, double throttle, double brake, double speed, int carId,
                       double slip, double wetness, double rain, double tunnel, double forest,
                       double trafficDist, double trafficRel, double trafficSide, double fallsDist) {
        this.rpm = Math.max(0, rpm);
        this.throttle = clamp(throttle);
        this.brake = clamp(brake);
        this.speed = Math.abs(speed);
        this.carId = Math.max(0, Math.min(2, carId));
        this.slip = clamp(slip);
        this.wetness = clamp(wetness);
        this.rain = clamp(rain);
        this.tunnel = clamp(tunnel);
        this.forest = clamp(forest);
        this.trafficDist = trafficDist;
        this.trafficRel = trafficRel;
        this.trafficSide = trafficSide;
        this.fallsDist = fallsDist;
    }

    public void setMix(float engine, float road, float master) {
        volEngine = engine;
        volRoad = road;
        volMaster = master;
    }

    public void setMuted(boolean muted) { this.muted = muted; }

    /** Cues: 1 sector beep, 2 finish arpeggio, 3 impact thud, 4 photo shutter. */
    public void cue(int type, float gain) {
        pendingCue = type;
        cueGain = gain;
    }

    private double noise() {
        noiseState ^= noiseState << 13;
        noiseState ^= noiseState >>> 7;
        noiseState ^= noiseState << 17;
        return ((noiseState & 0xffff) / 32768.0 - 1);
    }

    private double noise2() {
        noiseState2 ^= noiseState2 << 13;
        noiseState2 ^= noiseState2 >>> 7;
        noiseState2 ^= noiseState2 << 17;
        return ((noiseState2 & 0xffff) / 32768.0 - 1);
    }

    private static double clamp(double v) { return Math.max(0, Math.min(1, v)); }
    private static double smooth(double a, double b, double x) {
        double t = clamp((x - a) / (b - a));
        return t * t * (3 - 2 * t);
    }
    private static double onePole(double hz) { return 1 - Math.exp(-2 * Math.PI * hz / RATE); }

    @Override
    public void run() {
        float[] buffer = new float[FRAMES * 2];
        double phase = 0, firePhase = 0, loadLp = 0, prevLoad = 0;
        double roadLp = 0, roadLp2 = 0, windA = 0, windB = 0, rainLp = 0, turboLp = 0;
        double turboSpeed = 0, fallsLp = 0, trafPhase = 0;
        double squealPhase = 0, birdTimer = 3 + Math.abs(noise()) * 4, chirpT = -1, chirpBase = 2600;
        double cueT = -1;
        int cueType = 0;
        float cueLevel = 0;
        double cabL = 0, cabR = 0, dcL = 0, dcR = 0;
        double pGlass = onePole(1000);
        while (running) {
            int car = carId;
            double cyl = CYL[car];
            double f0 = rpm / 60 * cyl / 2 * SCALE[car];
            loadLp += (throttle - loadLp) * .02;
            double load = clamp(loadLp * (0.45 + 0.55 * TORQUE[car] * .6));
            boolean decelPop = prevLoad - loadLp > .004 && rpm > 2600;
            prevLoad = loadLp;
            turboSpeed += ((TURBO[car] * load) - turboSpeed) * .004;
            double engGain = muted ? 0 : volEngine * (.05 + .22 * load) * (.3 + .7 * Math.min(1, rpm / 2800));
            double spdN = Math.min(1, speed / 85);
            double roadGain = muted ? 0 : volRoad * Math.pow(spdN, 1.3) * (.25 + .75 * wetness);
            double windGain = muted ? 0 : volRoad * spdN * spdN * .16;
            double rainGain = muted ? 0 : volRoad * rain * .10 * (1 - tunnel * .7);
            double fallsGain = muted ? 0 : volRoad * .30 * (1 - smooth(30, 240, fallsDist));
            double trafGain = muted ? 0 : volRoad * .10 / (1 + trafficDist * .06)
                    * Math.min(1, Math.abs(trafficRel) / 25 + .2);
            double trafFreq = 55 + Math.abs(trafficRel) * 1.6;
            if (trafficRel < 0) trafFreq *= 1.12;
            double squealGain = muted ? 0 : volRoad * Math.max(0, slip - .55) * .30;
            int cue = pendingCue;
            if (cue != 0) {
                pendingCue = 0;
                cueType = cue;
                cueLevel = cueGain;
                cueT = 0;
            }
            double cabCut = RATE * .5 * (1 - tunnel * .75);
            double cabPole = 1 - Math.exp(-2 * Math.PI * Math.min(6000, cabCut) / RATE);
            double cdFrequency = 700 + 500 * slip;
            for (int i = 0; i < FRAMES; i++) {
                double dPhase = 2 * Math.PI * f0 / RATE;
                phase += dPhase;
                firePhase += dPhase * cyl / Math.max(1, cyl);
                double fire = 0;
                if (phase >= 2 * Math.PI) {
                    phase -= 2 * Math.PI;
                    fire = 1;
                }
                double harm = Math.sin(phase)
                        + .55 * Math.sin(2 * phase) + .3 * Math.sin(3 * phase)
                        + .18 * Math.sin(4 * phase) + .09 * Math.sin(6 * phase)
                        + .05 * Math.sin(8 * phase);
                double n1 = noise();
                double exhaust = fire * n1 * (.25 + .75 * load);
                if (decelPop && rndPop()) exhaust += n1 * 1.4;
                double turboNoise = 0;
                if (TURBO[car] > 0) {
                    turboLp += (n1 - turboLp) * onePole(3200);
                    turboNoise = (n1 - turboLp) * turboSpeed * .10;
                }
                double engine = (harm * .8 + exhaust * .5 + turboNoise) * engGain;
                // Road rumble (low) + hiss (high), decorrelated stereo pair.
                double roadLow = n1;
                roadLp += (roadLow - roadLp) * onePole(320);
                double hiss = noise2();
                roadLp2 += (hiss - roadLp2) * onePole(2400);
                double road = (roadLp * .8 + (hiss - roadLp2) * .5) * roadGain;
                double windAState = windA;
                windA += (noise2() - windA) * onePole(600);
                windB += (noise() - windB) * onePole(900);
                double wind = (windA + windB) * .5 * windGain * 4;
                double rainN = noise();
                rainLp += (rainN - rainLp) * onePole(3800);
                double rainS = (rainN - rainLp) * rainGain * 3;
                double falls = noise();
                fallsLp += (falls - fallsLp) * onePole(420);
                double fallsS = fallsLp * fallsGain * 2.2;
                // Traffic pass-by saw with side pan.
                trafPhase += 2 * Math.PI * trafFreq / RATE;
                if (trafPhase > 2 * Math.PI) trafPhase -= 2 * Math.PI;
                double traf = (trafPhase / Math.PI - 1) * trafGain;
                double trafL = traf * (trafficSide < 0 ? 1 : .55);
                double trafR = traf * (trafficSide > 0 ? 1 : .55);
                // Squeal.
                squealPhase += 2 * Math.PI * (750 + 350 * slip) / RATE;
                double squeal = Math.sin(squealPhase) * squealGain * (0.7 + 0.3 * Math.sin(i * .11));
                // Birdsong chirps when slow in forest.
                birdTimer -= 1.0 / RATE;
                if (birdTimer <= 0) {
                    birdTimer = 2.5 + Math.abs(noise2()) * 6;
                    if (speed < 6 && forest > .3 && rain < .3 && !muted) {
                        chirpT = 0;
                        chirpBase = 2300 + Math.abs(noise()) * 900;
                    }
                }
                double bird = 0;
                if (chirpT >= 0) {
                    chirpT += 1.0 / RATE;
                    double f = chirpBase * (1 + .18 * Math.sin(chirpT * 40));
                    bird = Math.sin(2 * Math.PI * f * chirpT) * .028
                            * Math.max(0, 1 - chirpT * 3) * (Math.sin(chirpT * 55) > 0 ? 1 : .3);
                    if (chirpT > .5) chirpT = -1;
                }
                // Cues.
                double cueS = 0;
                if (cueT >= 0) {
                    cueT += 1.0 / RATE;
                    if (cueType == 1) {
                        cueS = Math.sin(2 * Math.PI * 880 * cueT) * .12 * cueLevel * Math.max(0, 1 - cueT * 8);
                        if (cueT > .14) cueT = -1;
                    } else if (cueType == 2) {
                        double f = cueT < .12 ? 660 : cueT < .24 ? 880 : 1320;
                        cueS = Math.sin(2 * Math.PI * f * cueT) * .12 * cueLevel * Math.max(0, 1 - Math.max(0, cueT - .3) * 4);
                        if (cueT > .6) cueT = -1;
                    } else if (cueType == 3) {
                        double thud = noise();
                        cueS = thud * cueLevel * Math.max(0, 1 - cueT * 7);
                        if (cueT > .16) cueT = -1;
                    } else if (cueType == 4) {
                        double click = (cueT < .03 || (cueT > .09 && cueT < .12)) ? noise() : 0;
                        cueS = click * .25 * cueLevel;
                        if (cueT > .16) cueT = -1;
                    }
                }
                double l = engine + road + wind * .7 + rainS + fallsS + trafL + squeal + bird + cueS;
                double r = engine * .97 + road * .92 + wind + rainS * .9 + fallsS + trafR + squeal * .9 + bird + cueS;
                // Cabin: glazing low-pass, DC block, master soft knee.
                cabL += pGlass * (l - cabL);
                cabR += pGlass * (r - cabR);
                l = cabL;
                r = cabR;
                dcL += onePole(25) * (l - dcL);
                dcR += onePole(25) * (r - dcR);
                l = (l - dcL) * volMaster;
                r = (r - dcR) * volMaster;
                double kneeL = Math.abs(l) - .681, kneeR = Math.abs(r) - .681;
                if (kneeL > 0) l = Math.signum(l) * (.681 + kneeL / (1 + 3.82 * kneeL));
                if (kneeR > 0) r = Math.signum(r) * (.681 + kneeR / (1 + 3.82 * kneeR));
                if (muted) { l = 0; r = 0; }
                buffer[i * 2] = (float) l;
                buffer[i * 2 + 1] = (float) r;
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

    private boolean popArmed = true;
    private boolean rndPop() {
        popArmed = !popArmed;
        return popArmed;
    }
}
