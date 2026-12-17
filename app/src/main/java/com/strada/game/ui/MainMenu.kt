package com.strada.game.ui

import android.content.Context
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.view.Gravity
import android.view.View
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView

/** Native main menu: title, drive, settings and about. */
class MainMenu(
    context: Context,
    onDrive: () -> Unit,
    onSettings: () -> Unit,
    onAbout: () -> Unit,
) {
    val view: View = LinearLayout(context).apply {
        orientation = LinearLayout.VERTICAL
        gravity = Gravity.CENTER
        background = GradientDrawable(
            GradientDrawable.Orientation.TOP_BOTTOM,
            intArrayOf(Color.parseColor("#1B2223"), Color.parseColor("#101414"))
        )
        addView(TextView(context).apply {
            text = "ULTIMATE CAR GAME"
            setTextColor(Color.parseColor("#F4F4ED"))
            textSize = 34f
            gravity = Gravity.CENTER
            letterSpacing = 0.08f
        })
        addView(TextView(context).apply {
            text = "A native Android port of STRADA · Passo Sera"
            setTextColor(Color.parseColor("#9AA8A9"))
            textSize = 15f
            gravity = Gravity.CENTER
            setPadding(0, 10, 0, 46)
        })
        addView(menuButton(context, "Drive", onDrive))
        addView(menuButton(context, "Settings", onSettings))
        addView(menuButton(context, "About", onAbout))
    }

    private fun menuButton(context: Context, label: String, action: () -> Unit): Button =
        Button(context).apply {
            text = label
            textSize = 19f
            setOnClickListener { action() }
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { setMargins(160, 10, 160, 10) }
        }
}
