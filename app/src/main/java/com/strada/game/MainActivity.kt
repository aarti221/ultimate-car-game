package com.strada.game

import android.app.Activity
import android.app.AlertDialog
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.view.WindowManager
import com.strada.game.save.SettingsManager
import com.strada.game.ui.DuoScreen
import com.strada.game.ui.MainMenu
import com.strada.game.ui.SettingsScreen

class MainActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            window.attributes = window.attributes.apply {
                layoutInDisplayCutoutMode =
                    WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
            }
        }
        val settings = SettingsManager(this)
        setContentView(
            MainMenu(
                this,
                settings,
                onDrive = { startD ->
                    startActivity(Intent(this, GameActivity::class.java)
                        .putExtra(GameActivity.EXTRA_TRIAL, false)
                        .putExtra(GameActivity.EXTRA_START_D, startD))
                },
                onTrial = {
                    startActivity(Intent(this, GameActivity::class.java)
                        .putExtra(GameActivity.EXTRA_TRIAL, true))
                },
                onRace = {
                    startActivity(Intent(this, GameActivity::class.java)
                        .putExtra(GameActivity.EXTRA_RACE, true))
                },
                onDuo = { DuoScreen.show(this, settings) },
                onSettings = { SettingsScreen.show(this, settings) },
                onAbout = {
                    AlertDialog.Builder(this)
                        .setTitle("Ultimate Car Game")
                        .setMessage(
                            "Native Android port of STRADA · Passo Sera.\n\n" +
                                "Original game (MIT licence): Leonxlnx and Strada contributors.\n" +
                                "Three.js and QR generator notices are preserved with the reference source."
                        )
                        .setPositiveButton("OK", null)
                        .show()
                }
            ).view
        )
    }
}
