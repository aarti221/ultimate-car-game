package com.strada.game.vehicle;

/** The three player cars and the per-car chassis setup, ported from the original. */
public final class VehicleData {
    private VehicleData() {}

    public static final class Car {
        public final String name, year, type;
        public final double power, weight, speed, grip, edge;
        public final int tint;
        Car(String name, String year, String type, double power, double weight,
            double speed, double grip, double edge, int tint) {
            this.name = name; this.year = year; this.type = type;
            this.power = power; this.weight = weight; this.speed = speed;
            this.grip = grip; this.edge = edge; this.tint = tint;
        }
    }

    /** Original {@code lineup} in src/motor.js. */
    public static final Car[] LINEUP = {
        new Car("Corsa 6S", "2025", "Twin-turbo flat six", 518, 1510, 305, 1.08, .994, 0),
        new Car("Falco R", "2026", "Naturally aspirated V10", 702, 1430, 335, 1.16, 1.04, 1),
        new Car("Strale 82", "1982", "Turbocharged V6", 362, 1150, 278, .98, .955, 3),
    };

    public static final class Setup {
        public final double wb, radius, front, height, inertia, drive;
        public final double nose, tail, redline;
        public final double[] gears;
        public final double corner, aero, delivery, spring, brakes, lock, boost;
        Setup(double wb, double radius, double front, double height, double inertia,
              double drive, double nose, double tail, double redline, double[] gears,
              double corner, double aero, double delivery, double spring,
              double brakes, double lock, double boost) {
            this.wb = wb; this.radius = radius; this.front = front;
            this.height = height; this.inertia = inertia; this.drive = drive;
            this.nose = nose; this.tail = tail; this.redline = redline;
            this.gears = gears; this.corner = corner; this.aero = aero;
            this.delivery = delivery; this.spring = spring; this.brakes = brakes;
            this.lock = lock; this.boost = boost;
        }
    }

    /** Original {@code setup} in src/chassis.js. */
    public static final Setup[] SETUP = {
        new Setup(2.54, .352, .421, .465, 1.55, .34, 2.24, 2.274, 7850,
            new double[]{72, 113, 159, 204, 248, 283, 318}, 11.2, .000143, .104, 1, .604, .487, .994),
        new Setup(2.77, .364, .438, .412, 1.624, 0, 2.305, 2.36, 8850,
            new double[]{89, 132, 180, 228, 273, 313, 349}, 12.4, .000196, .068, 1.115, .615, .441, .969),
        new Setup(2.49, .334, .484, .528, 1.47, 0, 2.215, 2.208, 7440,
            new double[]{82, 133, 191, 243, 292}, 10.1, .000089, .235, .873, .646, .524, .941),
    };

    /** Original {@code patches}: hub x, front z, rear z per car. */
    public static final double[][] PATCHES = {
        {.842, -1.202, 1.338}, {.885, -1.317, 1.453}, {.823, -1.177, 1.313},
    };

    /** Original {@code skimStart}: nominal speed for a deep film per car. */
    public static final double[] SKIM_START = {33, 30.5, 34};
}
