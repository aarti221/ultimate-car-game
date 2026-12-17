package com.strada.game.engine;

/** Monotonic game clock with pause support. */
public final class GameClock {
    private long startNanos = System.nanoTime();
    private long pausedAt = -1;
    private long pausedTotal = 0;

    public long nowNanos() {
        long now = System.nanoTime();
        return pausedAt >= 0 ? pausedAt - pausedTotal - startNanos : now - pausedTotal - startNanos;
    }

    public void pause() {
        if (pausedAt < 0) pausedAt = System.nanoTime();
    }

    public void resume() {
        if (pausedAt >= 0) {
            pausedTotal += System.nanoTime() - pausedAt;
            pausedAt = -1;
        }
    }

    public boolean paused() { return pausedAt >= 0; }
}
