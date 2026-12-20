package com.strada.game.ui

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.view.MotionEvent
import android.view.View
import com.strada.game.input.InputManager
import kotlin.math.abs

/**
 * Multi-touch driving controls: a steering slider on one side and
 * accelerator, brake and handbrake pads on the other. Each finger is
 * assigned to the control it first touched, so pedals and steering work
 * simultaneously. The pedal side can be swapped for left-handed driving.
 */
class TouchControls(context: Context, private val input: InputManager) : View(context) {
    var leftPedals = false
    var steeringTravel = 0.18f

    private var steerId = -1
    private var steerOrigin = 0f
    private var throttleId = -1
    private var brakeId = -1
    private var handId = -1
    private var lookLeftId = -1
    private var lookRightId = -1
    private var rearId = -1
    private var cruiseId = -1
    private var turn = 0f

    private val gasPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.argb(150, 46, 92, 74) }
    private val brakePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.argb(150, 112, 46, 42) }
    private val handPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.argb(130, 112, 92, 46) }
    private val steerPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.argb(160, 216, 178, 106)
        style = Paint.Style.STROKE
        strokeWidth = 6f
    }
    private val labelPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.argb(220, 244, 244, 237)
        textAlign = Paint.Align.CENTER
        textSize = 36f
    }
    private val smallPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.argb(220, 244, 244, 237)
        textAlign = Paint.Align.CENTER
    }
    private val lookPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.argb(140, 70, 90, 120) }
    private val gas = RectF()
    private val brake = RectF()
    private val hand = RectF()
    private val lookL = RectF()
    private val lookR = RectF()
    private val rearB = RectF()
    private val cruiseB = RectF()
    private val cruiseOnPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.argb(170, 50, 130, 90) }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        val pad = h * 0.06f
        val size = h * 0.24f
        val bottom = h - pad
        gas.set(w - pad - size, bottom - size, w - pad, bottom)
        brake.set(gas.left - size * 1.15f, bottom - size, gas.left - size * 0.15f, bottom)
        hand.set(w - pad - size * 0.9f, pad, w - pad, pad + size * 0.55f)
        val lb = h * 0.11f
        lookL.set(pad, pad, pad + lb, pad + lb * 0.8f)
        lookR.set(pad + lb * 1.15f, pad, pad + lb * 2.15f, pad + lb * 0.8f)
        rearB.set(pad, pad + lb * 0.95f, pad + lb * 2.15f, pad + lb * 1.7f)
        cruiseB.set(pad, pad + lb * 1.85f, pad + lb * 2.15f, pad + lb * 2.6f)
        smallPaint.textSize = h * 0.05f
    }

    override fun onTouchEvent(e: MotionEvent): Boolean {
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN, MotionEvent.ACTION_POINTER_DOWN -> {
                val idx = e.actionIndex
                assign(e.getPointerId(idx), e.getX(idx), e.getY(idx))
            }
            MotionEvent.ACTION_MOVE -> {
                for (i in 0 until e.pointerCount) {
                    val id = e.getPointerId(i)
                    val x = e.getX(i)
                    if (id == steerId) {
                        turn = ((x - steerOrigin) / (width * steeringTravel)).coerceIn(-1f, 1f)
                    }
                }
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_POINTER_UP -> release(e.getPointerId(e.actionIndex))
            MotionEvent.ACTION_CANCEL -> clear()
        }
        push()
        invalidate()
        return true
    }

    private fun assign(id: Int, x: Float, y: Float) {
        if (lookL.contains(x, y)) { lookLeftId = id; return }
        if (lookR.contains(x, y)) { lookRightId = id; return }
        if (rearB.contains(x, y)) { rearId = id; return }
        if (cruiseB.contains(x, y)) { cruiseId = id; input.pressCruise(); return }
        val xx = if (leftPedals) width - x else x
        when {
            y > height * 0.45f && xx > width * 0.55f -> {
                if (gas.contains(xx, y)) throttleId = id
                else brakeId = id
            }
            y < height * 0.30f && xx > width * 0.6f -> handId = id
            else -> {
                steerId = id
                steerOrigin = x
                turn = 0f
            }
        }
    }

    private fun release(id: Int) {
        if (id == steerId) { steerId = -1; turn = 0f }
        if (id == throttleId) throttleId = -1
        if (id == brakeId) brakeId = -1
        if (id == handId) handId = -1
        if (id == lookLeftId) lookLeftId = -1
        if (id == lookRightId) lookRightId = -1
        if (id == rearId) rearId = -1
        if (id == cruiseId) cruiseId = -1
    }

    private fun clear() {
        steerId = -1
        throttleId = -1
        brakeId = -1
        handId = -1
        lookLeftId = -1
        lookRightId = -1
        rearId = -1
        cruiseId = -1
        turn = 0f
        input.clear()
    }

    private fun push() {
        input.setTouch(
            if (throttleId >= 0) 1.0 else 0.0,
            if (brakeId >= 0) 1.0 else 0.0,
            turn.toDouble(),
            if (handId >= 0) 1.0 else 0.0
        )
        val look = (if (lookRightId >= 0) 1.0 else 0.0) - (if (lookLeftId >= 0) 1.0 else 0.0)
        input.setLook(look, rearId >= 0)
    }

    fun releaseAll() = clear()

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        canvas.drawRoundRect(gas, 24f, 24f, gasPaint)
        canvas.drawRoundRect(brake, 24f, 24f, brakePaint)
        canvas.drawRoundRect(hand, 18f, 18f, handPaint)
        canvas.drawText("GAS", gas.centerX(), gas.centerY() + 12f, labelPaint)
        canvas.drawText("BRAKE", brake.centerX(), brake.centerY() + 12f, labelPaint)
        canvas.drawText("HB", hand.centerX(), hand.centerY() + 12f, labelPaint)
        canvas.drawRoundRect(lookL, 16f, 16f, lookPaint)
        canvas.drawRoundRect(lookR, 16f, 16f, lookPaint)
        canvas.drawRoundRect(rearB, 16f, 16f, lookPaint)
        canvas.drawText("<", lookL.centerX(), lookL.centerY() + smallPaint.textSize * 0.35f, smallPaint)
        canvas.drawText(">", lookR.centerX(), lookR.centerY() + smallPaint.textSize * 0.35f, smallPaint)
        canvas.drawText("REAR", rearB.centerX(), rearB.centerY() + smallPaint.textSize * 0.35f, smallPaint)
        canvas.drawRoundRect(cruiseB, 16f, 16f, if (input.cruiseActive()) cruiseOnPaint else lookPaint)
        canvas.drawText("CRUISE", cruiseB.centerX(), cruiseB.centerY() + smallPaint.textSize * 0.35f, smallPaint)

        // Steering arc: centre follows the finger origin, tilt follows turn.
        val cx = width * (if (leftPedals) 0.78f else 0.22f)
        val cy = height * 0.82f
        val radius = height * 0.16f
        val tilt = turn * 0.6f
        canvas.drawArc(cx - radius, cy - radius, cx + radius, cy + radius,
            (200f + tilt * 57.3f), 140f, false, steerPaint)
        if (abs(turn) > 0.01f) {
            canvas.drawCircle(cx + turn * radius, cy - radius * 0.35f, 10f, steerPaint)
        }
    }
}
