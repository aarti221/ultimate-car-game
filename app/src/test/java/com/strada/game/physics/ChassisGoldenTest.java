package com.strada.game.physics;

import com.strada.game.vehicle.VehicleState;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

/**
 * Replays the golden chassis scenario generated from the original JS
 * (tools/golden/gen-chassis-golden.mjs) and compares the Java port step by step.
 *
 * <pre>
 *   javac -d build/classes $(find app/src/main/java -name '*.java') \
 *         app/src/test/java/com/strada/game/physics/ChassisGoldenTest.java
 *   java -cp build/classes com.strada.game.physics.ChassisGoldenTest
 * </pre>
 */
public final class ChassisGoldenTest {
    private static final double TICK = 1.0 / 120;
    private static int checks = 0, failures = 0;

    private static final String[] LABELS = {
        "time", "d", "l", "vel", "sideVel", "rot", "yaw", "gear", "rpm", "steer",
        "throttle", "brake", "hand", "pitch", "roll", "heave", "abs", "tcs", "slip",
        "frontSlip", "rearSlip", "frontWheel", "rearWheel",
        "ride.front", "ride.rear", "ride.water", "ride.drag", "ride.pull",
        "ride.frontFade", "ride.rearFade", "ride.ambientC", "ride.wingDownN", "ride.wingDragN",
        "FL.load", "FL.grip", "FL.travel", "FL.pressure", "FL.film", "FL.capacity", "FL.fx", "FL.fy",
        "FR.load", "FR.grip", "FR.travel", "FR.pressure", "FR.film", "FR.capacity", "FR.fx", "FR.fy",
        "RL.load", "RL.grip", "RL.travel", "RL.pressure", "RL.film", "RL.capacity", "RL.fx", "RL.fy",
        "RR.load", "RR.grip", "RR.travel", "RR.pressure", "RR.film", "RR.capacity", "RR.fx", "RR.fy",
    };

    public static void main(String[] args) throws Exception {
        Path csv = Path.of(args.length > 0 ? args[0] : "app/src/test/resources/golden/chassis.csv");
        List<String> lines = Files.readAllLines(csv);
        List<List<double[]>> byCar = new ArrayList<>();
        for (int i = 0; i < 3; i++) byCar.add(new ArrayList<>());
        for (String line : lines) {
            if (line.isBlank()) continue;
            String[] p = line.split(",");
            int car = Integer.parseInt(p[1]);
            double[] values = new double[p.length - 3];
            for (int i = 0; i < values.length; i++) values[i] = Double.parseDouble(p[i + 3]);
            byCar.get(car).add(values);
        }
        for (int carId = 0; carId < 3; carId++) {
            replay(carId, byCar.get(carId));
        }
        System.out.printf("%d checks, %d failures%n", checks, failures);
        if (failures > 0) System.exit(1);
        System.out.println("Chassis golden vectors PASS");
    }

    private static void replay(int carId, List<double[]> expected) {
        VehicleState s = new VehicleState(carId);
        s.d = 500;
        s.l = 1.38;
        s.wetness = 1;
        s.rain = 0;
        s.cover = 0;
        s.lamps = 0;
        s.assistTour = true;
        VehiclePhysics.resetChassis(s);
        VehiclePhysics physics = new VehiclePhysics();
        VehiclePhysics.Controls c = new VehiclePhysics.Controls();
        int steps = 1200;
        int next = 0;
        for (int i = 0; i < steps; i++) {
            double t = i * TICK;
            if (t < 2) c.set(.8, 0, 0, 0);
            else if (t < 4) c.set(1, 0, .4, 0);
            else if (t < 5) c.set(0, 1, .15, 0);
            else if (t < 6) c.set(.2, 0, -.5, 1);
            else c.set(.55, 0, .2, 0);
            s.time += TICK;
            physics.stepChassis(s, c, TICK);
            VehiclePhysics.suspension(s, TICK);
            if (i % 10 == 0) {
                double[] want = expected.get(next++);
                double[] got = snapshot(s);
                for (int k = 0; k < want.length; k++) {
                    double tol = k == 0 ? 1e-12 : 1e-7;
                    close("car" + carId + " step" + i + " " + LABELS[k], got[k], want[k], tol);
                }
            }
        }
        if (next != expected.size()) {
            failures++;
            System.out.println("car" + carId + ": consumed " + next + " of " + expected.size() + " rows");
        }
    }

    private static double[] snapshot(VehicleState s) {
        VehicleState.Ride r = s.ride;
        double[] v = new double[LABELS.length];
        int i = 0;
        v[i++] = s.time; v[i++] = s.d; v[i++] = s.l; v[i++] = s.vel; v[i++] = s.sideVel;
        v[i++] = s.rot; v[i++] = s.yaw; v[i++] = s.gear; v[i++] = s.rpm; v[i++] = s.steer;
        v[i++] = s.throttle; v[i++] = s.brake; v[i++] = s.hand; v[i++] = s.pitch;
        v[i++] = s.roll; v[i++] = s.heave; v[i++] = s.abs; v[i++] = s.tcs; v[i++] = s.slip;
        v[i++] = s.frontSlip; v[i++] = s.rearSlip; v[i++] = s.frontWheel; v[i++] = s.rearWheel;
        v[i++] = r.front; v[i++] = r.rear; v[i++] = r.water; v[i++] = r.drag; v[i++] = r.pull;
        v[i++] = r.frontFade; v[i++] = r.rearFade; v[i++] = r.ambientC;
        v[i++] = r.wingDownN; v[i++] = r.wingDragN;
        for (VehicleState.Wheel w : r.wheels) {
            v[i++] = w.load; v[i++] = w.grip; v[i++] = w.travel; v[i++] = w.pressure;
            v[i++] = w.film; v[i++] = w.capacity; v[i++] = w.fx; v[i++] = w.fy;
        }
        return v;
    }

    private static void close(String what, double got, double want, double tol) {
        checks++;
        double err = Math.abs(got - want);
        if (!(err <= tol)) {
            failures++;
            if (failures <= 30) {
                System.out.printf("FAIL %s: got %.17g want %.17g (err %.3g)%n", what, got, want, err);
            }
        }
    }
}
