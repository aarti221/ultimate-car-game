package com.strada.game

import android.app.Activity
import android.os.Build
import android.os.Bundle
import android.view.View
import android.view.WindowInsets
import android.view.WindowInsetsController
import android.view.WindowManager
import com.strada.game.save.SettingsManager
import com.strada.game.ui.GameView

class GameActivity : Activity() {
    private lateinit var game: GameView

    companion object {
        const val EXTRA_TRIAL = "com.strada.game.TRIAL"
        const val EXTRA_RACE = "com.strada.game.RACE"
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        val trial = intent?.getBooleanExtra(EXTRA_TRIAL, false) ?: false
        val race = intent?.getBooleanExtra(EXTRA_RACE, false) ?: false
        game = GameView(this, SettingsManager(this).snapshot().withModes(trial, race))
        setContentView(game)
        hideSystemUi()
    }

    override fun onResume() {
        super.onResume()
        game.onResume()
        hideSystemUi()
    }

    override fun onPause() {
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
