package com.strada.game.world;

import android.content.res.AssetManager;
import android.util.Log;

import com.strada.game.graphics.BedData;
import com.strada.game.graphics.Mesh;
import com.strada.game.graphics.MeshBuilder;

import java.io.IOException;
import java.io.InputStream;
import java.util.Random;

/**
 * Scattered stone beds from the original surveys: pietra (slope scree),
 * falesia (sculpted cliff outcrops) and argine (bank tufts). The originals
 * instance these beds from the nature scatter survey (scatter.js) with
 * custom shaders; this port places the same bed geometries procedurally
 * along the road banks with the same zone logic (forests, towns, tunnels,
 * creeks) and bakes them into per-4km chunk meshes for distance culling.
 */
public final class StonesSystem {
    private static final String TAG = "StradaStones";
    private static final int CHUNKS = 6;
    private static final double CHUNK_LENGTH = Route.LENGTH / CHUNKS;

    private final Mesh[] pietraByChunk = new Mesh[CHUNKS];
    private final Mesh[] falesiaByChunk = new Mesh[CHUNKS];
    private final Mesh[] argineByChunk = new Mesh[CHUNKS];

    public void init(AssetManager assets) {
        dispose();
        BedData.Bed[] pietra = load(assets, "models/pietra.bin", BedData.MAGIC_PIETRA, 4, 12);
        BedData.Bed[] falesia = load(assets, "models/falesia.bin", BedData.MAGIC_FALESIA, 6, 16);
        BedData.Bed[] argine = load(assets, "models/argine.bin", BedData.MAGIC_ARGINE, 3, 12);
        if (pietra != null) scatterPietra(pietra);
        if (falesia != null) scatterFalesia(falesia);
        if (argine != null) scatterArgine(argine);
    }

    private static BedData.Bed[] load(AssetManager assets, String path, int magic, int beds, int stride) {
        try (InputStream in = assets.open(path)) {
            return BedData.parse(in.readAllBytes(), magic, beds, stride);
        } catch (IOException | RuntimeException e) {
            Log.e(TAG, "Bed archive unavailable: " + path, e);
            return null;
        }
    }

    private static MeshBuilder[] builders() {
        MeshBuilder[] out = new MeshBuilder[CHUNKS];
        for (int i = 0; i < CHUNKS; i++) out[i] = new MeshBuilder();
        return out;
    }

    private static int chunkOf(double d) {
        int c = (int) (d / CHUNK_LENGTH);
        return Math.max(0, Math.min(CHUNKS - 1, c));
    }

    private static void finish(MeshBuilder[] builders, Mesh[] out) {
        for (int i = 0; i < CHUNKS; i++) {
            if (builders[i].vertexCount() > 0) out[i] = builders[i].build();
        }
    }

    /** Bakes one bed instance (yaw + uniform scale) into a chunk builder. */
    private static void bake(MeshBuilder b, BedData.Bed bed,
                             double ox, double oy, double oz,
                             double yaw, double scale, float r, float g, float bl) {
        int base = b.vertexCount();
        double cy = Math.cos(yaw), sy = Math.sin(yaw);
        for (int k = 0; k < bed.vertexCount(); k++) {
            double lx = bed.positions[k * 3] * scale;
            double ly = bed.positions[k * 3 + 1] * scale;
            double lz = bed.positions[k * 3 + 2] * scale;
            float nx = bed.normals[k * 3], ny = bed.normals[k * 3 + 1], nz = bed.normals[k * 3 + 2];
            b.add9((float) (ox + lx * cy + lz * sy), (float) (oy + ly), (float) (oz - lx * sy + lz * cy),
                    (float) (nx * cy + nz * sy), ny, (float) (-nx * sy + nz * cy), r, g, bl);
        }
        for (int idx : bed.indices) b.addIndex(base + idx);
    }

    private void scatterPietra(BedData.Bed[] beds) {
        MeshBuilder[] builders = builders();
        Random rnd = new Random(0x9E77DA);
        double[] gp = new double[3];
        for (double d = 15; d < Route.LENGTH - 15; d += 15) {
            if (rnd.nextDouble() > .22) continue;
            double side = rnd.nextBoolean() ? 1 : -1;
            double l = side * (5.8 + rnd.nextDouble() * 13);
            double creek = Route.blend(d, Route.CREEKS, 31);
            double pick = rnd.nextDouble();
            int bed = pick < .24 ? 0 : pick < .4 ? 1 : pick < .9 ? 2 : 3;
            if (bed == 3 && creek < .15) bed = 2;
            double scale = bed == 0 ? 1.4 + rnd.nextDouble()
                    : bed == 1 ? .9 + rnd.nextDouble() * .7
                    : bed == 2 ? .45 + rnd.nextDouble() * .45
                    : .35 + rnd.nextDouble() * .35;
            Route.groundPoint(d, l, 0, gp);
            float tint = (float) (.8 + rnd.nextDouble() * .35);
            bake(builders[chunkOf(d)], beds[bed],
                    gp[0], gp[1] - scale * .15, gp[2],
                    rnd.nextDouble() * Math.PI * 2, scale,
                    .46f * tint, .44f * tint, .41f * tint);
        }
        finish(builders, pietraByChunk);
    }

    private void scatterFalesia(BedData.Bed[] beds) {
        MeshBuilder[] builders = builders();
        Random rnd = new Random(0xFA1E51);
        double[] gp = new double[3];
        for (double d = 15; d < Route.LENGTH - 15; d += 20) {
            double cliff = Route.blend(d, Route.TUNNELS, 35);
            if (cliff < .15 || rnd.nextDouble() > .5) continue;
            double side = rnd.nextBoolean() ? 1 : -1;
            double l = side * (7 + rnd.nextDouble() * 10);
            double pick = rnd.nextDouble();
            int bed = pick < .16 ? 0 : pick < .32 ? 1 : pick < .48 ? 2 : pick < .62 ? 3
                    : pick < .81 ? 4 : 5;
            double scale = bed < 4 ? 1.8 + rnd.nextDouble() * 1.6 : .7 + rnd.nextDouble() * .8;
            Route.groundPoint(d, l, 0, gp);
            float tint = (float) (.85 + rnd.nextDouble() * .3);
            bake(builders[chunkOf(d)], beds[bed],
                    gp[0], gp[1] - scale * .2, gp[2],
                    rnd.nextDouble() * Math.PI * 2, scale,
                    .44f * tint, .41f * tint, .38f * tint);
        }
        finish(builders, falesiaByChunk);
    }

    private void scatterArgine(BedData.Bed[] beds) {
        MeshBuilder[] builders = builders();
        Random rnd = new Random(0xA2619E);
        double[] gp = new double[3];
        float[][] bedColors = {
            {.22f, .33f, .12f}, {.45f, .40f, .28f}, {.32f, .24f, .16f}
        };
        for (double d = 10; d < Route.LENGTH - 10; d += 5) {
            double forest = Route.blend(d, Route.FORESTS, 76);
            double town = Route.blend(d, Route.TOWNS, 32);
            double density = Math.max(0, Math.min(1, .18 + forest * .55 - town * .3));
            if (rnd.nextDouble() > density) continue;
            double side = rnd.nextBoolean() ? 1 : -1;
            double l = side * (4.9 + rnd.nextDouble() * 3.2);
            int bed = rnd.nextInt(3);
            double scale = .7 + rnd.nextDouble() * .7;
            Route.groundPoint(d, l, 0, gp);
            float tint = (float) (.85 + rnd.nextDouble() * .3);
            float[] c = bedColors[bed];
            bake(builders[chunkOf(d)], beds[bed],
                    gp[0], gp[1] - scale * .1, gp[2],
                    rnd.nextDouble() * Math.PI * 2, scale,
                    c[0] * tint, c[1] * tint, c[2] * tint);
        }
        finish(builders, argineByChunk);
    }

    public void draw(double focusD) {
        int center = chunkOf(focusD);
        for (int i = Math.max(0, center - 1); i <= Math.min(CHUNKS - 1, center + 1); i++) {
            if (pietraByChunk[i] != null) pietraByChunk[i].draw();
            if (falesiaByChunk[i] != null) falesiaByChunk[i].draw();
            if (argineByChunk[i] != null) argineByChunk[i].draw();
        }
    }

    public void dispose() {
        disposeAll(pietraByChunk);
        disposeAll(falesiaByChunk);
        disposeAll(argineByChunk);
    }

    private static void disposeAll(Mesh[] meshes) {
        for (int i = 0; i < meshes.length; i++) {
            if (meshes[i] != null) meshes[i].dispose();
            meshes[i] = null;
        }
    }
}
