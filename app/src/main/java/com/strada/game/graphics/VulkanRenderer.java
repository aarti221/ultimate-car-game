package com.strada.game.graphics;

import android.content.Context;
import android.content.pm.PackageManager;
import android.util.Log;

/**
 * Vulkan backend support layer.
 *
 * <p>What is implemented today (status: EXPERIMENTAL):
 * <ul>
 *   <li>Device capability detection ({@code FEATURE_VULKAN_HARDWARE_VERSION})</li>
 *   <li>Native probe library ({@code libstrada_vulkan.so}, built with the
 *       Android NDK) that creates a real Vulkan instance, enumerates physical
 *       devices and a graphics queue, then tears everything down</li>
 *   <li>Preference plumbing: the user can opt in with "Prefer Vulkan"</li>
 * </ul>
 *
 * <p>What is NOT implemented yet: Vulkan frame rendering (swapchain, pipelines,
 * geometry upload). The frame loop still renders through OpenGL ES 3.0 on every
 * device, including Vulkan-capable ones. {@link #available()} therefore reports
 * whether Vulkan itself works on this device (probe passed), <em>not</em> that
 * frames are drawn with Vulkan. See docs/FEATURE_PARITY.md item R2.
 */
public final class VulkanRenderer implements Renderer {
    private static final String TAG = "StradaVulkan";
    private static final String LIBRARY = "strada_vulkan";

    /** Vulkan 1.1 == 0x00401000, the baseline most Android games target. */
    private static final int VULKAN_1_1 = 0x00401000;

    private static boolean libraryTried;
    private static boolean libraryLoaded;
    private static String probeCache;
    private static boolean probeDone;

    private final Context context;

    public VulkanRenderer() {
        this.context = null;
    }

    public VulkanRenderer(Context context) {
        this.context = context == null ? null : context.getApplicationContext();
    }

    @Override public String backend() { return "Vulkan (experimental probe)"; }

    /**
     * True only when the native probe created and destroyed a Vulkan instance
     * and device successfully on this device. Frame rendering still uses GLES;
     * see the class documentation.
     */
    @Override public boolean available() {
        return probe() != null;
    }

    @Override public void dispose() { }

    /** Native probe result: GPU name on success, null when unavailable. */
    private static native String nativeProbe();

    private static synchronized boolean loadLibraryOnce() {
        if (!libraryTried) {
            libraryTried = true;
            try {
                System.loadLibrary(LIBRARY);
                libraryLoaded = true;
            } catch (UnsatisfiedLinkError | RuntimeException e) {
                Log.w(TAG, "Native Vulkan library unavailable", e);
                libraryLoaded = false;
            }
        }
        return libraryLoaded;
    }

    /** Runs the native instance/device probe once and caches the result. */
    public static synchronized String probe() {
        if (!probeDone) {
            probeDone = true;
            if (loadLibraryOnce()) {
                try {
                    probeCache = nativeProbe();
                } catch (UnsatisfiedLinkError | RuntimeException e) {
                    Log.w(TAG, "Vulkan native probe failed", e);
                    probeCache = null;
                }
            }
        }
        return probeCache;
    }

    /** True when the device declares Vulkan at the given version or higher. */
    public boolean hardwareSupported(Context ctx) {
        Context c = ctx != null ? ctx : context;
        if (c == null || c.getPackageManager() == null) return false;
        try {
            return c.getPackageManager().hasSystemFeature(
                    PackageManager.FEATURE_VULKAN_HARDWARE_VERSION, VULKAN_1_1);
        } catch (RuntimeException | LinkageError e) {
            return false;
        }
    }

    /** True when any Vulkan hardware version is declared at all. */
    public boolean hardwareReported(Context ctx) {
        Context c = ctx != null ? ctx : context;
        if (c == null || c.getPackageManager() == null) return false;
        try {
            return c.getPackageManager().hasSystemFeature(
                    PackageManager.FEATURE_VULKAN_HARDWARE_VERSION);
        } catch (RuntimeException | LinkageError e) {
            return false;
        }
    }

    /** One-line human-readable status for the Settings screen. */
    public String status(Context ctx) {
        if (!hardwareReported(ctx)) return "Vulkan: not reported by this device";
        String gpu = probe();
        if (gpu != null) {
            return "Vulkan 1.1+ OK (" + gpu + ") — frames still via GLES (experimental)";
        }
        if (hardwareSupported(ctx)) {
            return "Vulkan 1.1+ reported, native probe unavailable — using GLES";
        }
        return "Vulkan reported below 1.1 — using GLES";
    }

    /** Static convenience used by the settings screen before any instance exists. */
    public static String statusFor(Context context) {
        return new VulkanRenderer(context).status(context);
    }
}
