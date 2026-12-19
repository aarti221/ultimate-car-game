package com.strada.game.world;

/**
 * Pure port of cockpit-hands.js makeGrip(): per-hand palm/sleeve
 * quaternions, wrist offsets and finger-flex curve for a steering
 * angle, following the authored hoop curves (including the Corsa
 * flattened lower arc). Quaternion/vector scratch mirrors the original
 * shared-vector evaluation order.
 */
public final class GripPose {
    private static final double C0 = Math.cos(.164), S0 = Math.sin(.164);
    private static final double C1 = Math.cos(.257), S1 = Math.sin(.257);
    private static final double HEEL_SPAN = Math.sqrt(Math.pow(.171 * (1 - C0), 2) + Math.pow(.178 * S0, 2) + Math.pow(.003 * S0, 2));
    private static final double INDEX_SPAN = Math.sqrt(Math.pow(.171 * (1 - C1), 2) + Math.pow(.178 * S1, 2) + Math.pow(.003 * S1, 2));

    // Outputs (filled by pose()).
    public final double[][] palms = {new double[4], new double[4]};
    public final double[][] sleeves = {new double[4], new double[4]};
    public final double[][] wrists = {new double[3], new double[3]};
    public final double[] gripCurve = new double[2];
    public final double[] gripShade = {1, 1, 1, 1};

    private final double[][][] restTangent = new double[3][2][3];
    private final double[][] restArc = new double[3][2];
    private final double[] heel = new double[3];
    private final double[] centre = new double[3];

    public GripPose() {
        for (int id = 0; id < 3; id++) {
            for (int i = 0; i < 2; i++) {
                int s = i == 1 ? 1 : -1;
                double[] tangent = new double[3];
                chord(id, s, s, 0, tangent);
                System.arraycopy(tangent, 0, restTangent[id][i], 0, 3);
                double[] c = new double[3];
                hoop(id, s, 0, c);
                restArc[id][i] = heel[0] - c[0];
            }
        }
    }

    private static void hoop(int id, double u, double v, double[] out) {
        if (id == 1) {
            double height = v < 0 ? .135 : .149;
            double r = Math.pow(Math.pow(Math.abs(u / .166), 3.52) + Math.pow(Math.abs(v / height), 3.52), -1 / 3.52);
            out[0] = r * u;
            out[1] = r * v + (v < 0 ? .008 : .015) * v * v;
            out[2] = .002 * v;
            return;
        }
        double y = .178 * v;
        if (id == 0 && y < -.126) y = -.126 - (1 - Math.exp((y + .126) / .018)) * .018;
        out[0] = (id == 0 ? .171 : .178) * u;
        out[1] = y;
        out[2] = (id == 0 ? -.003 : -.006) * v;
    }

    private double[] chord(int id, int s, double u, double v, double[] out) {
        hoop(id, C0 * u + s * S0 * v, C0 * v - s * S0 * u, heel);
        hoop(id, C1 * u - s * S1 * v, C1 * v + s * S1 * u, out);
        if (id == 0 && (heel[1] < -.126 || out[1] < -.126)) {
            double t = smoothstep(-Math.min(heel[1], out[1]), .126, .133);
            double lo = .164 * (1 + t * (HEEL_SPAN / dist(heel, centre) - 1));
            double hi = .257 * (1 + t * (INDEX_SPAN / dist(out, centre) - 1));
            double a = Math.cos(lo), b = Math.sin(lo), c = Math.cos(hi), d = Math.sin(hi);
            hoop(id, a * u + s * b * v, a * v - s * b * u, heel);
            hoop(id, c * u - s * d * v, c * v + s * d * u, out);
        }
        out[0] -= heel[0];
        out[1] -= heel[1];
        out[2] -= heel[2];
        normalize(out);
        return out;
    }

    private static double smoothstep(double x, double lo, double hi) {
        double t = Math.max(0, Math.min(1, (x - lo) / (hi - lo)));
        return t * t * (3 - 2 * t);
    }

    private static double dist(double[] a, double[] b) {
        double dx = a[0] - b[0], dy = a[1] - b[1], dz = a[2] - b[2];
        return Math.sqrt(dx * dx + dy * dy + dz * dz);
    }

    private static void normalize(double[] v) {
        double len = Math.sqrt(v[0] * v[0] + v[1] * v[1] + v[2] * v[2]);
        if (len > 1e-12) { v[0] /= len; v[1] /= len; v[2] /= len; }
    }

    /** Quaternion from axis-angle about Z. */
    private static double[] axisZ(double angle) {
        return new double[]{0, 0, Math.sin(angle * .5), Math.cos(angle * .5)};
    }

    private static double[] quatMul(double[] a, double[] b) {
        return new double[]{
                a[3] * b[0] + a[0] * b[3] + a[1] * b[2] - a[2] * b[1],
                a[3] * b[1] - a[0] * b[2] + a[1] * b[3] + a[2] * b[0],
                a[3] * b[2] + a[0] * b[1] - a[1] * b[0] + a[2] * b[3],
                a[3] * b[3] - a[0] * b[0] - a[1] * b[1] - a[2] * b[2]};
    }

    private static double[] quatFromUnitVectors(double[] a, double[] b) {
        double dot = a[0] * b[0] + a[1] * b[1] + a[2] * b[2];
        if (dot < -1 + 1e-8) {
            double[] axis = Math.abs(a[0]) < .9 ? new double[]{1, 0, 0} : new double[]{0, 1, 0};
            double[] ortho = {axis[1] * a[2] - axis[2] * a[1], axis[2] * a[0] - axis[0] * a[2], axis[0] * a[1] - axis[1] * a[0]};
            normalize(ortho);
            return new double[]{ortho[0], ortho[1], ortho[2], 0};
        }
        double[] r = {b[1] * a[2] - b[2] * a[1], b[2] * a[0] - b[0] * a[2], b[0] * a[1] - b[1] * a[0], 1 + dot};
        double len = Math.sqrt(r[0] * r[0] + r[1] * r[1] + r[2] * r[2] + r[3] * r[3]);
        r[0] /= len; r[1] /= len; r[2] /= len; r[3] /= len;
        return r;
    }

    private static double[] applyQuat(double[] q, double[] v) {
        double x = q[0], y = q[1], z = q[2], w = q[3];
        double uvx = y * v[2] - z * v[1];
        double uvy = z * v[0] - x * v[2];
        double uvz = x * v[1] - y * v[0];
        return new double[]{
                v[0] + 2 * (w * uvx + y * uvz - z * uvy),
                v[1] + 2 * (w * uvy + z * uvx - x * uvz),
                v[2] + 2 * (w * uvz + x * uvy - y * uvx)};
    }

    public void pose(int id, double angle) {
        double theta = Math.abs(angle) < .8 ? angle
                : Math.signum(angle) * (.8 + .286 * (1 - Math.exp((.8 - Math.abs(angle)) / .286)));
        double residual = theta - angle;
        double c = Math.cos(residual), q = Math.sin(residual);
        double[] rotation = axisZ(theta);
        double[] turn = axisZ(angle);
        double[] a = new double[3], b = new double[3];
        for (int i = 0; i < 2; i++) {
            int s = i == 1 ? 1 : -1;
            double u = s * c, v = s * q;
            hoop(id, u, v, centre);
            gripShade[i * 2] = centre[0];
            gripShade[i * 2 + 1] = centre[1];
            if (residual == 0) {
                System.arraycopy(rotation, 0, palms[i], 0, 4);
                gripCurve[i] = 0;
            } else {
                double[] refTangent = restTangent[id][i];
                double[] av = applyQuat(rotation, refTangent);
                chord(id, s, u, v, b);
                double[] bv = applyQuat(turn, b);
                double[] palm = quatMul(quatFromUnitVectors(av, bv), rotation);
                System.arraycopy(palm, 0, palms[i], 0, 4);
                double[] xAxis = applyQuat(palms[i], new double[]{1, 0, 0});
                double[] heelC = applyQuat(turn, new double[]{heel[0] - centre[0], heel[1] - centre[1], heel[2] - centre[2]});
                double curve = heelC[0] * xAxis[0] + heelC[1] * xAxis[1] + heelC[2] * xAxis[2] - restArc[id][i];
                gripCurve[i] = Math.max(-.009, Math.min(.009, curve * .86));
            }
            double[] wrist = {s * .214, -.054, .074};
            double[] elbow = {s * .294, -.29, .138};
            double[] goal = applyQuat(palms[i], new double[]{s * .043, -.054, .074});
            double[] centreT = applyQuat(turn, centre);
            goal[0] += centreT[0];
            goal[1] += centreT[1];
            goal[2] += centreT[2];
            System.arraycopy(goal, 0, wrists[i], 0, 3);
            double[] av2 = {elbow[0] - wrist[0], elbow[1] - wrist[1], elbow[2] - wrist[2]};
            double[] bv2 = {elbow[0] - goal[0], elbow[1] - goal[1], elbow[2] - goal[2]};
            normalize(av2);
            normalize(bv2);
            System.arraycopy(quatFromUnitVectors(av2, bv2), 0, sleeves[i], 0, 4);
        }
    }

    public void release() {
        gripShade[0] = gripShade[1] = gripShade[2] = gripShade[3] = 1;
    }
}
