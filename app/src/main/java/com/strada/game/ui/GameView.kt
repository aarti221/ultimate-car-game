package com.strada.game.ui

import android.content.Context
import android.opengl.GLSurfaceView
import android.os.Build
import android.util.Log
import android.view.View
import android.view.WindowInsets
import android.widget.FrameLayout
import com.strada.game.audio.AudioEngine
import com.strada.game.engine.GameConfig
import com.strada.game.engine.GameEngine
import com.strada.game.graphics.GlesRenderer
import com.strada.game.graphics.VulkanRenderer
import com.strada.game.input.InputManager
import com.strada.game.input.SensorController
import com.strada.game.save.Journey
import com.strada.game.save.SettingsManager

/**
 * Composes the game surface and its native overlays: GL view, HUD, touch
 * controls and the pause menu. Owns the engine and the Android services the
 * session needs (audio, sensors).
 */
class GameView(
    context: Context,
    config: GameConfig,
    pairRelay: String = "",
    pairCode: String = "",
    pairSeat: Int = 0,
    pairKey: String = "",
) : FrameLayout(context) {
    val input = InputManager()
    val audio = AudioEngine(context)
    val engine = GameEngine(config, input, audio)
    val hud = HUD(context)
    val touch = TouchControls(context, input)
    val glView = GLSurfaceView(context)
    val renderer = GlesRenderer(context, engine, hud)
    val pauseMenu: PauseMenu
    private lateinit var photoTapView: android.view.View
    private var photoMode = false
    private val sensor = SensorController(context, input)
    private val pairSession: com.strada.game.duo.PairSession?
    init {
        if (config.pair) {
            // Seats line up side by side at the start, as in duo.js.
            engine.player().l = if (pairSeat == 0) -1.68 else 1.68
            engine.pair.reset()
            pairSession = com.strada.game.duo.PairSession(
                context, engine, pairRelay, pairCode, pairSeat, pairKey
            ).apply {
                setStatus { text ->
                    post { android.widget.Toast.makeText(context, text, android.widget.Toast.LENGTH_SHORT).show() }
                }
            }
        } else {
            pairSession = null
        }
    }

    /** GL buffer scale from the quality setting (Low/Medium render smaller). */
    private val renderScale = when (config.quality) { 0 -> 0.55f; 2 -> 1.0f; else -> 0.8f }
    private var fixedW = 0
    private var fixedH = 0

    init {
        touch.leftPedals = config.leftPedals
        val journeySettings = SettingsManager(context)
        engine.journey.setStore(object : Journey.Store {
            override fun get(): Int = journeySettings.bookmark()
            override fun put(d: Int) = journeySettings.setBookmark(d)
            override fun clear() = journeySettings.setBookmark(0)
        })
        engine.journey.begin(engine.player())
        if (config.carId != engine.player().carId) engine.selectCar(config.carId)
        // Quality drives the GL surface resolution (Low/Medium/High).
        // The fixed size is applied in onSizeChanged from the real view
        // size, so split-screen, foldables and rotated cutouts stay exact.
        // Vulkan frame rendering is not wired yet (see VulkanRenderer docs):
        // surface creation always uses GLES 3.0, and a Vulkan preference only
        // records intent + probe result. Never let probing break startup.
        if (config.preferVulkan) {
            try {
                Log.i("StradaGameView", "Vulkan preferred: " + VulkanRenderer.statusFor(context))
            } catch (e: RuntimeException) {
                Log.w("StradaGameView", "Vulkan probe failed; continuing with GLES", e)
            }
        }
        glView.setEGLContextClientVersion(3)
        glView.setEGLConfigChooser(8, 8, 8, 8, 16, 0)
        glView.setRenderer(renderer)
        glView.renderMode = GLSurfaceView.RENDERMODE_CONTINUOUSLY
        addView(glView, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))
        addView(hud, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))
        addView(touch, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))
        keepOutOfCutout(hud)
        keepOutOfCutout(touch)
        pauseMenu = PauseMenu(context, ::resume, ::restart, ::quit,
            onCamera = ::cycleCamera, onPhoto = ::enterPhoto,
            onMusic = { audio.toggleMusic() }, onMute = { audio.setMuted(!audio.muted()) },
            onRecover = { engine.recover(); pauseMenu.refreshCruise(engine.player().autopilot) },
            onCruise = { engine.toggleCruise(); pauseMenu.refreshCruise(engine.player().autopilot) },
            onSettings = {
                val activity = context as? android.app.Activity
                if (activity != null) SettingsScreen.show(activity, SettingsManager(context))
            })
        addView(pauseMenu, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))
        keepOutOfCutout(pauseMenu)
        // Transparent tap catcher used only in photo mode (tap = shoot).
        photoTapView = android.view.View(context).apply {
            visibility = android.view.View.GONE
            setOnClickListener { renderer.requestCapture() }
        }
        addView(photoTapView, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))
        // Loading plates (plates.js): rotating captures until the first frame.
        val loader = PlatesLoaderView(context)
        addView(loader, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))
        loader.start()
        renderer.onFirstFrame = Runnable { loader.post { loader.dismiss() } }
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        if (renderScale >= 1f || w <= 0 || h <= 0) return
        val targetW = (w * renderScale).toInt().coerceAtLeast(320)
        val targetH = (h * renderScale).toInt().coerceAtLeast(180)
        if (targetW == fixedW && targetH == fixedH) return
        fixedW = targetW
        fixedH = targetH
        glView.holder.setFixedSize(targetW, targetH)
    }

    /**
     * Keeps an overlay's content out of display cutouts (notch, punch-hole)
     * in any landscape direction by shrinking it to the safe area. The GL
     * surface itself stays full-bleed.
     */
    private fun keepOutOfCutout(view: View) {
        view.setOnApplyWindowInsetsListener { v, insets ->
            val cut = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) insets.displayCutout else null
            val lp = v.layoutParams as? LayoutParams
            if (lp != null) {
                val l = cut?.safeInsetLeft ?: 0
                val t = cut?.safeInsetTop ?: 0
                val r = cut?.safeInsetRight ?: 0
                val b = cut?.safeInsetBottom ?: 0
                if (lp.leftMargin != l || lp.topMargin != t
                    || lp.rightMargin != r || lp.bottomMargin != b) {
                    lp.setMargins(l, t, r, b)
                    v.layoutParams = lp
                }
            }
            insets
        }
        view.requestApplyInsets()
    }

    fun enterPhoto() {
        if (photoMode) return
        photoMode = true
        renderer.setPhotoMode(true)
        hud.visibility = android.view.View.GONE
        touch.visibility = android.view.View.GONE
        photoTapView.visibility = android.view.View.VISIBLE
    }

    fun exitPhoto() {
        if (!photoMode) return
        photoMode = false
        renderer.setPhotoMode(false)
        hud.visibility = android.view.View.VISIBLE
        touch.visibility = android.view.View.VISIBLE
        photoTapView.visibility = android.view.View.GONE
    }

    fun inPhotoMode(): Boolean = photoMode

    private var paused = false

    fun onResume() {
        glView.onResume()
        audio.resume()
        if (engine.config.sensorSteering) sensor.start()
        pairSession?.let { it.resume(); it.start() }
        if (paused) resume()
    }

    fun onPause() {
        pairSession?.pause()
        glView.onPause()
        audio.pause()
        sensor.stop()
    }

    fun togglePause(): Boolean {
        if (photoMode) {
            exitPhoto()
            return true
        }
        if (paused) { resume(); pauseMenu.hide() } else {
            pause()
            pauseMenu.chart.setState(
                engine.player().d, engine.journey.saved(), engine.config.mph)
            pauseMenu.refreshCruise(engine.player().autopilot)
            pauseMenu.show()
        }
        return paused
    }

    private fun pause() {
        paused = true
        renderer.setPaused(true)
        touch.releaseAll()
    }

    private fun resume() {
        paused = false
        renderer.setPaused(false)
        pauseMenu.hide()
    }

    private fun restart() {
        engine.restart()
        resume()
    }

    private fun quit() {
        (context as? android.app.Activity)?.finish()
    }

    fun cycleCamera() = renderer.cycleCamera()

    fun release() {
        pairSession?.stop()
        audio.release()
        sensor.stop()
    }
}
