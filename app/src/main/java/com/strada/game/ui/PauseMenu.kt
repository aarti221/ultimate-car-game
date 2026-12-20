package com.strada.game.ui

import android.content.Context
import android.graphics.Color
import android.view.Gravity
import android.view.View
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView

/**
 * Pause overlay with resume, restart and quit.
 *
 * Scrollable: the full list of actions is taller than a short landscape
 * screen, so the content column scrolls instead of clipping the last
 * buttons on compact devices.
 */
class PauseMenu(
    context: Context,
    private val onResume: () -> Unit,
    private val onRestart: () -> Unit,
    private val onQuit: () -> Unit,
    private val onCamera: () -> Unit = {},
    private val onPhoto: () -> Unit = {},
    private val onMusic: () -> Unit = {},
    private val onMute: () -> Unit = {},
    private val onRecover: () -> Unit = {},
    private val onCruise: () -> Unit = {},
    private val onSettings: () -> Unit = {},
) : ScrollView(context) {
    private var musicOn = false
    private var soundOn = true
    /** Route elevation chart (menu.js route page), toggled by the Route button. */
    val chart = RouteChartView(context)
    private val cruiseBtn: Button
    private val content = LinearLayout(context)

    init {
        isFillViewport = true
        setBackgroundColor(Color.argb(190, 10, 14, 15))
        visibility = View.GONE
        content.orientation = LinearLayout.VERTICAL
        content.gravity = Gravity.CENTER
        content.setPadding(48, 48, 48, 48)
        addView(content, android.widget.FrameLayout.LayoutParams(
            LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT, Gravity.CENTER))
        content.addView(TextView(context).apply {
            text = "PAUSED"
            setTextColor(Color.parseColor("#F4F4ED"))
            textSize = 34f
            gravity = Gravity.CENTER
        })
        chart.layoutParams = LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT,
            (170 * context.resources.displayMetrics.density).toInt()
        )
        chart.visibility = View.GONE
        content.addView(chart)
        content.addView(button("Resume") { hide(); onResume() })
        content.addView(button("Route map") {
            chart.visibility = if (chart.visibility == View.VISIBLE) View.GONE else View.VISIBLE
        })
        content.addView(button("Repair") { onRecover() })
        cruiseBtn = button("Cruise: Off") { onCruise() }
        content.addView(cruiseBtn)
        content.addView(button("Restart") { hide(); onRestart() })
        content.addView(button("Camera") { hide(); onCamera(); onResume() })
        content.addView(button("Photo mode") { hide(); onPhoto() })
        val musicBtn = button(if (musicOn) "Music: On" else "Music: Off") {}
        musicBtn.setOnClickListener {
            musicOn = !musicOn; onMusic()
            musicBtn.text = if (musicOn) "Music: On" else "Music: Off"
        }
        content.addView(musicBtn)
        val soundBtn = button(if (soundOn) "Sound: On" else "Sound: Off") {}
        soundBtn.setOnClickListener {
            soundOn = !soundOn; onMute()
            soundBtn.text = if (soundOn) "Sound: On" else "Sound: Off"
        }
        content.addView(soundBtn)
        content.addView(button("Settings") { hide(); onSettings() })
        content.addView(button("Quit") { onQuit() })
    }

    fun refreshCruise(on: Boolean) {
        cruiseBtn.text = if (on) "Cruise: On" else "Cruise: Off"
    }

    private fun button(label: String, action: () -> Unit): Button =
        Button(context).apply {
            text = label
            setOnClickListener { action() }
        }

    fun show() {
        visibility = View.VISIBLE
        bringToFront()
    }

    fun hide() { visibility = View.GONE }

    fun toggle(): Boolean {
        if (visibility == View.VISIBLE) { hide(); onResume() } else show()
        return visibility == View.VISIBLE
    }
}
