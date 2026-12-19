package com.strada.game.graphics;

import android.opengl.GLES30;

/** A VAO/VBO/EBO triangle mesh with interleaved vertex attributes. */
public final class Mesh {
    private int vao, vbo, ebo, ibo, cbo, pbo, count;
    private int instanceCapacity;
    private final java.util.List<Integer> extraVec4 = new java.util.ArrayList<>();

    public Mesh(float[] vertices, int[] indices, int[] attributeLocs, int[] attributeSizes) {
        this(vertices, indices, attributeLocs, attributeSizes, false, indices.length);
    }

    /**
     * Allocates a dynamic uint index buffer of {@code maxIndices} entries
     * (initially empty draws); {@link #updateIndices} fills a drawn prefix.
     */
    public Mesh(float[] vertices, int[] attributeLocs, int[] attributeSizes, int maxIndices) {
        this(vertices, null, attributeLocs, attributeSizes, true, maxIndices);
    }

    private Mesh(float[] vertices, int[] indices, int[] attributeLocs, int[] attributeSizes,
                 boolean dynamicIndices, int indexCapacity) {
        count = dynamicIndices ? indexCapacity : indices.length;
        int strideFloats = 0;
        for (int size : attributeSizes) strideFloats += size;
        int[] buffers = new int[2];
        GLES30.glGenBuffers(2, buffers, 0);
        vbo = buffers[0];
        ebo = buffers[1];
        int[] vaoIds = new int[1];
        GLES30.glGenVertexArrays(1, vaoIds, 0);
        vao = vaoIds[0];
        GLES30.glBindVertexArray(vao);

        GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, vbo);
        GLES30.glBufferData(GLES30.GL_ARRAY_BUFFER, vertices.length * 4,
                java.nio.FloatBuffer.wrap(vertices), GLES30.GL_STATIC_DRAW);
        int stride = strideFloats * 4;
        int offset = 0;
        for (int a = 0; a < attributeLocs.length; a++) {
            GLES30.glEnableVertexAttribArray(attributeLocs[a]);
            GLES30.glVertexAttribPointer(attributeLocs[a], attributeSizes[a], GLES30.GL_FLOAT,
                    false, stride, offset * 4);
            offset += attributeSizes[a];
        }

        GLES30.glBindBuffer(GLES30.GL_ELEMENT_ARRAY_BUFFER, ebo);
        if (dynamicIndices) {
            GLES30.glBufferData(GLES30.GL_ELEMENT_ARRAY_BUFFER, indexCapacity * 4,
                    null, GLES30.GL_DYNAMIC_DRAW);
        } else {
            GLES30.glBufferData(GLES30.GL_ELEMENT_ARRAY_BUFFER, indices.length * 4,
                    java.nio.IntBuffer.wrap(indices), GLES30.GL_STATIC_DRAW);
        }
        GLES30.glBindVertexArray(0);
        GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, 0);
        GLES30.glBindBuffer(GLES30.GL_ELEMENT_ARRAY_BUFFER, 0);
    }

    public void draw() {
        drawRange(count);
    }

    /** Draws a prefix of the index buffer (LOD tiers share one vertex stream). */
    public void drawRange(int indexCount) {
        drawRange(0, indexCount);
    }

    /** Draws an index range (byte offset = indexOffset * 4 for uint indices). */
    public void drawRange(int indexOffset, int indexCount) {
        GLES30.glBindVertexArray(vao);
        int n = Math.min(indexCount, Math.max(0, count - indexOffset));
        if (n > 0) {
            GLES30.glDrawElements(GLES30.GL_TRIANGLES, n, GLES30.GL_UNSIGNED_INT, indexOffset * 4);
        }
        GLES30.glBindVertexArray(0);
    }

    /**
     * Attaches a dynamic per-instance mat4 stream (16 floats per instance)
     * bound to consecutive attribute locations starting at
     * {@code firstLocation}, one vec4 column each, divisor 1.
     */
    public void attachInstances(int maxInstances, int firstLocation) {
        instanceCapacity = maxInstances;
        int[] ids = new int[1];
        GLES30.glGenBuffers(1, ids, 0);
        ibo = ids[0];
        GLES30.glBindVertexArray(vao);
        GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, ibo);
        GLES30.glBufferData(GLES30.GL_ARRAY_BUFFER, maxInstances * 64,
                null, GLES30.GL_DYNAMIC_DRAW);
        for (int c = 0; c < 4; c++) {
            int loc = firstLocation + c;
            GLES30.glEnableVertexAttribArray(loc);
            GLES30.glVertexAttribPointer(loc, 4, GLES30.GL_FLOAT, false, 64, c * 16);
            GLES30.glVertexAttribDivisor(loc, 1);
        }
        GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, 0);
        GLES30.glBindVertexArray(0);
    }

    /** Attaches a dynamic per-instance vec3 stream at {@code location}. */
    public void attachInstanceColors(int maxInstances, int location) {
        int[] ids = new int[1];
        GLES30.glGenBuffers(1, ids, 0);
        cbo = ids[0];
        GLES30.glBindVertexArray(vao);
        GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, cbo);
        GLES30.glBufferData(GLES30.GL_ARRAY_BUFFER, maxInstances * 12,
                null, GLES30.GL_DYNAMIC_DRAW);
        GLES30.glEnableVertexAttribArray(location);
        GLES30.glVertexAttribPointer(location, 3, GLES30.GL_FLOAT, false, 12, 0);
        GLES30.glVertexAttribDivisor(location, 1);
        GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, 0);
        GLES30.glBindVertexArray(0);
        instanceCapacity = Math.max(instanceCapacity, maxInstances);
    }

    /** Uploads the first {@code count} instance colours (3 floats each). */
    public void uploadInstanceColors(float[] colors, int count) {
        if (cbo == 0 || count <= 0) return;
        int n = Math.min(count, instanceCapacity);
        GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, cbo);
        GLES30.glBufferSubData(GLES30.GL_ARRAY_BUFFER, 0, n * 12,
                java.nio.FloatBuffer.wrap(colors, 0, n * 3));
        GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, 0);
    }

    /** Attaches a dynamic per-instance vec4 stream at {@code location}. */
    public void attachInstanceVec4(int maxInstances, int location) {
        int[] ids = new int[1];
        GLES30.glGenBuffers(1, ids, 0);
        pbo = ids[0];
        GLES30.glBindVertexArray(vao);
        GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, pbo);
        GLES30.glBufferData(GLES30.GL_ARRAY_BUFFER, maxInstances * 16,
                null, GLES30.GL_DYNAMIC_DRAW);
        GLES30.glEnableVertexAttribArray(location);
        GLES30.glVertexAttribPointer(location, 4, GLES30.GL_FLOAT, false, 16, 0);
        GLES30.glVertexAttribDivisor(location, 1);
        GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, 0);
        GLES30.glBindVertexArray(0);
        instanceCapacity = Math.max(instanceCapacity, maxInstances);
    }

    /** Uploads the first {@code count} instance vec4s. */
    public void uploadInstanceVec4(float[] values, int count) {
        if (pbo == 0 || count <= 0) return;
        int n = Math.min(count, instanceCapacity);
        GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, pbo);
        GLES30.glBufferSubData(GLES30.GL_ARRAY_BUFFER, 0, n * 16,
                java.nio.FloatBuffer.wrap(values, 0, n * 4));
        GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, 0);
    }

    /**
     * Attaches one more dynamic per-instance vec4 stream at {@code location}
     * (for multi-attribute instanced effects); returns its buffer handle
     * for {@link #uploadVec4Stream}. Multiple streams may coexist.
     */
    public int attachVec4Stream(int maxInstances, int location) {
        int[] ids = new int[1];
        GLES30.glGenBuffers(1, ids, 0);
        int buf = ids[0];
        extraVec4.add(buf);
        GLES30.glBindVertexArray(vao);
        GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, buf);
        GLES30.glBufferData(GLES30.GL_ARRAY_BUFFER, maxInstances * 16,
                null, GLES30.GL_DYNAMIC_DRAW);
        GLES30.glEnableVertexAttribArray(location);
        GLES30.glVertexAttribPointer(location, 4, GLES30.GL_FLOAT, false, 16, 0);
        GLES30.glVertexAttribDivisor(location, 1);
        GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, 0);
        GLES30.glBindVertexArray(0);
        instanceCapacity = Math.max(instanceCapacity, maxInstances);
        return buf;
    }

    /** Uploads a whole vec4 stream buffer (count instances). */
    public void uploadVec4Stream(int buffer, float[] values, int count) {
        if (buffer == 0 || count <= 0) return;
        int n = Math.min(count, instanceCapacity);
        GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, buffer);
        GLES30.glBufferSubData(GLES30.GL_ARRAY_BUFFER, 0, n * 16,
                java.nio.FloatBuffer.wrap(values, 0, n * 4));
        GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, 0);
    }

    /** Uploads the first {@code count} instance matrices (16 floats each). */
    public void uploadInstances(float[] matrices, int count) {
        if (ibo == 0 || count <= 0) return;
        int n = Math.min(count, instanceCapacity);
        GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, ibo);
        GLES30.glBufferSubData(GLES30.GL_ARRAY_BUFFER, 0, n * 64,
                java.nio.FloatBuffer.wrap(matrices, 0, n * 16));
        GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, 0);
    }

    /** Draws {@code instances} copies of the (possibly indexed-prefix) mesh. */
    public void drawInstanced(int instances) {
        if (instances <= 0) return;
        GLES30.glBindVertexArray(vao);
        GLES30.glDrawElementsInstanced(GLES30.GL_TRIANGLES, count,
                GLES30.GL_UNSIGNED_INT, 0, Math.min(instances, instanceCapacity));
        GLES30.glBindVertexArray(0);
    }

    /** Uploads the first {@code count} uint indices into a dynamic index buffer. */
    public void updateIndices(int[] values, int count) {
        if (ebo == 0 || count <= 0) return;
        int n = Math.min(count, this.count);
        GLES30.glBindBuffer(GLES30.GL_ELEMENT_ARRAY_BUFFER, ebo);
        GLES30.glBufferSubData(GLES30.GL_ELEMENT_ARRAY_BUFFER, 0, n * 4,
                java.nio.IntBuffer.wrap(values, 0, n));
        GLES30.glBindBuffer(GLES30.GL_ELEMENT_ARRAY_BUFFER, 0);
    }

    /** Replaces the vertex data of a mesh whose topology is unchanged. */
    public void updateVertices(float[] vertices) {
        GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, vbo);
        GLES30.glBufferSubData(GLES30.GL_ARRAY_BUFFER, 0, vertices.length * 4,
                java.nio.FloatBuffer.wrap(vertices));
        GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, 0);
    }

    public int triangleCount() { return count / 3; }

    /** Number of indices in the (static or dynamic capacity) index buffer. */
    public int indexCount() { return count; }

    public void dispose() {
        if (vao != 0) GLES30.glDeleteVertexArrays(1, new int[]{vao}, 0);
        if (vbo != 0 || ebo != 0) GLES30.glDeleteBuffers(2, new int[]{vbo, ebo}, 0);
        if (ibo != 0) GLES30.glDeleteBuffers(1, new int[]{ibo}, 0);
        if (cbo != 0) GLES30.glDeleteBuffers(1, new int[]{cbo}, 0);
        if (pbo != 0) GLES30.glDeleteBuffers(1, new int[]{pbo}, 0);
        for (int b : extraVec4) if (b != 0) GLES30.glDeleteBuffers(1, new int[]{b}, 0);
        extraVec4.clear();
        vao = vbo = ebo = ibo = cbo = pbo = 0;
        instanceCapacity = 0;
    }
}
