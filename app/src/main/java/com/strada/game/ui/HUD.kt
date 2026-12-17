package com.strada.game.ui

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.view.View
import com.strada.game.world.Route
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
    @Volatile private var warning: String? = null

    // Route outline for the minimap (sampled uniformly along the road).
    private val mapPoints: FloatArray
    private val mapMinX: Float
    private val mapMaxX: Float
    private val mapMinZ: Float
    private val mapMaxZ: Float

    init {
        val step = 200.0
        val count = (Route.LENGTH / step).toInt() + 1
        val pts = FloatArray(count * 2)
        val scratch = DoubleArray(3)
        var minX = Float.MAX_VALUE
        var maxX = -Float.MAX_VALUE
        var minZ = Float.MAX_VALUE
        var maxZ = -Float.MAX_VALUE
        for (i in 0 until count) {
            Route.roadPoint(i * step, 0.0, 0.0, scratch)
            pts[i * 2] = scratch[0].toFloat()
            pts[i * 2 + 1] = scratch[2].toFloat()
            minX = minOf(minX, pts[i * 2]); maxX = maxOf(maxX, pts[i * 2])
            minZ = minOf(minZ, pts[i * 2 + 1]); maxZ = maxOf(maxZ, pts[i * 2 + 1])
        }
        mapPoints = pts
        mapMinX = minX; mapMaxX = maxX; mapMinZ = minZ; mapMaxZ = maxZ
    }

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

    fun update(kmh: Double, gear: Int, rpm: Double, maxRpm: Double, progress: Double, mph: Boolean,
               warning: String?) {
        this.kmh = kmh
        this.gear = gear
        this.rpm = rpm
        this.maxRpm = maxRpm
        this.progress = progress
        this.mph = mph
        this.warning = warning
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

        // Minimap (top-left): route outline scaled to fit, player dot by progress.
        val mapLeft = w * 0.02f
        val mapTop = h * 0.04f
        val mapW = w * 0.17f
        val mapH = h * 0.26f
        panel.set(mapLeft, mapTop, mapLeft + mapW, mapTop + mapH)
        canvas.drawRoundRect(panel, h * 0.02f, h * 0.02f, scrim)
        val rangeX = (mapMaxX - mapMinX).coerceAtLeast(1f)
        val rangeZ = (mapMaxZ - mapMinZ).coerceAtLeast(1f)
        val sx = mapW * 0.92f / rangeX
        val sz = mapH * 0.92f / rangeZ
        fun mapX(idx: Int): Float = mapLeft + mapW * 0.04f + (mapPoints[idx * 2] - mapMinX) * sx
        fun mapZ(idx: Int): Float = mapTop + mapH * 0.04f + (mapPoints[idx * 2 + 1] - mapMinZ) * sz
        val linePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.argb(200, 176, 189, 192)
            style = Paint.Style.STROKE
            strokeWidth = h * 0.003f
        }
        val path = android.graphics.Path()
        val n = mapPoints.size / 2
        for (i in 0 until n) {
            if (i == 0) path.moveTo(mapX(i), mapZ(i)) else path.lineTo(mapX(i), mapZ(i))
        }
        canvas.drawPath(path, linePaint)
        val pos = (progress.coerceIn(0.0, 1.0) * (n - 1)).toInt()
        canvas.drawCircle(mapX(pos), mapZ(pos), h * 0.012f, accent)

        // Warning line under the progress bar.
        warning?.takeIf { it.isNotEmpty() }?.let {
            redline.textSize = h * 0.038f
            redline.textAlign = Paint.Align.CENTER
            canvas.drawText(it, w * 0.5f, h * 0.105f, redline)
            redline.textAlign = Paint.Align.LEFT
        }

        // Route progress along the top.
        val left = w * 0.08f
        val right = w * 0.92f
        val y = h * 0.035f
        canvas.drawRect(left, y, right, y + h * 0.006f, track)
        canvas.drawCircle(left + (right - left) * progress.coerceIn(0.0, 1.0).toFloat(), y + h * 0.003f,
            h * 0.012f, accent)
    }
}
