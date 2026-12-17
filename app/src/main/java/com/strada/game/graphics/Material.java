package com.strada.game.graphics;

import android.opengl.GLES30;

/** A shader plus its bound texture state. */
public final class Material {
    public final ShaderProgram program;
    private final int textureId;

    public Material(ShaderProgram program, int textureId) {
        this.program = program;
        this.textureId = textureId;
    }

    public void bind() {
        program.use();
        if (textureId != 0) {
            GLES30.glActiveTexture(GLES30.GL_TEXTURE0);
            GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, textureId);
            program.setInt("uTexture", 0);
        }
    }

    public void dispose() { program.dispose(); }
}
