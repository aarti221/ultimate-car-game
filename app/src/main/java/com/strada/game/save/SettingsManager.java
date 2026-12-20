package com.strada.game.save;

import android.content.Context;
import android.content.SharedPreferences;

import com.strada.game.engine.GameConfig;

/** User preferences, persisted immediately. */
public final class SettingsManager {
    private static final String FILE = "strada-settings";
    private static final String KEY_MPH = "imperial";
    private static final String KEY_LEFT_PEDALS = "leftPedals";
    private static final String KEY_SENSOR = "sensorSteering";
    private static final String KEY_QUALITY = "quality";
    private static final String KEY_SKY = "sky";
    private static final String KEY_VULKAN = "preferVulkan";
    private static final String KEY_CAR = "selectedCar";
    private static final String KEY_BEST_TRIAL = "bestTrialSeconds";
    private static final String KEY_BOOKMARK = "roadBookmark";
    private static final String KEY_PLATE_INDEX = "plateIndex";
    private static final String KEY_DIFFICULTY = "difficulty";
    private static final String KEY_VOL_ENGINE = "volEngine";
    private static final String KEY_VOL_ROAD = "volRoad";
    private static final String KEY_VOL_MUSIC = "volMusic";
    private static final String KEY_VOL_MASTER = "volMaster";
    private static final String KEY_HAPTICS = "haptics";
    private static final String KEY_DESIGN_LIVERY = "designLivery";
    private static final String KEY_DESIGN_FINISH = "designFinish";
    private static final String KEY_DESIGN_RIM = "designRim";
    private static final String KEY_RELAY_URL = "driveRelayUrl";
    private static final String KEY_HOST_PASS = "driveHostPass";

    private final SharedPreferences prefs;

    public SettingsManager(Context context) {
        prefs = context.getSharedPreferences(FILE, Context.MODE_PRIVATE);
    }

    public boolean mph() { return prefs.getBoolean(KEY_MPH, false); }
    public void setMph(boolean v) { prefs.edit().putBoolean(KEY_MPH, v).apply(); }

    public boolean leftPedals() { return prefs.getBoolean(KEY_LEFT_PEDALS, false); }
    public void setLeftPedals(boolean v) { prefs.edit().putBoolean(KEY_LEFT_PEDALS, v).apply(); }

    public boolean sensorSteering() { return prefs.getBoolean(KEY_SENSOR, false); }
    public boolean hapticsEnabled() { return prefs.getBoolean(KEY_HAPTICS, true); }
    public void setHapticsEnabled(boolean v) { prefs.edit().putBoolean(KEY_HAPTICS, v).apply(); }
    public void setSensorSteering(boolean v) { prefs.edit().putBoolean(KEY_SENSOR, v).apply(); }

    public int quality() { return prefs.getInt(KEY_QUALITY, 1); }
    public void setQuality(int v) { prefs.edit().putInt(KEY_QUALITY, v).apply(); }

    public int sky() { return prefs.getInt(KEY_SKY, 1); }
    public void setSky(int v) { prefs.edit().putInt(KEY_SKY, v).apply(); }

    public boolean preferVulkan() { return prefs.getBoolean(KEY_VULKAN, false); }
    public void setPreferVulkan(boolean v) { prefs.edit().putBoolean(KEY_VULKAN, v).apply(); }

    public int selectedCar() { return Math.max(0, Math.min(2, prefs.getInt(KEY_CAR, 0))); }
    public void setSelectedCar(int v) {
        prefs.edit().putInt(KEY_CAR, Math.max(0, Math.min(2, v))).apply();
    }

    /** Best time-trial finish time in seconds, or -1 when none recorded. */
    public double bestTrial() {
        float v = prefs.getFloat(KEY_BEST_TRIAL, -1f);
        return v >= 0 ? v : -1;
    }

    public void setBestTrial(double seconds) {
        prefs.edit().putFloat(KEY_BEST_TRIAL, (float) seconds).apply();
    }

    /** Free-drive road bookmark station (journey.js), or 0 when none. */
    public int bookmark() { return prefs.getInt(KEY_BOOKMARK, 0); }
    public void setBookmark(int d) { prefs.edit().putInt(KEY_BOOKMARK, d).apply(); }

    /** Road-race difficulty: 0 = Club, 1 = Pro (race.js). */
    public int difficulty() { return Math.max(0, Math.min(1, prefs.getInt(KEY_DIFFICULTY, 0))); }
    public void setDifficulty(int v) { prefs.edit().putInt(KEY_DIFFICULTY, v).apply(); }

    /** Next photo plate in the loading rotation (plates.js). */
    public int plateIndex() { return prefs.getInt(KEY_PLATE_INDEX, 0); }
    public void setPlateIndex(int i) { prefs.edit().putInt(KEY_PLATE_INDEX, i).apply(); }

    public float volEngine() { return prefs.getFloat(KEY_VOL_ENGINE, .8f); }
    public void setVolEngine(float v) { prefs.edit().putFloat(KEY_VOL_ENGINE, v).apply(); }
    public float volRoad() { return prefs.getFloat(KEY_VOL_ROAD, .8f); }
    public void setVolRoad(float v) { prefs.edit().putFloat(KEY_VOL_ROAD, v).apply(); }
    public float volMusic() { return prefs.getFloat(KEY_VOL_MUSIC, .6f); }
    public void setVolMusic(float v) { prefs.edit().putFloat(KEY_VOL_MUSIC, v).apply(); }
    public float volMaster() { return prefs.getFloat(KEY_VOL_MASTER, 1f); }
    public void setVolMaster(float v) { prefs.edit().putFloat(KEY_VOL_MASTER, v).apply(); }

    /** Car design choices (livery.js): 0..3 livery, 0..2 finish, 0..3 rim. */
    public int designLivery() { return Math.max(0, Math.min(3, prefs.getInt(KEY_DESIGN_LIVERY, 0))); }
    public void setDesignLivery(int v) { prefs.edit().putInt(KEY_DESIGN_LIVERY, v).apply(); }
    public int designFinish() { return Math.max(0, Math.min(2, prefs.getInt(KEY_DESIGN_FINISH, 0))); }
    public void setDesignFinish(int v) { prefs.edit().putInt(KEY_DESIGN_FINISH, v).apply(); }
    public int designRim() { return Math.max(0, Math.min(3, prefs.getInt(KEY_DESIGN_RIM, 0))); }

    /** Relay URL for private drives (the /api/drive server), empty when unset. */
    public String relayUrl() { return prefs.getString(KEY_RELAY_URL, ""); }
    public void setRelayUrl(String v) { prefs.edit().putString(KEY_RELAY_URL, v == null ? "" : v.trim()).apply(); }

    /** This device's host credential for reopening/replacing an invitation. */
    public String hostPass() { return prefs.getString(KEY_HOST_PASS, ""); }
    public void setHostPass(String v) { prefs.edit().putString(KEY_HOST_PASS, v == null ? "" : v).apply(); }
    public void setDesignRim(int v) { prefs.edit().putInt(KEY_DESIGN_RIM, v).apply(); }

    public GameConfig snapshot() {
        return new GameConfig(mph(), leftPedals(), sensorSteering(), quality(), preferVulkan(), selectedCar(),
                false, false, volEngine(), volRoad(), volMusic(), volMaster()).withDifficulty(difficulty());
    }
}
