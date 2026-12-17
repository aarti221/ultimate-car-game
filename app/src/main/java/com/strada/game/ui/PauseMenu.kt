package com.strada.game.ui

import android.content.Context
import android.graphics.Color
import android.view.Gravity
import android.view.View
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView

/** Pause overlay with resume, restart and quit. */
class PauseMenu(
    context: Context,
    private val onResume: () -> Unit,
    private val onRestart: () -> Unit,
    private val onQuit: () -> Unit,
    private val onCamera: () -> Unit = {},
    private val onPhoto: () -> Unit = {},
) : LinearLayout(context) {
    init {
        orientation = VERTICAL
        gravity = Gravity.CENTER
        setBackgroundColor(Color.argb(190, 10, 14, 15))
        visibility = View.GONE
        setPadding(48, 48, 48, 48)
        addView(TextView(context).apply {
            text = "PAUSED"
            setTextColor(Color.parseColor("#F4F4ED"))
            textSize = 34f
            gravity = Gravity.CENTER
        })
        addView(button("Resume") { hide(); onResume() })
        addView(button("Restart") { hide(); onRestart() })
        addView(button("Camera") { hide(); onCamera(); onResume() })
        addView(button("Photo mode") { hide(); onPhoto() })
        addView(button("Quit") { onQuit() })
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
