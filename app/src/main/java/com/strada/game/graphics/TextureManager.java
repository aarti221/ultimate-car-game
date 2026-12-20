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
        // N5: cap the decoded bitmap size; ETC2/3 is not available without an NDK.
        if (TextureCap.oversized(bitmap.getWidth(), bitmap.getHeight())) {
            int factor = TextureCap.scaleFactor(bitmap.getWidth(), bitmap.getHeight());
            Bitmap scaled = Bitmap.createScaledBitmap(bitmap, bitmap.getWidth() / factor,
                    bitmap.getHeight() / factor, true);
            bitmap.recycle();
            bitmap = scaled;
        }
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

    /** Uploads a raw two-channel byte texture (RG8), e.g. stella paving. */
    public int createRg8(String key, byte[] data, int width, int height) {
        Integer cached = cache.get(key);
        if (cached != null) return cached;
        if (data == null || data.length < width * height * 2) {
            throw new IllegalStateException("Short RG8 data for " + key);
        }
        java.nio.ByteBuffer pixels = java.nio.ByteBuffer.allocateDirect(width * height * 2)
                .order(java.nio.ByteOrder.nativeOrder());
        pixels.put(data, 0, width * height * 2).position(0);
        int[] ids = new int[1];
        GLES30.glGenTextures(1, ids, 0);
        GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, ids[0]);
        GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_MIN_FILTER, GLES30.GL_LINEAR_MIPMAP_LINEAR);
        GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_MAG_FILTER, GLES30.GL_LINEAR);
        GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_WRAP_S, GLES30.GL_CLAMP_TO_EDGE);
        GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_WRAP_T, GLES30.GL_CLAMP_TO_EDGE);
        GLES30.glPixelStorei(GLES30.GL_UNPACK_ALIGNMENT, 1);
        GLES30.glTexImage2D(GLES30.GL_TEXTURE_2D, 0, GLES30.GL_RG8, width, height, 0,
                GLES30.GL_RG, GLES30.GL_UNSIGNED_BYTE, pixels);
        GLES30.glGenerateMipmap(GLES30.GL_TEXTURE_2D);
        cache.put(key, ids[0]);
        return ids[0];
    }

    public void dispose() {
        for (int id : cache.values()) GLES30.glDeleteTextures(1, new int[]{id}, 0);
        cache.clear();
    }
}
