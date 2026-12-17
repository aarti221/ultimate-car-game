package com.strada.game.graphics;

/**
 * Vulkan backend placeholder. The renderer abstraction exists so Vulkan can be
 * implemented as an alternative backend later; until it is, this backend
 * reports unavailable and the game falls back to OpenGL ES.
 */
public final class VulkanRenderer implements Renderer {
    @Override public String backend() { return "Vulkan"; }
    @Override public boolean available() { return false; }
    @Override public void dispose() { }
}
