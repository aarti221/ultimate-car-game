package com.strada.game.engine;

/** Immutable snapshot of the user's preferences for a game session. */
public final class GameConfig {
    public final boolean mph;
    public final boolean leftPedals;
    public final boolean sensorSteering;
    public final int quality;

    public GameConfig(boolean mph, boolean leftPedals, boolean sensorSteering, int quality) {
        this.mph = mph;
        this.leftPedals = leftPedals;
        this.sensorSteering = sensorSteering;
        this.quality = quality;
    }

    public static GameConfig defaults() { return new GameConfig(false, false, false, 1); }
}
