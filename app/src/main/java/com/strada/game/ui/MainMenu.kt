package com.strada.game.ui

import android.app.AlertDialog
import android.content.Context
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.view.Gravity
import android.view.View
import android.widget.Button
import android.widget.LinearLayout
import android.widget.RadioButton
import android.widget.RadioGroup
import android.widget.ScrollView
import android.widget.TextView
import com.strada.game.save.SettingsManager
import com.strada.game.vehicle.VehicleData

/** Native main menu: title, garage, drive, settings and about. */
class MainMenu(
    context: Context,
    private val settings: SettingsManager,
    onDrive: (Double) -> Unit,
    onTrial: () -> Unit,
    onRace: () -> Unit,
    onDuo: () -> Unit,
    onSettings: () -> Unit,
    onAbout: () -> Unit,
) {
    private val metrics = context.resources.displayMetrics
    /**
     * Side inset for the menu column: centred at a readable 560 dp on
     * tablets, never less than 16 dp on small phones.
     */
    private val sideMargin = ((metrics.widthPixels - 560 * metrics.density) / 2)
        .coerceAtLeast(16 * metrics.density).toInt()

    val view: View = ScrollView(context).apply {
        isFillViewport = true
        background = GradientDrawable(
            GradientDrawable.Orientation.TOP_BOTTOM,
            intArrayOf(Color.parseColor("#1B2223"), Color.parseColor("#101414"))
        )
        addView(LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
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
            val bookmark = settings.bookmark()
            if (bookmark >= 100 && bookmark < 23960) {
                addView(menuButton(context, "Continue journey — %.1f km".format(bookmark / 1000.0)) {
                    onDrive(bookmark.toDouble())
                })
            }
            addView(menuButton(context, "Drive") { onDrive(0.0) })
            addView(menuButton(context, "Time Trial", onTrial))
            addView(menuButton(context, "Race", onRace))
            addView(menuButton(context, "Private drive", onDuo))
            addView(menuButton(context, "Settings", onSettings))
            addView(menuButton(context, "Photo plates") { showPlates(context) })
            addView(menuButton(context, "About", onAbout))
        }, LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT,
            LinearLayout.LayoutParams.WRAP_CONTENT
        ))
    }

    private fun carLabel(id: Int): String = "Car: ${VehicleData.LINEUP[id].name}"

    private fun carButton(context: Context): Button {
        val button = menuButton(context, carLabel(settings.selectedCar())) { }
        button.setOnClickListener {
            showGarage(context)
            button.text = carLabel(settings.selectedCar())
        }
        return button
    }

    /** Garage (menu.js garage page): car stats, selection and design. */
    private fun showGarage(context: Context) {
        var index = settings.selectedCar()
        val root = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL; setPadding(48, 24, 48, 24) }
        val title = TextView(context).apply { textSize = 24f; setTextColor(Color.parseColor("#F4F4ED")) }
        val stats = TextView(context).apply { textSize = 15f; setPadding(0, 12, 0, 12) }
        fun refresh() {
            val car = VehicleData.LINEUP[index]
            val setup = VehicleData.SETUP[index]
            title.text = "${car.name} · ${car.year}"
            stats.text = """
                ${car.type}
                Power ${car.power.toInt()} hp · Weight ${car.weight.toInt()} kg
                Top speed ${car.speed.toInt()} km/h · Grip ${"%.2f".format(car.grip)}
                ${setup.gears.size} gears · Redline ${setup.redline.toInt()} rpm
            """.trimIndent()
        }
        val cycle = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            addView(Button(context).apply {
                text = "Prev"
                setOnClickListener {
                    index = (index + VehicleData.LINEUP.size - 1) % VehicleData.LINEUP.size
                    settings.setSelectedCar(index)
                    refresh()
                }
            })
            addView(Button(context).apply {
                text = "Next"
                setOnClickListener {
                    index = (index + 1) % VehicleData.LINEUP.size
                    settings.setSelectedCar(index)
                    refresh()
                }
            })
        }
        root.addView(title)
        root.addView(stats)
        root.addView(cycle)
        fun designGroup(label: String, labels: Array<String>, current: Int, onPick: (Int) -> Unit) {
            root.addView(TextView(context).apply { text = label; textSize = 15f; setPadding(0, 16, 0, 4) })
            val group = RadioGroup(context)
            labels.forEachIndexed { i, text ->
                group.addView(RadioButton(context).apply {
                    this.text = text
                    id = i + 1
                    isChecked = current == i
                })
            }
            group.setOnCheckedChangeListener { _, checkedId -> if (checkedId > 0) onPick(checkedId - 1) }
            root.addView(group)
        }
        designGroup("Livery", arrayOf("Plain", "Twin stripe", "Targa", "Tricolore"), settings.designLivery()) { settings.setDesignLivery(it) }
        designGroup("Finish", arrayOf("Gloss", "Satin", "Pearl"), settings.designFinish()) { settings.setDesignFinish(it) }
        designGroup("Rims", arrayOf("Factory", "Silver", "Bronze", "Graphite"), settings.designRim()) { settings.setDesignRim(it) }
        refresh()
        AlertDialog.Builder(context)
            .setTitle("Garage")
            .setView(ScrollView(context).apply { addView(root) })
            .setPositiveButton("Done", null)
            .show()
    }

    /** Photo-plates gallery (plates.js): browse the owner's captures. */
    private fun showPlates(context: Context) {
        var index = settings.plateIndex().coerceIn(0, Plates.all.lastIndex)
        val root = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL; setPadding(32, 16, 32, 16) }
        val image = android.widget.ImageView(context).apply {
            scaleType = android.widget.ImageView.ScaleType.CENTER_CROP
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, (240 * context.resources.displayMetrics.density).toInt())
        }
        val caption = TextView(context).apply { textSize = 16f; gravity = Gravity.CENTER; setPadding(0, 12, 0, 4) }
        fun show(i: Int) {
            index = i
            val plate = Plates.all[i]
            val bmp = Plates.decode(context.assets, plate, 1280)
            if (bmp != null) image.setImageBitmap(bmp)
            caption.text = "${plate.name} — ${plate.region}  (${i + 1}/${Plates.all.size})"
            settings.setPlateIndex((i + 1) % Plates.all.size)
        }
        val nav = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
            addView(Button(context).apply {
                text = "Prev"
                setOnClickListener { show((index + Plates.all.size - 1) % Plates.all.size) }
            })
            addView(Button(context).apply {
                text = "Next"
                setOnClickListener { show((index + 1) % Plates.all.size) }
            })
        }
        root.addView(image)
        root.addView(caption)
        root.addView(nav)
        show(index)
        AlertDialog.Builder(context)
            .setTitle("Photo plates")
            .setView(ScrollView(context).apply { addView(root) })
            .setPositiveButton("Done", null)
            .show()
    }

    private fun menuButton(context: Context, label: String, action: () -> Unit): Button =
        Button(context).apply {
            text = label
            textSize = 19f
            setOnClickListener { action() }
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { setMargins(sideMargin, 10, sideMargin, 10) }
        }
}
