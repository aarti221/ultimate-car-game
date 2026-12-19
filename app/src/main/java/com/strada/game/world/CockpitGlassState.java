package com.strada.game.world;

import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PorterDuff;
import android.graphics.PorterDuffXfermode;
import android.graphics.Rect;

import java.util.ArrayList;
import java.util.List;

/**
 * Pure-ish port of cockpit-weather.js createGlassState: wiper sweep
 * clock, mirror wing folds, windshield crease folds from head-on hits,
 * and the laminated fissure canvas (1920x768) painted additively from
 * impact pending points. The body-glass scar sync (crash damage
 * geometry) is not ported; impacts arrive via {@link #impact}.
 */
public final class CockpitGlassState {
    private static final int FISSURE_W = 1920, FISSURE_H = 768;

    public final double[] wing = new double[2];
    public final float[][] folds = {new float[4], new float[4]};
    public final float[] rigA = {1, 0, 0, 0};
    public final float[] rigB = {1, 0, 0, 0};
    public float riseA, riseB;
    public float cracks, rainRate, wetClock, sweep, phase, cruise;

    private final ArrayList<double[]> pending = new ArrayList<>();
    private boolean active;
    private double lastTime = -1;
    private int count;
    private Bitmap fissureBitmap;
    private boolean fissureDirty;

    /** advanceWiper port (one out-and-back cycle per sweep period). */
    public static double advanceWiper(double phase, double lastTime, double t, double rain) {
        double dt = t - lastTime;
        double hz = .535 + rain * .642;
        if (rain > .003) {
            return dt < 0 || dt > .45 || lastTime < 0 ? (t * hz) % 1 : (phase + dt * hz) % 1;
        }
        if (phase > 0 && dt >= 0 && dt < .45 && phase + dt * .836 < 1) return phase + dt * .836;
        return 0;
    }

    /** Impact entry point (barrier hits from the engine). */
    public void impact(double hitX, double hitZ, double deltaV, double sideIn) {
        double side = sideIn != 0 ? sideIn : (hitX != 0 ? Math.signum(hitX) : -1);
        double force = Math.max(0, Math.min(1, (deltaV - 1.9) / 13.1));
        if (force < .09) return;
        active = true;
        boolean headOn = hitZ < -.74;
        if (headOn) {
            int slot = -1;
            for (int i = 0; i < 2; i++) {
                if (folds[i][1] > 0 && Math.abs(folds[i][0] - hitX) < .26) slot = i;
            }
            if (slot < 0) slot = folds[0][1] < folds[1][1] ? 0 : 1;
            float cur = folds[slot][1];
            if (force >= .32 * cur) {
                double mag = Math.min(1, Math.max(force, cur * .97) + Math.min(force, cur) * .253);
                folds[slot][0] = (float) hitX;
                folds[slot][1] = (float) mag;
                folds[slot][2] = (float) Math.max(1.229, Math.min(1.705, -hitZ * .716));
                folds[slot][3] = (float) (8.1 - 4.9 * mag);
            }
        }
        boolean sideHit = Math.abs(hitX) > .702 && hitZ > -.914 && hitZ < .35;
        if (sideHit) {
            int wi = side < 0 ? 0 : 1;
            wing[wi] = Math.min(.83, wing[wi] + force * .682);
        }
        if ((headOn || sideHit) && force > .32 && count < 4) {
            int seed = ((int) (hitX * 82941 + hitZ * 26317 + force * 7919)) ^ ((count + 7) * 12387);
            double strength = Math.max(.18, Math.min(1, (force - .15) / .85));
            boolean door = sideHit && side < 0 && !headOn;
            double xx = door ? 1193 : side < 0 ? 72 : 843;
            double yy = door ? 492 : 682;
            pending.add(new double[]{xx + Math.abs(seed % 27), yy - Math.abs(seed % 55), strength, side, seed, door ? 1 : 0});
            count++;
        }
    }

    public void repair() {
        for (float[] f : folds) java.util.Arrays.fill(f, 0);
        System.arraycopy(new float[]{1, 0, 0, 0}, 0, rigA, 0, 4);
        System.arraycopy(new float[]{1, 0, 0, 0}, 0, rigB, 0, 4);
        riseA = riseB = 0;
        wing[0] = wing[1] = 0;
        pending.clear();
        count = 0;
        active = false;
        cracks = 0;
        if (fissureBitmap != null) {
            Canvas c = new Canvas(fissureBitmap);
            c.drawColor(Color.BLACK, PorterDuff.Mode.CLEAR);
            fissureDirty = true;
        }
    }

    private void alignMirrors() {
        float[][] rigs = {rigA, rigB};
        float[] rises = new float[2];
        for (int i = 0; i < 2; i++) {
            double side = i == 0 ? -1 : 1;
            float[] pose = rigs[i];
            if (wing[i] > 0) {
                double a = wing[i], c = Math.cos(a), t = -side * Math.sin(a);
                double x = .859 * side, z = -.595;
                pose[0] = (float) c;
                pose[1] = (float) t;
                pose[2] = (float) (x * (1 - c) - z * t);
                pose[3] = (float) (z * (1 - c) + x * t);
                rises[i] = (float) (-a * .029);
            } else {
                pose[0] = 1; pose[1] = 0; pose[2] = 0; pose[3] = 0;
                rises[i] = 0;
            }
        }
        riseA = rises[0];
        riseB = rises[1];
    }

    public void update(double time, double rain, double vel, double bodyWear, double damage, boolean wrecked) {
        if (active && bodyWear == 0 && damage == 0 && !wrecked) repair();
        alignMirrors();
        if (!pending.isEmpty()) {
            if (fissureBitmap == null) {
                fissureBitmap = Bitmap.createBitmap(FISSURE_W, FISSURE_H, Bitmap.Config.ARGB_8888);
                Canvas c = new Canvas(fissureBitmap);
                c.drawColor(Color.BLACK);
            }
            Canvas ctx = new Canvas(fissureBitmap);
            for (double[] p : pending) {
                fracture(ctx, p[0], p[1], p[2], p[3], (int) p[4], p[5] > .5);
            }
            cracks = 1;
            fissureDirty = true;
            pending.clear();
        }
        double r = Math.max(0, Math.min(1, rain));
        phase = (float) advanceWiper(phase, lastTime, time, r);
        lastTime = time;
        sweep = (float) ((1 - Math.cos(phase * Math.PI * 2)) * .5);
        rainRate = (float) r;
        wetClock = (float) (time % 2048);
        cruise = (float) Math.max(0, Math.min(1, Math.abs(vel) / 54));
    }

    public Bitmap fissureBitmap() { return fissureBitmap; }
    public boolean consumeFissureDirty() {
        boolean d = fissureDirty;
        fissureDirty = false;
        return d;
    }

    // ------------------------------------------------------------- fracture

    private void fracture(Canvas ctx, double x, double y, double strength, double side, int seed, boolean door) {
        Route.Rand rand = Route.random(seed);
        double angle0 = door ? -.853 : side < 0 ? -.665 : -Math.PI + .703;
        List<double[][]> lines = new ArrayList<>();
        List<Double> weights = new ArrayList<>();
        List<double[][]> main = new ArrayList<>();
        double deep = door ? 0 : Math.max(0, Math.min(1, (strength - .29) * 1.61));
        int spokes = (int) Math.round(3 + strength * 9);
        for (int i = 0; i < spokes; i++) {
            double a = angle0 - 1.42 + ((i + rand.next() * .54) / spokes) * 2.87;
            double length = (door ? 154 : 354 + 239 * deep) * strength * (.318 + rand.next() * .88);
            main.add(filament(rand, x, y, a, length, .709 + rand.next() * .759, 0, lines, weights));
        }
        for (int i = 1; i < main.size(); i++) {
            double[][] a = lines.get(lineIndexOf(lines, main.get(i - 1)));
            double[][] b = lines.get(lineIndexOf(lines, main.get(i)));
            if (a == null || b == null) continue;
            for (int j = 1; j <= 6; j++) {
                int index = (int) Math.round((j + rand.next()) * .086 * Math.min(a.length, b.length));
                if (index < 1 || index >= a.length - 1 || index >= b.length - 1 || rand.next() < .36) continue;
                double sx = a[index][0], sy = a[index][1];
                double ex = b[index][0], ey = b[index][1];
                double mx = (sx + ex) * .5 + (rand.next() - .5) * 6;
                double my = (sy + ey) * .5 + (rand.next() - .5) * 9;
                lines.add(new double[][]{{sx, sy}, {mx, my}, {ex, ey}});
                weights.add(.414 + rand.next() * .516);
            }
        }
        if (deep > 0) {
            for (int i = 0; i < 3; i++) {
                double elevation = (.47 + i * .395) + (rand.next() - .5) * .24;
                double angle = side < 0 ? -elevation : elevation - Math.PI;
                double[][] trace = filament(rand, x, y, angle, deep * (658 + rand.next() * 173), 1.21 + rand.next() * .53, 0, lines, weights);
                for (int j = 2; j < trace.length - 1; j++) {
                    if (rand.next() > .13) continue;
                    filament(rand, trace[j][0], trace[j][1],
                            angle + (rand.next() < .5 ? 1 : -1) * (.32 + rand.next() * .57),
                            deep * (36 + rand.next() * 109) * (1 - (double) j / trace.length),
                            .71 + rand.next() * .4, 1, lines, weights);
                }
            }
        }
        ctx.save();
        ctx.clipRect(door ? (side < 0 ? 1152 : 1536) : 0, 0, door ? (side < 0 ? 1536 : 1920) : 1152, FISSURE_H);
        Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        paint.setXfermode(new PorterDuffXfermode(PorterDuff.Mode.ADD));
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeJoin(Paint.Join.ROUND);
        Object[][] passes = {
                {Color.parseColor("#00002b"), 0.0, 0.0, 2.4},
                {Color.parseColor("#00bf00"), .96, .79, 1.25},
                {Color.parseColor("#f10000"), 0.0, 0.0, 1.08}};
        for (Object[] pass : passes) {
            paint.setColor((Integer) pass[0]);
            double dx = (Double) pass[1], dy = (Double) pass[2], w = (Double) pass[3];
            for (int li = 0; li < lines.size(); li++) {
                double[][] pts = lines.get(li);
                paint.setStrokeWidth((float) (w * weights.get(li)));
                Path path = new Path();
                path.moveTo((float) (pts[0][0] + dx), (float) (pts[0][1] + dy));
                for (int j = 1; j < pts.length; j++) path.lineTo((float) (pts[j][0] + dx), (float) (pts[j][1] + dy));
                ctx.drawPath(path, paint);
            }
        }
        ctx.restore();
        paint.setXfermode(null);
    }

    private static int lineIndexOf(List<double[][]> lines, double[][] pts) {
        for (int i = 0; i < lines.size(); i++) if (lines.get(i) == pts) return i;
        return -1;
    }

    private double[][] filament(Route.Rand rand, double sx, double sy, double angle, double dist,
                                double weight, int level, List<double[][]> lines, List<Double> weights) {
        List<double[]> pts = new ArrayList<>();
        pts.add(new double[]{sx, sy});
        int n = Math.max(2, (int) Math.round(dist / 9));
        double xx = sx, yy = sy, a = angle;
        for (int i = 1; i <= n; i++) {
            a += (rand.next() - .5) * .35 + .053 * (angle - a);
            double theta = a + (rand.next() - .5) * .24;
            double step = dist / n * (.64 + .65 * rand.next());
            xx += Math.cos(theta) * step;
            yy += Math.sin(theta) * step;
            pts.add(new double[]{xx, yy});
            if (level < 2 && i > 1 && i < n - 1 && rand.next() < (level == 1 ? .05 : .093)) {
                int sign = rand.next() > .5 ? 1 : -1;
                double reach = (.18 + .56 * rand.next()) * dist * (1 - (double) i / n);
                filament(rand, xx, yy, a + sign * (.436 + rand.next() * .674), reach, weight * .614, level + 1, lines, weights);
            }
        }
        double[][] arr = pts.toArray(new double[0][]);
        lines.add(arr);
        weights.add(weight);
        return arr;
    }
}
