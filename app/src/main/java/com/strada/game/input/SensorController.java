package com.strada.game.input;

import android.content.Context;
import android.hardware.Sensor;
import android.hardware.SensorEvent;
import android.hardware.SensorEventListener;
import android.hardware.SensorManager;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;

/**
 * Optional tilt steering. Rotates the device like a steering wheel around the
 * axis perpendicular to the screen; the neutral angle is captured when the
 * controller starts. Experimental: off unless enabled in Settings.
 */
public final class SensorController implements SensorEventListener {
    private final SensorManager sensors;
    private final Sensor accelerometer;
    private final InputManager input;
    private boolean running;
    private double neutral = Double.NaN;
    private float smooth;

    public SensorController(Context context, InputManager input) {
        this.sensors = (SensorManager) context.getSystemService(Context.SENSOR_SERVICE);
        this.accelerometer = sensors == null ? null : sensors.getDefaultSensor(Sensor.TYPE_ACCELEROMETER);
        this.input = input;
    }

    public boolean available() { return accelerometer != null; }

    public void start() {
        if (accelerometer == null || running) return;
        neutral = Double.NaN;
        try {
            if (sensors.registerListener(this, accelerometer, SensorManager.SENSOR_DELAY_GAME,
                    new Handler(Looper.getMainLooper()))) {
                running = true;
            } else {
                Log.w("StradaSensor", "Accelerometer listener registration refused");
            }
        } catch (RuntimeException e) {
            running = false;
            Log.w("StradaSensor", "Accelerometer unavailable; tilt steering disabled", e);
            input.clearSensor();
        }
    }

    public void stop() {
        running = false;
        try {
            if (sensors != null) sensors.unregisterListener(this);
        } catch (RuntimeException ignored) { }
        input.clearSensor();
    }

    @Override
    public void onSensorChanged(SensorEvent event) {
        if (event.sensor.getType() != Sensor.TYPE_ACCELEROMETER) return;
        float gx = event.values[0], gy = event.values[1];
        double roll = Math.atan2(gx, -gy);
        if (Double.isNaN(neutral)) neutral = roll;
        double delta = roll - neutral;
        smooth += (float) ((delta - smooth) * .35);
        input.setSensorSteer(smooth / .35);
    }

    @Override
    public void onAccuracyChanged(Sensor sensor, int accuracy) { }
}
