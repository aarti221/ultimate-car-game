package com.strada.game.graphics;

import android.opengl.GLSurfaceView;

/** Backend-neutral renderer contract. GLES today, Vulkan as a future backend. */
public interface Renderer {
    /** Human-readable backend name, e.g. "OpenGL ES 3.0". */
    String backend();

    /** Whether this backend can run on the current device. */
    boolean available();

    /** Releases GPU resources owned by the renderer. */
    void dispose();
}
