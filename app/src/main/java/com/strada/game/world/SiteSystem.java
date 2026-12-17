package com.strada.game.world;

import android.content.res.AssetManager;
import android.util.Log;

import com.strada.game.graphics.Mesh;
import com.strada.game.graphics.MeshBuilder;

import java.io.IOException;
import java.io.InputStream;

/**
 * The four single-site landmarks of the original: Porto di San Luca
 * (porto.js), the observatory (osservatorio.js), Belvedere di Punta Stella
 * with its Fresnel lantern (stella.js) and Rocca dell'Airone (forte.js).
 *
 * <p>Each survey is parsed by {@link SiteData} and baked into world space at
 * load time (the world shader has no model matrix), following the original
 * placement: porto/forte/observatory at their header east/north with the
 * header yaw, stella on the route finish tangent. Visibility windows match
 * the original update(d) gates. Vertex pigments drive colour; the original
 * hand-drawn atlases, contact-shade paving, rotating lantern and heave
 * animations are not ported (rotor drawn at rest).
 */
public final class SiteSystem {
    private static final String TAG = "StradaSites";

    private static final class PlacedMesh {
        final Mesh mesh;
        final double from, to; // route-distance visibility window (m)

        PlacedMesh(Mesh mesh, double from, double to) {
            this.mesh = mesh;
            this.from = from;
            this.to = to;
        }

        boolean visible(double d) { return d >= from && d <= to; }
    }

    private final java.util.List<PlacedMesh> meshes = new java.util.ArrayList<>();
    private final java.util.List<PlacedMesh> stellaNear = new java.util.ArrayList<>();
    private final java.util.List<PlacedMesh> stellaFar = new java.util.ArrayList<>();

    public void init(AssetManager assets) {
        dispose();
        try {
            // --- Porto di San Luca: window [8380, 9320].
            SiteData.Placed porto = SiteData.parsePorto(read(assets, "models/porto.bin"));
            add(meshes, bake(porto, porto.east, 0, -porto.north, porto.angle), 8380, 9320);

            // --- Observatory: window [17720, 18720), on its elevation.
            SiteData.Placed obs = SiteData.parseObservatory(read(assets, "models/osservatorio.bin"));
            add(meshes, bake(obs, obs.east, obs.elevation, -obs.north, obs.angle), 17720, 18720);

            // --- Punta Stella: visible from FINISH-773; near/far switch at FINISH-248.
            SiteData.Stella stella = SiteData.parseStella(read(assets, "models/stella.bin"));
            double[] finish = Route.roadPoint(24000, 0, 0);
            float heading = (float) Route.heading(24000);
            for (SiteData.StellaBatch b : stella.batches) {
                Mesh m = bake(b, (float) finish[0], (float) finish[1], (float) finish[2], -heading);
                boolean far = "Far".equals(b.name);
                add(far ? stellaFar : stellaNear, m, 23227, 24000);
            }

            // --- Rocca dell'Airone: window [1688, 4992].
            SiteData.Forte forte = SiteData.parseForte(read(assets, "models/forte.bin"));
            add(meshes, bake(forte, forte.siteX, 0, -forte.siteY, forte.siteAngle), 1688, 4992);
        } catch (IOException | RuntimeException e) {
            Log.e(TAG, "Landmark surveys unavailable", e);
        }
    }

    /** Draws every landmark whose window contains the focus distance. */
    public void draw(double focusD) {
        for (PlacedMesh p : meshes) {
            if (p.visible(focusD)) p.mesh.draw();
        }
        if (focusD >= 23227 && focusD <= 24000) {
            boolean near = focusD >= 23752; // FINISH-248
            for (PlacedMesh p : near ? stellaNear : stellaFar) p.mesh.draw();
        }
    }

    public void dispose() {
        for (PlacedMesh p : meshes) p.mesh.dispose();
        for (PlacedMesh p : stellaNear) p.mesh.dispose();
        for (PlacedMesh p : stellaFar) p.mesh.dispose();
        meshes.clear();
        stellaNear.clear();
        stellaFar.clear();
    }

    // ------------------------------------------------------------------ build

    private static void add(java.util.List<PlacedMesh> list, Mesh mesh, double from, double to) {
        if (mesh != null) list.add(new PlacedMesh(mesh, from, to));
    }

    /**
     * Bakes translate(east, y, -north) × rotateY(angle) into a world-space
     * Mesh (position + normal rotated, pigment rgb → vertex colour).
     */
    private static Mesh bake(SiteData.SiteMesh src, float east, float y, float north, float angle) {
        if (src == null || src.vertexCount() == 0) return null;
        MeshBuilder b = new MeshBuilder();
        float c = (float) Math.cos(angle), s = (float) Math.sin(angle);
        int n = src.vertexCount();
        for (int i = 0; i < n; i++) {
            float x = src.positions[i * 3], py = src.positions[i * 3 + 1], z = src.positions[i * 3 + 2];
            // three.js rotation.y = angle: x' = x·cos + z·sin, z' = -x·sin + z·cos
            float wx = x * c + z * s + east;
            float wy = py + y;
            float wz = -x * s + z * c + north;
            float nx = src.normals[i * 3] / 127f;
            float ny = src.normals[i * 3 + 1] / 127f;
            float nz = src.normals[i * 3 + 2] / 127f;
            float rnx = nx * c + nz * s;
            float rnz = -nx * s + nz * c;
            float r = (src.colours[i * 4] & 0xff) / 255f;
            float g = (src.colours[i * 4 + 1] & 0xff) / 255f;
            float bl = (src.colours[i * 4 + 2] & 0xff) / 255f;
            b.add9(wx, wy, wz, rnx, ny, rnz, r, g, bl);
        }
        for (int idx : src.indices) b.addIndex(idx);
        return b.build();
    }

    private static byte[] read(AssetManager assets, String path) throws IOException {
        try (InputStream in = assets.open(path)) {
            return in.readAllBytes();
        }
    }
}
