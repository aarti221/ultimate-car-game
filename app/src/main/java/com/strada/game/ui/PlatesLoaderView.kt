package com.strada.game.ui

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.Matrix
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.view.Gravity
import android.view.View
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.TextView
import com.strada.game.save.SettingsManager
import kotlin.math.max

/**
 * Loading screen (index.html #load + plates.js): rotating photo plates
 * with two decoded frames kept, brand block, photo note and load meter.
 * Dismissed when the renderer presents its first frame.
 */
class PlatesLoaderView(context: Context) : FrameLayout(context) {
    private val settings = SettingsManager(context)
    private val handler = Handler(Looper.getMainLooper())
    private val front = ImageView(context).apply {
        scaleType = ImageView.ScaleType.MATRIX
        layoutParams = LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT)
    }
    private val back = ImageView(context).apply {
        scaleType = ImageView.ScaleType.MATRIX
        alpha = 0f
        layoutParams = LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT)
    }
    private val nameView = TextView(context).apply {
        textSize = 19f
        setTextColor(Color.parseColor("#F4F4ED"))
        setShadowLayer(6f, 0f, 2f, Color.BLACK)
    }
    private val placeView = TextView(context).apply {
        textSize = 14f
        setTextColor(Color.parseColor("#FFB512"))
        setShadowLayer(6f, 0f, 2f, Color.BLACK)
    }
    private val bar = ProgressBar(context, null, android.R.attr.progressBarStyleHorizontal).apply {
        max = 100
        progress = 0
    }

    private var index = 0
    private var frontIsBack = false
    private var closed = false
    private var started = false
    private val reducedMotion: Boolean
        get() = try {
            Settings.Global.getFloat(context.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) == 0f
        } catch (e: Exception) {
            false
        }

    init {
        setBackgroundColor(Color.parseColor("#101414"))
        addView(back)
        addView(front)
        val brand = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            layoutParams = LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT, Gravity.CENTER)
            addView(TextView(context).apply {
                text = "STRADA"
                textSize = 44f
                letterSpacing = 0.18f
                setTextColor(Color.parseColor("#F4F4ED"))
                setShadowLayer(10f, 0f, 3f, Color.BLACK)
                gravity = Gravity.CENTER
            })
            addView(TextView(context).apply {
                text = "Passo Sera"
                textSize = 17f
                setTextColor(Color.parseColor("#FFB512"))
                setShadowLayer(8f, 0f, 2f, Color.BLACK)
                gravity = Gravity.CENTER
            })
        }
        addView(brand)
        val note = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(56, 24, 56, 24)
            layoutParams = LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT, Gravity.BOTTOM or Gravity.START)
            addView(nameView)
            addView(placeView)
        }
        addView(note)
        val footer = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(56, 16, 56, 40)
            layoutParams = LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT, Gravity.BOTTOM)
            addView(TextView(context).apply {
                text = "Opening the route"
                textSize = 14f
                setTextColor(Color.parseColor("#F4F4ED"))
            })
            bar.layoutParams = LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, 10).apply { setMargins(0, 10, 0, 0) }
            addView(bar)
            addView(TextView(context).apply {
                text = "W Drive · A/D Steer · S Brake · C Camera · Esc Menu"
                textSize = 12f
                setTextColor(Color.parseColor("#9AA8A9"))
                setPadding(0, 12, 0, 0)
            })
        }
        addView(footer)
    }

    fun start() {
        if (started || closed) return
        started = true
        val saved = settings.plateIndex()
        index = if (saved in Plates.all.indices) saved else 0
        crawl()
        showPlate()
    }

    private fun crawl() {
        if (closed) return
        bar.progress = minOf(92, bar.progress + 7)
        handler.postDelayed({ crawl() }, 420)
    }

    private fun showPlate() {
        if (closed) return
        val plate = Plates.all[index]
        Thread {
            val vw = max(width, 640)
            val vh = max(height, 360)
            val bitmap = Plates.decode(context.assets, plate, max(vw, vh))
            handler.post {
                if (closed) {
                    bitmap?.recycle()
                    return@post
                }
                if (bitmap == null) {
                    index = (index + 1) % Plates.all.size
                    handler.postDelayed({ showPlate() }, 1610)
                    return@post
                }
                val incoming = if (frontIsBack) front else back
                val outgoing = if (frontIsBack) back else front
                applyMatrix(incoming, bitmap, plate.crop)
                incoming.alpha = 0f
                incoming.animate().alpha(1f).setDuration(620)
                outgoing.animate().alpha(0f).setDuration(620)
                val old = outgoing.drawable
                frontIsBack = !frontIsBack
                nameView.text = plate.name
                placeView.text = plate.region
                settings.setPlateIndex((index + 1) % Plates.all.size)
                index = (index + 1) % Plates.all.size
                recycleSoon(old)
                handler.postDelayed({ showPlate() }, if (reducedMotion) 6300 else 4380)
            }
        }.start()
    }

    private fun applyMatrix(view: ImageView, bitmap: Bitmap, crop: Float) {
        val vw = max(width, 1).toFloat()
        val vh = max(height, 1).toFloat()
        val scale = max(vw / bitmap.width, vh / bitmap.height)
        val matrix = Matrix()
        matrix.postScale(scale, scale)
        matrix.postTranslate((vw - bitmap.width * scale) * crop, (vh - bitmap.height * scale) * 0.5f)
        view.setImageBitmap(bitmap)
        view.imageMatrix = matrix
    }

    private fun recycleSoon(old: android.graphics.drawable.Drawable?) {
        handler.postDelayed({
            val bmp = (old as? android.graphics.drawable.BitmapDrawable)?.bitmap
            if (bmp != null && !bmp.isRecycled) bmp.recycle()
        }, 900)
    }

    /** Completes the meter and fades the loader out (first frame ready). */
    fun dismiss() {
        if (closed) return
        closed = true
        handler.removeCallbacksAndMessages(null)
        bar.progress = 100
        animate().alpha(0f).setDuration(320).withEndAction {
            visibility = View.GONE
            (front.drawable as? android.graphics.drawable.BitmapDrawable)?.bitmap?.recycle()
            (back.drawable as? android.graphics.drawable.BitmapDrawable)?.bitmap?.recycle()
        }
    }
}
