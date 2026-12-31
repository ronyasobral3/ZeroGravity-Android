package com.zerogravity.android

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Typeface
import android.view.MotionEvent
import android.view.View
import kotlin.math.hypot

class VirtualStickView(
    context: Context,
    private val isEditing: () -> Boolean,
    private val isSelected: () -> Boolean,
    private val onDrag: (View, MotionEvent) -> Boolean,
    private val onStickMoved: (x: Float, y: Float) -> Unit
) : View(context) {

    private val basePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = 0x99252022.toInt()
        style = Paint.Style.FILL
    }
    private val ringPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = 0xCC8E8286.toInt()
        style = Paint.Style.STROKE
        strokeWidth = 2f * resources.displayMetrics.density
    }
    private val selectedRingPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = UiTheme.SECONDARY
        style = Paint.Style.STROKE
        strokeWidth = 3f * resources.displayMetrics.density
    }
    private val knobPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = 0xDD3D383A.toInt()
        style = Paint.Style.FILL
    }
    private val knobStrokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = 0xCCC9BEC2.toInt()
        style = Paint.Style.STROKE
        strokeWidth = 1.5f * resources.displayMetrics.density
    }

    private var activePointerId = MotionEvent.INVALID_POINTER_ID
    private var stickX = 0f
    private var stickY = 0f

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val cx = width / 2f
        val cy = height / 2f
        val outerR = (minOf(width, height) / 2f) - (6f * resources.displayMetrics.density)
        val knobR = outerR * 0.38f
        val maxMove = outerR - knobR * 0.6f

        canvas.drawCircle(cx, cy, outerR, basePaint)
        val useSelected = isEditing() && isSelected()
        canvas.drawCircle(cx, cy, outerR, if (useSelected) selectedRingPaint else ringPaint)
        val kx = cx + stickX * maxMove
        val ky = cy - stickY * maxMove
        canvas.drawCircle(kx, ky, knobR, knobPaint)
        canvas.drawCircle(kx, ky, knobR, knobStrokePaint)
    }

    private fun updateFromPointer(px: Float, py: Float) {
        val cx = width / 2f
        val cy = height / 2f
        val outerR = (minOf(width, height) / 2f) - (6f * resources.displayMetrics.density)
        val maxMove = outerR * 0.72f
        var dx = (px - cx) / maxMove
        var dy = -(py - cy) / maxMove
        val mag = hypot(dx, dy)
        if (mag > 1f) {
            dx /= mag
            dy /= mag
        }
        stickX = dx
        stickY = dy
        onStickMoved(dx, dy)
        invalidate()
    }

    private fun resetStick() {
        activePointerId = MotionEvent.INVALID_POINTER_ID
        stickX = 0f
        stickY = 0f
        onStickMoved(0f, 0f)
        invalidate()
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        if (isEditing()) {
            return onDrag(this, event)
        }
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                activePointerId = event.getPointerId(0)
                updateFromPointer(event.getX(0), event.getY(0))
                return true
            }
            MotionEvent.ACTION_POINTER_DOWN -> {
                if (activePointerId == MotionEvent.INVALID_POINTER_ID) {
                    val idx = event.actionIndex
                    activePointerId = event.getPointerId(idx)
                    updateFromPointer(event.getX(idx), event.getY(idx))
                }
                return true
            }
            MotionEvent.ACTION_MOVE -> {
                val idx = event.findPointerIndex(activePointerId)
                if (idx >= 0) updateFromPointer(event.getX(idx), event.getY(idx))
                return true
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                resetStick()
                return true
            }
            MotionEvent.ACTION_POINTER_UP -> {
                if (event.getPointerId(event.actionIndex) == activePointerId) resetStick()
                return true
            }
        }
        return super.onTouchEvent(event)
    }
}

class VirtualCStickView(
    context: Context,
    private val isEditing: () -> Boolean,
    private val isSelected: () -> Boolean,
    private val onDrag: (View, MotionEvent) -> Boolean,
    private val onStickMoved: (x: Float, y: Float) -> Unit
) : View(context) {

    private val basePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = 0x99252022.toInt()
        style = Paint.Style.FILL
    }
    private val ringPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = 0xCCEAB308.toInt()
        style = Paint.Style.STROKE
        strokeWidth = 2f * resources.displayMetrics.density
    }
    private val selectedRingPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = UiTheme.SECONDARY
        style = Paint.Style.STROKE
        strokeWidth = 3f * resources.displayMetrics.density
    }
    private val knobPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = 0xDDC89600.toInt()
        style = Paint.Style.FILL
    }
    private val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = 0xFF1A1400.toInt()
        textSize = 13f * resources.displayMetrics.density
        typeface = Typeface.DEFAULT_BOLD
        textAlign = Paint.Align.CENTER
    }

    private var activePointerId = MotionEvent.INVALID_POINTER_ID
    private var stickX = 0f
    private var stickY = 0f

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val cx = width / 2f
        val cy = height / 2f
        val outerR = (minOf(width, height) / 2f) - (5f * resources.displayMetrics.density)
        val knobR = outerR * 0.42f
        val maxMove = outerR - knobR * 0.6f

        canvas.drawCircle(cx, cy, outerR, basePaint)
        val useSelected = isEditing() && isSelected()
        canvas.drawCircle(cx, cy, outerR, if (useSelected) selectedRingPaint else ringPaint)
        val kx = cx + stickX * maxMove
        val ky = cy - stickY * maxMove
        canvas.drawCircle(kx, ky, knobR, knobPaint)
        canvas.drawText("C", kx, ky + (4.5f * resources.displayMetrics.density), textPaint)
    }

    private fun updateFromPointer(px: Float, py: Float) {
        val cx = width / 2f
        val cy = height / 2f
        val outerR = (minOf(width, height) / 2f) - (5f * resources.displayMetrics.density)
        val maxMove = outerR * 0.72f
        var dx = (px - cx) / maxMove
        var dy = -(py - cy) / maxMove
        val mag = hypot(dx, dy)
        if (mag > 1f) {
            dx /= mag
            dy /= mag
        }
        stickX = dx
        stickY = dy
        onStickMoved(dx, dy)
        invalidate()
    }

    private fun resetStick() {
        activePointerId = MotionEvent.INVALID_POINTER_ID
        stickX = 0f
        stickY = 0f
        onStickMoved(0f, 0f)
        invalidate()
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        if (isEditing()) {
            return onDrag(this, event)
        }
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                activePointerId = event.getPointerId(0)
                updateFromPointer(event.getX(0), event.getY(0))
                return true
            }
            MotionEvent.ACTION_POINTER_DOWN -> {
                if (activePointerId == MotionEvent.INVALID_POINTER_ID) {
                    val idx = event.actionIndex
                    activePointerId = event.getPointerId(idx)
                    updateFromPointer(event.getX(idx), event.getY(idx))
                }
                return true
            }
            MotionEvent.ACTION_MOVE -> {
                val idx = event.findPointerIndex(activePointerId)
                if (idx >= 0) updateFromPointer(event.getX(idx), event.getY(idx))
                return true
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                resetStick()
                return true
            }
            MotionEvent.ACTION_POINTER_UP -> {
                if (event.getPointerId(event.actionIndex) == activePointerId) resetStick()
                return true
            }
        }
        return super.onTouchEvent(event)
    }
}

class VirtualDPadView(
    context: Context,
    private val isEditing: () -> Boolean,
    private val isSelected: () -> Boolean,
    private val onDrag: (View, MotionEvent) -> Boolean,
    private val onHaptic: (View) -> Unit,
    private val onDirectionChanged: (up: Boolean, down: Boolean, left: Boolean, right: Boolean) -> Unit
) : View(context) {

    private val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = 0xCC2E292B.toInt()
        style = Paint.Style.FILL
    }
    private val activePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = 0xDD4F46E5.toInt()
        style = Paint.Style.FILL
    }
    private val strokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = UiTheme.OUTLINE
        style = Paint.Style.STROKE
        strokeWidth = 1.5f * resources.displayMetrics.density
    }
    private val selectedStrokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = UiTheme.SECONDARY
        style = Paint.Style.STROKE
        strokeWidth = 2.5f * resources.displayMetrics.density
    }
    private val arrowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = UiTheme.ON_SURFACE
        textSize = 11f * resources.displayMetrics.density
        textAlign = Paint.Align.CENTER
    }

    private var activeMask = 0

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val w = width.toFloat()
        val h = height.toFloat()
        val armW = w / 3f
        val armH = h / 3f
        val r = 7f * resources.displayMetrics.density
        val sp = if (isEditing() && isSelected()) selectedStrokePaint else strokePaint

        canvas.drawRoundRect(armW, 2f, armW * 2f, h - 2f, r, r, fillPaint)
        canvas.drawRoundRect(2f, armH, w - 2f, armH * 2f, r, r, fillPaint)

        if ((activeMask and 1) != 0) canvas.drawRoundRect(armW, 2f, armW * 2f, armH, r, r, activePaint)
        if ((activeMask and 2) != 0) canvas.drawRoundRect(armW, armH * 2f, armW * 2f, h - 2f, r, r, activePaint)
        if ((activeMask and 4) != 0) canvas.drawRoundRect(2f, armH, armW, armH * 2f, r, r, activePaint)
        if ((activeMask and 8) != 0) canvas.drawRoundRect(armW * 2f, armH, w - 2f, armH * 2f, r, r, activePaint)

        canvas.drawRoundRect(armW, 2f, armW * 2f, h - 2f, r, r, sp)
        canvas.drawRoundRect(2f, armH, w - 2f, armH * 2f, r, r, sp)

        val ty = 4f * resources.displayMetrics.density
        canvas.drawText("▲", w / 2f, armH * 0.55f + ty, arrowPaint)
        canvas.drawText("▼", w / 2f, armH * 2.5f + ty, arrowPaint)
        canvas.drawText("◀", armW * 0.5f, h / 2f + ty, arrowPaint)
        canvas.drawText("▶", armW * 2.5f, h / 2f + ty, arrowPaint)
    }

    private fun updateDir(px: Float, py: Float) {
        val dx = (px - width / 2f) / (width / 2f)
        val dy = (py - height / 2f) / (height / 2f)
        var next = 0
        if (hypot(dx, dy) > 0.22f) {
            if (dy < -0.35f) next = next or 1
            if (dy > 0.35f) next = next or 2
            if (dx < -0.35f) next = next or 4
            if (dx > 0.35f) next = next or 8
        }
        if (next != activeMask) {
            if (next != 0) onHaptic(this)
            activeMask = next
            onDirectionChanged(
                (next and 1) != 0,
                (next and 2) != 0,
                (next and 4) != 0,
                (next and 8) != 0
            )
            invalidate()
        }
    }

    private fun clearDir() {
        if (activeMask != 0) {
            activeMask = 0
            onDirectionChanged(false, false, false, false)
            invalidate()
        }
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        if (isEditing()) {
            return onDrag(this, event)
        }
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN, MotionEvent.ACTION_MOVE -> {
                updateDir(event.x, event.y)
                return true
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                clearDir()
                return true
            }
        }
        return super.onTouchEvent(event)
    }
}
