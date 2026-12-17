package com.strada.game.physics;

import com.strada.game.vehicle.VehicleData;
import com.strada.game.vehicle.VehicleState;
import com.strada.game.world.Route;

import static com.strada.game.world.Route.clamp;
import static com.strada.game.world.Route.mix;
import static com.strada.game.world.Route.smooth;
import static com.strada.game.world.Route.bank;
import static com.strada.game.world.Route.curve;
import static com.strada.game.world.Route.grade;
import static com.strada.game.world.Route.heading;

/**
 * Vehicle chassis, powertrain and steering, ported from the original
 * {@code src/chassis.js}. Coordinates use forward and right; positive yaw and
 * wheel lock turn right. Force outputs are accelerations (m/s²) after division
 * by vehicle mass.
 */
public final class VehiclePhysics {
    private static final double GRAVITY = 9.81;

    /** Driver controls for one tick. */
    public static final class Controls {
        public double throttle, brake, turn, hand;
        public Controls() {}
        public Controls(double throttle, double brake, double turn, double hand) {
            this.throttle = throttle; this.brake = brake; this.turn = turn; this.hand = hand;
        }
        public void set(double throttle, double brake, double turn, double hand) {
            this.throttle = throttle; this.brake = brake; this.turn = turn; this.hand = hand;
        }
    }

    private final double[] axleOut = new double[6];
    private final double[] powerOut = new double[3];

    public static double damp(double a, double b, double g, double t) {
        return mix(a, b, 1 - Math.exp(-g * t));
    }

    /** Gear selection and engine speed. Returns the coupled engine speed. */
    public static double setRatio(VehicleState s, boolean snap) {
        VehicleData.Setup cfg = s.setup();
        double[] gears = cfg.gears;
        double speed = s.kmh();
        int next = s.vel < -.08 || s.reverseHold > .39 ? -1 : (int) clamp(s.gear, 1, gears.length);
        if (!snap && s.manual && !s.autopilot && next > 0) {
            if (speed < 3.7 && s.throttle < .03 && s.brake > .09) next = 1;
            if (s.request != 0 && s.shift <= 0) {
                int selected = next + s.request;
                if (selected >= 1 && selected <= gears.length) {
                    double fraction = speed / gears[selected - 1];
                    if (s.request < 0 && fraction > .985) {
                        if (s.event != null) s.event.on("shiftLimit", null);
                    } else if (s.request < 0 || fraction > .13) next = selected;
                }
                s.request = 0;
            }
        } else {
            s.request = 0;
            double point = .819 + .15 * s.throttle;
            while (next > 0 && next < gears.length && speed > gears[next - 1] * point) next++;
            while (next > 1 && speed < gears[next - 2] * (.585 + .172 * s.throttle)) next--;
        }
        if (next != s.gear && (snap || next == -1 || s.gear == -1 || s.shift <= 0)) {
            if (!snap && speed > 12 && next > 0) {
                double length = next > s.gear
                        ? (s.carId == 0 ? .151 : s.carId == 1 ? .092 : .243) : .126;
                s.shiftLength = length;
                s.shift = length;
                s.downshift = next < s.gear;
                if (s.event != null) s.event.on("shift", next - s.gear);
            }
            s.gear = next;
        }
        return speed / (s.gear == -1 ? 48 : gears[s.gear - 1]) * cfg.redline;
    }

    public static double setRatio(VehicleState s) { return setRatio(s, false); }

    /** Returns {force, brake, resistance} in m/s². */
    private double[] powertrain(VehicleState s, VehicleData.Setup cfg, double dt) {
        double u = s.vel, speed = Math.abs(u), hand = s.hand;
        if (s.reverseHold > .39) {
            if (s.throttle > .18 || s.brake < .125 || s.wrecked) s.reverseHold = 0;
        } else if (!s.wrecked && s.brake > .47 && speed < .16 && s.throttle < .05
                && hand < .1 && s.d > .04) {
            s.reverseHold += dt;
        } else s.reverseHold = 0;
        s.shift = Math.max(0, s.shift - dt);
        double coupled = setRatio(s, s.wrecked);
        boolean back = s.gear < 0;
        double rev = cfg.redline;
        double throttle = back ? (s.reverseHold > .39 ? s.brake : 0) : s.throttle;
        double brake = s.wrecked ? .845
                : back ? (s.reverseHold < .39 ? Math.max(.22, s.throttle) : 0) : s.brake;
        s.brakeLight = s.wrecked ? 1 : back ? (s.throttle > .18 ? s.throttle : 0) : s.brake;
        s.reverseLight = back && !s.wrecked ? 1 : 0;
        double idle = 917 + Math.sin(8.7 * s.time) * 27 + Math.sin(14.5 * s.time) * 14
                + s.engineDamage * (Math.sin(31.3 * s.time) * 65 + Math.sin(11.9 * s.time) * 42);
        double clutch = Math.max(idle, idle + throttle * (2230 + hand * 2290) - speed * 119);
        double revFlare = s.tcs * 210 + hand * throttle * 1248;
        boolean paddle = s.manual && !s.autopilot && !s.wrecked && !back;
        double match = paddle && s.downshift && s.shift > 0
                ? Math.sin(Math.PI * s.shift / s.shiftLength) : 0;
        double rpm = s.wrecked ? idle
                : clamp(Math.max(clutch, coupled + revFlare + match * 267), 810, rev);
        s.rpm = damp(s.rpm, rpm, s.shift > 0 ? 24 : 14, dt);
        double load = s.rpm / rev;
        double opening = paddle
                ? Math.max(throttle * (1 - smooth(.968, 1, Math.max(load, coupled / rev))), match * .15)
                : throttle * (1 - smooth(.952, 1.008, load));
        double boostLag = opening > s.driveLoad ? 1 / cfg.delivery : 20;
        s.driveLoad = damp(s.driveLoad, opening, boostLag, dt);
        double shiftCut = s.shift > 0
                ? smooth(1, .77, s.shift / s.shiftLength) * smooth(.03, .59, s.shift / s.shiftLength)
                : 0;
        double torque = (.735 + .465 * Math.sin(clamp((load + .13) * 2.522, 0, Math.PI))) * cfg.boost;
        VehicleData.Car car = s.car();
        double hp = car.power;
        double power = hp * 745.7 * .893 / car.weight;
        double coupledSpeed = cfg.gears[Math.max(0, s.gear - 1)] / 3.6;
        double demand = back
                ? -s.driveLoad * 5.31 * smooth(11.9, 10.43, speed)
                : s.driveLoad * power * torque / coupledSpeed * (1 - .83 * shiftCut)
                    * smooth(car.speed + 2, car.speed - 5, s.kmh());
        double drag = power / Math.pow(car.speed / 3.6, 3) * speed * speed * .89
                + s.ride.wingDragN / car.weight;
        double rolling = .129 + .005 * speed + s.ride.drag;
        double scrub = s.scrape * (.34 + .076 * speed + (.00083 + .00126 * s.grinding) * speed * speed);
        double bent = s.bodyWear * (.271 + .000546 * speed * speed);
        double resist = drag + rolling + scrub + bent + (1 - throttle) * (.373 + .692 * load) + hand * .29;
        double force = s.wrecked ? 0 : demand * (1 - .839 * brake) * (1 - .454 * s.engineDamage);
        double overrun = paddle
                ? (1 - throttle) * .511 * load * load + smooth(1, 1.049, coupled / rev) * 1.71
                : 0;
        powerOut[0] = force; powerOut[1] = brake; powerOut[2] = resist + overrun;
        return powerOut;
    }

    private void tire(VehicleState.Wheel w, double request, double flex, double slide,
                      double capacity, double priority, double modulation, double lock) {
        double grip = w.capacity = capacity * w.load * w.grip;
        double raw = Math.tanh(flex * (1 - .261 * w.skim - .349 * (1 - w.pressure))) * slide;
        double reserve = priority * raw;
        double limit = grip * modulation * Math.sqrt(Math.max(0, 1 - reserve * reserve));
        double x = w.fx = clamp(request, -limit, limit);
        double room = Math.sqrt(Math.max(0, grip * grip - x * x));
        double y = w.fy = clamp(grip * raw, -room, room) * (1 - .71 * lock);
        w.contactUse = Math.sqrt(x * x + y * y) / grip;
    }

    /** Returns {x, y, loss, split, share, use} in axleOut. */
    private double[] axle(VehicleState.Wheel l, VehicleState.Wheel r, double request,
                          double alpha, double capacity, double corner, double priority,
                          double modulation, double lock, boolean braking) {
        double left = l.load * l.grip, right = r.load * r.grip;
        double use = smooth(.41, .881, Math.abs(request) / (capacity * (left + right)));
        double share = mix(.5, left / (left + right), use);
        if (braking && (l.fade != 0 || r.fade != 0)) {
            double a = share * (1 - l.fade), b = (1 - share) * (1 - r.fade);
            share = a / (a + b);
        }
        double flex = corner * alpha, slide = 1 - .137 * smooth(.156, .61, Math.abs(alpha));
        tire(l, request * share, flex, slide, capacity, priority, modulation, lock);
        tire(r, request * (1 - share), flex, slide, capacity, priority, modulation, lock);
        double x = l.fx + r.fx, y = l.fy + r.fy;
        double shortfall = Math.abs(request - x);
        double loss = shortfall > .01 ? clamp(shortfall / Math.max(1, Math.abs(request)), 0, 1) : 0;
        double split = l.fx - r.fx - x * use * (l.load - r.load) / (l.load + r.load);
        double[] out = axleOut;
        out[0] = x; out[1] = y; out[2] = loss; out[3] = split;
        out[4] = Math.abs(x) > .001 ? l.fx / x : share; out[5] = use;
        return out;
    }

    /** Resets all chassis state and the suspension, as the original resetChassis. */
    public static void resetChassis(VehicleState s) {
        s.vel = 0; s.sideVel = 0; s.lat = 0; s.yaw = 0; s.rot = 0; s.steer = 0; s.slide = 0;
        s.angle = 0; s.wheel = 0; s.gear = 1; s.rpm = 934; s.shift = 0; s.shiftLength = 0;
        s.request = 0; s.downshift = false; s.driveLoad = 0; s.throttle = 0; s.brake = 0;
        s.hand = 0; s.reverseHold = 0; s.brakeLight = 0; s.reverseLight = 0;
        s.frontWheel = 0; s.rearWheel = 0; s.pitch = 0; s.roll = 0; s.heave = 0; s.shake = 0;
        s.slip = 0; s.camYaw = 0; s.camRoll = 0; s.lamps = 0; s.ax = 0; s.ay = 0; s.normalG = 1;
        s.abs = 0; s.tcs = 0; s.pitchRate = 0; s.rollRate = 0; s.heaveRate = 0;
        s.scrape = 0; s.grinding = 0; s.damage = 0; s.bodyWear = 0; s.alignment = 0;
        s.hitTimer = 0; s.contact = null; s.wrecked = false; s.wreckTime = 0; s.incident = null;
        s.curb = 0; s.steerDemand = 0; s.frontSlip = 0; s.rearSlip = 0; s.slipRatio = 0;
        s.engineDamage = 0;
        java.util.Arrays.fill(s.tyreDamage, 0);
        SuspensionSystem.resetRide(s);
    }

    /** One physics substep. */
    public void stepChassis(VehicleState s, Controls input, double dt) {
        VehicleData.Setup cfg = s.setup();
        VehicleData.Car car = s.car();
        boolean auto = s.autopilot, tour = s.assistTour;
        boolean pilot = auto || tour;
        double hand = s.wrecked ? 0 : clamp(input.hand, 0, 1);
        double turn = s.wrecked ? 0 : clamp(input.turn, -1, 1);
        double gas = s.wrecked ? 0 : clamp(input.throttle, 0, 1);
        double stop = s.wrecked ? .83 : clamp(input.brake, 0, 1);
        s.throttle = damp(s.throttle, gas, gas > s.throttle ? 19 : 31, dt);
        s.hand = damp(s.hand, hand, hand > s.hand ? 13 : 8, dt);
        s.brake = damp(s.brake, stop, 26, dt);
        s.angle = damp(s.angle, turn,
                auto ? 19 : turn == 0 ? 13.4 : turn * s.angle < 0 ? 11.2 : 7.8, dt);

        double u = s.vel, v = s.sideVel, r = s.rot, speed = Math.abs(u);
        double slope = grade(s.d);
        double incline = bank(s.d) - .00234 * s.l;
        double k = curve(s.d);
        double rRoad = heading(s.d);
        double cy = Math.cos(s.yaw), sy = Math.sin(s.yaw);
        double pitchGrade = (grade(s.d + 2) - grade(s.d - 2)) * .25;
        double vertical = clamp(1 + speed * speed * pitchGrade / GRAVITY, .69, 1.251);
        s.normalG = damp(s.normalG, vertical, 8, dt);
        s.lamps = Route.tunnelShade(s.d);
        double wet = s.wetness * (1 - .54 * s.lamps);
        double coefficient = car.grip * (1.274 - .221 * wet) * (pilot ? 1.065 : 1);
        BrakeThermals.stepAero(s, dt);
        double wingDown = s.ride.wingDownN / car.weight;
        double g = GRAVITY * (s.normalG + cfg.aero * speed * speed) + wingDown;
        double aft = wingDown * (cfg.front + .67 / cfg.wb);
        double dragMoment = s.ride.wingDragN / car.weight * 1.07;
        double transfer = clamp((s.ax * cfg.height + dragMoment) / (cfg.wb * g), -.255, .243);
        double weightF = clamp(cfg.front - aft / g - transfer, .241, .782);
        double lateralTransfer = clamp(Math.abs(s.ay) / GRAVITY * .035, 0, .063);
        VehicleState.Ride ride = SuspensionSystem.sampleRide(s, cfg, dt, speed, cy, sy, weightF, g);
        double[] power = powertrain(s, cfg, dt);
        double drive = power[0], brake = power[1], resistance = power[2];
        double capacity = coefficient * g * (1 - lateralTransfer);
        double front = capacity * ride.front, rear = capacity * ride.rear, grip = front + rear;
        double a = cfg.wb * (1 - cfg.front), b = cfg.wb * cfg.front;
        int dir = u < -.01 ? -1 : 1;
        double beta = Math.atan2(v, Math.max(2.4, speed));
        double course = s.yaw + dir * beta;
        boolean reverse = dir < 0;
        double inputMax = Math.min(speed * .887 * cfg.lock / cfg.wb,
                grip * (pilot ? 1.06 : 1.2) / Math.max(3, speed));
        double preview = curve(s.d + u * (auto ? .138 : .103));
        double feed = auto ? 1 : s.racing() ? (tour ? .281 : .143) : (tour ? .889 : .436);
        double rFeed = preview * u * feed / Math.max(.82, 1 - s.l * preview);
        double straighten = clamp(speed * .53, .06, pilot ? 3.92 : 2.89);
        double headingError = clamp(course, -.47, .47);
        double aimAssist = reverse ? 0 : (rFeed - straighten * headingError);
        double demand = (s.angle + s.alignment) * inputMax * dir + (1 - .727 * s.hand) * aimAssist;
        double target = clamp(demand, -inputMax * 1.215, inputMax * 1.215);
        double low = 1 - smooth(3, 10, speed);
        double kinematic = Math.atan(cfg.wb * target / Math.max(.61, speed)) * dir;
        double slipComp = target * speed * .00176 * dir;
        double rateComp = clamp((target - r) * .098 * dir, -.104, .104);
        double manual = s.angle * cfg.lock;
        double desired = mix(kinematic + slipComp + rateComp, manual, low);
        s.steerDemand = clamp((s.wrecked ? 0 : desired) + ride.rack, -cfg.lock, cfg.lock);
        s.steer = damp(s.steer, s.steerDemand, 19.5, dt);
        double sd = Math.sin(s.steer), cd = Math.cos(s.steer);
        double fwdFront = u * cd + (v + a * r) * sd;
        double frontSlip = Math.atan2(u * sd - (v + a * r) * cd, Math.max(5.5, Math.abs(fwdFront)));
        double rearSlip = Math.atan2(b * r - v, Math.max(5.5, speed));
        s.frontSlip = frontSlip;
        s.rearSlip = rearSlip;
        double rolling = Math.abs(v) > .31 ? Math.min(1, speed / (.64 * Math.abs(v))) : 1;
        double brakeDemand = brake * 16.42 * rolling;
        double fBias = mix(cfg.brakes, weightF, .536);
        double stopF = brakeDemand * fBias * (1 - ride.frontFade);
        double serviceR = brakeDemand * (1 - fBias) * (1 - ride.rearFade);
        double stopR = serviceR + s.hand * 11 * rolling;
        double driveF = drive * cfg.drive, driveR = drive * (1 - cfg.drive);
        double priority = brake > .052 ? .78 : pilot ? .93 : .79;
        double rearPriority = brake > .052 ? .968 : priority;
        double modulation = 1 - brake * (.058 + .074 * wet);
        VehicleState.Wheel fl = ride.wheels[0], fr = ride.wheels[1];
        VehicleState.Wheel rl = ride.wheels[2], rr = ride.wheels[3];
        double[] axF = axle(fl, fr, driveF - dir * stopF, frontSlip, capacity, cfg.corner,
                priority, modulation, 0, stopF > Math.abs(driveF));
        double fx0 = axF[0], fy0 = axF[1], lossF = axF[2], splitF = axF[3], shareF = axF[4], frontUse = axF[5];
        double[] axR = axle(rl, rr, driveR - dir * stopR, rearSlip, capacity, cfg.corner * 1.082,
                rearPriority * (1 - s.hand), modulation, s.hand, serviceR > Math.abs(driveR));
        double fx1 = axR[0], fy1 = axR[1], lossR = axR[2], splitR = axR[3], shareR = axR[4], rearUse = axR[5];
        double fx = fx0 * cd - fy0 * sd, fy = fy0 * cd + fx0 * sd;
        double ax = fx + fx1, ay = fy + fy1;
        double groundX = -GRAVITY * (slope * cy + incline * sy) * smooth(0, 1.6, speed);
        double groundY = GRAVITY * (slope * sy - incline * cy) * smooth(.37, 3.5, speed);
        double longitudinal = ax + groundX - dir * resistance;
        double lateral = ay + groundY;
        double split = splitF * cd + splitR;
        double brakeF = clamp(dir * (driveF - fx0), 0, stopF);
        double brakeR = clamp(dir * (driveR - fx1), 0, stopR);
        double splitLimit = (ride.fadeBiasF != 0 || ride.fadeBiasR != 0) ? .31 : 1.75;
        double imbalance = clamp(split, -splitLimit, splitLimit);
        double roadMoment = (dir * ride.pull + imbalance * ride.track * .5)
                * (pilot ? .283 : .555) * smooth(2, 9, speed);
        double yawMoment = (a * fy - b * fy1 + roadMoment) / cfg.inertia;
        double stability = ((pilot ? 3.83 : 2.47) + 4.78 * brake) * (1 - .878 * s.hand) * smooth(3, 13, speed);
        double yawSafe = clamp(grip / Math.max(6, speed), .138, 2.1);
        double counter = beta * stability * (1.62 + smooth(.07, .184, Math.abs(beta)) * 2.21);
        double corrective = clamp((target - r) * stability + counter, -3.83, 3.83);
        double spin = clamp((Math.abs(r) - yawSafe * 1.24) * 5.58, 0, 6.6) * Math.signum(r);
        double yawAcc = yawMoment + corrective - spin * (1 - .63 * s.hand);
        double maxSpin = auto ? .32 : .986;
        double arrest = smooth(maxSpin * .561, maxSpin, Math.abs(s.yaw)) * smooth(.2, 3, speed);
        double nextR = clamp(r + (yawAcc - Math.signum(s.yaw) * arrest * 14) * dt, -3.15, 3.15);
        double turnStep = .5 * (r + nextR) * dt, c = Math.cos(turnStep), sn = Math.sin(turnStep);
        double ahead = u + longitudinal * dt, across = v + lateral * dt;
        double nextU = ahead * c + across * sn;
        double nextV = across * c - ahead * sn;
        if (u >= 0 && s.gear > 0 && nextU < 0 || u <= 0 && s.gear < 0 && nextU > 0) nextU = 0;
        if (speed < .137 && gas < .01 && s.reverseHold <= .39) nextU = 0;
        if ((s.hand > .73 || hand > .78) && speed < .31) nextU = 0;
        if ((s.wrecked && speed < .171) || (s.d == 0 && nextU < 0)) nextU = 0;
        if (speed < 7) {
            double slowR = nextU * Math.tan(s.steer) / cfg.wb;
            double residual = Math.abs(nextV - slowR * b) + .68 * Math.abs(nextR - slowR);
            double calm = (1 - smooth(1.3, 7, speed)) * (1 - smooth(.22, 1.16, residual))
                    * (1 - Math.exp(-dt * 24));
            nextR = mix(nextR, slowR, calm);
            nextV = mix(nextV, slowR * b, calm);
        }
        if (nextU == 0 && Math.abs(v) < .07 && Math.abs(r) < .065) nextR = nextV = 0;
        nextV *= Math.exp(-(arrest * 7.3 + (s.wrecked ? .14 : 0)) * dt);
        s.vel = clamp(nextU, Math.min(-12.1, u), Math.max(u, car.speed / 3.6));
        s.sideVel = clamp(nextV, -39, 39);
        s.rot = nextR;
        double forward = s.vel * c - s.sideVel * sn, right = s.vel * sn + s.sideVel * c;
        s.lat = forward * sy + right * cy;
        double progress = (forward * cy - right * sy) / (1 - s.l * k);
        s.d = clamp(s.d + progress * dt, 0, Route.LENGTH);
        s.l += s.lat * dt;
        if (s.d == 0 && s.vel < 0) s.vel = 0;
        s.yaw += .5 * (r + s.rot) * dt - (heading(s.d) - rRoad);
        s.ax = damp(s.ax, clamp((forward - u) / dt, -17, 13), 13, dt);
        s.ay = damp(s.ay, clamp((right - v) / dt, -23, 23), 11, dt);
        s.slide = damp(s.slide, -beta, 14, dt);
        double wheelForward = s.vel * cd + (s.sideVel + a * s.rot) * sd;
        BrakeThermals.stepBrakes(s, dt, brakeF, brakeR, dir * .5 * (fwdFront + wheelForward),
                dir * .5 * (u + s.vel), dir * .5 * (r + s.rot), cd, frontUse, rearUse, shareF, shareR);
        double frontSpeed = wheelForward / (cfg.radius - .012)
                * (1 - .073 * s.abs + cfg.drive * s.tcs * .08);
        double rearSpeed = s.vel / cfg.radius * (1 - .075 * s.abs + .081 * s.tcs) * (1 - s.hand);
        s.frontWheel = (s.frontWheel + frontSpeed * dt) % (Math.PI * 2);
        s.rearWheel = (s.rearWheel + rearSpeed * dt) % (Math.PI * 2);
        s.wheel = s.rearWheel;
        double boost = Math.max(lossF, lossR);
        s.abs = damp(s.abs, brake > .28 && speed > 3 ? clamp(boost * 2.6, 0, 1) : 0, 23, dt);
        s.tcs = damp(s.tcs, brake < .1 && gas > .1 && s.hand < .5 && speed > .18
                ? clamp(boost * 1.6, 0, 1) : 0, 15, dt);
        double slip = Math.max(Math.abs(rearSlip), Math.abs(frontSlip));
        double scrub = smooth(.083, .276, slip);
        double lock = s.hand * smooth(2, 18, speed);
        s.slipRatio = Math.max(Math.max(scrub, lock), Math.max(s.tcs * .24, s.abs * .27));
        double motion = smooth(.3, 3.5, speed + Math.abs(v));
        s.slip = damp(s.slip, clamp(motion * (s.slipRatio + ride.shoulder * .09 + s.scrape * .45), 0, 1), 20, dt);
    }

    /** Body resonance: exact underdamped response to a held target. */
    private static void spring(VehicleState s, int which, double target, double stiffness,
                               double halfDamping, double rate, double dt, double lo, double hi) {
        double k = stiffness * rate * rate, decay = halfDamping * rate;
        double frequency = Math.sqrt(k - decay * decay);
        double envelope = Math.exp(-decay * dt);
        double c = envelope * Math.cos(frequency * dt);
        double q = envelope * Math.sin(frequency * dt) / frequency;
        double x, v;
        switch (which) {
            case 0 -> { x = s.pitch - target; v = s.pitchRate; }
            case 1 -> { x = s.roll - target; v = s.rollRate; }
            default -> { x = s.heave - target; v = s.heaveRate; }
        }
        double next = target + (c + decay * q) * x + q * v;
        double speed = (c - decay * q) * v - k * q * x;
        next = clamp(next, lo, hi);
        double nextSpeed = (next >= hi && speed > 0 || next <= lo && speed < 0) ? 0 : speed;
        switch (which) {
            case 0 -> { s.pitch = next; s.pitchRate = nextSpeed; }
            case 1 -> { s.roll = next; s.rollRate = nextSpeed; }
            default -> { s.heave = next; s.heaveRate = nextSpeed; }
        }
    }

    public static void suspension(VehicleState s, double dt) {
        VehicleData.Setup cfg = s.setup();
        VehicleState.Ride ride = s.ride;
        double rate = cfg.spring;
        double wingG = ride.wingDownN / (s.car().weight * GRAVITY);
        double pitch = clamp(s.ax * (cfg.height * .00621) + ride.pitch + .015 * wingG, -.048, .033);
        double roll = clamp(s.ay * (cfg.height * .00581) + ride.roll, -.072, .072);
        double sink = Math.min(.014, .013 * (cfg.aero * s.vel * s.vel + wingG) / (rate * rate));
        double heave = clamp((1 - s.normalG) * .067 + ride.heave - sink, -.032, .024);
        spring(s, 0, pitch, 338, 13, rate, dt, -.075, .075);
        spring(s, 1, roll, 302, 12, rate, dt, -.126, .126);
        spring(s, 2, heave, 248, 9.5, rate, dt, -.046, .044);
        s.camYaw = damp(s.camYaw, clamp(s.yaw - .39 * s.slide, -.623, .623), 7.52, dt);
        s.camRoll = damp(s.camRoll, clamp(s.ay * .00107, -.032, .032), 5.41, dt);
        double scrape = s.scrape * .018 * Math.sin(s.time * 62.9);
        s.shake = s.damage * .064 * Math.sin(s.time * 82.3) + scrape + ride.vibration;
    }
}
