package com.strada.game.ui

import android.content.Context
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.view.Gravity
import android.view.View
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView
import com.strada.game.save.SettingsManager
import com.strada.game.vehicle.VehicleData

/** Native main menu: title, car picker, drive, settings and about. */
class MainMenu(
    context: Context,
    private val settings: SettingsManager,
    onDrive: () -> Unit,
    onTrial: () -> Unit,
    onRace: () -> Unit,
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
        addView(carButton(context))
        addView(menuButton(context, "Drive", onDrive))
        addView(menuButton(context, "Time Trial", onTrial))
        addView(menuButton(context, "Race", onRace))
        addView(menuButton(context, "Settings", onSettings))
        addView(menuButton(context, "About", onAbout))
    }

    private fun carLabel(id: Int): String = "Car: ${VehicleData.LINEUP[id].name}"

    private fun carButton(context: Context): Button {
        val button = menuButton(context, carLabel(settings.selectedCar())) { }
        button.setOnClickListener {
            val next = (settings.selectedCar() + 1) % VehicleData.LINEUP.size
            settings.setSelectedCar(next)
            button.text = carLabel(next)
        }
        return button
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
