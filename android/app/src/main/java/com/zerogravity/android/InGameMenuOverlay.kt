package com.zerogravity.android

import android.content.Context
import android.graphics.Typeface
import android.text.TextUtils
import android.view.Gravity
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView

class InGameMenuOverlay(
    private val context: Context,
    private val onResume: () -> Unit,
    private val onExitToLauncher: (openSettings: Boolean) -> Unit,
    private val onOpenStateSlots: (saveMode: Boolean) -> Unit,
    private val onToggleFastForward: () -> Unit,
    private val onResetClicked: () -> Unit,
    private val onToggleTouch: () -> Unit,
    private val onEditControls: () -> Unit
) {
    private lateinit var statusText: TextView
    private lateinit var toggleTouchLabel: TextView
    private lateinit var fastForwardBtn: TextView
    private lateinit var resetBtn: TextView

    private fun tr(pt: String, en: String): String = AppStrings.tr(pt, en)

    fun build(): FrameLayout {
        val ctx = context
        val backdrop = FrameLayout(ctx).apply {
            setBackgroundColor(UiTheme.BACKDROP)
            isClickable = true
            isFocusable = true
            setOnClickListener { onResume() }
        }

        val card = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            background = UiTheme.rounded(ctx, UiTheme.SURFACE_LOW, UiTheme.OUTLINE_VARIANT, 14f, 1f)
            setPadding(UiTheme.dp(ctx, 20f), UiTheme.dp(ctx, 16f), UiTheme.dp(ctx, 20f), UiTheme.dp(ctx, 18f))
            isClickable = true
        }

        val header = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, 0, 0, UiTheme.dp(ctx, 12f))
        }
        val title = TextView(ctx).apply {
            text = tr("Menu rápido", "Quick menu")
            textSize = 18f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(UiTheme.ON_SURFACE)
        }
        statusText = TextView(ctx).apply {
            text = tr("● Jogo pausado", "● Game paused")
            textSize = 12f
            typeface = Typeface.MONOSPACE
            setTextColor(UiTheme.SECONDARY)
            setPadding(UiTheme.dp(ctx, 12f), 0, 0, 0)
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
        }
        val hdrLeft = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        hdrLeft.addView(title)
        hdrLeft.addView(statusText)

        val exitLauncherBtn = UiTheme.makeActionBtn(
            ctx, tr("Voltar ao Launcher", "Back to Launcher"),
            fillColor = UiTheme.ERROR_CONTAINER, textColor = UiTheme.ON_ERROR_CONTAINER,
            strokeColor = 0, radiusDp = 8f, padHDp = 14f, padVDp = 9f, textSizeSp = 12f
        ) { onExitToLauncher(false) }

        header.addView(hdrLeft, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        header.addView(exitLauncherBtn)
        card.addView(header)
        card.addView(UiTheme.divider(ctx))

        val body = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(0, UiTheme.dp(ctx, 14f), 0, 0)
        }

        val leftCol = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
        }
        val continueCard = UiTheme.makeActionBtn(
            ctx, tr("▶   Continuar jogo", "▶   Resume game"),
            fillColor = UiTheme.TERTIARY_CONTAINER, textColor = UiTheme.ON_TERTIARY_CONTAINER,
            strokeColor = 0, radiusDp = 10f, padHDp = 16f, padVDp = 20f, textSizeSp = 15.5f
        ) { onResume() }
        leftCol.addView(
            continueCard,
            LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, UiTheme.dp(ctx, 88f))
        )

        val statesCaption = TextView(ctx).apply {
            text = tr("Estados salvos", "Save states")
            textSize = 11.5f
            setTextColor(UiTheme.ON_SURFACE_VARIANT)
            setPadding(0, UiTheme.dp(ctx, 10f), 0, UiTheme.dp(ctx, 6f))
        }
        leftCol.addView(statesCaption)

        val stateBtnsRow = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
        }
        val saveBtn = UiTheme.makeActionBtn(
            ctx, tr("Salvar estado", "Save state"),
            fillColor = UiTheme.SECONDARY_CONTAINER, textColor = UiTheme.ON_SECONDARY_CONTAINER,
            strokeColor = 0, radiusDp = 8f, padHDp = 10f, padVDp = 10f, textSizeSp = 12.5f
        ) { onOpenStateSlots(true) }
        val loadBtn = UiTheme.makeActionBtn(
            ctx, tr("Carregar", "Load"),
            fillColor = UiTheme.SURFACE_HIGH, textColor = UiTheme.ON_SURFACE,
            strokeColor = UiTheme.OUTLINE_VARIANT, radiusDp = 8f, padHDp = 10f, padVDp = 10f, textSizeSp = 12.5f
        ) { onOpenStateSlots(false) }
        stateBtnsRow.addView(saveBtn, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        stateBtnsRow.addView(
            loadBtn,
            LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
                leftMargin = UiTheme.dp(ctx, 8f)
            }
        )
        leftCol.addView(stateBtnsRow)

        val emuRow = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
        }
        fastForwardBtn = UiTheme.makeActionBtn(
            ctx, tr("»  Avanço 2x", "»  Fast 2x"),
            fillColor = UiTheme.SURFACE_HIGH, textColor = UiTheme.ON_SURFACE,
            strokeColor = UiTheme.OUTLINE_VARIANT, radiusDp = 8f, padHDp = 8f, padVDp = 9f, textSizeSp = 12f
        ) { onToggleFastForward() }
        resetBtn = UiTheme.makeActionBtn(
            ctx, tr("↻ Reiniciar", "↻ Reset"),
            fillColor = UiTheme.SURFACE_HIGH, textColor = UiTheme.ON_SURFACE,
            strokeColor = UiTheme.OUTLINE_VARIANT, radiusDp = 8f, padHDp = 8f, padVDp = 9f, textSizeSp = 12f
        ) { onResetClicked() }
        emuRow.addView(fastForwardBtn, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        emuRow.addView(
            resetBtn,
            LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
                leftMargin = UiTheme.dp(ctx, 8f)
            }
        )
        leftCol.addView(
            emuRow,
            LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
                topMargin = UiTheme.dp(ctx, 8f)
            }
        )

        val rightCol = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
        }
        rightCol.addView(TextView(ctx).apply {
            text = tr("Ajustes rápidos", "Quick settings")
            textSize = 11.5f
            setTextColor(UiTheme.ON_SURFACE_VARIANT)
            setPadding(0, 0, 0, UiTheme.dp(ctx, 8f))
        })

        fun makeQuickListItem(initialLabel: String, onClick: () -> Unit): Pair<LinearLayout, TextView> {
            val row = LinearLayout(ctx).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                background = UiTheme.rounded(ctx, UiTheme.SURFACE_CONTAINER, UiTheme.OUTLINE_VARIANT, 10f, 1f)
                setPadding(UiTheme.dp(ctx, 14f), UiTheme.dp(ctx, 14f), UiTheme.dp(ctx, 14f), UiTheme.dp(ctx, 14f))
                isClickable = true
                isFocusable = true
                setOnClickListener { onClick() }
            }
            val labelTv = TextView(ctx).apply {
                text = initialLabel
                textSize = 13.5f
                typeface = Typeface.DEFAULT_BOLD
                setTextColor(UiTheme.ON_SURFACE)
            }
            val chevron = TextView(ctx).apply {
                text = "›"
                textSize = 18f
                setTextColor(UiTheme.OUTLINE)
            }
            row.addView(labelTv, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
            row.addView(chevron)
            return row to labelTv
        }

        val (toggleRow, toggleTv) = makeQuickListItem(tr("Ocultar controles", "Hide controls")) {
            onToggleTouch()
        }
        toggleTouchLabel = toggleTv
        val (editRow, _) = makeQuickListItem(tr("Editar botões", "Edit buttons")) {
            onEditControls()
        }
        val (cfgRow, _) = makeQuickListItem(tr("Configurações", "Settings")) {
            onExitToLauncher(true)
        }

        rightCol.addView(toggleRow)
        rightCol.addView(
            editRow,
            LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
                topMargin = UiTheme.dp(ctx, 8f)
            }
        )
        rightCol.addView(
            cfgRow,
            LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
                topMargin = UiTheme.dp(ctx, 8f)
            }
        )

        body.addView(leftCol, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 0.92f))
        body.addView(
            rightCol,
            LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1.08f).apply {
                leftMargin = UiTheme.dp(ctx, 14f)
            }
        )
        card.addView(body)

        backdrop.addView(
            card,
            FrameLayout.LayoutParams(UiTheme.dp(ctx, 620f), FrameLayout.LayoutParams.WRAP_CONTENT, Gravity.CENTER)
        )
        return backdrop
    }

    fun setStatusText(text: String) {
        if (::statusText.isInitialized) {
            statusText.text = text
        }
    }

    fun refresh(
        touchVisible: Boolean,
        gameName: String,
        fastForwardEnabled: Boolean,
        pendingResetConfirm: Boolean
    ) {
        if (!::toggleTouchLabel.isInitialized) return
        toggleTouchLabel.text = if (touchVisible) {
            tr("Ocultar controles", "Hide controls")
        } else {
            tr("Mostrar controles", "Show controls")
        }
        val pausedTxt = tr("● Jogo pausado", "● Game paused")
        statusText.text = if (gameName.isNotEmpty()) "$pausedTxt • $gameName" else pausedTxt
        if (::fastForwardBtn.isInitialized) {
            fastForwardBtn.text = if (fastForwardEnabled) {
                tr("»  Avanço 2x: ON", "»  Fast 2x: ON")
            } else {
                tr("»  Avanço 2x", "»  Fast 2x")
            }
            fastForwardBtn.background = if (fastForwardEnabled) {
                UiTheme.rounded(context, UiTheme.PRIMARY, 0, 8f, 0f)
            } else {
                UiTheme.rounded(context, UiTheme.SURFACE_HIGH, UiTheme.OUTLINE_VARIANT, 8f, 1f)
            }
            fastForwardBtn.setTextColor(if (fastForwardEnabled) UiTheme.ON_PRIMARY else UiTheme.ON_SURFACE)
        }
        if (::resetBtn.isInitialized) {
            resetBtn.text = if (pendingResetConfirm) {
                tr("Confirmar reset?", "Confirm reset?")
            } else {
                tr("↻ Reiniciar", "↻ Reset")
            }
            resetBtn.background = if (pendingResetConfirm) {
                UiTheme.rounded(context, UiTheme.ERROR_CONTAINER, UiTheme.ERROR, 8f, 1.2f)
            } else {
                UiTheme.rounded(context, UiTheme.SURFACE_HIGH, UiTheme.OUTLINE_VARIANT, 8f, 1f)
            }
            resetBtn.setTextColor(if (pendingResetConfirm) UiTheme.ON_ERROR_CONTAINER else UiTheme.ON_SURFACE)
        }
    }
}
