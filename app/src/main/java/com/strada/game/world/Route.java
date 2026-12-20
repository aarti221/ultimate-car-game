package com.strada.game.world;

/**
 * Faithful Java port of the original Strada {@code src/route.js}.
 *
 * <p>The road is analytic: a seeded heading spline and an elevation spline are
 * sampled into arc-length tables (position X/Z, altitude Y, heading A, grade S,
 * curvature K, bank B) covering the 24 km route plus 1600 m of padding on each
 * side. Terrain height on both sides of the road is a pure function of
 * distance and lateral offset.
 *
 * <p>All arithmetic is done in {@code double}, matching JavaScript numbers, and
 * the 32-bit integer hashing reproduces JavaScript's {@code Math.imul} and
 * bitwise operators exactly. The class is checked against golden vectors
 * generated from the original JavaScript (see {@code tools/golden}).
 */
public final class Route {
    private Route() {}

    public static final double TAU = Math.PI * 2;
    public static final double LENGTH = 24000;
    public static final double STAGE = 4000;
    /** Streaming chunk size: 80 m (the original landscape.js packet step). */
    public static final double CHUNK = 80;
    public static final double PAVE = 4.25;
    public static final double RAIL = 4.68;

    public static final class Section {
        public final String name;
        public final String label;
        public final int start;
        Section(String name, String label, int start) {
            this.name = name; this.label = label; this.start = start;
        }
    }

    public static final Section[] SECTIONS = {
        new Section("Lago di Sera", "Lakeside", 0),
        new Section("Bosco Verde", "Old forest", 4000),
        new Section("San Luca", "The villages", 8000),
        new Section("Val di Rocca", "Upper valley", 12000),
        new Section("Passo delle Aquile", "Mountain pass", 16000),
        new Section("Costa d\u2019Oro", "Sunset coast", 20000),
    };
    public static final String FINISH_NAME = "Punta Stella";

    public static final double[][] TUNNELS = {
        {1472, 1648}, {5352, 5512}, {7112, 7352}, {10400, 10560}, {12912, 13128},
        {14800, 14944}, {16312, 16720}, {19040, 19144}, {21136, 21336}, {22960, 23152},
    };
    public static final double[][] BRIDGES = {
        {712, 1032}, {2896, 3128}, {5896, 6080}, {8936, 9312}, {11304, 11576},
        {14104, 14456}, {17832, 18144}, {19712, 19928}, {20600, 20976}, {22520, 22704},
        {23592, 23792},
    };
    public static final double[][] TOWNS = {
        {2096, 2392}, {3248, 3520}, {7792, 8544}, {9632, 9920}, {10720, 11112},
        {12128, 12400}, {15304, 15648}, {18640, 18840}, {21456, 21920}, {23232, 23472},
    };
    public static final double[][] CREEKS = {{3720, 4676}, {4968, 5264}};
    public static final double[][] FORESTS = {
        {185, 593}, {1100, 1440}, {1730, 1920}, {2512, 2776}, {3696, 5312},
        {5528, 5856}, {6224, 7056}, {7384, 7624}, {9440, 9592}, {11592, 11960},
        {12600, 12880}, {13296, 13904}, {15016, 15208}, {15920, 16200},
        {18360, 18592}, {19360, 19648}, {22064, 22416},
    };

    // ---------------------------------------------------------------- basics

    public static double clamp(double x, double lo, double hi) {
        return x < lo ? lo : x > hi ? hi : x;
    }

    public static double lerp(double a, double b, double t) { return a + (b - a) * t; }
    public static double mix(double a, double b, double t) { return lerp(a, b, t); }

    public static double smooth(double a, double b, double x) {
        double f = clamp((x - a) / (b - a), 0, 1);
        return f * f * (3 - 2 * f);
    }

    /** Original {@code ranges}: first span containing d (with padding), or null. */
    public static double[] ranges(double d, double[][] arr, double pad) {
        for (double[] a : arr) {
            if (d < a[0] - pad) return null;
            if (d <= a[1] + pad) return a;
        }
        return null;
    }

    public static double blend(double d, double[][] list, double pad) {
        double[] m = ranges(d, list, pad);
        return m != null ? smooth(-pad, 0, Math.min(d - m[0], m[1] - d)) : 0;
    }

    /** Mulberry32-style seeded generator, identical to the original. */
    public static Rand random(int seed) { return new Rand(seed); }

    public static final class Rand {
        private int x;
        Rand(int seed) { x = seed; }
        public double next() {
            x = x + 0x6d2b79f5;
            int t = x;
            t = (t ^ (t >>> 15)) * (1 | t);
            t = t + (t ^ (t >>> 7)) * (61 | t) ^ t;
            return ((long) (t ^ (t >>> 14)) & 0xffffffffL) / 4294967296.0;
        }
    }

    private static int imul(int a, int b) { return a * b; }

    private static double hash(int i) {
        int k = imul(i ^ 0x51b7028f, 0x68e31da4);
        k = imul(k ^ (k >>> 14), 0x1b56c4e9);
        return (((long) (k ^ (k >>> 13)) & 0xffffffffL)) / 2147483648.0 - 1;
    }

    public static double noise(double x, double z) {
        double fx0 = Math.floor(x), fz0 = Math.floor(z);
        int i = (int) fx0, j = (int) fz0;
        double fx = smooth(0, 1, x - fx0), fz = smooth(0, 1, z - fz0);
        int k = (int) ((long) i + (long) j * 9311L);
        return mix(mix(hash(k), hash(k + 1), fx), mix(hash(k + 9311), hash(k + 9312), fx), fz);
    }

    public static int stageAt(double d) {
        return (int) clamp(Math.floor(d / STAGE), 0, SECTIONS.length - 1);
    }

    public static String timeStr(double t) {
        if (!(t >= 0) || Double.isNaN(t) || Double.isInfinite(t)) return "\u2013:\u2013\u2013.\u2013\u2013\u2013";
        long ms = (long) Math.floor(t * 1000 + 1e-6);
        return String.format("%02d:%02d.%03d", ms / 60000, (ms / 1000) % 60, ms % 1000);
    }

    // ------------------------------------------------------------ path tables

    private static final int PAD = 1600;
    private static final int SIZE = (int) LENGTH + PAD * 2 + 10;
    private static final ThreadLocal<double[]> SCRATCH = ThreadLocal.withInitial(() -> new double[3]);
    private static final double[] X = new double[SIZE];
    private static final double[] Z = new double[SIZE];
    private static final double[] Y = new double[SIZE];
    private static final double[] A = new double[SIZE];
    private static final double[] K = new double[SIZE];
    private static final double[] S = new double[SIZE];
    private static final double[] B = new double[SIZE];

    private static final double[][] ELEVATION = {
        {-1700, 48}, {-200, 68}, {0, 62}, {181, 55}, {530, 61}, {1130, 85}, {1600, 67},
        {2270, 34}, {2690, 25}, {2970, 39}, {3500, 20}, {4040, 38}, {4700, 71}, {4960, 68},
        {5540, 95}, {5910, 121}, {6400, 99}, {6760, 103}, {7350, 57}, {7800, 26},
        {8400, 11}, {8750, 24}, {9170, 29}, {9610, 18}, {10106, 36}, {10740, 62},
        {11060, 65}, {11450, 88}, {11720, 79}, {12410, 117}, {13190, 174}, {13600, 185},
        {14180, 217}, {14600, 198}, {15500, 267}, {15940, 289}, {16380, 322},
        {16700, 338}, {17440, 354}, {18000, 326}, {18300, 301}, {18880, 278},
        {19400, 242}, {19770, 214}, {20100, 222}, {20600, 184}, {21030, 163},
        {21440, 135}, {22040, 119}, {22540, 83}, {23010, 75}, {23400, 47},
        {23870, 58}, {24180, 65}, {25700, 72},
    };

    private static final double[][] INIT_HEADING = {
        {-1700, 0}, {-440, -.16}, {-189, .31}, {-76, -.028}, {-12, -.009}, {5, .007},
        {73, .395}, {105, .48}, {190, -.281}, {235, -.336}, {317, .385}, {376, .416},
        {468, -.174}, {552, -.465}, {661, .199}, {721, .192}, {851, -.354}, {999, -.196},
    };

    private static double sampleSpline(double[][] points, double d, int i) {
        double a = points[i][0], y = points[i][1];
        double b = points[i + 1][0], t = points[i + 1][1];
        int pi = Math.max(0, i - 1);
        double c = points[pi][0], r = points[pi][1];
        int ni = Math.min(i + 2, points.length - 1);
        double e = points[ni][0], q = points[ni][1];
        double f = (d - a) / (b - a);
        double m0 = (t - r) * (b - a) / (b - c);
        double m1 = (q - y) * (b - a) / (e - a);
        return mix(y, t, f * f * (3 - 2 * f)) + f * (1 - f) * ((1 - f) * m0 - f * m1);
    }

    static {
        buildPath();
    }

    private static void buildPath() {
        // Grow the node list exactly as the original does.
        double[][] nodes = new double[INIT_HEADING.length + 4096][];
        int count = 0;
        for (double[] p : INIT_HEADING) nodes[count++] = p;
        Rand rng = random(0xd66e21);
        double d = 999, a = -.196;
        while (d < LENGTH + PAD + 20) {
            int sec = stageAt(d);
            double twist = new double[]{.9, .93, .84, 1.04, 1.16, .90}[sec];
            double b = rng.next() > .73
                ? a * .48 + (rng.next() - .5) * .51
                : -Math.signum(a == 0 ? 1 : a) * (.15 + rng.next() * .57) * twist;
            double span = Math.max(Math.abs(a - b)
                    * new double[]{118, 107, 132, 100, 86, 111}[sec],
                (74 + Math.pow(rng.next(), 2) * 125) / twist);
            d += span;
            nodes[count++] = new double[]{d, b};
            a = b;
            if (rng.next() < .21) {
                d += 28 + 26 * rng.next();
                a *= .945;
                nodes[count++] = new double[]{d, a};
            }
        }
        nodes = java.util.Arrays.copyOf(nodes, count);

        int gi = 0, hi = 0;
        for (int i = 0; i < SIZE; i++) {
            double dd = i - PAD;
            while (dd > nodes[gi + 1][0]) gi++;
            while (dd > ELEVATION[hi + 1][0]) hi++;
            A[i] = sampleSpline(nodes, dd, gi);
            Y[i] = sampleSpline(ELEVATION, dd, hi) + 1.55 * Math.sin(.019 * dd + .16)
                + .8 * Math.sin(.0083 * dd + .51) + .117 * Math.sin(dd * .047);
            if (i > 0) {
                double theta = (A[i - 1] + A[i]) * .5;
                double len = Math.sqrt(1 - Math.pow(Y[i] - Y[i - 1], 2));
                X[i] = X[i - 1] + Math.sin(theta) * len;
                Z[i] = Z[i - 1] - Math.cos(theta) * len;
            }
        }
        for (int i = 1; i < SIZE - 1; i++) {
            S[i] = (Y[i + 1] - Y[i - 1]) * .5;
            K[i] = (A[i + 1] - A[i - 1]) * .5;
            B[i] = clamp((A[Math.min(SIZE - 1, i + 15)] - A[Math.max(0, i - 15)]) * -.114, -.065, .065);
        }
        double ox = X[PAD], oz = Z[PAD];
        for (int i = 0; i < SIZE; i++) { X[i] -= ox; Z[i] -= oz; }
    }

    private static double get(double[] data, double d) {
        double a = clamp(d + PAD, 1, SIZE - 3);
        int i = (int) Math.floor(a);
        return mix(data[i], data[i + 1], a - i);
    }

    public static double heading(double d) { return get(A, d); }
    public static double grade(double d) { return get(S, d); }
    public static double altitude(double d) { return get(Y, d); }
    public static double curve(double d) { return get(K, d); }
    public static double bank(double d) { return get(B, d); }

    /** Fills out[0..2] with the road point at distance d, lateral l, height h. */
    public static void roadPoint(double d, double l, double h, double[] out) {
        double a = heading(d);
        out[0] = get(X, d) + l * Math.cos(a);
        out[1] = get(Y, d) + h + l * bank(d);
        out[2] = get(Z, d) + l * Math.sin(a);
    }

    public static double[] roadPoint(double d, double l, double h) {
        double[] p = new double[3];
        roadPoint(d, l, h, p);
        return p;
    }

    /** Unit forward direction at d, with grade. */
    public static void direction(double d, double[] out) {
        double a = heading(d);
        double x = Math.sin(a), y = grade(d), z = -Math.cos(a);
        double len = Math.sqrt(x * x + y * y + z * z);
        out[0] = x / len; out[1] = y / len; out[2] = z / len;
    }

    public static void sidePoint(double d, double l, double h, double[] out) {
        double limited = clamp(l, -32, 32);
        roadPoint(d, limited, h, out);
        out[0] += l - limited;
    }

    // ------------------------------------------------------------- terrain

    public static double creekExtent(double d) { return blend(d, CREEKS, 31); }

    public static double creekWidth(double d) {
        return 10.84 + 1.38 * noise(d * .034, 932) + .516 * noise(d * .093, 388);
    }

    public static double creekHead(double d) {
        return altitude(d + 1.538 * Math.sin(.45 * d) + .171 * Math.sin(1.34 * d)) - .388 + bank(d) * 5.25;
    }

    public static double drift(double d, double l) {
        if (d < 16732 || d > 18344) return 0;
        double width = Math.abs(l);
        if (width < 4.53 || width > 8.38) return 0;
        double verge = smooth(4.53, 5.25, width) * (1 - smooth(5.41, 8.38, width));
        double line = smooth(16732, 16926, d) * (1 - smooth(17980, 18344, d)) * (1 - blend(d, BRIDGES, 35));
        double pile = noise(d * .056, Math.signum(l) * 8 + .047 * width) + .313 * noise(d * .311, l * .651);
        return (.023 + .287 * smooth(-.223, .794, pile)) * line * verge;
    }

    public static double terrainHeight(double d, double l) {
        if (l < -32) {
            if (l <= -166) return -7;
            double edge = terrainHeight(d, -32);
            if (edge < 0) return -7;
            double wood = blend(d, FORESTS, 76);
            double broad = noise(d * .0082, 62.59), bay = noise(d * .021, 19.36);
            double span = clamp(7 + Math.pow(edge, .863) * 1.32 + wood * 18 + broad * 18 + bay * 9, 13, 142);
            double x = -l - 32;
            double along = noise(d * .052, x * .039) + .47 * noise(d * .119, x * .092);
            double f = (x + smooth(0, 22, x) * (along * 4.32 + 2.35 * noise(d * .155, x * .182))) / span;
            double rough = (3.47 * along + 7.82 * broad + 4.31 * bay + 2.64 * noise(d * .029, x * .031)) * smooth(0, 13, x);
            double rib = 1 - Math.abs(noise(.034 * d + x * .006, x * .032));
            double cap = smooth(47, 108, edge);
            double fault = noise(d * .031 + x * .014, 104.31 + x * .022);
            double offset = .107 * cap * fault + .041 * noise(d * .137, x * .053);
            double front = f + offset * smooth(0, .26, f);
            double scar = .221 * smooth(-.04, .261, front) + .493 * smooth(.192, .424, front)
                + .213 * smooth(.373, .767, front) + .073 * smooth(.61, .931, front);
            double fall = mix(f, scar, .802 * cap * smooth(0, 7, x));
            double fluting = (rib - .558) * 6.7 + noise(d * .162, x * .263) * 2.61;
            double base = rough * (1 - smooth(.78, 1.08, f));
            double shoulder = smooth(0, .157, f) * (1 - smooth(.54, 1, f));
            double y0 = edge * (1 - fall) + base + shoulder * (rib * 7.9 - 6 + cap * fluting * 1.72);
            return mix(clamp(y0, -7, Math.max(6, edge + 3)), -7, smooth(107, 134, x));
        }
        double a = Math.max(0, Math.abs(l) - PAVE);
        double rocky = (noise(d / 21, l / 9) + .55 * noise(d / 7, l / 3) + .2 * noise(d / 2, l / 1.26))
            * Math.min(3.1, .07 + a * .128);
        double viaduct = blend(d, BRIDGES, 24);
        double village = blend(d, TOWNS, 32);
        double wood = blend(d, FORESTS, 76);
        double cliff = blend(d, TUNNELS, 35);
        double gradeBias = bank(d) * clamp(l, -32, 32);
        double height;
        if (l > 0) {
            double strength = .87 + .31 * Math.cos(d * .021) + .56 * noise(d / 83, 15);
            height = .043 + Math.max(0, a - .95) * (.78 + .36 * strength) * Math.max(.16, strength);
            height += rocky + .14 * noise(d * .24, l * .2);
            height += smooth(.6, 10, a) * cliff * 11.6;
            height = mix(height, Math.max(0, a - 14) * 1.07 + .01 + rocky * .16, village);
            if (d > 3686 && d < 5296 && l < 21) {
                double ext = creekExtent(d);
                if (ext > 0) {
                    double end = creekWidth(d);
                    double channel = smooth(5.03, 6.55, l) * (1 - smooth(end - 1.62, end + .57, l));
                    double flood = creekHead(d) - altitude(d) - gradeBias - .44 + rocky * .212;
                    double rise = .113 + Math.max(0, l - end) * (.87 + strength * .722) + rocky * .678;
                    double slope = mix(rise, height, smooth(end + 2.35, 20, l));
                    height = mix(height, mix(slope, flood, channel), ext * smooth(4.93, 5.51, l));
                }
            }
        } else {
            double slope = 1.09 + .35 * noise(d * .009, 52);
            height = .01 - Math.max(0, a - 1.11) * slope + rocky;
            height = mix(height, Math.max(0, a - 1.32) * (.35 + noise(d * .019, 42) * .32) + rocky * 1.29, wood * .98);
            height = mix(height, .01 + rocky * .11 - Math.max(0, a - 14) * 1.17, village * .78);
            height = mix(height, Math.max(0, a - .33) * 1.41 + rocky + 11 * smooth(.8, 8, a), cliff);
        }
        double y = altitude(d) + gradeBias - .038 + smooth(0, .84, a) * height + drift(d, l);
        double west = smooth(10, 32, -l);
        double notch = viaduct;
        if (west > 0 && ranges(d, BRIDGES, 56) != null) {
            double swale = blend(d, BRIDGES, 39 + 12 * noise(d * .038, l * .147));
            notch = mix(viaduct, swale, west);
        }
        double fin = mix(y, Math.min(-3, y - 51), notch);
        if (l > 25) {
            double[] p = SCRATCH.get();
            sidePoint(d, l, 0, p);
            double n = noise(p[0] * .006, p[2] * .006);
            double far = altitude(d) + 10 + Math.min(126, l * .433) * (.68 + .56 * n) + noise(d * .019, l * .052) * 6;
            fin = mix(fin, far, smooth(25, 84, l));
        }
        if (l < -29) fin -= (-(l + 29) / 54) * Math.max(0, fin + 5) * .81;
        return fin;
    }

    public static void groundPoint(double d, double l, double h, double[] out) {
        sidePoint(d, l, h, out);
        out[1] = terrainHeight(d, l) + h;
    }

    public static double tunnelShade(double d) {
        double[] m = ranges(d, TUNNELS, 9);
        return m != null ? smooth(-7, 9, Math.min(d - m[0], m[1] - d)) : 0;
    }
}
