package com.strada.game.ui

import android.content.Context
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Shader
import android.view.View
import com.strada.game.world.Route

/**
 * Route elevation chart (menu.js drawRoute): altitude profile over the
 * full pass with bridge/tunnel bars, kilometre markers, the driven
 * portion highlighted, the journey bookmark diamond and the player ring.
 */
class RouteChartView(context: Context) : View(context) {
    private var playerD = 0.0
    private var bookmarkD = 0
    private var imperial = false

    fun setState(playerD: Double, bookmarkD: Int, imperial: Boolean) {
        this.playerD = playerD
        this.bookmarkD = bookmarkD
        this.imperial = imperial
        invalidate()
    }

    private val gridPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0x21FFFFFF; strokeWidth = 1.5f }
    private val trackPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0x66FFF9E8; strokeWidth = 5f; style = Paint.Style.STROKE }
    private val donePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFFFFB512.toInt(); strokeWidth = 5f; style = Paint.Style.STROKE }
    private val bridgePaint = Paint().apply { color = 0xAD84D5EA.toInt() }
    private val tunnelPaint = Paint().apply { color = 0x7ADADFAD.toInt() }
    private val labelPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = 0xFFEEEEEE.toInt(); textSize = 34f; textAlign = Paint.Align.CENTER
    }
    private val ringPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = 0xFFFFD854.toInt(); strokeWidth = 4f; style = Paint.Style.STROKE
    }
    private val dotPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFFFFB512.toInt() }
    private val markPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = 0xFF81F3E7.toInt(); strokeWidth = 4f; style = Paint.Style.STROKE
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val w = width.toFloat()
        val h = height.toFloat()
        if (w <= 0f || h <= 0f) return
        val sx = (w - 46f) / Route.LENGTH.toFloat()
        fun xAt(d: Double) = 23f + d.toFloat() * sx
        fun yAt(d: Double) = h * 0.696f - (Route.altitude(d) * 0.343 * (h / 224f)).toFloat()

        for (i in 0..4) {
            val y = h * (26f + 40f * i) / 224f
            canvas.drawLine(0f, y, w, y, gridPaint)
        }
        // Elevation fill under the profile.
        val fill = Path()
        fill.moveTo(23f, h * 0.8125f)
        for (i in 0..480) {
            val d = i * 50.0
            fill.lineTo(xAt(d), yAt(d))
        }
        fill.lineTo(w - 23f, h * 0.8125f)
        fill.close()
        val grad = LinearGradient(0f, h * 0.14f, 0f, h, 0x56FFB512.toInt(), 0x02FFB512.toInt(), Shader.TileMode.CLAMP)
        val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { shader = grad }
        canvas.drawPath(fill, fillPaint)

        val barY = h * 171f / 224f
        val barH = h * 6f / 224f
        for ((a, b) in Route.BRIDGES) canvas.drawRect(xAt(a), barY, xAt(b), barY + barH, bridgePaint)
        for ((a, b) in Route.TUNNELS) canvas.drawRect(xAt(a), barY, xAt(b), barY + barH, tunnelPaint)

        val profile = Path()
        for (i in 0..480) {
            val d = i * 50.0
            if (i == 0) profile.moveTo(xAt(d), yAt(d)) else profile.lineTo(xAt(d), yAt(d))
        }
        canvas.drawPath(profile, trackPaint)
        val done = Path()
        val p = Math.round(480 * playerD / Route.LENGTH).toInt().coerceIn(0, 480)
        for (i in 0..p) {
            val d = i * 50.0
            if (i == 0) done.moveTo(xAt(d), yAt(d)) else done.lineTo(xAt(d), yAt(d))
        }
        if (p > 0) canvas.drawPath(done, donePaint)

        for (j in 0..6) {
            val d = j * 4000.0
            val x = xAt(d)
            val passed = d <= playerD
            labelPaint.color = if (passed) 0xFFFFB512.toInt() else 0xFFEEEEEE.toInt()
            canvas.drawCircle(x, yAt(d), 12f, if (passed) dotPaint else labelPaint)
            val label = if (imperial) {
                val miles = 4.0 * j * 0.621371
                if (j == 0) "0" else String.format("%.1f", miles)
            } else {
                (4 * j).toString()
            }
            canvas.drawText(label, x, h * 214f / 224f, labelPaint)
        }

        if (bookmarkD > 0) {
            val bx = xAt(bookmarkD.toDouble())
            val by = yAt(bookmarkD.toDouble())
            val diamond = Path()
            diamond.moveTo(bx, by - 20f)
            diamond.lineTo(bx + 19f, by)
            diamond.lineTo(bx, by + 19f)
            diamond.lineTo(bx - 19f, by)
            diamond.close()
            canvas.drawPath(diamond, markPaint)
        }

        val px = xAt(playerD)
        val py = yAt(playerD)
        canvas.drawCircle(px, py, 19f, ringPaint)
        canvas.drawCircle(px, py, 9f, dotPaint)
    }
}
