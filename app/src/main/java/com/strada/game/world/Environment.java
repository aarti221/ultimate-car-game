package com.strada.game.world;

import com.strada.game.graphics.LightingSystem;
import com.strada.game.graphics.Mesh;
import com.strada.game.graphics.ShaderProgram;

/**
 * Sky and atmosphere. The sky is drawn as a full-screen gradient quad before
 * the world; lighting values are shared by every lit shader.
 */
public final class Environment {
    public final LightingSystem light = new LightingSystem();
    private Mesh sky;

    public void init() {
        if (sky != null) sky.dispose();
        // Position xy in clip space, colour.r is the gradient factor (0 horizon, 1 zenith).
        float[] verts = {
            -1, -1, .9999f, 0, 0, 1, 0, 0, 0,
             1, -1, .9999f, 0, 0, 1, 0, 0, 0,
             1,  1, .9999f, 0, 0, 1, 1, 0, 0,
            -1,  1, .9999f, 0, 0, 1, 1, 0, 0,
        };
        int[] indices = {0, 1, 2, 0, 2, 3};
        sky = new Mesh(verts, indices, new int[]{0, 1, 2}, new int[]{3, 3, 3});
    }

    public void update(double d) { }

    public void setStyle(int style) { light.setStyle(style); }

    /** Draws the gradient sky with depth writes off. */
    public void drawSky(ShaderProgram color, float[] identity) {
        if (sky == null) return;
        color.use();
        color.setMatrix4("uMVP", identity);
        color.setFloat("uUnlit", 1f);
        float[] fog = light.fogColor;
        color.setVec3("uSkyBottom", Math.min(1, fog[0] * 1.05f), Math.min(1, fog[1] * 1.05f), Math.min(1, fog[2] * 1.02f));
        color.setVec3("uSkyTop", fog[0] * .55f, fog[1] * .62f, fog[2] * .78f);
        sky.draw();
    }

    public void dispose() {
        if (sky != null) sky.dispose();
        sky = null;
    }
}
