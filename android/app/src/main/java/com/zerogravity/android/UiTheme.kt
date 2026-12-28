package com.zerogravity.android

import android.content.Context
import android.graphics.Canvas
import android.graphics.DashPathEffect
import android.graphics.Paint
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.view.Gravity
import android.view.View
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView

/**
 * ZeroGravity Android Design System — Electric Indigo & Carbon + Crisp Hardware.
 * Tokens mirror zerogravity_android_design_system.md.
 */
object UiTheme {
    // Palette tokens
    const val PRIMARY = 0xFF4F46E5.toInt()
    const val ON_PRIMARY = 0xFFFFFFFF.toInt()
    const val PRIMARY_CONTAINER = 0xFF4338CA.toInt()
    const val ON_PRIMARY_CONTAINER = 0xFFFFFFFF.toInt()

    const val SECONDARY = 0xFF7BD0FF.toInt()
    const val ON_SECONDARY = 0xFF00354A.toInt()
    const val SECONDARY_CONTAINER = 0xFF00668A.toInt()
    const val ON_SECONDARY_CONTAINER = 0xFFFFFFFF.toInt()

    const val TERTIARY = 0xFF64DCA0.toInt()
    const val ON_TERTIARY = 0xFF003822.toInt()
    const val TERTIARY_CONTAINER = 0xFF006C45.toInt()
    const val ON_TERTIARY_CONTAINER = 0xFFFFFFFF.toInt()

    const val ERROR = 0xFFFFB4AB.toInt()
    const val ERROR_CONTAINER = 0xFF93000A.toInt()
    const val ON_ERROR_CONTAINER = 0xFFFFDAD6.toInt()

    const val BG = 0xFF141012.toInt()
    const val SURFACE = 0xFF161214.toInt()
    const val SURFACE_LOWEST = 0xFF110D0F.toInt()
    const val SURFACE_LOW = 0xFF1F1A1C.toInt()
    const val SURFACE_CONTAINER = 0xFF252022.toInt()
    const val SURFACE_HIGH = 0xFF2E292B.toInt()
    const val SURFACE_HIGHEST = 0xFF393336.toInt()
    const val SURFACE_BRIGHT = 0xFF3D383A.toInt()

    const val ON_SURFACE = 0xFFEAE0E3.toInt()
    const val ON_SURFACE_VARIANT = 0xFFC9BEC2.toInt()
    const val OUTLINE = 0xFF8E8286.toInt()
    const val OUTLINE_VARIANT = 0xFF453B3E.toInt()

    const val BACKDROP = 0xD90E0A0C.toInt()

    fun dp(ctx: Context, value: Float): Int =
        (value * ctx.resources.displayMetrics.density).toInt()

    fun dpF(ctx: Context, value: Float): Float =
        value * ctx.resources.displayMetrics.density

    fun rounded(
        ctx: Context,
        fillColor: Int,
        strokeColor: Int = 0,
        radiusDp: Float = 8f,
        strokeDp: Float = 1f,
        dashed: Boolean = false
    ): GradientDrawable {
        val d = ctx.resources.displayMetrics.density
        return GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = radiusDp * d
            setColor(fillColor)
            if (strokeColor != 0 && strokeDp > 0f) {
                if (dashed) {
                    setStroke((strokeDp * d).toInt().coerceAtLeast(1), strokeColor, 6f * d, 4f * d)
                } else {
                    setStroke((strokeDp * d).toInt().coerceAtLeast(1), strokeColor)
                }
            }
        }
    }

    fun circle(
        ctx: Context,
        fillColor: Int,
        strokeColor: Int = 0,
        strokeDp: Float = 1.5f
    ): GradientDrawable {
        val d = ctx.resources.displayMetrics.density
        return GradientDrawable().apply {
            shape = GradientDrawable.OVAL
            setColor(fillColor)
            if (strokeColor != 0 && strokeDp > 0f) {
                setStroke((strokeDp * d).toInt().coerceAtLeast(1), strokeColor)
            }
        }
    }

    fun divider(ctx: Context): View = View(ctx).apply {
        setBackgroundColor(OUTLINE_VARIANT)
        layoutParams = LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT,
            dp(ctx, 1f).coerceAtLeast(1)
        )
    }

    fun makeActionBtn(
        ctx: Context,
        label: String,
        fillColor: Int = SURFACE_HIGH,
        textColor: Int = ON_SURFACE,
        strokeColor: Int = OUTLINE_VARIANT,
        radiusDp: Float = 8f,
        padHDp: Float = 14f,
        padVDp: Float = 10f,
        textSizeSp: Float = 13f,
        bold: Boolean = true,
        mono: Boolean = false,
        onClick: (() -> Unit)? = null
    ): TextView {
        return TextView(ctx).apply {
            text = label
            textSize = textSizeSp
            gravity = Gravity.CENTER
            setTextColor(textColor)
            typeface = when {
                mono && bold -> Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
                mono -> Typeface.MONOSPACE
                bold -> Typeface.DEFAULT_BOLD
                else -> Typeface.DEFAULT
            }
            background = rounded(ctx, fillColor, strokeColor, radiusDp, if (strokeColor != 0) 1f else 0f)
            setPadding(dp(ctx, padHDp), dp(ctx, padVDp), dp(ctx, padHDp), dp(ctx, padVDp))
            isClickable = true
            isFocusable = true
            if (onClick != null) setOnClickListener { onClick() }
        }
    }

    fun makeSwitch(
        ctx: Context,
        initialChecked: Boolean,
        onToggle: (Boolean) -> Unit
    ): FrameLayout {
        var checked = initialChecked
        val trackW = dp(ctx, 52f)
        val trackH = dp(ctx, 30f)
        val thumbSize = dp(ctx, 22f)
        val inset = dp(ctx, 4f)

        val track = FrameLayout(ctx).apply {
            layoutParams = LinearLayout.LayoutParams(trackW, trackH)
            isClickable = true
            isFocusable = true
        }
        val thumb = View(ctx)
        val thumbLp = FrameLayout.LayoutParams(thumbSize, thumbSize, Gravity.CENTER_VERTICAL)
        track.addView(thumb, thumbLp)

        fun render() {
            if (checked) {
                track.background = rounded(ctx, PRIMARY, 0, 999f, 0f)
                thumb.background = circle(ctx, ON_PRIMARY, 0, 0f)
                thumbLp.gravity = Gravity.CENTER_VERTICAL or Gravity.END
                thumbLp.setMargins(0, 0, inset, 0)
            } else {
                track.background = rounded(ctx, SURFACE_HIGHEST, OUTLINE_VARIANT, 999f, 1f)
                thumb.background = circle(ctx, OUTLINE, 0, 0f)
                thumbLp.gravity = Gravity.CENTER_VERTICAL or Gravity.START
                thumbLp.setMargins(inset, 0, 0, 0)
            }
            thumb.layoutParams = thumbLp
        }

        render()
        track.setOnClickListener {
            checked = !checked
            render()
            onToggle(checked)
        }
        return track
    }

    fun <T> makeSegmented(
        ctx: Context,
        options: List<Pair<String, T>>,
        getSelected: () -> T,
        mono: Boolean = false,
        onSelect: (T) -> Unit
    ): LinearLayout {
        val track = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            background = rounded(ctx, SURFACE_LOWEST, OUTLINE_VARIANT, 8f, 1f)
            val p = dp(ctx, 3f)
            setPadding(p, p, p, p)
        }
        val items = mutableListOf<Pair<TextView, T>>()

        fun refresh() {
            val cur = getSelected()
            for ((tv, value) in items) {
                val active = (value == cur)
                if (active) {
                    tv.background = rounded(ctx, PRIMARY, 0, 6f, 0f)
                    tv.setTextColor(ON_PRIMARY)
                    tv.typeface = if (mono) Typeface.create(Typeface.MONOSPACE, Typeface.BOLD) else Typeface.DEFAULT_BOLD
                } else {
                    tv.background = null
                    tv.setTextColor(ON_SURFACE_VARIANT)
                    tv.typeface = if (mono) Typeface.MONOSPACE else Typeface.DEFAULT
                }
            }
        }

        for ((idx, pair) in options.withIndex()) {
            val (label, value) = pair
            val tv = TextView(ctx).apply {
                text = label
                textSize = 12f
                gravity = Gravity.CENTER
                setPadding(dp(ctx, 10f), dp(ctx, 9f), dp(ctx, 10f), dp(ctx, 9f))
                isClickable = true
                isFocusable = true
                setOnClickListener {
                    onSelect(value)
                    refresh()
                }
            }
            val lp = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
                if (idx > 0) leftMargin = dp(ctx, 3f)
            }
            track.addView(tv, lp)
            items.add(tv to value)
        }
        refresh()
        return track
    }

    fun makeStepper(
        ctx: Context,
        getValueText: () -> String,
        onMinus: () -> Unit,
        onPlus: () -> Unit
    ): LinearLayout {
        val row = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        val valueTv = TextView(ctx).apply {
            text = getValueText()
            textSize = 13f
            gravity = Gravity.CENTER
            typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
            setTextColor(SECONDARY)
            background = rounded(ctx, SURFACE_LOWEST, OUTLINE_VARIANT, 8f, 1f)
            setPadding(dp(ctx, 12f), dp(ctx, 9f), dp(ctx, 12f), dp(ctx, 9f))
            minWidth = dp(ctx, 64f)
        }
        val minusBtn = makeActionBtn(
            ctx, "−",
            fillColor = SURFACE_HIGH, textColor = ON_SURFACE, strokeColor = OUTLINE_VARIANT,
            radiusDp = 8f, padHDp = 0f, padVDp = 0f, textSizeSp = 17f
        ).apply {
            layoutParams = LinearLayout.LayoutParams(dp(ctx, 40f), dp(ctx, 40f))
            setOnClickListener {
                onMinus()
                valueTv.text = getValueText()
            }
        }
        val plusBtn = makeActionBtn(
            ctx, "+",
            fillColor = SURFACE_HIGH, textColor = ON_SURFACE, strokeColor = OUTLINE_VARIANT,
            radiusDp = 8f, padHDp = 0f, padVDp = 0f, textSizeSp = 17f
        ).apply {
            layoutParams = LinearLayout.LayoutParams(dp(ctx, 40f), dp(ctx, 40f)).apply {
                leftMargin = dp(ctx, 6f)
            }
            setOnClickListener {
                onPlus()
                valueTv.text = getValueText()
            }
        }
        val valLp = LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.WRAP_CONTENT,
            dp(ctx, 40f)
        ).apply { leftMargin = dp(ctx, 6f) }

        row.addView(minusBtn)
        row.addView(valueTv, valLp)
        row.addView(plusBtn)
        return row
    }
}

/**
 * Alignment grid + 16:9 safe-viewport guide drawn behind controls in the Visual Layout Editor.
 */
class EditorGridView(context: Context) : View(context) {
    var drawSolidBackdrop: Boolean = true
    var showGrid: Boolean = true

    private val gridPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = 0x1FFFFFFF
        strokeWidth = 1f * context.resources.displayMetrics.density
    }
    private val guideBorderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = 0x558E8286
        style = Paint.Style.STROKE
        strokeWidth = 1.5f * context.resources.displayMetrics.density
        pathEffect = DashPathEffect(
            floatArrayOf(
                6f * context.resources.displayMetrics.density,
                5f * context.resources.displayMetrics.density
            ),
            0f
        )
    }
    private val guideFillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = 0x33110D0F
        style = Paint.Style.FILL
    }
    private val labelPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = 0xAA8E8286.toInt()
        textSize = 12f * context.resources.displayMetrics.density
        textAlign = Paint.Align.CENTER
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        if (drawSolidBackdrop) {
            canvas.drawColor(UiTheme.BG)
        } else {
            canvas.drawColor(0x66110D0F)
        }
        if (showGrid) {
            val step = 24f * resources.displayMetrics.density
            var x = 0f
            while (x < width) {
                canvas.drawLine(x, 0f, x, height.toFloat(), gridPaint)
                x += step
            }
            var y = 0f
            while (y < height) {
                canvas.drawLine(0f, y, width.toFloat(), y, gridPaint)
                y += step
            }
        }
        // Subtle 16:9 center safe guide
        val gw = width * 0.34f
        val gh = gw * (9f / 16f)
        val cx = width / 2f
        val cy = height * 0.46f
        val r = 10f * resources.displayMetrics.density
        canvas.drawRoundRect(cx - gw / 2f, cy - gh / 2f, cx + gw / 2f, cy + gh / 2f, r, r, guideFillPaint)
        canvas.drawRoundRect(cx - gw / 2f, cy - gh / 2f, cx + gw / 2f, cy + gh / 2f, r, r, guideBorderPaint)
        canvas.drawText(AppStrings.tr("Área útil (16:9)", "Safe area (16:9)"), cx, cy + 4f * resources.displayMetrics.density, labelPaint)
    }
}
