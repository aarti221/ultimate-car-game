package com.strada.game.ui

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.view.View
import kotlin.math.roundToInt

/**
 * Driving HUD: speed, gear, rpm bar and route progress. Updated from the GL
 * thread with volatile values; drawing happens on the UI thread.
 */
class HUD(context: Context) : View(context) {
    @Volatile private var kmh = 0.0
    @Volatile private var gear = 1
    @Volatile private var rpm = 0.0
    @Volatile private var maxRpm = 7850.0
    @Volatile private var progress = 0.0
    @Volatile private var mph = false

    private val text = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#F4F4ED")
        typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
    }
    private val dim = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#B0BDC0")
        typeface = Typeface.DEFAULT
    }
    private val accent = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#D8B26A")
    }
    private val redline = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#FF634A")
    }
    private val track = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#4A5457")
    }
    private val scrim = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.argb(90, 10, 14, 15)
    }
    private val panel = RectF()

    fun update(kmh: Double, gear: Int, rpm: Double, maxRpm: Double, progress: Double, mph: Boolean) {
        this.kmh = kmh
        this.gear = gear
        this.rpm = rpm
        this.maxRpm = maxRpm
        this.progress = progress
        this.mph = mph
        postInvalidateOnAnimation()
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val w = width.toFloat()
        val h = height.toFloat()
        val unit = if (mph) 0.621371 else 1.0
        val shown = (kmh * unit).roundToInt()

        // Bottom instrument scrim.
        panel.set(w * 0.58f, h * 0.70f, w, h)
        canvas.drawRoundRect(panel, h * 0.03f, h * 0.03f, scrim)

        text.textSize = h * 0.15f
        val speedText = shown.toString()
        val speedWidth = text.measureText(speedText)
        canvas.drawText(speedText, w - speedWidth - w * 0.075f, h * 0.90f, text)
        dim.textSize = h * 0.045f
        canvas.drawText(if (mph) "mph" else "km/h", w - w * 0.072f, h * 0.90f, dim)

        val gearLabel = if (gear < 0) "R" else gear.toString()
        text.textSize = h * 0.075f
        canvas.drawText(gearLabel, w - w * 0.14f, h * 0.78f, accent)

        // RPM bar.
        val barLeft = w * 0.62f
        val barRight = w * 0.93f
        val barY = h * 0.735f
        canvas.drawRect(barLeft, barY, barRight, barY + h * 0.012f, track)
        val fill = (rpm / maxRpm).coerceIn(0.0, 1.0).toFloat()
        canvas.drawRect(barLeft, barY, barLeft + (barRight - barLeft) * fill, barY + h * 0.012f,
            if (fill > 0.92f) redline else accent)

        // Route progress along the top.
        val left = w * 0.08f
        val right = w * 0.92f
        val y = h * 0.035f
        canvas.drawRect(left, y, right, y + h * 0.006f, track)
        canvas.drawCircle(left + (right - left) * progress.coerceIn(0.0, 1.0).toFloat(), y + h * 0.003f,
            h * 0.012f, accent)
    }
}
