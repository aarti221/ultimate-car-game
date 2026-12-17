package com.strada.game.graphics;

import android.content.res.AssetManager;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.opengl.GLES30;
import android.opengl.GLUtils;

import java.io.IOException;
import java.io.InputStream;
import java.util.HashMap;
import java.util.Map;

/** Decodes textures from assets and caches the uploaded GL texture ids. */
public final class TextureManager {
    private final AssetManager assets;
    private final Map<String, Integer> cache = new HashMap<>();

    public TextureManager(AssetManager assets) { this.assets = assets; }

    public int load(String path) {
        Integer cached = cache.get(path);
        if (cached != null) return cached;
        Bitmap bitmap;
        try (InputStream in = assets.open(path)) {
            bitmap = BitmapFactory.decodeStream(in);
        } catch (IOException e) {
            throw new IllegalStateException("Missing texture " + path, e);
        }
        if (bitmap == null) throw new IllegalStateException("Unreadable texture " + path);
        int[] ids = new int[1];
        GLES30.glGenTextures(1, ids, 0);
        GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, ids[0]);
        GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_MIN_FILTER, GLES30.GL_LINEAR_MIPMAP_LINEAR);
        GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_MAG_FILTER, GLES30.GL_LINEAR);
        GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_WRAP_S, GLES30.GL_REPEAT);
        GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_WRAP_T, GLES30.GL_REPEAT);
        GLUtils.texImage2D(GLES30.GL_TEXTURE_2D, 0, bitmap, 0);
        GLES30.glGenerateMipmap(GLES30.GL_TEXTURE_2D);
        bitmap.recycle();
        cache.put(path, ids[0]);
        return ids[0];
    }

    public void dispose() {
        for (int id : cache.values()) GLES30.glDeleteTextures(1, new int[]{id}, 0);
        cache.clear();
    }
}
