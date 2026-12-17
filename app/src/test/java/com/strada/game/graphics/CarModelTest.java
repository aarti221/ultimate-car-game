package com.strada.game.graphics;

import java.nio.file.Files;
import java.nio.file.Path;

/**
 * Parses the real STRADA vehicle files with the pure-Java loader and checks
 * the header, group sizes and bounds. Runs without Android:
 *
 * <pre>
 *   javac -d build/classes app/src/main/java/com/strada/game/graphics/CarMeshData.java \
 *         app/src/test/java/com/strada/game/graphics/CarModelTest.java
 *   java -cp build/classes com.strada.game.graphics.CarModelTest
 * </pre>
 */
public final class CarModelTest {
    private static int checks, failures;

    public static void main(String[] args) throws Exception {
        // Default to the in-repo app assets (present in git and in CI). The
        // gitignored reference archive under strada-source/ also works when
        // passed explicitly, and adds the extra 0-lite.car coverage below.
        Path base = Path.of(args.length > 0 ? args[0] : "app/src/main/assets/models");
        checkCar(base.resolve("0.car"), .842f, .352f, .340f, 1.338f, -1.202f, 2.274f,
                87564, 342420, 7124, 30216);
        checkCar(base.resolve("2.car"), .823f, .334f, .322f, 1.313f, -1.177f, 2.208f,
                80521, 364728, 6967, 29640);
        if (Files.exists(base.resolve("0-lite.car"))) {
            checkCar(base.resolve("0-lite.car"), .842f, .352f, .340f, 1.338f, -1.202f, 2.274f,
                    5814, 21930, 276, 1038);
        }

        boolean rejected = false;
        try {
            byte[] bad = Files.readAllBytes(base.resolve("0.car"));
            bad[0] = 0;
            CarMeshData.parse(bad);
        } catch (Exception e) {
            rejected = true;
        }
        check("rejects bad magic", rejected);

        System.out.printf("%d checks, %d failures%n", checks, failures);
        if (failures > 0) System.exit(1);
        System.out.println("Vehicle model parsing PASS");
    }

    private static void checkCar(Path file, float offset, float radius, float frontRadius,
                                 float rear, float front, float tail,
                                 int bodyVerts, int bodyIndices, int wheelVerts, int wheelIndices)
        throws Exception {
        CarMeshData.Car car = CarMeshData.parse(Files.readAllBytes(file));
        String name = file.getFileName().toString();
        check(name + " offset", near(car.offset, offset, 1e-6f));
        check(name + " radius", near(car.radius, radius, 1e-6f));
        check(name + " frontRadius", near(car.frontRadius, frontRadius, 1e-6f));
        check(name + " rear", near(car.rear, rear, 1e-6f));
        check(name + " front", near(car.front, front, 1e-6f));
        check(name + " tail", near(car.tail, tail, 1e-6f));
        check(name + " body verts", car.body.vertexCount() == bodyVerts);
        check(name + " body indices", car.body.indices.length == bodyIndices);
        check(name + " wheel verts", car.wheel.vertexCount() == wheelVerts);
        check(name + " wheel indices", car.wheel.indices.length == wheelIndices);

        // The car faces -Z: the nose is in front of the origin and the tail behind.
        float minZ = Float.MAX_VALUE, maxZ = -Float.MAX_VALUE;
        float minY = Float.MAX_VALUE, maxY = -Float.MAX_VALUE;
        for (int k = 0; k < car.body.vertexCount(); k++) {
            float y = car.body.vertices[k * 8 + 1];
            float z = car.body.vertices[k * 8 + 2];
            minZ = Math.min(minZ, z); maxZ = Math.max(maxZ, z);
            minY = Math.min(minY, y); maxY = Math.max(maxY, y);
        }
        check(name + " nose forward (-Z)", minZ < car.front + .2f);
        check(name + " tail behind (+Z)", maxZ > car.rear + .5f);
        check(name + " body above ground", minY >= 0 && maxY < 2f);
    }

    private static boolean near(float a, float b, float tol) { return Math.abs(a - b) <= tol; }

    private static void check(String what, boolean ok) {
        checks++;
        if (!ok) {
            failures++;
            if (failures <= 20) System.out.println("FAIL " + what);
        }
    }
}
