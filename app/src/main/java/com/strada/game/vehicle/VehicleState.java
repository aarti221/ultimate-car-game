package com.strada.game.vehicle;

/**
 * Mutable state of one simulated car. Mirrors the fields the original
 * {@code Drive} object carries through chassis.js / ride.js / drive.js.
 */
public final class VehicleState {

    /** One tyre contact patch, ported from ride.js {@code wheel()} + casing.js state. */
    public static final class Wheel {
        public double x, z, d, l, load = 0, grip = 1, shoulder = 0, paint = 0, puddle = 0, film = 0;
        public double skim = 0, capacity = 0, fx = 0, fy = 0, contactUse = 0;
        public double joint = 0, relief = 0, travel = 0, drag = 0, stud = 0, clacks = 0;
        public double strength = 0;
        public boolean steel = false;
        // casing.js
        public boolean burst = false;
        public double burstAge = 0, runFlat = 0, treadHeat = 0, fatigue = 0, abrasion = 0;
        public double shred = 0, hammer = 0, fold = 0, burstAngle = 0;
        public String burstCause = "";
        public double pressure = 1, leak = 0;
        // thermals.js
        public double rotorC = 0, coreC = 0, brakeJ = 0, rotorGlow = 0, fade = 0;

        public Wheel(double x, double z) { this.x = x; this.z = z; }
    }

    /** Suspension / contact state, ported from ride.js {@code resetRide}. */
    public static final class Ride {
        public Wheel[] wheels = new Wheel[4];
        public int burstMask = 0;
        public double front, rear, frontSplit, rearSplit, track, water, drag;
        public double frontShock, leftShock, rack, frontRate, leftRate, rackRate;
        public double pull, shoulder, heave, pitch, roll, vibration;
        // thermals.js
        public double ambientC = 0, frontFade = 0, rearFade = 0, fadeBiasF = 0, fadeBiasR = 0;
        public double wingTravel = 1, wingStroke = 0, wingAttack = 0, wingBrake = 0;
        public double wingDragN = 0, wingDownN = 0;
        // patina.js
        public double[] coat = null;
    }

    public int carId = 0;
    public double time = 0, d = 0, l = 1.38;
    public double vel = 0, sideVel = 0, lat = 0, yaw = 0, rot = 0, steer = 0;
    public double slide = 0, angle = 0, wheel = 0;
    public int gear = 1;
    public double rpm = 934, shift = 0, shiftLength = 0, driveLoad = 0;
    public int request = 0;
    public boolean downshift = false;
    public double throttle = 0, brake = 0, hand = 0, reverseHold = 0;
    public double brakeLight = 0, reverseLight = 0, frontWheel = 0, rearWheel = 0;
    public double pitch = 0, roll = 0, heave = 0, shake = 0, slip = 0, camYaw = 0, camRoll = 0, lamps = 0;
    public double ax = 0, ay = 0, normalG = 1, abs = 0, tcs = 0, pitchRate = 0, rollRate = 0, heaveRate = 0;
    public double scrape = 0, grinding = 0, damage = 0, bodyWear = 0, alignment = 0, hitTimer = 0;
    public Object contact = null;
    public double lastImpactDeltaV = 0;
    public double lastImpactTime = -1e9;
    public boolean wrecked = false;
    /** Brake-reaction delay after contact (contact.js). */
    public double delay = 0;
    /** Race finish state for AI opponents (race.js). */
    public boolean finished = false;
    public double finishTime = 0;
    /** Race AI planning state (race.js Opponent). */
    public int aiSide = 1;
    public double aiLane = 0, aiTargetLane = 0, aiTargetSpeed = 0, aiCommit = 0;
    /** Accumulated race/trial time penalties (seconds), drained by GameEngine. */
    public double penalty = 0;
    public double wreckTime = 0;
    public Object incident = null;
    public double curb = 0, steerDemand = 0, frontSlip = 0, rearSlip = 0, slipRatio = 0;
    public double engineDamage = 0;
    public final double[] tyreDamage = new double[4];

    public boolean manual = false;
    public boolean autopilot = false;
    /** Cruise autopilot state (traffic.js cruiseControls). */
    public double cruiseTarget = 0, cruiseLane = 1.866, nextPlan = 0;
    public TrafficSystem.Car passing;
    /** Traffic list supplied to the cruise planner each step. */
    public TrafficSystem.Car[] cruiseCars;
    public boolean assistTour = true;
    public String mode = "drive";
    public double wetness = 1, rain = 0, cover = 0;
    public Ride ride = null;

    public boolean racing() { return "trial".equals(mode); }
    public boolean competing() { return "race".equals(mode); }

    /** Optional gameplay event sink (shift, blowout, impact…). */
    public interface EventSink { void on(String type, Object data); }
    public EventSink event = null;

    /** Optional standing-water sampler shared with wheel spray and sound. */
    public interface WaterSampler { double sample(double lateralMetres, double distanceMetres); }
    public WaterSampler sampleWater = null;

    public VehicleState(int carId) {
        this.carId = carId;
    }

    public VehicleData.Car car() { return VehicleData.LINEUP[carId]; }
    public VehicleData.Setup setup() { return VehicleData.SETUP[carId]; }
    public double maxRPM() { return setup().redline; }
    public double kmh() { return Math.abs(vel) * 3.6; }
}
