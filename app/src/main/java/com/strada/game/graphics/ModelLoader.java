package com.strada.game.graphics;

import android.content.res.AssetManager;

import java.io.IOException;
import java.io.InputStream;

/** Uploads the parsed vehicle meshes to the GPU. */
public final class ModelLoader {
    private ModelLoader() {}

    private static final int[] LOCS = {0, 1, 2};
    private static final int[] SIZES = {3, 3, 2};

    public static final class Group {
        public final Mesh mesh;
        public final int vertices;
        Group(Mesh mesh, int vertices) { this.mesh = mesh; this.vertices = vertices; }
    }

    public static final class CarModel {
        public Group body, wheel;
        public float offset, radius, frontRadius, rear, front, tail;
    }

    public static CarModel loadCar(AssetManager assets, String path) throws IOException {
        byte[] bytes;
        try (InputStream in = assets.open(path)) {
            bytes = in.readAllBytes();
        }
        CarMeshData.Car data = CarMeshData.parse(bytes);
        CarModel model = new CarModel();
        model.offset = data.offset;
        model.radius = data.radius;
        model.frontRadius = data.frontRadius;
        model.rear = data.rear;
        model.front = data.front;
        model.tail = data.tail;
        model.body = new Group(new Mesh(data.body.vertices, data.body.indices, LOCS, SIZES),
                data.body.vertexCount());
        model.wheel = new Group(new Mesh(data.wheel.vertices, data.wheel.indices, LOCS, SIZES),
                data.wheel.vertexCount());
        return model;
    }
}
