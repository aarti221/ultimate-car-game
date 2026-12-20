package com.strada.game.save;

import com.strada.game.vehicle.VehicleState;
import com.strada.game.world.Route;

/**
 * Free-drive road bookmark (journey.js). A bookmark is a position on the
 * road, never a timed run or a serialized vehicle state: restarting there
 * uses fresh traffic, a stopped car and the current garage selection.
 */
public final class Journey {
    /** Persistence backend (SharedPreferences in the app, a fake in tests). */
    public interface Store {
        int get();
        void put(int d);
        void clear();
    }

    private Store store;
    private int saved;
    private int last;
    private double origin, entry;
    private boolean available;

    public Journey(Store store) {
        setStore(store);
    }

    public void setStore(Store store) {
        this.store = store;
        int d = store != null ? store.get() : 0;
        if (valid(d)) {
            saved = d;
            available = true;
        } else {
            saved = 0;
            available = false;
        }
        last = saved;
    }

    static boolean valid(int d) {
        return d >= 100 && d < Route.LENGTH - 40;
    }

    public void begin(VehicleState s) {
        origin = s.d;
        entry = s.d;
        last = (int) s.d;
        available = saved != 0;
    }

    public void checkpoint(VehicleState s) {
        checkpoint(s, false);
    }

    public void checkpoint(VehicleState s, boolean closing) {
        if (s.racing() || s.competing() || s.wrecked || s.d >= Route.LENGTH - 10) return;
        int d = (int) Math.floor(s.d);
        if (!valid(d) || s.d - origin < 80) return;
        if (!closing && Math.abs(d - last) < 180) return;
        if (s.vel < 0 || s.bodyWear > .68 || Math.abs(s.yaw) > .43 || s.hitTimer > 0) return;
        if (d == saved) return;
        last = d;
        saved = d;
        available = false;
        if (store != null) store.put(d);
    }

    /** Station to continue from, or 0 when no usable bookmark exists. */
    public int option(VehicleState s) {
        return available && !s.racing() && !s.competing() && Math.abs(s.d - saved) > 55 ? saved : 0;
    }

    public void finish(VehicleState s) {
        if (s.racing() || s.competing() || saved == 0) return;
        // A quick jump to the last sector must not erase a separate long drive.
        if (available && entry > saved + 55) return;
        if (store != null) store.clear();
        saved = 0;
        available = false;
        last = 0;
    }

    public int saved() { return saved; }
    public boolean available() { return available; }
}
