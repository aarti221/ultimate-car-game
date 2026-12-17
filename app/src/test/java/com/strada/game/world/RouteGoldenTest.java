package com.strada.game.world;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

/**
 * Compares the Java Route port against golden vectors produced by running the
 * original JavaScript route.js in Node (tools/golden/gen-route-golden.mjs).
 *
 * <p>Plain Java so it runs without JUnit or an Android SDK:
 * <pre>
 *   javac -d build/classes app/src/main/java/com/strada/game/world/Route.java \
 *         app/src/test/java/com/strada/game/world/RouteGoldenTest.java
 *   java -cp build/classes com.strada.game.world.RouteGoldenTest
 * </pre>
 */
public final class RouteGoldenTest {
    private static int checks = 0;
    private static int failures = 0;

    public static void main(String[] args) throws Exception {
        Path csv = Path.of(args.length > 0 ? args[0] : "app/src/test/resources/golden/route.csv");
        List<String> lines = Files.readAllLines(csv);
        for (String line : lines) {
            if (line.isBlank()) continue;
            String[] p = line.split(",");
            switch (p[0]) {
                case "road" -> {
                    double d = d(p[1]);
                    close("heading", d, Route.heading(d), d(p[2]), 1e-10);
                    close("grade", d, Route.grade(d), d(p[3]), 1e-10);
                    close("altitude", d, Route.altitude(d), d(p[4]), 1e-9);
                    close("curve", d, Route.curve(d), d(p[5]), 1e-10);
                    close("bank", d, Route.bank(d), d(p[6]), 1e-10);
                    close("tunnelShade", d, Route.tunnelShade(d), d(p[7]), 1e-12);
                }
                case "point" -> {
                    double dd = d(p[1]), l = d(p[2]), h = d(p[3]);
                    double[] out = new double[3];
                    Route.roadPoint(dd, l, h, out);
                    close("point.x", dd, out[0], d(p[4]), 1e-6);
                    close("point.y", dd, out[1], d(p[5]), 1e-6);
                    close("point.z", dd, out[2], d(p[6]), 1e-6);
                }
                case "terrain" -> {
                    double dd = d(p[1]), l = d(p[2]);
                    close("terrain", dd, Route.terrainHeight(dd, l), d(p[3]), 1e-7);
                }
                case "creek" -> {
                    double dd = d(p[1]);
                    close("creekExtent", dd, Route.creekExtent(dd), d(p[2]), 1e-10);
                    close("creekWidth", dd, Route.creekWidth(dd), d(p[3]), 1e-10);
                    close("creekHead", dd, Route.creekHead(dd), d(p[4]), 1e-9);
                    close("drift.left", dd, Route.drift(dd, -7.2), d(p[5]), 1e-10);
                    close("drift.right", dd, Route.drift(dd, 6.1), d(p[6]), 1e-10);
                }
                default -> throw new IllegalStateException("Unknown row " + p[0]);
            }
        }
        System.out.printf("%d checks, %d failures%n", checks, failures);
        if (failures > 0) System.exit(1);
        System.out.println("Route golden vectors PASS");
    }

    private static double d(String s) { return Double.parseDouble(s); }

    private static void close(String what, double at, double got, double want, double tol) {
        checks++;
        double err = Math.abs(got - want);
        if (!(err <= tol)) {
            failures++;
            if (failures <= 25) {
                System.out.printf("FAIL %s at %.6f: got %.17g want %.17g (err %.3g > %g)%n",
                        what, at, got, want, err, tol);
            }
        }
    }
}
