package com.strada.game.world;

import com.strada.game.vehicle.VehicleState;

import java.util.Arrays;

/** Validates hide grain bake, grip posing and cockpit dial readings. */
public final class CockpitSystemsTest {
    private static int checks, failures;

    public static void main(String[] args) {
        byte[] hide = HideGrainData.bakeRgba();
        check("hide size", hide.length == 256 * 256 * 4);
        check("hide deterministic", Arrays.equals(hide, HideGrainData.bakeRgba()));
        boolean varied = false;
        int first = hide[2] & 0xff;
        for (int i = 2; i < hide.length; i += 401) if ((hide[i] & 0xff) != first) varied = true;
        check("hide varied", varied);

        GripPose grip = new GripPose();
        grip.pose(0, 0);
        check("rest palm identity", Math.abs(grip.palms[0][3] - 1) < .001 && Math.abs(grip.gripCurve[0]) < 1e-9);
        grip.pose(0, 3.0);
        check("lock palm unit", unit(grip.palms[0]) && unit(grip.palms[1]));
        check("lock curve bounded", Math.abs(grip.gripCurve[0]) <= .009 && Math.abs(grip.gripCurve[1]) <= .009);
        check("wrists finite", finite(grip.wrists[0]) && finite(grip.wrists[1]));
        grip.pose(1, -2.0);
        check("track pose finite", unit(grip.palms[0]) && finite(grip.sleeves[1]));

        VehicleState s = new VehicleState(0);
        float[] dial = new float[4];
        CockpitReadings.mechanicalReadings(s, false, dial);
        check("rpm dial swept", dial[0] > Math.PI * .716 && dial[0] < Math.PI * 2.284);
        s.rpm = 8000;
        CockpitReadings.mechanicalReadings(s, false, dial);
        check("rpm dial max", Math.abs(dial[0] - Math.PI * 2.284) < .001);
        s.manual = true;
        s.gear = 3;
        s.shiftLength = .2;
        s.shift = .1;
        float[] paddle = new float[2];
        CockpitReadings.paddleTravel(s, paddle);
        check("paddle pull", paddle[1] > .5 && paddle[0] == 0);
        float[] controls = new float[4];
        CockpitReadings.consoleTravel(s, 2, controls);
        check("console lever mid-throw", controls[2] > -.055 && controls[2] < 0);
        check("clutch travel", CockpitReadings.clutchTravel(s, 2) >= 0);

        System.out.printf("%d checks, %d failures%n", checks, failures);
        if (failures > 0) System.exit(1);
        System.out.println("Cockpit systems PASS");
    }

    private static boolean unit(double[] q) {
        double len = Math.sqrt(q[0] * q[0] + q[1] * q[1] + q[2] * q[2] + q[3] * q[3]);
        return Math.abs(len - 1) < .001;
    }

    private static boolean finite(double[] a) {
        for (double v : a) if (!Double.isFinite(v)) return false;
        return true;
    }

    private static void check(String name, boolean ok) {
        checks++;
        if (!ok) {
            failures++;
            System.out.println("FAIL " + name);
        }
    }
}
