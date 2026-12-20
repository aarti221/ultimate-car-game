package com.strada.game.world;

/** Validates the landscape.js packet queue port (W23). */
public final class LandscapePacketsTest {
    private static int checks, failures;

    private static void check(String name, boolean ok) {
        checks++;
        if (!ok) { failures++; System.out.println("FAIL " + name); }
    }

    public static void main(String[] args) {
        LandscapePackets p = new LandscapePackets();
        check("contains before warm", !p.contains("road", 0));
        p.configure(13, 9, 7);
        p.warm(0);

        // Original landscape.js warm(at) enqueue order:
        // i=0: road0, grove0, road-1, grove-1
        // i=1: road1, grove1, road-2, grove-2
        // i=2: road2, grove2, road-3, grove-3, soil0, soil1, soil-1
        // i>=3: road i, (grove i if i<=forest), road -(i+1), (grove -(i+1) if i<rear)
        java.util.List<String> expect = new java.util.ArrayList<>();
        expect.add("road:0"); expect.add("grove:0");
        expect.add("road:-1"); expect.add("grove:-1");
        expect.add("road:1"); expect.add("grove:1");
        expect.add("road:-2"); expect.add("grove:-2");
        expect.add("road:2"); expect.add("grove:2");
        expect.add("road:-3"); expect.add("grove:-3");
        expect.add("soil:0"); expect.add("soil:1"); expect.add("soil:-1");
        expect.add("road:3"); expect.add("grove:3");
        expect.add("road:-4"); expect.add("grove:-4");
        expect.add("road:4"); expect.add("grove:4");
        expect.add("road:-5"); expect.add("grove:-5");
        expect.add("road:5"); expect.add("grove:5");
        expect.add("road:-6"); expect.add("grove:-6");
        expect.add("road:6"); expect.add("grove:6");
        expect.add("road:-7"); expect.add("grove:-7");
        expect.add("road:7"); expect.add("grove:7");
        expect.add("road:8"); expect.add("grove:8");
        expect.add("road:9"); expect.add("grove:9");
        expect.add("road:10");
        expect.add("road:11");
        expect.add("road:12");
        expect.add("road:13");

        java.util.List<String> got = new java.util.ArrayList<>();
        for (LandscapePackets.Job j : p.pending()) got.add(j.kind + ":" + j.index);
        check("warm order", got.equals(expect));

        check("contains road in", p.contains("road", 5));
        check("contains road out", !p.contains("road", 20));
        check("contains road out back", !p.contains("road", -8));
        check("contains grove in", p.contains("grove", 9));
        check("contains grove out", !p.contains("grove", 10));
        check("contains soil in", p.contains("soil", 1));
        check("contains soil out", !p.contains("soil", 2));

        // One job in flight: advance() hands the next in-window job
        // to the (simulated) worker and holds busy until complete().
        LandscapePackets.Job j = p.advance();
        check("advance pops road:0", j != null && j.kind.equals("road") && j.index == 0);
        check("advance holds busy", p.advance() == null);
        p.complete();
        j = p.advance();
        check("complete resumes with grove:0", j != null && j.kind.equals("grove") && j.index == 0);
        check("advance again held", p.advance() == null);

        System.out.printf("%d checks, %d failures%n", checks, failures);
        if (failures > 0) System.exit(1);
        System.out.println("LandscapePackets PASS");
    }
}
