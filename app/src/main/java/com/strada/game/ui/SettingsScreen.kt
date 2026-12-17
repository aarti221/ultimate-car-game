package com.strada.game.ui

import android.app.Activity
import android.app.AlertDialog
import android.widget.CheckBox
import android.widget.LinearLayout
import android.widget.RadioButton
import android.widget.RadioGroup
import android.widget.TextView
import com.strada.game.graphics.VulkanRenderer
import com.strada.game.save.SettingsManager

/** Native settings dialog: units, handedness, sensor steering and quality. */
object SettingsScreen {
    fun show(activity: Activity, settings: SettingsManager) {
        val layout = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(42, 28, 42, 8)
        }
        fun section(title: String) {
            layout.addView(TextView(activity).apply {
                text = title
                textSize = 16f
                setPadding(0, 24, 0, 4)
            })
        }
        fun check(label: String, value: Boolean, onChange: (Boolean) -> Unit) {
            layout.addView(CheckBox(activity).apply {
                text = label
                isChecked = value
                setOnCheckedChangeListener { _, checked -> onChange(checked) }
            })
        }

        section("View")
        check("Speed & distance in miles", settings.mph()) { settings.setMph(it) }
        check("Pedals on the left", settings.leftPedals()) { settings.setLeftPedals(it) }

        section("Input")
        check("Tilt steering (experimental)", settings.sensorSteering()) { settings.setSensorSteering(it) }

        section("Graphics")
        check("Prefer Vulkan (experimental)", settings.preferVulkan()) { settings.setPreferVulkan(it) }
        layout.addView(TextView(activity).apply {
            text = VulkanRenderer.statusFor(activity)
            textSize = 13f
            setPadding(0, 2, 0, 6)
        })

        section("Video")
        val quality = RadioGroup(activity)
        val labels = arrayOf("Low", "Medium", "High")
        labels.forEachIndexed { index, label ->
            quality.addView(RadioButton(activity).apply {
                id = index + 1
                text = label
                isChecked = settings.quality() == index
            })
        }
        quality.setOnCheckedChangeListener { _, checked -> if (checked >= 0) settings.setQuality(checked - 1) }
        layout.addView(quality)

        AlertDialog.Builder(activity)
            .setTitle("Settings")
            .setView(layout)
            .setPositiveButton("Done", null)
            .show()
    }
}
