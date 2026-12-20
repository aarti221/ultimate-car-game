package com.strada.game.world;

import java.util.ArrayDeque;
import java.util.Deque;

/**
 * Port of the landscape.js Landscape packet queue (W23). Chunk indices
 * are station offsets from the anchor {@code at}; the original uses
 * windows: road within [-rear, ahead], grove within [-rear, forest],
 * soil within [-1, 1].
 */
public final class LandscapePackets {
    /** One queued packet job: kind ("road"|"grove"|"soil") and chunk index. */
    public static final class Job {
        public final String kind;
        public final int index;

        Job(String kind, int index) {
            this.kind = kind;
            this.index = index;
        }
    }

    private double at = Double.NaN;
    private int ahead = 13, forest = 9, rear = 7;
    private final Deque<Job> queue = new ArrayDeque<>();
    private boolean busy = false;

    /** Sets the ahead/forest/rear windows (landscape.js configure). */
    public void configure(int ahead, int forest, int rear) {
        this.ahead = ahead;
        this.forest = forest;
        this.rear = rear;
    }

    /** Original contains(kind, index) window test. */
    public boolean contains(String kind, int index) {
        if (Double.isNaN(at)) return false;
        double step = index - at;
        if (kind.equals("soil")) return Math.abs(step) <= 1;
        return step >= -rear && step <= (kind.equals("grove") ? forest : ahead);
    }

    /** warm(at): reset the queue and enqueue the window jobs in order. */
    public void warm(double at) {
        if (at == this.at) return;
        this.at = at;
        queue.clear();
        for (int i = 0; i <= ahead; i++) {
            add("road", i);
            if (i <= forest) add("grove", i);
            if (i < rear) {
                add("road", -i - 1);
                add("grove", -i - 1);
            }
            if (i == 2) {
                add("soil", 0);
                add("soil", 1);
                add("soil", -1);
            }
        }
    }

    private void add(String kind, int index) {
        queue.addLast(new Job(kind, index));
    }

    /**
     * advance(): pops jobs until one passes contains(), then holds it
     * (one job in flight). Returns null when the queue is exhausted.
     */
    public Job advance() {
        if (busy) return null;
        while (!queue.isEmpty()) {
            Job j = queue.pollFirst();
            if (contains(j.kind, j.index)) {
                busy = true;
                return j;
            }
        }
        return null;
    }

    /** Worker responded: not busy anymore. The next job is picked up
     * by a following advance() call (mirrors the original worker
     * onmessage, which just clears busy and re-arms advance). */
    public void complete() {
        busy = false;
    }

    /** Pending jobs (without the one held by the worker). */
    public java.util.List<Job> pending() {
        return new java.util.ArrayList<>(queue);
    }
}
