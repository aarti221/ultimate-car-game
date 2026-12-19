package com.strada.game.world;

import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;

import java.util.ArrayList;
import java.util.List;

/**
 * Canvas bake of the 1536 px sign atlas (signage.js + sign-layout.js):
 * chevron/warning/speed/tunnel/distance/direction sheet faces drawn
 * with the original vector pictograms and road-type lettering.
 * Face rectangles follow sign-layout.js exactly (cells, pads, labels).
 */
public final class SignAtlas {
    private SignAtlas() {}

    public static final int SIZE = 1536;

    public static final class Face {
        public int cell;
        public String kind;
        public int x, y, width, height, pad;
        public String label = "";
    }

    private static final java.util.Map<String, float[]> SHEETS = new java.util.HashMap<>();

    private static void sheet(String kind, float w, float h, float r) {
        SHEETS.put(kind, new float[]{w, h, r});
    }

    static {
        sheet("chevron", .654f, .802f, .039f);
        sheet("warning", 1.064f, .921451f, .059f);
        sheet("speed", .712f, .712f, .356f);
        sheet("distance", .818f, .299f, .042f);
        sheet("tunnel", .872f, .926f, .054f);
        sheet("direction", 2.815f, .864f, .064f);
    }

    private static float sheetW(String kind) { return SHEETS.get(kind)[0]; }
    private static float sheetH(String kind) { return SHEETS.get(kind)[1]; }
    private static float sheetR(String kind) { return SHEETS.get(kind)[2]; }

    public static final Face[] FACES = buildFaces();

    private static Face plate(int cell, String kind, int x, int y, int w, int h, String label, int pad) {
        Face f = new Face();
        f.cell = cell; f.kind = kind; f.x = x; f.y = y; f.width = w; f.height = h;
        f.label = label; f.pad = pad;
        return f;
    }

    private static Face[] buildFaces() {
        Face[] faces = new Face[32];
        Face chevron = plate(1, "chevron", 0, 0, 384, 384, "", 16);
        faces[1] = chevron;
        faces[0] = chevron;
        faces[2] = plate(2, "warning", 384, 0, 384, 384, "", 16);
        faces[8] = plate(8, "warning", 768, 0, 384, 384, "", 16);
        faces[3] = plate(3, "warning", 1152, 0, 384, 384, "", 16);
        faces[4] = plate(4, "speed", 0, 384, 320, 336, "60", 16);
        faces[5] = plate(5, "speed", 320, 384, 320, 336, "80", 16);
        faces[7] = plate(7, "tunnel", 640, 384, 384, 336, "", 16);
        String[] destinations = {"BOSCO VERDE", "SAN LUCA", "VAL DI ROCCA",
                "PASSO DELLE AQUILE", "COSTA D\u2019ORO", "PUNTA STELLA"};
        for (int i = 0; i < destinations.length; i++) {
            faces[9 + i] = plate(9 + i, "direction", (i % 2) * 768, 832 + (i / 2) * 232, 768, 232, destinations[i], 16);
        }
        List<Object[]> inserts = new ArrayList<>();
        inserts.add(new Object[]{6, "3 km"});
        for (int i = 0; i < Route.TUNNELS.length; i++) {
            inserts.add(new Object[]{15 + i, (int) (Route.TUNNELS[i][1] - Route.TUNNELS[i][0]) + " m"});
        }
        inserts.add(new Object[]{25, "300 m"});
        for (int i = 0; i < inserts.size(); i++) {
            int cell = (Integer) inserts.get(i)[0];
            String label = (String) inserts.get(i)[1];
            int x = i < 6 ? 1024 + (i % 2) * 256 : (i - 6) * 256;
            int y = i < 6 ? 384 + (i / 2) * 112 : 720;
            faces[cell] = plate(cell, "distance", x, y, 256, 112, label, 10);
        }
        return faces;
    }

    private static final int WHITE = Color.parseColor("#faf9f4");
    private static final int INK = Color.parseColor("#0b1014");
    private static final int RED = Color.parseColor("#c91a1e");
    private static final int AMBER = Color.parseColor("#ffbf13");
    private static final int BLUE = Color.parseColor("#08569b");

    private static final Paint FILL = new Paint(Paint.ANTI_ALIAS_FLAG);
    private static final Paint STROKE = new Paint(Paint.ANTI_ALIAS_FLAG);

    private static void box(Canvas c, float x, float y, float w, float h, float r, int fill) {
        Path p = new Path();
        p.addRoundRect(new RectF(x, y, x + w, y + h), Math.max(.003f, r), Math.max(.003f, r), Path.Direction.CW);
        FILL.setStyle(Paint.Style.FILL);
        FILL.setColor(fill);
        c.drawPath(p, FILL);
    }

    private static void polygon(Canvas c, float[][] points, int fill) {
        Path p = new Path();
        p.moveTo(points[0][0], points[0][1]);
        for (int i = 1; i < points.length; i++) p.lineTo(points[i][0], points[i][1]);
        p.close();
        FILL.setStyle(Paint.Style.FILL);
        FILL.setColor(fill);
        c.drawPath(p, FILL);
    }

    private static void frame(Canvas c, String kind, float d, int fill) {
        float w = sheetW(kind), h = sheetH(kind), r = sheetR(kind);
        box(c, d, d, w - 2 * d, h - 2 * d, Math.max(.003f, r - d), fill);
    }

    /** Canvas arcTo(x1,y1,x2,y2,r) approximation via a quadratic corner. */
    private static void arcCorner(Path p, float fromX, float fromY,
                                  float cornerX, float cornerY, float toX, float toY, float r) {
        double d1 = Math.hypot(fromX - cornerX, fromY - cornerY);
        double d2 = Math.hypot(toX - cornerX, toY - cornerY);
        double t1 = Math.min(r * 1.6, d1 * .45);
        double t2 = Math.min(r * 1.6, d2 * .45);
        float p1x = (float) (cornerX + (fromX - cornerX) / d1 * t1);
        float p1y = (float) (cornerY + (fromY - cornerY) / d1 * t1);
        float p2x = (float) (cornerX + (toX - cornerX) / d2 * t2);
        float p2y = (float) (cornerY + (toY - cornerY) / d2 * t2);
        p.lineTo(p1x, p1y);
        p.quadTo(cornerX, cornerY, p2x, p2y);
    }

    private static void warning(Canvas c, String kind, int cell) {
        float w = sheetW(kind), h = sheetH(kind), r = sheetR(kind);
        triangle(c, w, h, r, 0, WHITE);
        triangle(c, w, h, r, .016f, RED);
        triangle(c, w, h, r, .105f, WHITE);
        c.scale(w / 1000, w / 1000);
        if (cell == 3) {
            polygon(c, new float[][]{{559, 364}, {758, 710}, {471, 710}, {564, 641}, {587, 589},
                    {538, 542}, {556, 489}, {537, 421}}, INK);
            polygon(c, new float[][]{{452, 374}, {504, 386}, {496, 435}, {451, 448}, {419, 409}}, INK);
            polygon(c, new float[][]{{392, 497}, {433, 510}, {449, 559}, {397, 593}, {350, 567}, {352, 526}}, INK);
            polygon(c, new float[][]{{282, 649}, {330, 631}, {378, 668}, {360, 711}, {263, 711}, {252, 681}}, INK);
            polygon(c, new float[][]{{427, 644}, {457, 622}, {502, 644}, {467, 679}, {431, 677}}, INK);
        } else {
            STROKE.setStyle(Paint.Style.STROKE);
            STROKE.setStrokeWidth(73);
            STROKE.setStrokeCap(Paint.Cap.BUTT);
            STROKE.setStrokeJoin(Paint.Join.ROUND);
            STROKE.setColor(INK);
            Path p = new Path();
            if (cell == 2) {
                p.moveTo(389, 714);
                p.lineTo(389, 694);
                arcCorner(p, 389, 694, 389, 646, 623, 566, 63);
                arcCorner(p, 623, 566, 623, 566, 500, 477, 55);
                arcCorner(p, 500, 477, 500, 477, 500, 415, 62);
                p.lineTo(500, 415);
                c.drawPath(p, STROKE);
                polygon(c, new float[][]{{407, 435}, {500, 290}, {593, 435}}, INK);
            } else {
                p.moveTo(395, 714);
                p.lineTo(395, 609);
                p.cubicTo(395, 526, 432, 488, 523, 488);
                c.drawPath(p, STROKE);
                polygon(c, new float[][]{{502, 395}, {626, 488}, {502, 581}}, INK);
            }
        }
    }

    private static void triangle(Canvas c, float w, float h, float r, float d, int fill) {
        float a = w / 2, x = (float) (Math.sqrt(3) * d), y = h - d, rad = Math.max(.006f, r - d);
        Path p = new Path();
        p.moveTo(a, y);
        arcCorner(p, a, y, x, y, a, 2 * d, rad);
        arcCorner(p, a, 2 * d, a, 2 * d, w - x, y, rad);
        arcCorner(p, w - x, y, w - x, y, x, y, rad);
        p.close();
        FILL.setStyle(Paint.Style.FILL);
        FILL.setColor(fill);
        c.drawPath(p, FILL);
    }

    private static void limitSign(Canvas c, String kind, String speed) {
        float w = sheetW(kind);
        float[][] circles = {{.5f, WHITE}, {.481f, RED}, {.382f, WHITE}};
        FILL.setStyle(Paint.Style.FILL);
        for (float[] cf : circles) {
            FILL.setColor((int) cf[1]);
            c.drawCircle(w / 2, w / 2, w * cf[0], FILL);
        }
        roadType(c, speed, w / 2, w / 2, .269f, .392f, INK, 11);
    }

    private static void distanceSign(Canvas c, String kind, String text) {
        float w = sheetW(kind), h = sheetH(kind);
        frame(c, kind, .018f, INK);
        frame(c, kind, .032f, WHITE);
        roadType(c, text, w / 2, h / 2, .132f, .467f, INK, 9);
        for (float bx : new float[]{.102f, w - .102f}) {
            polygon(c, new float[][]{{bx - .014f, .232f}, {bx - .014f, .132f}, {bx - .047f, .132f},
                    {bx, .063f}, {bx + .047f, .132f}, {bx + .014f, .132f}, {bx + .014f, .232f}}, INK);
        }
    }

    private static void tunnelSign(Canvas c, String kind) {
        float w = sheetW(kind), h = sheetH(kind);
        frame(c, kind, .028f, BLUE);
        c.translate(w * .5f, h * .5f);
        polygon(c, new float[][]{{-.332f, .291f}, {-.332f, -.119f}, {-.167f, -.291f},
                {.167f, -.291f}, {.332f, -.119f}, {.332f, .291f}}, WHITE);
        Path p = new Path();
        p.moveTo(-.228f, .026f);
        p.arcTo(new RectF(-.228f, .026f - .228f, .228f, .026f + .228f), 180, 180, false);
        p.lineTo(.228f, .291f);
        p.lineTo(-.228f, .291f);
        p.close();
        FILL.setStyle(Paint.Style.FILL);
        FILL.setColor(INK);
        c.drawPath(p, FILL);
        for (int s = -1; s <= 1; s += 2) {
            polygon(c, new float[][]{{s * .21f, .291f}, {s * .142f, .291f}, {s * .034f, .051f}, {s * .05f, .051f}}, WHITE);
        }
        polygon(c, new float[][]{{-.015f, .285f}, {.015f, .285f}, {.01f, .209f}, {-.01f, .209f}}, WHITE);
        polygon(c, new float[][]{{-.009f, .156f}, {.009f, .156f}, {.006f, .112f}, {-.006f, .112f}}, WHITE);
    }

    private static void destinationSign(Canvas c, String kind, String name) {
        float w = sheetW(kind), h = sheetH(kind);
        frame(c, kind, .027f, BLUE);
        box(c, .115f, .194f, .408f, .476f, .037f, WHITE);
        box(c, .132f, .211f, .374f, .442f, .023f, Color.parseColor("#104577"));
        roadType(c, "SP", .319f, .329f, .152f, .288f, WHITE, 12);
        roadType(c, "24", .319f, .535f, .164f, .288f, WHITE, 11);
        int split = name.lastIndexOf(' ');
        if (name.length() > 13 && split > 0) {
            roadType(c, name.substring(0, split), 1.405f, h / 2 - .138f, .207f, 1.56f, WHITE, 12);
            roadType(c, name.substring(split + 1), 1.405f, h / 2 + .134f, .207f, 1.56f, WHITE, 12);
        } else {
            roadType(c, name, 1.405f, h / 2, .238f, 1.575f, WHITE, 12);
        }
        polygon(c, new float[][]{{2.426f, .691f}, {2.426f, .397f}, {2.278f, .441f}, {2.488f, .157f},
                {2.698f, .441f}, {2.55f, .397f}, {2.55f, .691f}}, WHITE);
    }

    private static void roadType(Canvas c, String text, float x, float y, float height, float width,
                                 int colour, float spacing) {
        float run = -spacing;
        for (int i = 0; i < text.length(); i++) {
            Float gw = SignType.WIDTHS.get(text.charAt(i));
            run += (gw == null ? 27 : gw) + spacing;
        }
        float scale = Math.min(height / 100, width / run);
        c.save();
        c.translate(x - .5f * scale * run, y - .5f * height);
        c.scale(scale, height / 100);
        FILL.setStyle(Paint.Style.FILL);
        FILL.setColor(colour);
        for (int i = 0; i < text.length(); i++) {
            char ch = text.charAt(i);
            String d = SignType.PATHS.get(ch);
            if (d != null && !d.isEmpty()) {
                Path p = parseSvg(d);
                p.setFillType(Path.FillType.EVEN_ODD);
                c.drawPath(p, FILL);
            }
            Float gw = SignType.WIDTHS.get(ch);
            c.translate((gw == null ? 27 : gw) + spacing, 0);
        }
        c.restore();
    }

    /** Minimal SVG path parser for the glyph command subset (M/L/H/V/C/Q/Z). */
    static Path parseSvg(String d) {
        Path path = new Path();
        int i = 0, n = d.length();
        char cmd = 0;
        float cx = 0, cy = 0;
        boolean first = true;
        while (true) {
            while (i < n && (d.charAt(i) == ' ' || d.charAt(i) == ',')) i++;
            if (i >= n) break;
            char ch = d.charAt(i);
            if (Character.isLetter(ch)) {
                cmd = ch;
                i++;
                if (cmd == 'Z' || cmd == 'z') {
                    path.close();
                    continue;
                }
                first = true;
                continue;
            }
            int params = switch (cmd) {
                case 'M', 'L' -> 2;
                case 'H', 'V' -> 1;
                case 'C' -> 6;
                case 'Q' -> 4;
                default -> 0;
            };
            if (params == 0) break;
            float[] v = new float[params];
            for (int k = 0; k < params; k++) {
                while (i < n && (d.charAt(i) == ' ' || d.charAt(i) == ',')) i++;
                int start = i;
                if (i < n && (d.charAt(i) == '-' || d.charAt(i) == '+')) i++;
                while (i < n && (Character.isDigit(d.charAt(i)) || d.charAt(i) == '.')) i++;
                v[k] = Float.parseFloat(d.substring(start, i));
            }
            switch (cmd) {
                case 'M' -> {
                    if (first) path.moveTo(v[0], v[1]);
                    else path.lineTo(v[0], v[1]);
                    cx = v[0]; cy = v[1];
                }
                case 'L' -> { path.lineTo(v[0], v[1]); cx = v[0]; cy = v[1]; }
                case 'H' -> { path.lineTo(v[0], cy); cx = v[0]; }
                case 'V' -> { path.lineTo(cx, v[0]); cy = v[0]; }
                case 'C' -> { path.cubicTo(v[0], v[1], v[2], v[3], v[4], v[5]); cx = v[4]; cy = v[5]; }
                case 'Q' -> { path.quadTo(v[0], v[1], v[2], v[3]); cx = v[2]; cy = v[3]; }
                default -> { }
            }
            first = false;
        }
        return path;
    }

    /** Bakes the full atlas bitmap (1536x1536, canvas coordinates). */
    public static Bitmap bake() {
        Bitmap bmp = Bitmap.createBitmap(SIZE, SIZE, Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(bmp);
        c.drawColor(WHITE);
        java.util.Set<Face> seen = new java.util.HashSet<>();
        for (Face face : FACES) {
            if (face == null || !seen.add(face)) continue;
            String kind = face.kind;
            float w = sheetW(kind), h = sheetH(kind);
            c.save();
            int bg = kind.equals("chevron") ? INK
                    : kind.equals("speed") || kind.equals("warning") ? RED
                    : kind.equals("distance") ? WHITE : BLUE;
            FILL.setStyle(Paint.Style.FILL);
            FILL.setColor(bg);
            c.drawRect(face.x, face.y, face.x + face.width, face.y + face.height, FILL);
            c.translate(face.x + face.pad, face.y + face.pad);
            c.scale((face.width - 2f * face.pad) / w, (face.height - 2f * face.pad) / h);
            if (!kind.equals("warning") && !kind.equals("speed")) frame(c, kind, 0, WHITE);
            switch (kind) {
                case "chevron" -> {
                    frame(c, kind, .018f, INK);
                    polygon(c, new float[][]{{.079f, .054f}, {.312f, .054f}, {.575f, .401f},
                            {.312f, .748f}, {.079f, .748f}, {.342f, .401f}}, AMBER);
                }
                case "warning" -> warning(c, kind, face.cell);
                case "speed" -> limitSign(c, kind, face.label);
                case "distance" -> distanceSign(c, kind, face.label);
                case "tunnel" -> tunnelSign(c, kind);
                case "direction" -> destinationSign(c, kind, face.label);
                default -> { }
            }
            c.restore();
        }
        return bmp;
    }
}
