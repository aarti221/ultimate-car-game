package com.strada.game.graphics;

import android.opengl.GLES30;

/** A VAO/VBO/EBO triangle mesh with interleaved vertex attributes. */
public final class Mesh {
    private int vao, vbo, ebo, count;

    public Mesh(float[] vertices, int[] indices, int[] attributeLocs, int[] attributeSizes) {
        count = indices.length;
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
        GLES30.glBufferData(GLES30.GL_ELEMENT_ARRAY_BUFFER, indices.length * 4,
                java.nio.IntBuffer.wrap(indices), GLES30.GL_STATIC_DRAW);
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

    /** Replaces the vertex data of a mesh whose topology is unchanged. */
    public void updateVertices(float[] vertices) {
        GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, vbo);
        GLES30.glBufferSubData(GLES30.GL_ARRAY_BUFFER, 0, vertices.length * 4,
                java.nio.FloatBuffer.wrap(vertices));
        GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, 0);
    }

    public int triangleCount() { return count / 3; }

    public void dispose() {
        if (vao != 0) GLES30.glDeleteVertexArrays(1, new int[]{vao}, 0);
        if (vbo != 0 || ebo != 0) GLES30.glDeleteBuffers(2, new int[]{vbo, ebo}, 0);
        vao = vbo = ebo = 0;
    }
}
