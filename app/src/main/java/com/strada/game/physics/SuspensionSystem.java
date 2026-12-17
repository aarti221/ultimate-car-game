package com.strada.game.physics;

import com.strada.game.vehicle.VehicleData;
import com.strada.game.vehicle.VehicleState;
import com.strada.game.vehicle.VehicleState.Ride;
import com.strada.game.vehicle.VehicleState.Wheel;
import com.strada.game.world.Route;

import static com.strada.game.world.Route.clamp;
import static com.strada.game.world.Route.mix;
import static com.strada.game.world.Route.noise;
import static com.strada.game.world.Route.ranges;
import static com.strada.game.world.Route.smooth;

/**
 * Four-contact suspension and tyre surface sampler, ported from
 * {@code src/ride.js}. Called once per physics substep. All heights, travel
 * and distances are metres; {@code load} values are fractions of the total
 * normal force.
 */
public final class SuspensionSystem {
    private SuspensionSystem() {}

    public static void resetRide(VehicleState s) {
        double[] p = VehicleData.PATCHES[s.carId];
        // The original rounds the hub coordinates to float32 (Math.fround)
        // before adding the 34 mm wet tread offset.
        double x = (float) p[0] + .034, f = (float) p[1], r = (float) p[2];
        Ride ride = new Ride();
        ride.wheels = new Wheel[]{
            wheel(-x, f), wheel(x, f), wheel(-x, r), wheel(x, r),
        };
        ride.burstMask = 0; ride.front = ride.rear = 0; ride.frontSplit = ride.rearSplit = 0;
        ride.track = x * 2; ride.water = ride.drag = 0;
        ride.frontShock = ride.leftShock = ride.rack = 0;
        ride.frontRate = ride.leftRate = ride.rackRate = 0;
        ride.pull = ride.shoulder = ride.heave = ride.pitch = ride.roll = ride.vibration = 0;
        s.ride = ride;
        BrakeThermals.resetRotors(s);
        BrakeThermals.resetWing(s);
    }

    private static Wheel wheel(double x, double z) {
        Wheel w = new Wheel(x, z);
        Casing.newCasing(w);
        return w;
    }

    /** A hull impulse changes sprung-mass velocity immediately. */
    public static void impactRide(VehicleState s, VehicleData.Setup cfg, double roll,
                                  double pitch, double fore, double side, double u, double v) {
        Ride ride = s.ride;
        if (ride == null) return;
        ride.frontRate = clamp(ride.frontRate - 6.12 * pitch, -7.12, 7.12);
        ride.leftRate = clamp(ride.leftRate + 4.57 * roll, -8.6, 8.6);
        double arch = smooth(.14, .74, fore / cfg.nose) * smooth(.18, .92, Math.abs(side));
        double kick = arch * (v * .344 - u * side * .155) / cfg.spring;
        ride.rackRate = clamp(ride.rackRate + kick, -3.1, 3.1);
    }

    private static void settle(Ride ride, String position, String rate, double k, double dt, double e) {
        double x = read(ride, position), v = read(ride, rate);
        double delta = (v + k * x) * dt;
        write(ride, position, (x + delta) * e);
        write(ride, rate, (v - k * delta) * e);
        if (Math.abs(read(ride, position)) + Math.abs(read(ride, rate)) < 1e-7) {
            write(ride, position, 0);
            write(ride, rate, 0);
        }
    }

    private static double read(Ride ride, String key) {
        return switch (key) {
            case "frontShock" -> ride.frontShock;
            case "frontRate" -> ride.frontRate;
            case "leftShock" -> ride.leftShock;
            case "leftRate" -> ride.leftRate;
            case "rack" -> ride.rack;
            case "rackRate" -> ride.rackRate;
            default -> throw new IllegalArgumentException(key);
        };
    }

    private static void write(Ride ride, String key, double value) {
        switch (key) {
            case "frontShock" -> ride.frontShock = value;
            case "frontRate" -> ride.frontRate = value;
            case "leftShock" -> ride.leftShock = value;
            case "leftRate" -> ride.leftRate = value;
            case "rack" -> ride.rack = value;
            case "rackRate" -> ride.rackRate = value;
            default -> throw new IllegalArgumentException(key);
        }
    }

    private static void impactResponse(Ride ride, VehicleData.Setup cfg, double dt) {
        if (ride.frontShock != 0 || ride.leftShock != 0 || ride.frontRate != 0 || ride.leftRate != 0) {
            double k = 18.9 * cfg.spring, e = Math.exp(-k * dt);
            settle(ride, "frontShock", "frontRate", k, dt, e);
            settle(ride, "leftShock", "leftRate", k, dt, e);
        }
        if (ride.rack != 0 || ride.rackRate != 0) {
            double k = 26.5 * cfg.spring;
            settle(ride, "rack", "rackRate", k, dt, Math.exp(-k * dt));
        }
    }

    /** Integral of a unit triangular tyre footprint. */
    private static double integral(double x) {
        if (x <= -1) return 0;
        if (x >= 1) return 1;
        return x < 0 ? .5 * (1 + x) * (1 + x) : 1 - .5 * (1 - x) * (1 - x);
    }

    private static double pulse(double before, double now, double line, double width) {
        if (Math.abs(now - line) > width + Math.abs(now - before)) return 0;
        double p = (before - line) / width, q = (now - line) / width;
        if (Math.abs(q - p) < 1e-5) return Math.max(0, 1 - Math.abs(q));
        return clamp((integral(q) - integral(p)) / (q - p), 0, 1);
    }

    private static double seam(double before, double d, double[] bridge) {
        double mark = Bays.nearestJoint(bridge, d);
        boolean end = mark == bridge[0] || mark == bridge[1];
        return end ? .72 * pulse(before, d, mark, .385) : pulse(before, d, mark, .215);
    }

    private static double split(Wheel left, Wheel right, double total) {
        return 2 * left.load * right.load * (left.grip - right.grip)
            / ((left.load + right.load) * total);
    }

    /**
     * Samples every contact patch and updates tyre loads, grip, drag, pull,
     * pitch, roll, heave and vibration.
     *
     * @param weightF friction-weighted front share target
     * @param g total normal acceleration at the tyres
     */
    public static Ride sampleRide(VehicleState s, VehicleData.Setup cfg, double dt,
                                  double speed, double cy, double sy, double weightF, double g) {
        Ride ride = s.ride;
        Wheel[] wheels = ride.wheels;
        impactResponse(ride, cfg, dt);
        weightF = clamp(weightF + ride.frontShock, .172, .84);
        double[] bridge = ranges(s.d, Route.BRIDGES, 5);
        double wet = s.wetness * (1 - .64 * s.lamps);
        VehicleState.WaterSampler sampler = wet > 0 ? s.sampleWater : null;
        double loss = .016 + .073 * smooth(7, 47, speed) + .012 * s.rain;
        double filmDrag = Math.min(.51, .000138 * speed * speed);
        double join = 1 - Math.exp(-dt * (19 + speed * 2.7));
        double shed = 1 - Math.exp(-dt * (12 + speed * 1.35));
        double left = clamp(.5 + s.ay * cfg.height / (ride.track * g) + ride.leftShock, .171, .829);
        double move = smooth(.3, 4.2, speed + Math.abs(s.sideVel));
        double follow = 1 - Math.exp(-dt * 57);
        double filter = 1 - .77 * smooth(27, 78, speed);
        double sum = 0, edge = 0;
        for (int i = 0; i < 4; i++) {
            Wheel w = wheels[i];
            double axle = i < 2 ? weightF : 1 - weightF;
            double load = axle * (i % 2 == 1 ? 1 - left : left);
            double d = s.d - (w.z * cy + w.x * sy);
            double l = s.l + (w.x * cy - w.z * sy);
            double previous = Math.abs(w.d - d) < 1.5 ? w.d : d;
            w.d = d;
            w.l = l;
            double lane = Math.abs(l);
            w.shoulder = smooth(3.71, 4.36, lane);
            edge = Math.max(edge, w.shoulder);
            double dash = Math.abs(((d + 5) % 9 + 9) % 9 - 4.5);
            w.paint = 1 - smooth(.019, .151, Math.abs(lane - 3.937))
                + (1 - smooth(.019, .151, lane)) * (1 - smooth(1.63, 1.78, dash));
            double sample = sampler != null ? sampler.sample(l, d) : 0;
            w.puddle = Double.isFinite(sample) ? clamp(sample, 0, 1) * wet : 0;
            w.film = wet > 0 ? mix(w.film, w.puddle, w.puddle > w.film ? join : shed) : 0;
            w.stud = lane > 3.86 ? RoadDetail.shoulderContact(previous, d, l, w) : 0;
            if (w.film > .34) {
                double nominal = i < 2 ? cfg.front : 1 - cfg.front;
                double extra = 7 * (1 - clamp(2 * load / nominal, .43, 1.73)) + 4 * (1 - w.pressure);
                w.skim = smooth(.34, .96, w.film) * smooth(VehicleData.SKIM_START[s.carId], 64, speed + extra);
            } else w.skim = 0;
            w.grip = 1 - .238 * w.shoulder - .042 * wet * w.paint - loss * w.film
                - .036 * w.stud * wet - .202 * w.skim;
            w.drag = filmDrag * w.film + .076 * speed * w.shoulder + .176 * w.skim;

            w.joint = bridge != null ? seam(previous, d, bridge) : 0;
            double deck = bridge != null ? smooth(0, 3, Math.min(d - bridge[0], bridge[1] - d)) : 0;
            double broad = noise(d * .122 + 73, l * .19) * .0053;
            double grain = noise(d * .437, l * .59 - 123) * .00235;
            double fine = noise(d * 1.18 + 13, l * 1.263) * (.0011 + w.shoulder * .014) * filter;
            w.relief = move * ((broad + grain + fine) * (1 - .491 * deck) + .00093 * w.paint
                - .0063 * w.joint - .0012 * w.shoulder + .0082 * w.stud * (.44 + .56 * filter));
            Casing.stepCasing(s, w, i, dt, speed, load, move);
            double damage = s.tyreDamage[i];
            if (damage > 0) {
                w.leak = smooth(.43, .934, damage);
                w.pressure = Math.min(w.pressure, 1 - smooth(.773, .975, damage));
                double target = 1 - w.leak;
                w.pressure = mix(w.pressure, Math.min(target, w.pressure),
                    1 - Math.exp(-dt * (.29 + speed * .039 + 2.7 * Math.pow(w.leak, 4))));
                double flat = 1 - w.pressure;
                w.grip *= 1 - .113 * damage - .347 * flat;
                w.drag += speed * (.012 * damage + .061 * flat);
                double phase = i < 2 ? s.frontWheel : s.rearWheel;
                w.relief -= flat * (.009 + .008 * move * Math.sin(phase));
            }
            double deflection = w.relief - w.travel;
            w.travel += deflection * follow;
            w.load = load * (1 + clamp(deflection * 6.5, -.06, .06));
            sum += w.load;
        }

        double drag = 0, pull = 0, water = 0, rough = 0;
        for (Wheel w : wheels) {
            w.load /= sum;
            drag += w.drag * w.load;
            pull += w.drag * w.load * w.x;
            water += w.film * w.load;
            rough += (w.relief - w.travel) * w.load;
        }
        Wheel fl = wheels[0], fr = wheels[1], rl = wheels[2], rr = wheels[3];
        ride.front = fl.load * fl.grip + fr.load * fr.grip;
        ride.rear = rl.load * rl.grip + rr.load * rr.grip;
        ride.frontSplit = split(fl, fr, ride.front);
        ride.rearSplit = split(rl, rr, ride.rear);
        ride.shoulder = edge;
        ride.water = water;
        ride.drag = drag;
        ride.pull = pull;
        s.curb = smooth(.23, 1, edge) * smooth(1, 15, speed);
        double lf = fl.travel - fl.fold, rf = fr.travel - fr.fold;
        double lb = rl.travel - rl.fold, rb = rr.travel - rr.fold;
        double f = (lf + rf) * .5, r = (lb + rb) * .5;
        ride.pitch = (f - r) / cfg.wb;
        ride.roll = (rf + rb - lf - lb) * .5 / ride.track;
        ride.heave = weightF * f + (1 - weightF) * r;
        double vibration = clamp((rough * 1.18 + ride.heave * .48) * smooth(2, 27, speed), -.008, .008);
        ride.vibration = mix(ride.vibration, vibration, 1 - Math.exp(-36 * dt));
        return ride;
    }
}
