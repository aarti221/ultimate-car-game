package com.strada.game.world;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;

/** Validates the sign kit binary and the sign-site survey port. */
public final class SignDataTest {
    private static int checks, failures;

    public static void main(String[] args) throws Exception {
        Path base = Path.of(args.length > 0 ? args[0] : "app/src/main/assets/models");
        Map<String, SignKitsData.Kit> kits =
                SignKitsData.parse(Files.readAllBytes(base.resolve("signkits.bin")));
        check("8 kits", kits.size() == 8);
        for (String name : new String[]{"chevron", "warning", "speed", "distance", "tunnel", "direction", "post", "base"}) {
            SignKitsData.Kit k = kits.get(name);
            check(name + " present", k != null);
            if (k != null) {
                check(name + " dims", k.w > 0 && k.h > 0);
                check(name + " verts", k.vertexCount() > 10);
                check(name + " far split", k.far >= 0 && k.far <= k.indices.length);
                boolean codes = true;
                for (int i = 3; i < k.verts.length; i += 4) {
                    int code = (int) k.verts[i];
                    if (code < 0 || code > 6) codes = false;
                }
                check(name + " material codes", codes);
            }
        }

        java.util.List<SignSites.Site> signs = SignSites.roadSigns();
        check("signs surveyed", signs.size() > 120);
        boolean sorted = true;
        int tunnelBoards = 0, directionBoards = 0, chevrons = 0, warnings = 0;
        for (int i = 0; i < signs.size(); i++) {
            if (i > 0 && signs.get(i).d < signs.get(i - 1).d) sorted = false;
            for (SignSites.Board b : signs.get(i).boards) {
                if ("tunnel".equals(b.kind)) tunnelBoards++;
                if ("direction".equals(b.kind)) directionBoards++;
                if ("chevron".equals(b.kind)) chevrons++;
                if ("warning".equals(b.kind)) warnings++;
            }
        }
        check("signs sorted", sorted);
        check("tunnel signs per gallery", tunnelBoards == 10);
        check("direction boards", directionBoards >= 5);
        check("chevrons placed", chevrons > 20);
        check("warnings placed", warnings > 5);
        SignSites.Site first = signs.get(0);
        check("first sign at lakeside inset", Math.abs(first.d - 12) < 1);
        check("pocket at first sign", SignSites.signPocket(first.d, first.x, 1.33, .5) > 0);
        check("mounting height finite", Double.isFinite(SignSites.mountingHeight(first, 0)));
        System.out.printf("signs: %d sites, %d tunnel, %d direction, %d chevron, %d warning%n",
                signs.size(), tunnelBoards, directionBoards, chevrons, warnings);

        System.out.printf("%d checks, %d failures%n", checks, failures);
        if (failures > 0) System.exit(1);
        System.out.println("Sign data PASS");
    }

    private static void check(String name, boolean ok) {
        checks++;
        if (!ok) {
            failures++;
            System.out.println("FAIL " + name);
        }
    }
}
