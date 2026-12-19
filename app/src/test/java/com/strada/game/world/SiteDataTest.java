package com.strada.game.world;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

/** Validates the single-site parsers against the real binary surveys. */
public final class SiteDataTest {
    private static int checks, failures;

    public static void main(String[] args) throws Exception {
        Path base = Path.of(args.length > 0 ? args[0] : "app/src/main/assets/models");

        SiteData.Placed porto = SiteData.parsePorto(Files.readAllBytes(base.resolve("porto.bin")));
        meshChecks("porto", porto, 1000);
        check("porto east/north/angle finite",
                Float.isFinite(porto.east) && Float.isFinite(porto.north) && Float.isFinite(porto.angle));
        System.out.printf("porto: %d verts, %d indices, east=%.1f north=%.1f angle=%.3f%n",
                porto.vertexCount(), porto.indices.length, porto.east, porto.north, porto.angle);

        SiteData.Placed obs = SiteData.parseObservatory(Files.readAllBytes(base.resolve("osservatorio.bin")));
        meshChecks("osservatorio", obs, 1000);
        check("observatory placement finite",
                Float.isFinite(obs.east) && Float.isFinite(obs.north)
                        && Float.isFinite(obs.elevation) && Float.isFinite(obs.angle));
        System.out.printf("osservatorio: %d verts, %d indices, elev=%.2f azimuth=%.3f%n",
                obs.vertexCount(), obs.indices.length, obs.elevation, obs.angle);

        SiteData.Stella stella = SiteData.parseStella(Files.readAllBytes(base.resolve("stella.bin")));
        check("stella batches >= 4", stella.batches.length >= 4);
        check("stella pivot finite",
                Float.isFinite(stella.pivotX) && Float.isFinite(stella.pivotY) && Float.isFinite(stella.pivotZ));
        long verts = 0;
        boolean ok = true, rotor = false;
        for (SiteData.StellaBatch b : stella.batches) {
            verts += b.vertexCount();
            if ("Rotor".equals(b.name)) rotor = true;
            for (float v : b.positions) if (!Float.isFinite(v)) ok = false;
            for (int i : b.indices) if (i < 0 || i >= b.vertexCount()) ok = false;
        }
        check("stella finite + indices in range", ok);
        check("stella has Rotor batch", rotor);
        check("stella verts > 10000", verts > 10000);
        check("stella paving 128x1024 RG", stella.paving != null && stella.paving.length == 128 * 1024 * 2);
        boolean uvOk = true;
        for (SiteData.StellaBatch b : stella.batches) if (b.uv == null || b.uv.length != b.vertexCount() * 2) uvOk = false;
        check("stella uv arrays match", uvOk);
        System.out.printf("stella: %d batches, %d verts, pivot=(%.2f, %.2f, %.2f)%n",
                stella.batches.length, verts, stella.pivotX, stella.pivotY, stella.pivotZ);

        SiteData.Forte forte = SiteData.parseForte(Files.readAllBytes(base.resolve("forte.bin")));
        meshChecks("forte", forte, 1000);
        check("forte site finite",
                Float.isFinite(forte.siteX) && Float.isFinite(forte.siteY) && Float.isFinite(forte.siteAngle));
        int fv = forte.vertexCount();
        check("forte profile/finish/course/tier match",
                forte.profile.length == fv * 4 && forte.finish.length == fv * 4
                        && forte.course.length == fv * 2 && forte.tier.length == fv);
        check("forte index tiers ordered",
                forte.nearCount > 0 && forte.nearCount < forte.midCount
                        && forte.midCount < forte.fullCount && forte.fullCount == forte.indices.length);
        boolean tierOk = true;
        for (byte t : forte.tier) if (t < 0 || t > 2) tierOk = false;
        check("forte tier values 0..2", tierOk);
        check("forte dial + uvScale finite",
                Float.isFinite(forte.dialX) && Float.isFinite(forte.dialY) && forte.uvScale > 0);
        System.out.printf("forte: %d verts, %d indices, site=(%.1f, %.1f) angle=%.3f%n",
                forte.vertexCount(), forte.indices.length, forte.siteX, forte.siteY, forte.siteAngle);

        System.out.printf("%d checks, %d failures%n", checks, failures);
        if (failures > 0) System.exit(1);
        System.out.println("Site data parsing PASS");
    }

    private static void meshChecks(String name, SiteData.SiteMesh mesh, int minVerts) {
        check(name + " verts > " + minVerts, mesh.vertexCount() > minVerts);
        boolean finite = true, indicesOk = true;
        for (float v : mesh.positions) if (!Float.isFinite(v)) finite = false;
        for (int i : mesh.indices) if (i < 0 || i >= mesh.vertexCount()) indicesOk = false;
        check(name + " finite", finite);
        check(name + " indices in range", indicesOk);
        check(name + " colours match", mesh.colours.length == mesh.vertexCount() * 4);
        check(name + " normals match", mesh.normals.length == mesh.vertexCount() * 3);
    }

    private static void check(String what, boolean ok) {
        checks++;
        if (!ok) {
            failures++;
            System.out.println("FAIL: " + what);
        }
    }
}
