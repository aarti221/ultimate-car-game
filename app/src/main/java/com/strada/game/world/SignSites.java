package com.strada.game.world;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Pure port of sign-sites.js: the road-sign station survey. Generates
 * every sign site (direction boards at towns, tunnel approach signs,
 * bend advance warnings with speed/distance plaques, chevrons) with
 * board kinds/cells/heights and approach-aimed yaws, plus the swept
 * sight-line pockets used by scatter clearance ({@link #signPocket})
 * and per-post mounting heights ({@link #mountingHeight}).
 */
public final class SignSites {
    private SignSites() {}

    public static final class Board {
        public String kind;
        public int cell;
        public double h;
        public boolean mirror;
    }

    public static final class Site {
        public double d;
        public int side;
        public double x, yaw, h, half;
        public List<Board> boards = new ArrayList<>();
    }

    private static final Map<Integer, Site> STATIONS = new HashMap<>();
    private static final Map<Integer, Integer> WARNING_SITES = new HashMap<>();
    private static final Map<Integer, Integer> MARKER_SITES = new HashMap<>();
    private static final Map<Integer, Double> HEIGHT_ADJ = new HashMap<>();
    private static final List<Site> ROADSIGNS = new ArrayList<>();
    private static final int POCKET_OFFSET = 128;
    private static float[][] pockets;

    static {
        WARNING_SITES.put(7374, 7384);
        WARNING_SITES.put(16732, 16792);
        int[][] markers = {{16730, 16738}, {16744, 16752}, {16758, 16766}, {17822, 17828},
                {17836, 17840}, {17850, 17854}, {18158, 18156}, {22512, 22520}, {22526, 22532}};
        for (int[] m : markers) MARKER_SITES.put(m[0], m[1]);
        HEIGHT_ADJ.put(7044, .32);
        HEIGHT_ADJ.put(17828, -.082);
        survey();
        ROADSIGNS.addAll(STATIONS.values());
        ROADSIGNS.sort((a, b) -> Double.compare(a.d, b.d));
        buildPockets();
    }

    public static List<Site> roadSigns() { return ROADSIGNS; }
    public static float[][] pockets() { return pockets; }
    public static boolean signAt(double d) { return STATIONS.containsKey((int) d); }
    public static Site siteAt(double d) { return STATIONS.get((int) d); }

    private static boolean outskirts(double d) {
        return Route.ranges(d, Route.TUNNELS, 11) != null
                || Route.ranges(d, Route.BRIDGES, 26) != null
                || Route.ranges(d, Route.TOWNS, 7) != null;
    }

    private static double sectionAt(double d) {
        return Math.abs(d - Math.round(d / Route.STAGE) * Route.STAGE);
    }

    private static boolean reserved(double d, double s, double pad) {
        for (int i = (int) (d - pad); i <= d + pad; i += 2) {
            Site row = STATIONS.get(i);
            if (row != null && (s == 0 || s == row.side)) return true;
        }
        return false;
    }

    private static void place(double d, int s, String kind, int cell, Integer lower, boolean mirror) {
        boolean wide = "direction".equals(kind);
        double x = s * (wide ? 6.48 : "chevron".equals(kind) ? 5.057 : 5.019);
        double a = Route.heading(d);
        double[] p = Route.roadPoint(d, x, 0);
        double[] approach = Route.roadPoint(d - ("chevron".equals(kind) ? 22 : 32), 1.53, 0);
        double rel = Math.atan2(p[0] - approach[0], approach[2] - p[2]) - a;
        double delta = Math.atan2(Math.sin(rel), Math.cos(rel));
        double yaw = a + Route.clamp(delta * .84, -.424, .424);
        double ground = wide
                ? Math.max(VergeGround.socketHeight(d, x, yaw, -.88), VergeGround.socketHeight(d, x, yaw, .88))
                : VergeGround.socketHeight(d, x, yaw, 0);
        double lift = Math.max(0, ground - .236) + HEIGHT_ADJ.getOrDefault((int) d, 0.0);
        double h = lift + ("warning".equals(kind) ? (lower == null ? 1.987 : 2.35)
                : "tunnel".equals(kind) ? 2.127 : wide ? 2.151 : 1.55);
        Site site = new Site();
        site.d = d;
        site.side = s;
        site.x = x;
        site.yaw = yaw;
        site.h = h;
        site.half = wide ? 1.408 : "chevron".equals(kind) ? .327 : .533;
        Board board = new Board();
        board.kind = kind;
        board.cell = cell;
        board.h = h;
        board.mirror = mirror;
        site.boards.add(board);
        if (lower != null) {
            boolean disc = lower == 4 || lower == 5;
            Board lowerBoard = new Board();
            lowerBoard.kind = disc ? "speed" : "distance";
            lowerBoard.cell = lower;
            lowerBoard.h = lift + (disc ? 1.454 : "tunnel".equals(kind) ? 1.443 : 1.662);
            site.boards.add(lowerBoard);
        }
        STATIONS.put((int) d, site);
    }

    private static void townBoard(int n) {
        double end = n * Route.STAGE;
        double[] best = null;
        double score = Double.POSITIVE_INFINITY;
        for (int d = (int) (end - 46); d >= end - 456; d -= 2) {
            if (d > 23845 || outskirts(d) || reserved(d, 0, 20)) continue;
            for (int s = -1; s <= 1; s += 2) {
                double x = s * 6.48;
                double top = Route.roadPoint(d, x, 0)[1];
                double z = Route.terrainHeight(d, s * 7.92) - top;
                if (z > 1.41) continue;
                double t = Route.terrainHeight(d, s * 7.36) - top;
                double b = Route.terrainHeight(d, s * 5.6) - top;
                double cost = .25 * Math.abs(end - 110 - d) / 80 + Math.abs(t - b) * .19 + Math.abs(t) * .18
                        + Math.max(0, z - .9) * 1.7 + Math.abs(Route.curve(d - 34)) * 23 + (s < 0 ? .117 : 0);
                if (cost < score) {
                    score = cost;
                    best = new double[]{d, s};
                }
            }
        }
        if (best != null) place(best[0], (int) best[1], "direction", n + 8, null, false);
    }

    private static boolean blindBend(double d) {
        double[] eye = Route.roadPoint(d - 46, 1.48, 1.154);
        double[] edge = Route.roadPoint(d, 5.32, 1.16);
        double dx = edge[0] - eye[0], dz = edge[2] - eye[2];
        for (double i = d - 44; i < d; i += 2) {
            double[] c = Route.roadPoint(i, 0, 0);
            double a = Route.heading(i), u = Math.cos(a), v = Math.sin(a);
            double x = eye[0] - c[0], z = eye[2] - c[2];
            double t = Route.clamp((z * u - x * v) / (dx * v - dz * u), 0, 1);
            double l = (x + t * dx) * u + (z + t * dz) * v;
            if (l > 4.6 && Route.terrainHeight(i, l + .12) > eye[1] + (edge[1] - eye[1]) * t - .181) return true;
        }
        return false;
    }

    private static int tunnelCell(int i) { return 15 + i; }

    private static void survey() {
        for (int i = 0; i < Route.TUNNELS.length; i++) {
            double a = Route.TUNNELS[i][0];
            for (int d = (int) (a - 68); d > a - 216; d -= 2) {
                if (outskirts(d) || sectionAt(d) < 13) continue;
                place(d, 1, "tunnel", 7, tunnelCell(i), false);
                break;
            }
        }
        for (int i = 1; i <= 6; i++) townBoard(i);
        place(12, 1, "warning", 2, 6, false);
        double last = 12, lastRock = Double.NEGATIVE_INFINITY;
        int limit = 0;
        double posted = Double.NEGATIVE_INFINITY;
        for (int sample = 104; sample < Route.LENGTH - 176; sample += 2) {
            if (sample - last < 275) continue;
            double d = WARNING_SITES.getOrDefault(sample, sample);
            if (outskirts(d) || reserved(d, 0, 50) || sectionAt(d) < 18 || ((int) d) % 44 == 0) continue;
            double k = Route.curve(d + 54);
            boolean pass = d > 15770 && d < 18680;
            if (Math.abs(k) < .00565 && (!pass || d - last < 440)) continue;
            if (blindBend(d)) continue;
            boolean steep = pass || Route.terrainHeight(d, 11) - Route.altitude(d) > 5.5;
            double first = Route.heading(d + 84) - Route.heading(d + 24);
            double second = Route.heading(d + 157) - Route.heading(d + 96);
            boolean multiple = first * second < -.052;
            boolean rock = steep && !multiple && d - lastRock > 870;
            int cell = rock ? 3 : multiple ? 2 : 8;
            int speed = rock || Math.max(Math.abs(k),
                    Math.max(Math.abs(Route.curve(d + 81)), Math.abs(Route.curve(d + 113)))) > .0093 ? 4 : 5;
            boolean repeat = speed == limit && d - posted < 890;
            Integer lower = !repeat ? Integer.valueOf(speed) : (multiple ? Integer.valueOf(25) : null);
            double[] entrance = Route.ranges(d, Route.TUNNELS, 24);
            if (entrance != null && d < entrance[0]) {
                place(d, 1, "speed", 4, null, false);
                limit = 4;
                posted = d;
            } else {
                place(d, 1, "warning", cell, lower, !rock && first < 0);
                if (!repeat) {
                    limit = speed;
                    posted = d;
                }
                if (rock) lastRock = d;
            }
            last = sample;
        }
        for (int d = 0; d < Route.LENGTH - 87; d += 14) {
            double k = Route.curve(d + 3);
            boolean start = d == 28 || d == 42 || d == 56;
            if (!start && (d <= 56 || Math.abs(k) < .00671
                    || Math.abs(Route.curve(d - 11)) < .0044 && Math.abs(Route.curve(d + 17)) < .0044)) continue;
            if (Route.ranges(d, Route.TUNNELS, 9) != null || Route.ranges(d, Route.TOWNS, 3) != null
                    || sectionAt(d) < 8 || STATIONS.containsKey(d)) continue;
            double[] deck = Route.ranges(d, Route.BRIDGES, 24);
            double at = MARKER_SITES.getOrDefault(d, d);
            if (deck != null && Route.ranges(d, Route.BRIDGES, 18) == null) {
                at = d < deck[0] ? deck[0] - 18 : deck[1] + 18;
            }
            int s = start || Route.curve(at + 3) > 0 ? -1 : 1;
            double clearance = deck != null ? 6 : 12;
            if (STATIONS.containsKey((int) at) || reserved(at, s, clearance)) continue;
            place(at, s, "chevron", s < 0 ? 1 : 0, null, s > 0);
        }
    }

    private static void buildPockets() {
        int size = (int) Route.LENGTH + POCKET_OFFSET * 2;
        pockets = new float[][]{new float[size], new float[size]};
        for (Site site : ROADSIGNS) {
            float[] row = pockets[site.side > 0 ? 1 : 0];
            int s = site.side;
            double[] p = Route.roadPoint(site.d, site.x, 0);
            p[0] += s * site.half * Math.cos(site.yaw);
            p[2] += s * site.half * Math.sin(site.yaw);
            for (double span : new double[]{18, 30, 46}) {
                double[] eye = Route.roadPoint(site.d - span, 1.48, 0);
                double vx = p[0] - eye[0], vz = p[2] - eye[2];
                for (int d = (int) (site.d - span); d <= site.d + 1; d++) {
                    int ri = POCKET_OFFSET + d;
                    if (ri < 0 || ri >= row.length) continue;
                    double a = Route.heading(d), cx = Math.cos(a), cz = Math.sin(a);
                    double[] r = Route.roadPoint(d, 0, 0);
                    double x = eye[0] - r[0], z = eye[2] - r[2];
                    double denom = vx * cz - vz * cx;
                    if (denom == 0) continue;
                    double t = Route.clamp((z * cx - x * cz) / denom, 0, 1);
                    double gap = (cx * (x + vx * t) + cz * (z + vz * t)) * s;
                    if (gap > 3.64) row[ri] = Math.max(row[ri], (float) (gap + .28));
                }
            }
            double clearance = site.d == 20062 ? 1.731 : site.half + .204;
            for (int d = (int) site.d - 1; d <= site.d + 1; d++) {
                int ri = POCKET_OFFSET + d;
                if (ri < 0 || ri >= row.length) continue;
                row[ri] = Math.max(row[ri], (float) (Math.abs(site.x) + clearance));
            }
        }
    }

    /** Swept sight-line pocket value (see sign-sites.js signPocket). */
    public static float signPocket(double d, double l, double forward, double radius) {
        float[] row = pockets[l > 0 ? 1 : 0];
        int lo = Math.max(0, POCKET_OFFSET + (int) Math.floor(d - forward));
        int hi = Math.min(row.length - 1, POCKET_OFFSET + (int) Math.ceil(d + forward));
        float best = 0;
        for (int i = lo; i <= hi; i++) if (row[i] > best) best = row[i];
        return best != 0 ? (float) Math.max(0, best + radius - Math.abs(l)) : 0;
    }

    /** Height of the soil touching the post at local offset dx. */
    public static double mountingHeight(Site site, double dx) {
        return VergeGround.socketHeight(site.d, site.x, site.yaw, dx);
    }
}
