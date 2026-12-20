package com.strada.game

import android.app.Activity
import android.os.Build
import android.os.Bundle
import android.view.InputDevice
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.View
import android.view.WindowInsets
import android.view.WindowInsetsController
import android.view.WindowManager
import com.strada.game.save.SettingsManager
import com.strada.game.ui.GameView

class GameActivity : Activity() {
    private lateinit var game: GameView

    // Keyboard/d-pad pressed state and gamepad channel (input.js mapping).
    private val pressed = mutableSetOf<Int>()
    private var gpTurn = 0.0
    private var gpLook = 0.0
    private var gpThrottleAxis = 0.0
    private var gpBrakeAxis = 0.0
    private var gpBackAxis = false
    private var gpHandBtn = false
    private var gpBackBtn = false
    private var gpThrottleBtn = false
    private var gpBrakeBtn = false

    private fun deadZone(x: Float): Double {
        val a = kotlin.math.abs(x.toDouble())
        return kotlin.math.sign(x.toDouble()) * ((a - .098) / .902).coerceIn(0.0, 1.0)
    }

    private fun applyKeyboard() {
        fun down(code: Int) = pressed.contains(code)
        val turn = (if (down(KeyEvent.KEYCODE_D) || down(KeyEvent.KEYCODE_DPAD_RIGHT)) 1.0 else 0.0) -
            (if (down(KeyEvent.KEYCODE_A) || down(KeyEvent.KEYCODE_DPAD_LEFT)) 1.0 else 0.0)
        val look = (if (down(KeyEvent.KEYCODE_E)) 1.0 else 0.0) -
            (if (down(KeyEvent.KEYCODE_Q)) 1.0 else 0.0)
        game.input.setKeyboard(
            turn,
            if (down(KeyEvent.KEYCODE_W) || down(KeyEvent.KEYCODE_DPAD_UP)) 1.0 else 0.0,
            if (down(KeyEvent.KEYCODE_S) || down(KeyEvent.KEYCODE_DPAD_DOWN)) 1.0 else 0.0,
            if (down(KeyEvent.KEYCODE_SPACE)) 1.0 else 0.0,
            look,
            down(KeyEvent.KEYCODE_B)
        )
    }

    private fun applyGamepad() {
        game.input.setGamepad(
            gpTurn,
            maxOf(gpThrottleAxis, if (gpThrottleBtn) 1.0 else 0.0),
            maxOf(gpBrakeAxis, if (gpBrakeBtn) 1.0 else 0.0),
            if (gpHandBtn) 1.0 else 0.0,
            gpLook,
            gpBackBtn || gpBackAxis
        )
    }

    override fun onGenericMotionEvent(e: MotionEvent): Boolean {
        val src = e.source
        if (src and (InputDevice.SOURCE_GAMEPAD or InputDevice.SOURCE_JOYSTICK or InputDevice.SOURCE_DPAD) != 0) {
            gpTurn = deadZone(e.getAxisValue(MotionEvent.AXIS_X))
            gpLook = deadZone(e.getAxisValue(MotionEvent.AXIS_Z))
            gpThrottleAxis = e.getAxisValue(MotionEvent.AXIS_RTRIGGER).toDouble().coerceIn(0.0, 1.0)
            gpBrakeAxis = e.getAxisValue(MotionEvent.AXIS_LTRIGGER).toDouble().coerceIn(0.0, 1.0)
            gpBackAxis = e.getAxisValue(MotionEvent.AXIS_RZ) > .69f
            applyGamepad()
            return true
        }
        return super.onGenericMotionEvent(e)
    }

    override fun onKeyDown(keyCode: Int, e: KeyEvent): Boolean {
        if (e.repeatCount == 0) {
            when (keyCode) {
                KeyEvent.KEYCODE_ESCAPE, KeyEvent.KEYCODE_BUTTON_START -> { game.togglePause(); return true }
                KeyEvent.KEYCODE_P -> { if (game.inPhotoMode()) game.exitPhoto() else game.enterPhoto(); return true }
                KeyEvent.KEYCODE_C, KeyEvent.KEYCODE_BUTTON_Y -> { game.cycleCamera(); return true }
                KeyEvent.KEYCODE_V, KeyEvent.KEYCODE_BUTTON_MODE -> { game.input.pressCruise(); return true }
                KeyEvent.KEYCODE_R, KeyEvent.KEYCODE_BUTTON_X -> { game.engine.recover(); return true }
            }
        }
        when (keyCode) {
            KeyEvent.KEYCODE_BUTTON_A -> { gpHandBtn = true; applyGamepad(); return true }
            KeyEvent.KEYCODE_BUTTON_R1 -> { gpBackBtn = true; applyGamepad(); return true }
            KeyEvent.KEYCODE_BUTTON_R2 -> { gpThrottleBtn = true; applyGamepad(); return true }
            KeyEvent.KEYCODE_BUTTON_L2 -> { gpBrakeBtn = true; applyGamepad(); return true }
        }
        if (isDriveKey(keyCode)) {
            pressed.add(keyCode)
            applyKeyboard()
            return true
        }
        return super.onKeyDown(keyCode, e)
    }

    override fun onKeyUp(keyCode: Int, e: KeyEvent): Boolean {
        when (keyCode) {
            KeyEvent.KEYCODE_BUTTON_A -> { gpHandBtn = false; applyGamepad(); return true }
            KeyEvent.KEYCODE_BUTTON_R1 -> { gpBackBtn = false; applyGamepad(); return true }
            KeyEvent.KEYCODE_BUTTON_R2 -> { gpThrottleBtn = false; applyGamepad(); return true }
            KeyEvent.KEYCODE_BUTTON_L2 -> { gpBrakeBtn = false; applyGamepad(); return true }
        }
        if (pressed.remove(keyCode)) {
            applyKeyboard()
            return true
        }
        return super.onKeyUp(keyCode, e)
    }

    private fun isDriveKey(keyCode: Int): Boolean = when (keyCode) {
        KeyEvent.KEYCODE_W, KeyEvent.KEYCODE_A, KeyEvent.KEYCODE_S, KeyEvent.KEYCODE_D,
        KeyEvent.KEYCODE_DPAD_UP, KeyEvent.KEYCODE_DPAD_DOWN, KeyEvent.KEYCODE_DPAD_LEFT, KeyEvent.KEYCODE_DPAD_RIGHT,
        KeyEvent.KEYCODE_SPACE, KeyEvent.KEYCODE_Q, KeyEvent.KEYCODE_E, KeyEvent.KEYCODE_B -> true
        else -> false
    }

    companion object {
        const val EXTRA_TRIAL = "com.strada.game.TRIAL"
        const val EXTRA_RACE = "com.strada.game.RACE"
        const val EXTRA_START_D = "com.strada.game.START_D"
        const val EXTRA_PAIR = "com.strada.game.PAIR"
        const val EXTRA_PAIR_RELAY = "com.strada.game.PAIR_RELAY"
        const val EXTRA_PAIR_CODE = "com.strada.game.PAIR_CODE"
        const val EXTRA_PAIR_SEAT = "com.strada.game.PAIR_SEAT"
        const val EXTRA_PAIR_KEY = "com.strada.game.PAIR_KEY"
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        // Fill the whole display in landscape; the HUD and controls keep
        // themselves out of the cutout (see GameView.keepOutOfCutout).
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            window.attributes = window.attributes.apply {
                layoutInDisplayCutoutMode =
                    WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
            }
        }
        val trial = intent?.getBooleanExtra(EXTRA_TRIAL, false) ?: false
        val race = intent?.getBooleanExtra(EXTRA_RACE, false) ?: false
        val startD = intent?.getDoubleExtra(EXTRA_START_D, 0.0) ?: 0.0
        val pair = intent?.getBooleanExtra(EXTRA_PAIR, false) ?: false
        val pairRelay = intent?.getStringExtra(EXTRA_PAIR_RELAY) ?: ""
        val pairCode = intent?.getStringExtra(EXTRA_PAIR_CODE) ?: ""
        val pairSeat = intent?.getIntExtra(EXTRA_PAIR_SEAT, 0) ?: 0
        val pairKey = intent?.getStringExtra(EXTRA_PAIR_KEY) ?: ""
        game = GameView(
            this,
            SettingsManager(this).snapshot().withModes(trial, race).withStartD(startD).withPair(pair),
            pairRelay, pairCode, pairSeat, pairKey
        )
        setContentView(game)
        hideSystemUi()
    }

    override fun onResume() {
        super.onResume()
        game.onResume()
        hideSystemUi()
    }

    override fun onPause() {
        pressed.clear()
        gpHandBtn = false; gpBackBtn = false; gpThrottleBtn = false; gpBrakeBtn = false
        gpTurn = 0.0; gpLook = 0.0; gpThrottleAxis = 0.0; gpBrakeAxis = 0.0
        gpBackAxis = false
        applyKeyboard()
        applyGamepad()
        game.onPause()
        super.onPause()
    }

    override fun onDestroy() {
        game.release()
        super.onDestroy()
    }

    @Deprecated("Handled with the platform back callback on newer versions")
    override fun onBackPressed() {
        if (!game.togglePause()) {
            @Suppress("DEPRECATION")
            super.onBackPressed()
        }
    }

    private fun hideSystemUi() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            window.setDecorFitsSystemWindows(false)
            window.insetsController?.let {
                it.hide(WindowInsets.Type.systemBars())
                it.systemBarsBehavior = WindowInsetsController.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            }
        } else {
            @Suppress("DEPRECATION")
            window.decorView.systemUiVisibility = (
                View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY
                    or View.SYSTEM_UI_FLAG_FULLSCREEN
                    or View.SYSTEM_UI_FLAG_HIDE_NAVIGATION
                    or View.SYSTEM_UI_FLAG_LAYOUT_STABLE
                    or View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN
                    or View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION
                )
        }
    }
}
