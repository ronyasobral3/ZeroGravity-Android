package com.zerogravity.android

import android.content.Context
import android.graphics.Typeface
import android.view.Gravity
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView

class EditorControlsOverlay(
    private val context: Context,
    private val onAdjustScale: (Float) -> Unit,
    private val onToggleSnap: () -> Boolean,
    private val onResetLayout: () -> Unit,
    private val onSaveLayout: () -> Unit
) {
    private lateinit var ctrlNameText: TextView
    private lateinit var scaleText: TextView
    private lateinit var snapBtn: TextView

    private fun tr(pt: String, en: String): String = AppStrings.tr(pt, en)

    fun build(): FrameLayout {
        val ctx = context
        val overlay = FrameLayout(ctx)

        val leftPill = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            background = UiTheme.rounded(ctx, UiTheme.SURFACE_LOW, UiTheme.OUTLINE_VARIANT, 10f, 1f)
            setPadding(UiTheme.dp(ctx, 12f), UiTheme.dp(ctx, 6f), UiTheme.dp(ctx, 8f), UiTheme.dp(ctx, 6f))
            isClickable = true
        }
        val dot = TextView(ctx).apply {
            text = "● "
            textSize = 11f
            setTextColor(UiTheme.PRIMARY)
        }
        ctrlNameText = TextView(ctx).apply {
            text = ControlLayoutManager.controlLabel(ControlLayoutManager.CTRL_STICK)
            textSize = 12.5f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(UiTheme.ON_SURFACE)
        }
        scaleText = TextView(ctx).apply {
            text = "100%"
            textSize = 12.5f
            typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
            setTextColor(UiTheme.SECONDARY)
            setPadding(UiTheme.dp(ctx, 8f), 0, UiTheme.dp(ctx, 10f), 0)
        }
        val minusBtn = UiTheme.makeActionBtn(
            ctx, "−", fillColor = UiTheme.SURFACE_HIGH, textColor = UiTheme.ON_SURFACE,
            strokeColor = UiTheme.OUTLINE_VARIANT, radiusDp = 8f, padHDp = 0f, padVDp = 0f, textSizeSp = 16f
        ) { onAdjustScale(-0.1f) }.apply {
            layoutParams = LinearLayout.LayoutParams(UiTheme.dp(ctx, 36f), UiTheme.dp(ctx, 34f))
        }
        val plusBtn = UiTheme.makeActionBtn(
            ctx, "+", fillColor = UiTheme.SURFACE_HIGH, textColor = UiTheme.ON_SURFACE,
            strokeColor = UiTheme.OUTLINE_VARIANT, radiusDp = 8f, padHDp = 0f, padVDp = 0f, textSizeSp = 16f
        ) { onAdjustScale(0.1f) }.apply {
            layoutParams = LinearLayout.LayoutParams(UiTheme.dp(ctx, 36f), UiTheme.dp(ctx, 34f)).apply {
                leftMargin = UiTheme.dp(ctx, 6f)
            }
        }
        snapBtn = UiTheme.makeActionBtn(
            ctx, "⊞", fillColor = UiTheme.SECONDARY_CONTAINER, textColor = UiTheme.ON_SECONDARY_CONTAINER,
            strokeColor = 0, radiusDp = 8f, padHDp = 0f, padVDp = 0f, textSizeSp = 15f
        ) {
            val enabled = onToggleSnap()
            snapBtn.background = if (enabled) {
                UiTheme.rounded(ctx, UiTheme.SECONDARY_CONTAINER, 0, 8f, 0f)
            } else {
                UiTheme.rounded(ctx, UiTheme.SURFACE_HIGH, UiTheme.OUTLINE_VARIANT, 8f, 1f)
            }
        }.apply {
            layoutParams = LinearLayout.LayoutParams(UiTheme.dp(ctx, 36f), UiTheme.dp(ctx, 34f)).apply {
                leftMargin = UiTheme.dp(ctx, 6f)
            }
        }

        leftPill.addView(dot)
        leftPill.addView(ctrlNameText)
        leftPill.addView(scaleText)
        leftPill.addView(minusBtn)
        leftPill.addView(plusBtn)
        leftPill.addView(snapBtn)

        overlay.addView(
            leftPill,
            FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.WRAP_CONTENT,
                FrameLayout.LayoutParams.WRAP_CONTENT,
                Gravity.TOP or Gravity.START
            ).apply {
                setMargins(UiTheme.dp(ctx, 16f), UiTheme.dp(ctx, 12f), 0, 0)
            }
        )

        val rightPills = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            isClickable = true
        }
        val resetBtn = UiTheme.makeActionBtn(
            ctx, tr("Restaurar", "Reset"),
            fillColor = UiTheme.SURFACE_HIGH, textColor = UiTheme.ON_SURFACE,
            strokeColor = UiTheme.OUTLINE_VARIANT, radiusDp = 8f, padHDp = 14f, padVDp = 9f, textSizeSp = 12.5f
        ) { onResetLayout() }
        val saveBtn = UiTheme.makeActionBtn(
            ctx, tr("✓  Salvar layout", "✓  Save layout"),
            fillColor = UiTheme.PRIMARY, textColor = UiTheme.ON_PRIMARY,
            strokeColor = 0, radiusDp = 8f, padHDp = 16f, padVDp = 9f, textSizeSp = 12.5f
        ) { onSaveLayout() }

        rightPills.addView(resetBtn)
        rightPills.addView(
            saveBtn,
            LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
                leftMargin = UiTheme.dp(ctx, 8f)
            }
        )
        overlay.addView(
            rightPills,
            FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.WRAP_CONTENT,
                FrameLayout.LayoutParams.WRAP_CONTENT,
                Gravity.TOP or Gravity.END
            ).apply {
                setMargins(0, UiTheme.dp(ctx, 12f), UiTheme.dp(ctx, 16f), 0)
            }
        )

        return overlay
    }

    fun updateStatus(label: String, scalePct: Int) {
        if (::ctrlNameText.isInitialized) {
            ctrlNameText.text = label
            scaleText.text = "$scalePct%"
        }
    }
}
