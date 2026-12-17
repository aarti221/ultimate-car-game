package com.strada.game.physics;

import com.strada.game.vehicle.VehicleState;
import com.strada.game.world.Route;

import static com.strada.game.world.Route.clamp;
import static com.strada.game.world.Route.mix;
import static com.strada.game.world.Route.smooth;

/**
 * Brake rotor/core thermal model and active rear wing, ported from the
 * original {@code src/thermals.js}.
 */
public final class BrakeThermals {
    private BrakeThermals() {}

    public static final class BrakeSet {
        public final double front, rear, skin, link, duct, area, soft, hot, loss;
        BrakeSet(double front, double rear, double skin, double link, double duct,
                 double area, double soft, double hot, double loss) {
            this.front = front; this.rear = rear; this.skin = skin; this.link = link;
            this.duct = duct; this.area = area; this.soft = soft; this.hot = hot;
            this.loss = loss;
        }
    }

    public static final BrakeSet[] BRAKE_SETS = {
        new BrakeSet(4650, 4070, .148, 237, 1, .082, 433, 698, .49),
        new BrakeSet(5090, 4550, .167, 316, 1.26, .091, 527, 799, .43),
        new BrakeSet(3220, 2900, .132, 172, .81, .061, 395, 623, .533),
    };

    private static double ambient(VehicleState s, double height, double shade) {
        return 23 - .0065 * height - 1.85 * s.wetness - 3.1 * s.rain
            - 2.2 * s.cover - 1.4 * shade;
    }

    public static void resetRotors(VehicleState s) {
        VehicleState.Ride ride = s.ride;
        ride.ambientC = ambient(s, Route.altitude(s.d), Route.tunnelShade(s.d));
        ride.frontFade = ride.rearFade = ride.fadeBiasF = ride.fadeBiasR = 0;
        for (VehicleState.Wheel w : ride.wheels) {
            w.rotorC = w.coreC = ride.ambientC;
            w.brakeJ = w.rotorGlow = w.fade = 0;
        }
    }

    private static double leftShare(VehicleState.Wheel l, VehicleState.Wheel r, double use) {
        double a = 1 - l.fade, b = 1 - r.fade;
        double x = a * l.load * l.grip, y = b * r.load * r.grip;
        return x + y > 0 ? mix(a / (a + b), x / (x + y), use) : a / (a + b);
    }

    private static void advanceDisc(VehicleState.Wheel w, double dt, BrakeSet pack,
                                    double capacity, double watts, double air, double flow,
                                    double spray, double rain, double water, double glowRate) {
        double skin = pack.skin, link = pack.link, area = pack.area;
        double face = capacity * skin, bulk = capacity - face;
        double before = w.rotorC, dry = 1.97 + flow * .47;
        double mist = rain + spray * (water + 46 * w.film);
        double flux = watts - link * (before - w.coreC) - (dry + mist) * (before - air);
        double mid = before + .5 * dt * flux / face;
        double surf = mid + 273.15, env = air + 273.15;
        double radiation = 5.6704e-8 * area * (surf + env) * (surf * surf + env * env);
        double wet = mist * (1 - .51 * smooth(270, 610, mid));
        double outer = dry + radiation + wet;
        double inner = 2.37 + flow * .53 + mist * .126;
        double halfFace = Math.exp(-.5 * dt * outer / face);
        double halfCore = Math.exp(-.5 * dt * inner / bulk);
        double heat = watts * (1 - halfFace) / outer;
        double x = (w.rotorC - air) * halfFace + heat;
        double y = (w.coreC - air) * halfCore;
        double exchange = (x - y) * (1 - Math.exp(-link * dt * (1 / face + 1 / bulk)));
        x -= exchange * (1 - skin);
        y += exchange * skin;
        w.rotorC = air + x * halfFace + heat;
        w.coreC = air + y * halfCore;
        w.brakeJ += watts * dt;
        w.rotorGlow = mix(w.rotorGlow, smooth(420, 820, .5 * (before + w.rotorC)), glowRate);
        if (w.rotorGlow < 1e-6) w.rotorGlow = 0;
        double pad = .424 * w.rotorC + .576 * w.coreC;
        w.fade = pack.loss * smooth(pack.soft, pack.hot, pad);
    }

    /**
     * @param front/rear achieved braking force per kg after tyre saturation
     * @param speedF/speedR rolling speeds in the direction of travel (m/s)
     * @param turn signed turn rate, @param steerCos front axle cosine
     */
    public static void stepBrakes(VehicleState s, double dt, double front, double rear,
                                  double speedF, double speedR, double turn, double steerCos,
                                  double useF, double useR, Double frontLeft, Double rearLeft) {
        VehicleState.Ride ride = s.ride;
        BrakeSet pack = BRAKE_SETS[s.carId];
        VehicleState.Wheel fl = ride.wheels[0], fr = ride.wheels[1];
        VehicleState.Wheel rl = ride.wheels[2], rr = ride.wheels[3];
        double shareF = frontLeft != null ? frontLeft : leftShare(fl, fr, useF);
        double shareR = rearLeft != null ? rearLeft : leftShare(rl, rr, useR);
        double forceF = front * s.car().weight * .9 * (1 - .073 * s.abs);
        double forceR = rear * s.car().weight * .9 * (1 - .075 * s.abs) * (1 - s.hand);
        double deltaR = turn * ride.track * .5, deltaF = deltaR * steerCos;
        double speed = Math.abs(speedR);
        double air = ride.ambientC;
        double flow = pack.duct * .917 * Math.pow(speed, .814);
        double spray = smooth(.3, 21, speed);
        double water = 2.6 * s.wetness * (1 - .64 * s.lamps) + 11.4 * s.rain;
        double glowRate = 1 - Math.exp(-dt * 12.7);
        double frontDuct = flow * 1.12, rearDuct = flow * .88;
        advanceDisc(fl, dt, pack, pack.front, forceF * shareF * Math.max(0, speedF + deltaF), air, frontDuct, spray, s.rain, water, glowRate);
        advanceDisc(fr, dt, pack, pack.front, forceF * (1 - shareF) * Math.max(0, speedF - deltaF), air, frontDuct, spray, s.rain, water, glowRate);
        advanceDisc(rl, dt, pack, pack.rear, forceR * shareR * Math.max(0, speedR + deltaR), air, rearDuct, spray, s.rain, water, glowRate);
        advanceDisc(rr, dt, pack, pack.rear, forceR * (1 - shareR) * Math.max(0, speedR - deltaR), air, rearDuct, spray, s.rain, water, glowRate);
        ride.frontFade = (fl.fade + fr.fade) * .5;
        ride.rearFade = (rl.fade + rr.fade) * .5;
        ride.fadeBiasF = (fl.fade - fr.fade) / (2 - fl.fade - fr.fade);
        ride.fadeBiasR = (rl.fade - rr.fade) / (2 - rl.fade - rr.fade);
    }

    public static void resetWing(VehicleState s) {
        VehicleState.Ride ride = s.ride;
        ride.wingTravel = 1;
        ride.wingStroke = s.carId == 0 ? smooth(16, 40, s.vel) : 0;
        ride.wingAttack = s.carId == 0 ? smooth(.55, .95, s.brake) * smooth(19, 33, s.vel) : 0;
        ride.wingBrake = ride.wingStroke * ride.wingAttack;
        ride.wingDragN = ride.wingDownN = 0;
    }

    public static void stepAero(VehicleState s, double dt) {
        VehicleState.Ride ride = s.ride;
        double height = Route.altitude(s.d);
        ride.ambientC = ambient(s, height, s.lamps);
        if (s.carId != 0) return;
        double cruise = smooth(16, 40, s.vel);
        double pressure = smooth(.55, .95, s.brake) * smooth(19, 33, s.vel);
        double stroke = ride.wingStroke, attack = ride.wingAttack;
        double travel = Double.isFinite(ride.wingTravel) ? clamp(ride.wingTravel, 0, 1) : 1;
        ride.wingStroke = mix(stroke, cruise, 1 - Math.exp(-dt * (cruise > stroke ? 4.7 : 2.9)));
        ride.wingAttack = mix(attack, pressure, 1 - Math.exp(-dt * (pressure > attack ? 11 : 5)));
        if (ride.wingStroke < 1e-5) ride.wingStroke = 0;
        if (ride.wingAttack < 1e-5) ride.wingAttack = 0;
        ride.wingBrake = ride.wingStroke * ride.wingAttack;
        double density = 1.225 * (288.15 / (ride.ambientC + 273.15)) * (1 - .000118 * height);
        double pressurePa = .5 * density * Math.max(0, s.vel) * Math.max(0, s.vel);
        double blade = ride.wingStroke * travel, brake = ride.wingBrake * travel;
        ride.wingDownN = pressurePa * (.128 * blade + .308 * brake);
        ride.wingDragN = pressurePa * (.018 * blade + .051 * brake + .049 * brake * brake);
    }
}
