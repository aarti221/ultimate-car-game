package com.strada.game.world;

import java.nio.file.Files;
import java.nio.file.Path;

/** Validates the cockpit archive parser against the real survey. */
public final class CockpitDataTest {
    private static int checks, failures;

    public static void main(String[] args) throws Exception {
        Path base = Path.of(args.length > 0 ? args[0] : "app/src/main/assets/models");
        CockpitData.Cabin[] cabins = CockpitData.parse(Files.readAllBytes(base.resolve("cockpit.bin")));
        check("3 cabins", cabins.length == 3);
        int[] expectCabin = {59801, 60193, 62060};
        for (int i = 0; i < 3; i++) {
            CockpitData.Cabin c = cabins[i];
            check("car" + i + " seat", Math.abs(c.seatX + .345) < .001 && c.seatY > .79 && c.seatY < .83);
            check("car" + i + " cabin verts", c.cabin.vertexCount() == expectCabin[i]);
            check("car" + i + " wheel verts", c.wheel.vertexCount() > 10000);
            check("car" + i + " glass verts", c.glass.vertexCount() == 509);
            check("car" + i + " gloves rigged", c.gloves != null && c.gloves.vertexCount() > 10000);
            check("car" + i + " finite", finite(c.cabin.positions) && finite(c.cabin.finish));
            boolean idxOk = true;
            for (int v : c.cabin.indices) if (v < 0 || v >= c.cabin.vertexCount()) idxOk = false;
            check("car" + i + " indices in range", idxOk);
        }
        boolean hasInstrument = false, hasHand = false;
        for (float f : cabins[0].cabin.finish) {
            int code = (int) f;
            if (code == 20 || code == 21) hasInstrument = true;
        }
        for (float f : cabins[0].gloves.finish) {
            int code = (int) f;
            if (code >= 45 && code <= 53) hasHand = true;
        }
        check("instrument surfaces present", hasInstrument);
        check("glove surfaces present", hasHand);
        System.out.printf("cockpit: cabin0 seat=(%.3f,%.3f,%.3f,%.3f)%n",
                cabins[0].seatX, cabins[0].seatY, cabins[0].seatZ, cabins[0].seatPhi);

        System.out.printf("%d checks, %d failures%n", checks, failures);
        if (failures > 0) System.exit(1);
        System.out.println("Cockpit data PASS");
    }

    private static boolean finite(float[] a) {
        for (float f : a) if (!Float.isFinite(f)) return false;
        return true;
    }

    private static void check(String name, boolean ok) {
        checks++;
        if (!ok) {
            failures++;
            System.out.println("FAIL " + name);
        }
    }
}
