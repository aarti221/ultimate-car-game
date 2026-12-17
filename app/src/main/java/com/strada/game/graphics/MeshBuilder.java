package com.strada.game.graphics;

import java.util.Arrays;

/** Growable interleaved vertex/index buffer used to assemble meshes. */
public final class MeshBuilder {
    private float[] data = new float[4096];
    private int size;
    private int[] indices = new int[4096];
    private int indexCount;

    public int vertexCount() { return size / 9; }

    public void add9(float x, float y, float z, float nx, float ny, float nz,
                     float r, float g, float b) {
        if (size + 9 > data.length) data = Arrays.copyOf(data, data.length * 2);
        data[size++] = x; data[size++] = y; data[size++] = z;
        data[size++] = nx; data[size++] = ny; data[size++] = nz;
        data[size++] = r; data[size++] = g; data[size++] = b;
    }

    /** Appends one raw index (for instanced/scattered geometry). */
    public void addIndex(int index) {
        if (indexCount + 1 > indices.length) indices = Arrays.copyOf(indices, indices.length * 2);
        indices[indexCount++] = index;
    }

    public int indexCount() { return indexCount; }

    /** Adds a quad given in perimeter order. */
    public void quad(int a, int b, int c, int d) {
        if (indexCount + 6 > indices.length) indices = Arrays.copyOf(indices, indices.length * 2);
        indices[indexCount++] = a; indices[indexCount++] = b; indices[indexCount++] = c;
        indices[indexCount++] = a; indices[indexCount++] = c; indices[indexCount++] = d;
    }

    public Mesh build() {
        return new Mesh(Arrays.copyOf(data, size), Arrays.copyOf(indices, indexCount),
                new int[]{0, 1, 2}, new int[]{3, 3, 3});
    }
}
