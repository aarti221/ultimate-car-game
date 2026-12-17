package com.strada.game.save;

import android.content.Context;
import android.content.SharedPreferences;

/**
 * Persistent player profile. Keeps the original concepts (selected car, paint
 * per car, best time, free-drive bookmark) with the original keys where the
 * meaning matches.
 */
public final class SaveManager {
    private static final String FILE = "strada-profile";
    private static final String KEY_CAR = "car";
    private static final String KEY_BEST = "best";
    private static final String KEY_BOOKMARK = "strada-passo-sera-road-bookmark";
    private static final String KEY_PAINT = "paint-";
    private static final String KEY_DRIVEN = "driven-metres";

    private final SharedPreferences prefs;

    public SaveManager(Context context) {
        prefs = context.getSharedPreferences(FILE, Context.MODE_PRIVATE);
    }

    public int car() { return prefs.getInt(KEY_CAR, 0); }
    public void setCar(int id) { prefs.edit().putInt(KEY_CAR, id).apply(); }

    public double best() { return prefs.getFloat(KEY_BEST, 0); }
    public void setBest(double seconds) { prefs.edit().putFloat(KEY_BEST, (float) seconds).apply(); }

    public int bookmark() { return prefs.getInt(KEY_BOOKMARK, 0); }
    public void setBookmark(int d) { prefs.edit().putInt(KEY_BOOKMARK, d).apply(); }

    public int paint(int car) { return prefs.getInt(KEY_PAINT + car, car == 1 ? 5 : car == 2 ? 2 : 0); }
    public void setPaint(int car, int colour) { prefs.edit().putInt(KEY_PAINT + car, colour).apply(); }

    public double drivenMetres() { return prefs.getFloat(KEY_DRIVEN, 0); }
    public void addDriven(double metres) {
        prefs.edit().putFloat(KEY_DRIVEN, prefs.getFloat(KEY_DRIVEN, 0) + (float) metres).apply();
    }
}
