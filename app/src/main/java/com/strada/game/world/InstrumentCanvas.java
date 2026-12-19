package com.strada.game.world;

import android.content.res.AssetManager;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RadialGradient;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.Shader;

import com.strada.game.vehicle.VehicleState;

import java.io.InputStream;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;

/**
 * Live instrument canvases (cockpit-dials.js makeInstruments): static
 * backplates per car baked once, live needle/readout overlays redrawn
 * at ~30 Hz, the navigation/trip radio canvas at ~8 Hz (route plot
 * over the relief atlas, sector ribbon, elevation profile, guidance),
 * and the engraving stamp masks. Ported from the canvas programs;
 * radial gradients are concentric approximations.
 */
public final class InstrumentCanvas {
    private static final double PI = Math.PI, TAU = 2 * PI;
    private static final double LEFT = PI * .716, RIGHT = PI * 2.284;
    private static final String WHITE = "#edece7", STEEL = "#afb7ba", ORANGE = "#ffb551", RED = "#ff442b", AQUA = "#76d4ad";
    private static final double[] SIDE_SWEEP = {PI * 1.122, PI * 1.878};
    private static final double REV_START = PI * 1.33, REV_SPAN = PI * .34, REV_X = 477, REV_Y = 489, REV_RADIUS = 430;

    private final Bitmap baseBmp = Bitmap.createBitmap(960, 360, Bitmap.Config.ARGB_8888);
    private final Bitmap liveBmp = Bitmap.createBitmap(960, 360, Bitmap.Config.ARGB_8888);
    private final Bitmap auxBmp = Bitmap.createBitmap(512, 256, Bitmap.Config.ARGB_8888);
    private final Bitmap stampsBmp;
    private final Bitmap atlas;
    private final Canvas baseC = new Canvas(baseBmp);
    private final Canvas liveC = new Canvas(liveBmp);
    private final Canvas auxC = new Canvas(auxBmp);

    private int previousId = -1;
    private boolean unitsImperial;
    private double lastTime = -1, lastMap = -1, lastD = -100;
    private int lastGear;
    private boolean lastBeam;
    public boolean liveDirty, radioDirty;

    private final Paint fillPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint strokePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Map<String, Integer> colorCache = new HashMap<>();
    private final Map<String, Path> glyphCache = new HashMap<>();
    private final float[] path = new float[1260];

    public InstrumentCanvas(AssetManager assets) {
        Bitmap relief = null;
        try (InputStream in = assets.open("textures/relief.webp")) {
            relief = BitmapFactory.decodeStream(in);
        } catch (Exception ignored) { }
        atlas = relief;
        stampsBmp = engravings();
    }

    public Bitmap liveBitmap() { return liveBmp; }
    public Bitmap radioBitmap() { return auxBmp; }
    public Bitmap stampsBitmap() { return stampsBmp; }

    // ------------------------------------------------------------- helpers

    private int parseColor(String s) {
        Integer cached = colorCache.get(s);
        if (cached != null) return cached;
        int v;
        if (s.startsWith("rgba(")) {
            String[] parts = s.substring(5, s.length() - 1).split(",");
            v = Color.argb((int) (Float.parseFloat(parts[3].trim()) * 255),
                    Integer.parseInt(parts[0].trim()), Integer.parseInt(parts[1].trim()), Integer.parseInt(parts[2].trim()));
        } else if (s.startsWith("rgb(")) {
            String[] parts = s.substring(4, s.length() - 1).split(",");
            v = Color.rgb(Integer.parseInt(parts[0].trim()), Integer.parseInt(parts[1].trim()), Integer.parseInt(parts[2].trim()));
        } else {
            v = Color.parseColor(s);
        }
        colorCache.put(s, v);
        return v;
    }

    private void applyTone(Paint p, Object tone) {
        if (tone instanceof Shader) {
            p.setShader((Shader) tone);
        } else {
            p.setShader(null);
            p.setColor(parseColor((String) tone));
        }
    }

    private void line(Canvas c, double x, double y, double u, double v, Object tone, double width) {
        applyTone(strokePaint, tone);
        strokePaint.setStyle(Paint.Style.STROKE);
        strokePaint.setStrokeWidth((float) width);
        Path p = new Path();
        p.moveTo((float) x, (float) y);
        p.lineTo((float) u, (float) v);
        c.drawPath(p, strokePaint);
    }

    private void box(Canvas c, double x, double y, double w, double h, Object tone, double r, double stroke) {
        Path p = new Path();
        p.addRoundRect(new RectF((float) x, (float) y, (float) (x + w), (float) (y + h)),
                Math.max(0, (float) r), Math.max(0, (float) r), Path.Direction.CW);
        if (stroke > 0) {
            applyTone(strokePaint, tone);
            strokePaint.setStyle(Paint.Style.STROKE);
            strokePaint.setStrokeWidth((float) stroke);
            c.drawPath(p, strokePaint);
        } else {
            applyTone(fillPaint, tone);
            fillPaint.setStyle(Paint.Style.FILL);
            c.drawPath(p, fillPaint);
        }
    }

    private void arc(Canvas c, double x, double y, double r, double a, double b, Object tone, double width, boolean fill) {
        Path p = new Path();
        p.arcTo(new RectF((float) (x - r), (float) (y - r), (float) (x + r), (float) (y + r)),
                (float) Math.toDegrees(a), (float) Math.toDegrees(b - a), false);
        if (fill) {
            applyTone(fillPaint, tone);
            fillPaint.setStyle(Paint.Style.FILL);
            c.drawPath(p, fillPaint);
        } else {
            applyTone(strokePaint, tone);
            strokePaint.setStyle(Paint.Style.STROKE);
            strokePaint.setStrokeWidth((float) width);
            c.drawPath(p, strokePaint);
        }
    }

    private Shader gradient(Canvas c, double x1, double y1, double x2, double y2, Object[][] stops) {
        float[] pos = new float[stops.length];
        int[] cols = new int[stops.length];
        for (int i = 0; i < stops.length; i++) {
            pos[i] = ((Number) stops[i][0]).floatValue();
            cols[i] = parseColor((String) stops[i][1]);
        }
        return new LinearGradient((float) x1, (float) y1, (float) x2, (float) y2, cols, pos, Shader.TileMode.CLAMP);
    }

    private void fillRect(Canvas c, double x, double y, double w, double h, Object tone) {
        applyTone(fillPaint, tone);
        fillPaint.setStyle(Paint.Style.FILL);
        c.drawRect((float) x, (float) y, (float) (x + w), (float) (y + h), fillPaint);
    }

    private void face(Canvas c, double x, double y, double r, boolean classic) {
        RadialGradient g = new RadialGradient((float) x, (float) y, (float) r,
                new int[]{parseColor(classic ? "#211e18" : "#182128"), parseColor(classic ? "#161513" : "#101619"),
                        parseColor(classic ? "#1f1b16" : "#1b2024"), parseColor(classic ? "#100e0c" : "#0a0d11"),
                        parseColor("#050505")},
                new float[]{0, .52f, .73f, .92f, 1}, Shader.TileMode.CLAMP);
        arc(c, x, y, r, 0, TAU, g, 0, true);
        double inset = classic ? .535 : .558;
        Shader enamel = gradient(c, x, y - r * inset, x, y + r * inset, new Object[][]{
                {0, "#060709"}, {.56, classic ? "#161511" : "#111417"}, {1, classic ? "#25201a" : "#1b2025"}});
        arc(c, x, y, r * inset, 0, TAU, enamel, 0, true);
        arc(c, x, y, r * inset, 0, TAU, classic ? "#3a3229" : "#31393c", 1.22, false);
        arc(c, x, y, r * inset + 1.25, 0, TAU, "#080909", 1.18, false);
    }

    // ------------------------------------------------------------- lettering

    private static String normalizeText(String s) {
        return s.replace('\u2013', '-').replace('\u2212', '-').replace('\u2019', '\'');
    }

    private static Map<Character, String> facePaths(String family) {
        return family.equals("race") ? InstrumentType.RACE_P
                : family.equals("classic") ? InstrumentType.CLASSIC_P : InstrumentType.STANDARD_P;
    }

    private static Map<Character, Float> faceWidths(String family) {
        return family.equals("race") ? InstrumentType.RACE_W
                : family.equals("classic") ? InstrumentType.CLASSIC_W : InstrumentType.STANDARD_W;
    }

    private double measureLegend(String str, double tracking, String family) {
        String text = normalizeText(str);
        Map<Character, Float> widths = faceWidths(family);
        double length = 0;
        for (int i = 0; i < text.length(); i++) {
            Float w = widths.get(text.charAt(i));
            length += (w == null ? 28 : w) + (i > 0 ? tracking : 0);
        }
        return length;
    }

    private void label(Canvas c, Object txtObj, double x, double y, double size, String color,
                       int weight, String align, String style, double limit) {
        String family = style.equals("race") || style.equals("classic") ? style : "standard";
        boolean italic = family.equals("race");
        boolean small = size < 24;
        double stroke = 9.4 + (weight - 400) * .021 + (small ? 2.45 : 0);
        double tracking = style.equals("wide") ? 32 : family.equals("race") ? 22 : small ? 23 : 19;
        double scale = size * (family.equals("race") ? .721 : .699) / 100;
        String body = normalizeText(String.valueOf(txtObj));
        double advance = measureLegend(body, tracking, family);
        double shear = italic ? .137 : 0;
        double margin = .5 * (stroke + shear * 100);
        double breadth = Math.min(scale, limit / (advance + 2 * margin));
        double origin = align.equals("center") ? -advance * .5 : align.equals("right") ? -advance - margin : margin;
        c.save();
        c.translate((float) x, (float) y);
        c.scale((float) breadth, (float) scale);
        c.skew((float) -shear, 0);
        c.translate((float) origin, -50);
        strokePaint.setStyle(Paint.Style.STROKE);
        strokePaint.setStrokeCap(Paint.Cap.BUTT);
        strokePaint.setStrokeJoin(family.equals("race") ? Paint.Join.MITER : Paint.Join.ROUND);
        // Android Paint has no miter-limit setting; default miter join applies.
        strokePaint.setStrokeWidth((float) stroke);
        strokePaint.setShader(null);
        strokePaint.setColor(parseColor(color));
        Map<Character, String> paths = facePaths(family);
        Map<Character, Float> widths = faceWidths(family);
        for (int i = 0; i < body.length(); i++) {
            char ch = body.charAt(i);
            String d = paths.get(ch);
            if (d != null && !d.isEmpty()) {
                Path p = glyphCache.get(d);
                if (p == null) {
                    p = SignAtlas.parseSvg(d);
                    glyphCache.put(d, p);
                }
                c.drawPath(p, strokePaint);
            }
            Float w = widths.get(ch);
            c.translate((w == null ? 28 : w) + (float) tracking, 0);
        }
        c.restore();
    }

    private void label(Canvas c, Object txt, double x, double y, double size, String color, int weight) {
        label(c, txt, x, y, size, color, weight, "center", "", 999);
    }

    // ------------------------------------------------------------- pictograms

    private void mark(Canvas c, double x, double y, double[][] pts, double w, boolean solid) {
        Path p = new Path();
        p.moveTo((float) (x + pts[0][0]), (float) (y + pts[0][1]));
        for (int j = 1; j < pts.length; j++) p.lineTo((float) (x + pts[j][0]), (float) (y + pts[j][1]));
        if (solid) {
            fillPaint.setStyle(Paint.Style.FILL);
            fillPaint.setShader(null);
            fillPaint.setColor(parseColor(WHITE));
            c.drawPath(p, fillPaint);
        } else {
            strokePaint.setStyle(Paint.Style.STROKE);
            strokePaint.setShader(null);
            strokePaint.setColor(parseColor(WHITE));
            strokePaint.setStrokeWidth((float) w);
            c.drawPath(p, strokePaint);
        }
    }

    private boolean pictogram(Canvas c, int i, double x, double y) {
        if (i == 5) {
            for (int s = -1; s <= 1; s += 2) mark(c, x, y, new double[][]{{s * 13, -18}, {s * 36, 0}, {s * 13, 18}, {s * 13, -18}}, 8, false);
        } else if (i == 6) {
            mark(c, x, y, new double[][]{{-33, 23}, {-22, -22}, {0, -29}, {22, -22}, {33, 23}, {0, 17}, {-33, 23}}, 6, false);
            mark(c, x, y, new double[][]{{0, 17}, {16, -18}}, 7, false);
        } else if (i == 15) {
            arc(c, x, y + 7, 29, PI * .79, PI * 2.21, WHITE, 8, false);
            mark(c, x, y, new double[][]{{-6, 14}, {16, -8}}, 9, false);
        } else if (i == 16) {
            for (double a : new double[]{-23, 0, 23}) mark(c, x, y, new double[][]{{-31, a}, {31, a}}, 10, false);
        } else if (i == 18 || i == 19 || i == 26 || i == 27) {
            double side = i == 18 || i == 26 ? -1 : 1;
            mark(c, x, y, new double[][]{{-side * 12, -27}, {side * 14, 0}, {-side * 12, 27}}, 13, false);
        } else if (i == 22) {
            mark(c, x, y, new double[][]{{0, -32}, {31, 0}, {0, 32}, {-31, 0}, {0, -32}}, 7, false);
            mark(c, x, y, new double[][]{{0, -14}, {14, 0}, {0, 14}, {-14, 0}}, 0, true);
        } else if (i == 30) {
            mark(c, x, y, new double[][]{{-36, -10}, {-18, -10}, {8, -29}, {8, 29}, {-18, 10}, {-36, 10}, {-36, -10}}, 7, false);
            arc(c, x + 10, y, 13, -1, 1, WHITE, 6, false);
            arc(c, x + 10, y, 26, -1, 1, WHITE, 6, false);
        } else if (i == 34) {
            for (int j = 0; j < 4; j++) {
                double a = PI * .5 * j;
                double[][] raw = {{4, -6}, {8, -23}, {17, -36}, {31, -33}, {34, -16}, {25, -7}, {10, 3}};
                double[][] pts = new double[raw.length][2];
                for (int k = 0; k < raw.length; k++) {
                    pts[k][0] = .69 * (raw[k][0] * Math.cos(a) - raw[k][1] * Math.sin(a));
                    pts[k][1] = raw[k][0] * Math.sin(a) + raw[k][1] * Math.cos(a);
                }
                mark(c, x, y, pts, 0, true);
            }
            arc(c, x, y, 6, 0, TAU, WHITE, 0, true);
        } else if (i == 35) {
            mark(c, x, y, new double[][]{{0, -34}, {31, 27}, {-31, 27}, {0, -34}}, 9, false);
            mark(c, x, y, new double[][]{{0, -7}, {10, 13}, {-10, 13}, {0, -7}}, 4, false);
        } else if (i == 46) {
            mark(c, x, y, new double[][]{{-33, 23}, {-22, -23}, {33, -23}, {22, 23}, {-33, 23}}, 8, false);
            mark(c, x, y, new double[][]{{-19, 8}, {18, 8}}, 7, false);
        } else if (i == 47) {
            arc(c, x, y + 4, 30, -1.03, 4.17, WHITE, 9, false);
            mark(c, x, y, new double[][]{{0, -35}, {0, 5}}, 10, false);
        } else if (i == 51 || i == 52) {
            if (i == 51) mark(c, x, y, new double[][]{{-36, -19}, {-21, -27}, {0, -30}, {21, -27}, {36, -19}, {26, 19}, {-26, 19}, {-36, -19}}, 5.8, false);
            else mark(c, x, y, new double[][]{{-33, -26}, {33, -26}, {33, 19}, {-33, 19}, {-33, -26}}, 5.8, false);
            for (double a : new double[]{-15, 0, 15}) {
                mark(c, x, y, new double[][]{{a, 34}, {a + 2, 18}, {a - 2, 7}, {a, -8}}, 5.8, false);
                mark(c, x, y, new double[][]{{a - 6, -6}, {a, -16}, {a + 6, -6}}, 0, true);
            }
        } else if (i == 13 || i == 14 || i == 28 || i == 29 || i == 31 || i == 32) {
            mark(c, x, y, new double[][]{{-27, 0}, {27, 0}}, 7.2, false);
            if (i == 13 || i == 29 || i == 32) mark(c, x, y, new double[][]{{0, -27}, {0, 27}}, 7.2, false);
        } else return false;
        return true;
    }

    private Bitmap engravings() {
        Bitmap bmp = Bitmap.createBitmap(1536, 1536, Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(bmp);
        c.scale(2, 2);
        fillRect(c, -10, -10, 1600, 1600, WHITE);
        String[] codes = {
                "VERONA", "6 S", "FALCO  R", "STRALE  82", "AIRBAG", "\u2194", "\u25d2", "PIT",
                "RS", "TC", "ABS", "M", "SPORT", "+", "\u2013", "\u25c9",
                "\u2261", "LIM", "\u2039", "\u203a", "SET", "RES", "\u25c8", "TEL",
                "SRC", "OK", "\u2039", "\u203a", "\u2212", "+", "\u25c1", "\u2212",
                "+", "AUTO", "\u25cc", "\u25b3", "A/C", "SYNC", "MAX", "ABS",
                "TC", "BRAKE", "RAIN", "4", "5", "6", "\u25b0", "\u25f4"};
        for (int i = 0; i < codes.length; i++) {
            String v = codes[i];
            double x = (i % 8) * 96 + 48, y = (i / 8) * 96 + 48;
            if (pictogram(c, i, x, y)) continue;
            boolean witness = i >= 39 && i <= 42;
            double scale = witness ? 1.28 : v.length() == 1 ? 1 : i < 5 ? 1.6 : i < 11 ? 1.55 : i < 33 ? 1.72 : 1.51;
            c.save();
            c.translate((float) x, (float) y);
            c.scale(1, (float) scale);
            label(c, v, 0, 0, v.length() > 1 ? (witness ? 39 : 32) : 57, WHITE, 570, "center", i < 4 ? "wide" : "", 82);
            c.restore();
        }
        for (int i = 0; i < 3; i++) {
            double x = 48 + 96 * i, y = 624;
            if (i == 0) {
                for (int j = 0; j < 60; j++) {
                    double a = j * TAU / 60;
                    double inner = j % 5 == 0 ? 38 : 42;
                    line(c, x + inner * Math.cos(a), y + inner * Math.sin(a), x + 45 * Math.cos(a), y + 45 * Math.sin(a), WHITE, j % 5 == 0 ? 2 : 1);
                }
                Object[][] txt = {{"60", 0, -29}, {"30", 0, 29}, {"15", 27.5, 0}, {"45", -27.5, 0}};
                for (Object[] t : txt) label(c, t[0], x + ((Number) t[1]).doubleValue(), y + ((Number) t[2]).doubleValue(), 12.7, WHITE, 507);
                arc(c, x, y, 18, 0, TAU, "#656565", .8, false);
                arc(c, x, y, 20, 0, TAU, "#404040", .45, false);
            } else {
                double a0 = PI * .852, a1 = PI * 2.15;
                for (int j = 0; j <= 16; j++) {
                    double a = a0 + (a1 - a0) * j / 16;
                    double inner = j % 4 == 0 ? 35 : 39;
                    line(c, x + inner * Math.cos(a), y + inner * Math.sin(a), x + 44 * Math.cos(a), y + 44 * Math.sin(a), WHITE, j % 4 == 0 ? 2 : 1);
                    if (j % 4 == 0) {
                        double val = i == 1 ? j * 6.25 : (j - 8) / 4.0;
                        String txt = val == Math.floor(val) ? String.valueOf((int) val) : String.valueOf(val);
                        label(c, txt, x + 27 * Math.cos(a), y + 27 * Math.sin(a), 11.7, WHITE, 540, "center", "classic", 999);
                    }
                }
                label(c, i == 1 ? "Load %" : "Lat. g", x, y + 20.5, 11.5, WHITE, 500);
            }
        }
        for (int i = 51; i <= 52; i++) pictogram(c, i, 48 + 96 * (i % 8), 624);
        return bmp;
    }

    // ------------------------------------------------------------- plates

    private void graduations(Canvas c, double x, double y, double r, double range, int count, int minor,
                             double threshold, String tint, boolean classic, double[] sweep) {
        face(c, x, y, r, classic);
        double a0 = sweep[0], a1 = sweep[1], span = a1 - a0;
        boolean thermal = sweep == SIDE_SWEEP;
        boolean velocity = !thermal && range >= 180;
        boolean small = r < 82;
        double edge = r * .935;
        if (threshold > 0) {
            double limit = a0 + span * Math.min(.999, threshold);
            double band = a0 + span * threshold * (thermal ? 1 : .92);
            arc(c, x, y, r * .894, band, a1, classic ? "#91422c" : "#af291d", r * .098, false);
            arc(c, x, y, r * .94, band, a1, classic ? "#e08e62" : "#ff623f", 1.72, false);
            if (!thermal) arc(c, x, y, r * .894, limit, a1, classic ? "#bd5833" : "#f14829", r * .097, false);
        }
        for (int i = 0; i <= count * minor; i++) {
            double t = i / (double) (count * minor);
            double a = a0 + span * t;
            double u = Math.cos(a), v = Math.sin(a);
            boolean major = i % minor == 0;
            double lens = major ? .815 : .893;
            String col = major ? tint : classic ? "#bbb099" : "#9fa8af";
            double w = major ? (small ? 2.16 : classic ? 2.87 : 3.26) : small ? 1.13 : 1.55;
            if (major && !small) {
                line(c, x + u * edge + 1, y + v * edge + 2, x + u * r * lens + 1, y + v * r * lens + 2, "#090905", w + 1.25);
            }
            line(c, x + u * edge, y + v * edge, x + u * r * lens, y + v * r * lens, col, w);
            if (!major) continue;
            double size = r * (thermal ? (small ? .189 : .153) : velocity ? (classic ? .154 : .165) : .18);
            double ring = r * (thermal ? .595 : velocity ? .661 : .672);
            double offset = classic && velocity ? (t == 0 ? .08 : t == 1 ? -.08 : 0) : 0;
            double shift = !classic && !velocity && !thermal ? r * .029 : 0;
            double limit = thermal ? r * .386 : velocity ? r * .274 : 99;
            label(c, String.valueOf((long) Math.round(range * t)),
                    x + Math.cos(a + offset) * ring, y + Math.sin(a + offset) * ring - shift,
                    size, tint, classic ? 464 : 498, "center", classic ? "classic" : "", limit);
        }
    }

    private void graduations(Canvas c, double x, double y, double r, double range, int count, int minor,
                             double threshold, String tint) {
        graduations(c, x, y, r, range, count, minor, threshold, tint, false, new double[]{LEFT, RIGHT});
    }

    private void lampsDraw(Canvas c, VehicleState s, int id, double headlights) {
        boolean park = s.hand > .02 || s.brake > .95;
        boolean abs = s.abs > .02, tc = s.tcs > .02, beam = headlights > .12;
        boolean damaged = s.wrecked || s.bodyWear > .45;
        boolean service = damaged || (s.ride != null && (s.ride.frontFade > .05 || s.ride.rearFade > .05));
        String code = damaged ? "SVC" : "TEMP";
        if (id == 2) {
            if (park) label(c, "(!)", 92, 285, 18, RED, 615, "center", "", 44);
            if (abs) label(c, "ABS", 153, 285, 18, ORANGE, 615, "center", "", 44);
            if (tc) label(c, "TCS", 807, 285, 18, ORANGE, 615, "center", "", 44);
            if (beam) headlamp(c, 869, 285);
            if (service) label(c, code, 480, 53, 18, RED, 615, "center", "", 57);
            return;
        }
        boolean race = id == 1;
        double y = race ? 307 : 314, x = race ? 234 : 180, spacing = race ? 58 : 45;
        if (park) label(c, "(!)", x - spacing, y, 18, RED, 615, "center", "", 37);
        if (abs) label(c, "ABS", x, y, 18, ORANGE, 615, "center", "", 37);
        if (tc) label(c, "TCS", x + spacing, y, 18, ORANGE, 615, "center", "", 37);
        if (beam) headlamp(c, race ? 718 : 751, y);
        if (service) label(c, code, race ? 779 : 804, y, 18, RED, 615, "center", "", 49);
    }

    private void headlamp(Canvas c, double x, double y) {
        Path p = new Path();
        p.moveTo((float) (x - 3), (float) (y - 8));
        p.cubicTo((float) (x + 13), (float) (y - 10), (float) (x + 14), (float) (y + 10), (float) (x - 3), (float) (y + 8));
        p.lineTo((float) (x - 3), (float) (y - 8));
        strokePaint.setStyle(Paint.Style.STROKE);
        strokePaint.setShader(null);
        strokePaint.setColor(parseColor(AQUA));
        strokePaint.setStrokeWidth(2.1f);
        c.drawPath(p, strokePaint);
        for (int i = -1; i <= 1; i++) line(c, x - 15, y + 2 + i * 5, x - 7, y - 1 + i * 5, AQUA, 2.1);
    }

    private void corsaPlate(Canvas c, boolean imperial, double limit) {
        fillRect(c, 0, 0, 960, 360, "#070809");
        graduations(c, 480, 180, 158, 8, 8, 5, limit / 8000, WHITE);
        graduations(c, 180, 180, 108, imperial ? 180 : 300, 6, imperial ? 3 : 5, 0, WHITE);
        graduations(c, 780, 180, 108, imperial ? 1800 : 900, 3, 5, .76, WHITE, false, SIDE_SWEEP);
        String speedUnit = imperial ? "mph" : "km/h";
        box(c, 459, 86, 42, 36, "#343b3c", 10, 0);
        box(c, 459, 85, 42, 35, "#0a0c0d", 10, 0);
        label(c, "giri \u00d71000", 480, 269, 15, STEEL, 475);
        label(c, speedUnit, 480, 233, 22, "#d0d5d4", 488);
        label(c, speedUnit, 180, 147, 18, STEEL, 493);
        label(c, "Load", 180, 249, 17, STEEL, 470);
        label(c, imperial ? "Front \u00b0F" : "Front \u00b0C", 780, 149, 16, STEEL, 480);
        label(c, imperial ? "mi left" : "km left", 780, 249, 17, STEEL, 470);
    }

    private void corsaLive(Canvas c, VehicleState s, int v, String g, double leftDist, double headlights) {
        double load = clamp01(s.throttle);
        boolean hot = s.rpm > s.maxRPM() * .92;
        label(c, Math.round(load * 100) + "%", 180, 221, 28, WHITE, 524, "center", "", 71);
        label(c, String.format(Locale.US, "%.1f", leftDist), 780, 221, 29, WHITE, 524, "center", "", 75);
        label(c, String.valueOf(v), 480, 182, 82, "#fbf8ef", 537, "center", "", 148);
        label(c, g, 480, 103, 30, hot ? RED : "#f5c995", 591);
        lampsDraw(c, s, 0, headlights);
    }

    private void trackPlate(Canvas c, boolean imperial, double limit) {
        applyTone(fillPaint, gradient(c, 0, 0, 0, 360, new Object[][]{
                {0, "#1b2025"}, {.47, "#06080a"}, {1, "#0d1013"}}));
        fillPaint.setStyle(Paint.Style.FILL);
        c.drawRect(0, 0, 960, 360, fillPaint);
        double end = REV_START + REV_SPAN;
        double redline = Math.max(.79, Math.min(1, limit / 9000));
        double mark = REV_START + REV_SPAN * redline * .927;
        arc(c, REV_X, REV_Y, REV_RADIUS, REV_START, end, "#292f34", 11.4, false);
        arc(c, REV_X, REV_Y, REV_RADIUS + 6, REV_START, mark, "#868e97", 1.68, false);
        arc(c, REV_X, REV_Y, REV_RADIUS, mark, end, "#6a211b", 11.4, false);
        arc(c, REV_X, REV_Y, REV_RADIUS + 6, mark, end, "#ff4328", 2.55, false);
        for (int i = 0; i <= 36; i++) {
            double a = REV_START + REV_SPAN * i / 36;
            boolean major = i % 4 == 0;
            double r = REV_RADIUS + (major ? 21 : 11.5);
            String col = i >= 32 ? RED : major ? WHITE : "#889197";
            line(c, REV_X + r * Math.cos(a), REV_Y + r * Math.sin(a),
                    REV_X + (REV_RADIUS + 6) * Math.cos(a), REV_Y + (REV_RADIUS + 6) * Math.sin(a), col, major ? 3.46 : 1.55);
            if (major) label(c, String.valueOf(i * .25), REV_X + 398 * Math.cos(a), REV_Y + 398 * Math.sin(a), 27, col, 535, "center", "race", 999);
        }
        label(c, imperial ? "mph" : "km/h", 614, 168, 22, "#ced4d6", 507);
        double[][] cfgs = {{152, -1}, {196, 1}};
        for (double[] cfg : cfgs) {
            double y = cfg[0], side = cfg[1], x = 150;
            arc(c, x, y, 13.3, 0, TAU, "#bec4c8", 2.05, false);
            label(c, side < 0 ? "F" : "R", x, y, 15, "#d1d5d5", 614);
            double hh = side < 0 ? -1.57 : 1.57;
            arc(c, x, y, 16.9, hh - .68, hh + .68, "#dae1e2", 3.3, false);
        }
        line(c, 135, 228, 249, 228, "#454e52", 1.3);
    }

    private void sectorRibbon(Canvas c, VehicleState s) {
        double at = Math.max(0, Math.min(Route.LENGTH, s.d));
        double hgt = 1545;
        double start = Math.max(0, Math.min(Route.LENGTH - hgt, at - hgt * .18));
        double x0 = 1e6, x1 = -1e6, z0 = 1e6, z1 = -1e6;
        int k = 0;
        double[] route = new double[3];
        for (int j = 0; j <= 103; j++) {
            Route.roadPoint(start + j * 15, 0, 0, route);
            path[k++] = (float) route[0];
            path[k++] = (float) route[2];
            x0 = Math.min(x0, route[0]); x1 = Math.max(x1, route[0]);
            z0 = Math.min(z0, route[2]); z1 = Math.max(z1, route[2]);
        }
        double fx = Math.min(.403, 89 / Math.max(1, x1 - x0));
        double fz = 139 / Math.max(1, z1 - z0);
        double cxm = (x0 + x1) * .5, czm = (z0 + z1) * .5;
        ribbon(c, path, k, 0, fx, fz, cxm, czm, "#343c42", 4.2);
        ribbon(c, path, k, 2 * (int) Math.round((at - start) / 15), fx, fz, cxm, czm, "#c4cace", 3.3);
        double[] vehicle = Route.roadPoint(at, 0, 0);
        double x = 778 + fx * (vehicle[0] - cxm), y = 194 + fz * (vehicle[2] - czm);
        arc(c, x, y, 9.5, 0, TAU, "#110e0c", 0, true);
        arc(c, x, y, 6.6, 0, TAU, RED, 0, true);
        arc(c, x, y, 2.4, 0, TAU, "#f9d1ac", 0, true);
    }

    private void ribbon(Canvas c, float[] path, int k, int start, double fx, double fz,
                        double cxm, double czm, String tone, double thickness) {
        if (start >= k - 2) return;
        Path p = new Path();
        p.moveTo((float) (778 + fx * (path[start] - cxm)), (float) (194 + fz * (path[start + 1] - czm)));
        for (int i = start + 2; i < k; i += 2) {
            p.lineTo((float) (778 + fx * (path[i] - cxm)), (float) (194 + fz * (path[i + 1] - czm)));
        }
        strokePaint.setStyle(Paint.Style.STROKE);
        strokePaint.setShader(null);
        strokePaint.setColor(parseColor(tone));
        strokePaint.setStrokeWidth((float) thickness);
        strokePaint.setStrokeJoin(Paint.Join.ROUND);
        c.drawPath(p, strokePaint);
    }

    private void falcoLive(Canvas c, VehicleState s, int v, String g, double leftDist, boolean imperial, double headlights) {
        double p = clamp01(s.rpm / 9000);
        boolean hot = s.rpm / s.maxRPM() > .927;
        double stop = REV_START + REV_SPAN * p;
        String tone = hot ? RED : WHITE;
        arc(c, REV_X, REV_Y, REV_RADIUS, REV_START, stop, tone, 9.2, false);
        line(c, REV_X + Math.cos(stop) * 446, REV_Y + Math.sin(stop) * 446,
                REV_X + Math.cos(stop) * 417, REV_Y + Math.sin(stop) * 417, hot ? WHITE : RED, 5.1);
        double[][] cfgs = {{0, 152}, {2, 196}};
        for (double[] cfg : cfgs) {
            double peak = rotorPeak(s, (int) cfg[0]);
            int t = (int) Math.round(imperial ? peak * 1.8 + 32 : peak);
            label(c, t + (imperial ? "\u00b0F" : "\u00b0C"), 249, cfg[1], 26, peak > 690 ? ORANGE : "#e0e5e6", 530, "right", "", 77);
        }
        label(c, String.format(Locale.US, "%.1f", leftDist) + (imperial ? " mi" : " km"), 140, 257, 25, STEEL, 502, "left", "", 125);
        label(c, g, 451, 208, 127, tone, 732, "center", "race", 125);
        label(c, String.valueOf(v), 612, 224, 77, WHITE, 569, "center", "race", 155);
        sectorRibbon(c, s);
        lampsDraw(c, s, 1, headlights);
    }

    private double rotorPeak(VehicleState s, int first) {
        if (s.ride == null) return 0;
        return Math.max(s.ride.wheels[first].rotorC, s.ride.wheels[first + 1].rotorC);
    }

    private void stralePlate(Canvas c, boolean imperial, double limit) {
        fillRect(c, 0, 0, 960, 360, "#0c0c0b");
        String amber = "#ead8b2";
        graduations(c, 329, 180, 137, imperial ? 180 : 300, imperial ? 9 : 10, 5, 0, amber, true, new double[]{LEFT, RIGHT});
        graduations(c, 631, 180, 137, 8, 8, 5, limit / 8000, amber, true, new double[]{LEFT, RIGHT});
        label(c, imperial ? "mph" : "km/h", 329, 142, 19, amber, 481);
        label(c, "giri \u00d71000", 631, 142, 16.3, amber, 466, "center", "classic", 999);
        for (Object[] cfg : new Object[][]{{94, "Front"}, {866, "Rear"}}) {
            double x = ((Number) cfg[0]).doubleValue();
            graduations(c, x, 180, 71, imperial ? 1800 : 900, 3, 5, .76, amber, true, SIDE_SWEEP);
            label(c, cfg[1] + (imperial ? " \u00b0F" : " \u00b0C"), x, 208, 15.5, amber, 482, "center", "", 65);
        }
        Shader drum = gradient(c, 0, 236, 0, 284, new Object[][]{
                {0, "#030303"}, {.47, "#27241f"}, {.63, "#201e1a"}, {1, "#050504"}});
        for (Object[] cfg : new Object[][]{{329, 82}, {631, 43}}) {
            double x = ((Number) cfg[0]).doubleValue(), width = ((Number) cfg[1]).doubleValue();
            box(c, x - width * .5 - 2, 236, width + 4, 50, "#4c4030", 3.3, 0);
            box(c, x - width * .5 - 2, 234, width + 4, 50, "#050505", 3.3, 0);
            box(c, x - width * .5, 237, width, 45, drum, 1.3, 0);
        }
    }

    private void straleLive(Canvas c, VehicleState s, int v, String g, double headlights) {
        label(c, String.valueOf(v), 329, 260, 45, "#f8eaca", 589, "center", "classic", 76);
        label(c, g, 631, 260, 45, "#f8eaca", 589, "center", "classic", 36);
        lampsDraw(c, s, 2, headlights);
    }

    private void tripCounter(Canvas c, VehicleState s, boolean imperial) {
        applyTone(fillPaint, gradient(c, 0, 0, 0, 256, new Object[][]{
                {0, "#24221e"}, {.52, "#12120f"}, {1, "#1c1b19"}}));
        fillPaint.setStyle(Paint.Style.FILL);
        c.drawRect(0, 0, 512, 256, fillPaint);
        double scale = (imperial ? .621371192 : 1) * .1;
        String amber = "#ead8b2";
        Object[][] rows = {{"TRIP", 81, Math.max(0, s.d)}, {"TO GO", 177, Math.max(0, Route.LENGTH - s.d)}};
        for (Object[] row : rows) {
            String name = (String) row[0];
            double y = ((Number) row[1]).doubleValue();
            double val = ((Number) row[2]).doubleValue();
            label(c, name, 34, y - 12, 27, amber, 521, "left", "wide", 111);
            label(c, imperial ? "mi" : "km", 34, y + 20, 22, "#c7bda3", 504, "left", "", 999);
            double units = val * scale;
            Shader shade = gradient(c, 0, y - 38, 0, y + 38, new Object[][]{
                    {0, "#090905"}, {.38, "#34302a"}, {.57, "#25231f"}, {1, "#0b0a08"}});
            Shader color = gradient(c, 0, y - 38, 0, y + 38, new Object[][]{
                    {0, "#210d07"}, {.4, "#843822"}, {.67, "#542115"}, {1, "#1e0e08"}});
            box(c, 159, y - 40, 319, 82, "#645744", 4, 0);
            box(c, 159, y - 42, 319, 81, "#080806", 4, 0);
            for (int i = 0; i < 4; i++) {
                double step = Math.pow(10, 3 - i);
                double x = 168 + 73 * i + (i > 1 ? 12 : 0);
                int drum = (int) Math.floor(units / step) % 10;
                double t = Math.max(0, Math.min(1, units % step - (step - 1)));
                box(c, x, y - 35, 69, 69, i > 1 ? color : shade, 1, 0);
                line(c, x + 1, y - 31, x + 1, y + 31, i > 1 ? "#a56443" : "#5f5647", 1.8);
                c.save();
                c.clipRect((float) x, (float) (y - 34), (float) (x + 70), (float) (y + 33));
                for (int j = 0; j <= 1; j++) {
                    label(c, String.valueOf((drum + j) % 10), x + 35, y + (j - t) * 67, 65,
                            i > 1 ? "#f4e3c9" : "#f1e4c9", 548, "center", "classic", 999);
                }
                c.restore();
            }
            arc(c, 318, y + 21, 4.2, 0, TAU, amber, 0, true);
            box(c, 164, y - 35, 310, 70, gradient(c, 0, y - 35, 0, y + 35, new Object[][]{
                    {0, "rgba(3,3,3,.89)"}, {.33, "rgba(3,3,3,.0)"}, {.66, "rgba(3,3,3,.0)"}, {1, "rgba(3,3,3,.82)"}}), 0, 0);
        }
    }

    private void guidance(Canvas c, double turn, String color) {
        c.save();
        c.translate(42, 53);
        strokePaint.setStrokeJoin(Paint.Join.ROUND);
        strokePaint.setStrokeCap(Paint.Cap.ROUND);
        Path p = new Path();
        p.moveTo((float) (-turn * 8), 18);
        p.lineTo((float) (-turn * 8), 9);
        p.cubicTo((float) (-turn * 8), -3, (float) (turn * 10), -2, (float) (turn * 10), -14);
        strokePaint.setStyle(Paint.Style.STROKE);
        strokePaint.setShader(null);
        strokePaint.setColor(parseColor(color));
        strokePaint.setStrokeWidth(5.1f);
        c.drawPath(p, strokePaint);
        c.translate((float) (turn * 10), -13);
        Path arrow = new Path();
        arrow.moveTo(-10, 2);
        arrow.lineTo(0, -12);
        arrow.lineTo(10, 2);
        arrow.close();
        fillPaint.setStyle(Paint.Style.FILL);
        fillPaint.setShader(null);
        fillPaint.setColor(parseColor(color));
        c.drawPath(arrow, fillPaint);
        c.restore();
    }

    private void profile(Canvas c, VehicleState s, boolean imperial) {
        double at = clamp01(s.d / Route.LENGTH) * Route.LENGTH;
        double span = Math.min(1000, Route.LENGTH - at);
        double elevation = Route.roadPoint(at, 0, 0)[1];
        int height = (int) Math.round(elevation * (imperial ? 3.28084 : 1));
        label(c, height + (imperial ? " ft" : " m"), 25, 165, 23, "#dbe1e3", 525, "left", "", 999);
        if (span < 25) return;
        double lo = Double.POSITIVE_INFINITY, hi = Double.NEGATIVE_INFINITY;
        double reach = 145 * span / 1000;
        float[] ys = new float[37];
        for (int i = 0; i <= 36; i++) {
            double y = Route.roadPoint(at + i * span / 36, 0, 0)[1];
            ys[i] = (float) y;
            lo = Math.min(lo, y);
            hi = Math.max(hi, y);
        }
        double mid = (lo + hi) * .5, denom = Math.max(19, hi - lo);
        Path p = new Path();
        p.moveTo(28, (float) (207 - (ys[0] - mid) * 29 / denom));
        for (int i = 1; i <= 36; i++) p.lineTo((float) (28 + reach * i / 36), (float) (207 - (ys[i] - mid) * 29 / denom));
        strokePaint.setStyle(Paint.Style.STROKE);
        strokePaint.setShader(null);
        strokePaint.setColor(parseColor("#c1cbd2"));
        strokePaint.setStrokeWidth(2.55f);
        c.drawPath(p, strokePaint);
        p.lineTo((float) (28 + reach), 226);
        p.lineTo(28, 226);
        p.close();
        applyTone(fillPaint, gradient(c, 0, 189, 0, 226, new Object[][]{
                {0, "rgba(138,162,183,.55)"}, {1, "rgba(68,91,117,.04)"}}));
        fillPaint.setStyle(Paint.Style.FILL);
        c.drawPath(p, fillPaint);
        arc(c, 28, 207 - (ys[0] - mid) * 29 / denom, 4.8, 0, TAU, RED, 0, true);
    }

    private void plot(Canvas c, VehicleState s, boolean imperial, boolean track) {
        int stage = Route.stageAt(s.d);
        double upcomingStart = stage + 1 < Route.SECTIONS.length
                ? Route.SECTIONS[stage + 1].start : Route.LENGTH;
        String upcomingName = stage + 1 < Route.SECTIONS.length
                ? Route.SECTIONS[stage + 1].name : "Punta Stella";
        double dist = Math.max(0, upcomingStart - s.d);
        double factor = imperial ? .621371192 : 1;
        double x = 301, y = 174, z = .442;
        double theta = Route.heading(s.d) + s.yaw;
        double[] vehicle = Route.roadPoint(s.d, s.l, 0);
        if (atlas != null) {
            applyTone(fillPaint, "#153e59");
            fillPaint.setStyle(Paint.Style.FILL);
            c.drawRect(0, 0, 512, 256, fillPaint);
            c.save();
            c.translate((float) x, (float) y);
            c.rotate((float) -Math.toDegrees(theta));
            c.scale((float) z, (float) z);
            double west = -944, north = -23936, pitch = 3.2;
            int cols = 640, rows = 7808;
            double u = (vehicle[0] - west) / pitch, vv = (vehicle[2] - north) / pitch;
            int span = 251;
            int left = (int) Math.max(0, Math.min(cols - 2 * span, Math.floor(u) - span));
            int top = (int) Math.max(0, Math.min(rows - 2 * span, Math.floor(vv) - span));
            Rect src = new Rect(left * (int) pitch, top * (int) pitch, (left + 2 * span) * (int) pitch, (top + 2 * span) * (int) pitch);
            // Source rect is in texel units of the relief plate (pitch px per world metre in JS drawImage units):
            // JS drawImage(atlas,left,top,span*2,span*2, ...) uses texel coords directly.
            src = new Rect(left, top, left + span * 2, top + span * 2);
            RectF dst = new RectF((float) ((left - u) * pitch), (float) ((top - vv) * pitch),
                    (float) ((left - u) * pitch + span * 2 * pitch), (float) ((top - vv) * pitch + span * 2 * pitch));
            c.drawBitmap(atlas, src, dst, null);
            c.restore();
            if (track) {
                fillPaint.setShader(null);
                fillPaint.setColor(Color.argb((int) (.52 * 255), 6, 14, 24));
                c.drawRect(0, 0, 512, 256, fillPaint);
            }
        } else {
            applyTone(fillPaint, gradient(c, 0, 0, 512, 0, new Object[][]{
                    {0, "#203f5b"}, {.43, "#294c61"}, {.59, "#3b4e40"}, {1, "#263925"}}));
            fillPaint.setStyle(Paint.Style.FILL);
            c.drawRect(0, 0, 512, 256, fillPaint);
        }
        c.save();
        strokePaint.setStrokeJoin(Paint.Join.ROUND);
        strokePaint.setStrokeCap(Paint.Cap.ROUND);
        double ct = Math.cos(theta), sn = Math.sin(theta);
        int k = 0;
        double origin = Math.max(0, Math.floor((s.d - 900) / 5) * 5);
        double end = Math.min(Route.LENGTH, origin + 1980);
        for (double d = origin; d <= end; d += 5) {
            double[] rp = Route.roadPoint(d, 0, 0);
            double relx = rp[0] - vehicle[0], relz = rp[2] - vehicle[2];
            path[k++] = (float) (x + (relx * ct + relz * sn) * z);
            path[k++] = (float) (y + (relz * ct - relx * sn) * z);
        }
        plotRoad(c, path, k, origin, origin, end, "#131d1f", 10.1);
        plotRoad(c, path, k, origin, origin, s.d, "#afbcc1", 5.4);
        plotRoad(c, path, k, origin, s.d, end, track ? "#f55438" : "#ffb04b", 6.6);
        plotRoad(c, path, k, origin, s.d, end, track ? "#ff8b67" : "#ffe19d", 2.45);
        for (double[] spanT : Route.TUNNELS) {
            if (spanT[0] < end && spanT[1] > origin) plotRoad(c, path, k, origin, spanT[0], spanT[1], "#899692", 3.1);
        }
        if (dist < 850 && upcomingStart <= end) {
            int idx = 2 * (int) Math.round((upcomingStart - origin) / 5);
            arc(c, path[idx], path[idx + 1], 8.3, 0, TAU, "#0b1417", 0, true);
            arc(c, path[idx], path[idx + 1], 6.1, 0, TAU, "#f8ce89", 3.3, false);
        }
        c.translate((float) x, (float) y);
        Path arrow = new Path();
        arrow.moveTo(0, -22);
        arrow.lineTo(15, 15);
        arrow.lineTo(0, 9);
        arrow.lineTo(-15, 15);
        arrow.close();
        strokePaint.setStyle(Paint.Style.STROKE);
        strokePaint.setShader(null);
        strokePaint.setColor(parseColor("#10171c"));
        strokePaint.setStrokeWidth(8.8f);
        c.drawPath(arrow, strokePaint);
        strokePaint.setColor(parseColor("#fff9e8"));
        strokePaint.setStrokeWidth(4.6f);
        c.drawPath(arrow, strokePaint);
        fillPaint.setStyle(Paint.Style.FILL);
        fillPaint.setColor(parseColor(track ? "#f1f5f8" : "#d52917"));
        c.drawPath(arrow, fillPaint);
        Path inner = new Path();
        inner.moveTo(0, -20);
        inner.lineTo(14, 14);
        inner.lineTo(0, 8);
        inner.close();
        fillPaint.setColor(parseColor(track ? "#9ca8b0" : "#ff6240"));
        c.drawPath(inner, fillPaint);
        c.restore();
        box(c, 0, 0, 273, 256, gradient(c, 0, 0, 273, 0, new Object[][]{
                {0, "rgba(4,9,14,.91)"}, {.46, "rgba(4,9,14,.68)"}, {1, "rgba(4,9,14,.0)"}}), 0, 0);
        box(c, 0, 0, 512, 128, gradient(c, 0, 0, 0, 128, new Object[][]{
                {0, "rgba(3,7,9,.48)"}, {1, "rgba(3,7,9,.0)"}}), 0, 0);
        guidance(c, Math.max(-1, Math.min(1, (Route.heading(s.d + 63) - Route.heading(s.d)) * 2.35)),
                track ? "#ff6145" : "#ffd691");
        String remain = dist < 155
                ? Math.round(dist * (imperial ? 3.28084 : 1)) + (imperial ? " ft" : " m")
                : String.format(Locale.US, "%.1f", dist * .001 * factor) + (imperial ? " mi" : " km");
        label(c, remain, 77, 51, 39, "#fcf9f2", 569, "left", track ? "race" : "", 147);
        label(c, upcomingName, 24, 101, 28, "#edf1ee", 503, "left", "", 205);
        if (track) {
            profile(c, s, imperial);
        } else {
            double spanM = (imperial ? 500 * .3048 : 200) * z;
            label(c, imperial ? "500 ft" : "200 m", 24, 195, 20, "#c8d1d2", 470, "left", "", 999);
            line(c, 26, 211, 26, 218, "#cad2d4", 2.4);
            line(c, 26 + spanM, 211, 26 + spanM, 218, "#cad2d4", 2.4);
            line(c, 26, 218, 26 + spanM, 218, "#cad2d4", 2.4);
        }
        double rx = 462, ry = 53;
        label(c, "N", rx - sn * 25, ry - ct * 25, 18, WHITE, 552);
        for (int side = 1; side >= -1; side -= 2) {
            Path p = new Path();
            p.moveTo((float) (rx - Math.cos(theta) * 4), (float) (ry + Math.sin(theta) * 4));
            p.lineTo((float) (rx - Math.sin(theta) * 14 * side), (float) (ry - Math.cos(theta) * 14 * side));
            p.lineTo((float) (rx + Math.cos(theta) * 4), (float) (ry - Math.sin(theta) * 4));
            p.close();
            fillPaint.setStyle(Paint.Style.FILL);
            fillPaint.setShader(null);
            fillPaint.setColor(parseColor(side > 0 ? "#ff6342" : "#edece8"));
            c.drawPath(p, fillPaint);
        }
    }

    private void plotRoad(Canvas c, float[] path, int k, double origin, double a, double b, String color, double width) {
        int begin = Math.max(0, (int) Math.round((a - origin) / 5)) * 2;
        int stop = Math.min(k - 2, (int) Math.round((b - origin) / 5) * 2);
        if (begin >= stop) return;
        Path p = new Path();
        p.moveTo(path[begin], path[begin + 1]);
        for (int i = begin + 2; i <= stop; i += 2) p.lineTo(path[i], path[i + 1]);
        strokePaint.setStyle(Paint.Style.STROKE);
        strokePaint.setShader(null);
        strokePaint.setColor(parseColor(color));
        strokePaint.setStrokeWidth((float) width);
        c.drawPath(p, strokePaint);
    }

    // ------------------------------------------------------------- update

    public void update(VehicleState s, int carId, boolean imperial, double headlights) {
        double t = s.time;
        boolean reset = previousId != carId || unitsImperial != imperial || t < lastTime
                || Math.abs(lastD - s.d) > 20;
        if (reset) {
            previousId = carId;
            unitsImperial = imperial;
            if (carId == 0) corsaPlate(baseC, imperial, s.maxRPM());
            else if (carId == 1) trackPlate(baseC, imperial, s.maxRPM());
            else stralePlate(baseC, imperial, s.maxRPM());
        }
        boolean beam = headlights > .12;
        int gear = s.gear;
        if (reset || t - lastTime >= .032 || gear != lastGear || beam != lastBeam) {
            int v = (int) Math.round(CockpitReadings.scaleSpeed(s, imperial));
            String g = gear < 0 ? "R" : gear == 0 ? "N" : String.valueOf(gear);
            double remaining = Math.max(0, Route.LENGTH - s.d) * .001 * (imperial ? .621371192 : 1);
            liveC.drawBitmap(baseBmp, 0, 0, null);
            if (carId == 0) corsaLive(liveC, s, v, g, remaining, headlights);
            else if (carId == 1) falcoLive(liveC, s, v, g, remaining, imperial, headlights);
            else straleLive(liveC, s, v, g, headlights);
            liveDirty = true;
            lastTime = t;
            lastD = s.d;
            lastGear = gear;
            lastBeam = beam;
        }
        if (reset || t - lastMap >= .122) {
            if (carId == 2) tripCounter(auxC, s, imperial);
            else plot(auxC, s, imperial, carId == 1);
            radioDirty = true;
            lastMap = t;
        }
    }

    private static double clamp01(double v) { return Math.max(0, Math.min(1, v)); }
}
