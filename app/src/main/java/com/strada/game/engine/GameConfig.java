package com.strada.game.engine;

/** Immutable snapshot of the user's preferences for a game session. */
public final class GameConfig {
    public final boolean mph;
    public final boolean leftPedals;
    public final boolean sensorSteering;
    public final int quality;
    /** Experimental: prefer the Vulkan backend when the device supports it. */
    public final boolean preferVulkan;
    /** Selected car in the player's lineup (0..2). */
    public final int carId;
    /** Time-trial mode (sector timing) instead of free drive. */
    public final boolean trial;
    /** Road race against traffic-system rivals instead of free drive. */
    public final boolean race;
    /** Audio mix (0..1): engine layer, road layer, music, master. */
    public final float volEngine, volRoad, volMusic, volMaster;
    /** Free-drive start station (journey continue), 0 = the pass start. */
    public final double startD;
    /** Road-race difficulty: 0 = Club, 1 = Pro (race.js). */
    public final int difficulty;
    /** Private two-driver drive (duo.js): a remote car shares the road. */
    public final boolean pair;

    public GameConfig(boolean mph, boolean leftPedals, boolean sensorSteering, int quality) {
        this(mph, leftPedals, sensorSteering, quality, false, 0, false);
    }

    public GameConfig(boolean mph, boolean leftPedals, boolean sensorSteering, int quality,
                      boolean preferVulkan) {
        this(mph, leftPedals, sensorSteering, quality, preferVulkan, 0, false);
    }

    public GameConfig(boolean mph, boolean leftPedals, boolean sensorSteering, int quality,
                      boolean preferVulkan, int carId) {
        this(mph, leftPedals, sensorSteering, quality, preferVulkan, carId, false);
    }

    public GameConfig(boolean mph, boolean leftPedals, boolean sensorSteering, int quality,
                      boolean preferVulkan, int carId, boolean trial) {
        this(mph, leftPedals, sensorSteering, quality, preferVulkan, carId, trial, false);
    }

    public GameConfig(boolean mph, boolean leftPedals, boolean sensorSteering, int quality,
                      boolean preferVulkan, int carId, boolean trial, boolean race) {
        this(mph, leftPedals, sensorSteering, quality, preferVulkan, carId, trial, race,
                .8f, .8f, .6f, 1f);
    }

    public GameConfig(boolean mph, boolean leftPedals, boolean sensorSteering, int quality,
                      boolean preferVulkan, int carId, boolean trial, boolean race,
                      float volEngine, float volRoad, float volMusic, float volMaster) {
        this.mph = mph;
        this.leftPedals = leftPedals;
        this.sensorSteering = sensorSteering;
        this.quality = quality;
        this.preferVulkan = preferVulkan;
        this.carId = Math.max(0, Math.min(2, carId));
        this.trial = trial;
        this.race = race;
        this.volEngine = volEngine;
        this.volRoad = volRoad;
        this.volMusic = volMusic;
        this.volMaster = volMaster;
        this.startD = 0;
        this.difficulty = 0;
        this.pair = false;
    }

    private GameConfig(GameConfig o, double startD, int difficulty) {
        this.mph = o.mph;
        this.leftPedals = o.leftPedals;
        this.sensorSteering = o.sensorSteering;
        this.quality = o.quality;
        this.preferVulkan = o.preferVulkan;
        this.carId = o.carId;
        this.trial = o.trial;
        this.race = o.race;
        this.volEngine = o.volEngine;
        this.volRoad = o.volRoad;
        this.volMusic = o.volMusic;
        this.volMaster = o.volMaster;
        this.startD = startD;
        this.difficulty = difficulty;
        this.pair = o.pair;
    }

    private GameConfig(GameConfig o, boolean pair) {
        this.mph = o.mph;
        this.leftPedals = o.leftPedals;
        this.sensorSteering = o.sensorSteering;
        this.quality = o.quality;
        this.preferVulkan = o.preferVulkan;
        this.carId = o.carId;
        this.trial = o.trial;
        this.race = o.race;
        this.volEngine = o.volEngine;
        this.volRoad = o.volRoad;
        this.volMusic = o.volMusic;
        this.volMaster = o.volMaster;
        this.startD = o.startD;
        this.difficulty = o.difficulty;
        this.pair = pair;
    }

    public GameConfig withStartD(double startD) { return new GameConfig(this, startD, difficulty); }
    public GameConfig withDifficulty(int difficulty) { return new GameConfig(this, startD, difficulty); }
    public GameConfig withPair(boolean pair) { return new GameConfig(this, pair); }

    public GameConfig withTrial(boolean trial) {
        return new GameConfig(mph, leftPedals, sensorSteering, quality, preferVulkan, carId, trial, race,
                volEngine, volRoad, volMusic, volMaster);
    }

    public GameConfig withModes(boolean trial, boolean race) {
        return new GameConfig(mph, leftPedals, sensorSteering, quality, preferVulkan, carId, trial, race,
                volEngine, volRoad, volMusic, volMaster);
    }

    public static GameConfig defaults() { return new GameConfig(false, false, false, 1, false, 0, false); }
}
