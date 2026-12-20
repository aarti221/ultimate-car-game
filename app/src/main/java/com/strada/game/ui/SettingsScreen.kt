package com.strada.game.ui

import android.app.Activity
import android.app.AlertDialog
import android.widget.CheckBox
import android.widget.LinearLayout
import android.widget.RadioButton
import android.widget.RadioGroup
import android.widget.ScrollView
import android.widget.SeekBar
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
        fun slider(label: String, value: Float, onChange: (Float) -> Unit) {
            layout.addView(TextView(activity).apply { text = label; textSize = 13f })
            layout.addView(SeekBar(activity).apply {
                max = 100
                progress = (value * 100).toInt()
                setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                    override fun onProgressChanged(sb: SeekBar?, p: Int, fromUser: Boolean) {
                        if (fromUser) onChange(p / 100f)
                    }
                    override fun onStartTrackingTouch(sb: SeekBar?) {}
                    override fun onStopTrackingTouch(sb: SeekBar?) {}
                })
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
        layout.addView(TextView(activity).apply { text = "Race difficulty"; textSize = 13f })
        val difficultyGroup = RadioGroup(activity)
        arrayOf("Club", "Pro").forEachIndexed { index, label ->
            difficultyGroup.addView(RadioButton(activity).apply {
                text = label
                id = index + 1
                isChecked = settings.difficulty() == index
            })
        }
        difficultyGroup.setOnCheckedChangeListener { _, checkedId -> if (checkedId > 0) settings.setDifficulty(checkedId - 1) }
        layout.addView(difficultyGroup)
        check("Speed & distance in miles", settings.mph()) { settings.setMph(it) }
        check("Pedals on the left", settings.leftPedals()) { settings.setLeftPedals(it) }

        section("Input")
        check("Tilt steering (experimental)", settings.sensorSteering()) { settings.setSensorSteering(it) }
        check("Haptic feedback", settings.hapticsEnabled()) { settings.setHapticsEnabled(it) }

        section("Graphics")
        check("Prefer Vulkan (experimental)", settings.preferVulkan()) { settings.setPreferVulkan(it) }
        layout.addView(TextView(activity).apply {
            text = VulkanRenderer.statusFor(activity)
            textSize = 13f
            setPadding(0, 2, 0, 6)
        })

        section("Audio")
        slider("Engine", settings.volEngine()) { settings.setVolEngine(it) }
        slider("Road & wind", settings.volRoad()) { settings.setVolRoad(it) }
        slider("Music", settings.volMusic()) { settings.setVolMusic(it) }
        slider("Master", settings.volMaster()) { settings.setVolMaster(it) }

        section("Car design")
        fun designGroup(labels: Array<String>, current: Int, onPick: (Int) -> Unit) {
            val group = RadioGroup(activity)
            labels.forEachIndexed { index, label ->
                group.addView(RadioButton(activity).apply {
                    text = label
                    id = index + 1
                    isChecked = current == index
                })
            }
            group.setOnCheckedChangeListener { _, checkedId -> if (checkedId > 0) onPick(checkedId - 1) }
            layout.addView(group)
        }
        layout.addView(TextView(activity).apply { text = "Livery"; textSize = 13f })
        designGroup(arrayOf("Plain", "Twin stripe", "Targa", "Tricolore"), settings.designLivery()) { settings.setDesignLivery(it) }
        layout.addView(TextView(activity).apply { text = "Finish"; textSize = 13f })
        designGroup(arrayOf("Gloss", "Satin", "Pearl"), settings.designFinish()) { settings.setDesignFinish(it) }
        layout.addView(TextView(activity).apply { text = "Rims"; textSize = 13f })
        designGroup(arrayOf("Factory", "Silver", "Bronze", "Graphite"), settings.designRim()) { settings.setDesignRim(it) }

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

        // Scrollable: the list is taller than a short landscape screen.
        AlertDialog.Builder(activity)
            .setTitle("Settings")
            .setView(ScrollView(activity).apply { addView(layout) })
            .setPositiveButton("Done", null)
            .show()
    }
}
