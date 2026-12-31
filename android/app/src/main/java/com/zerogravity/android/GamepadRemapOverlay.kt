package com.zerogravity.android

import android.content.Context
import android.graphics.Typeface
import android.view.Gravity
import android.view.View
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView

class GamepadRemapOverlay(
    private val context: Context,
    private val getBindings: () -> Map<Int, Int>,
    private val onResetDefaults: () -> Unit,
    private val onReloadBindings: () -> Unit
) {
    private data class RemapCardViews(
        val container: LinearLayout,
        val nameLabel: TextView,
        val keyLabel: TextView
    )

    lateinit var rootView: FrameLayout
        private set

    private lateinit var bannerBox: LinearLayout
    private lateinit var statusText: TextView
    private val cards = linkedMapOf<Int, RemapCardViews>()

    var listeningBtnId: Int? = null

    private fun tr(pt: String, en: String): String = AppStrings.tr(pt, en)

    fun build(): FrameLayout {
        val ctx = context
        val backdrop = FrameLayout(ctx).apply {
            setBackgroundColor(UiTheme.SURFACE)
            isClickable = true
            isFocusable = true
        }

        val shell = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
        }

        val header = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setBackgroundColor(UiTheme.SURFACE)
            setPadding(UiTheme.dp(ctx, 20f), UiTheme.dp(ctx, 10f), UiTheme.dp(ctx, 20f), UiTheme.dp(ctx, 10f))
        }
        val title = TextView(ctx).apply {
            text = tr("Remapear controle", "Remap controller")
            textSize = 18f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(UiTheme.ON_SURFACE)
        }
        val resetBtn = UiTheme.makeActionBtn(
            ctx, tr("Padrão", "Defaults"),
            fillColor = UiTheme.ERROR_CONTAINER, textColor = UiTheme.ON_ERROR_CONTAINER,
            strokeColor = 0, radiusDp = 8f, padHDp = 14f, padVDp = 8f, textSizeSp = 12f
        ) {
            listeningBtnId = null
            onResetDefaults()
            onReloadBindings()
            refresh()
            statusText.text = tr("Mapeamento restaurado para o padrão.", "Bindings restored to defaults.")
        }
        val closeBtn = UiTheme.makeActionBtn(
            ctx, tr("Fechar", "Close"),
            fillColor = UiTheme.SURFACE_HIGH, textColor = UiTheme.ON_SURFACE,
            strokeColor = UiTheme.OUTLINE_VARIANT, radiusDp = 8f, padHDp = 16f, padVDp = 8f, textSizeSp = 12f
        ) { close() }

        header.addView(title, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        header.addView(resetBtn)
        header.addView(
            closeBtn,
            LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
                leftMargin = UiTheme.dp(ctx, 8f)
            }
        )
        shell.addView(header)
        shell.addView(UiTheme.divider(ctx))

        val body = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(UiTheme.BG)
            setPadding(UiTheme.dp(ctx, 20f), UiTheme.dp(ctx, 14f), UiTheme.dp(ctx, 20f), UiTheme.dp(ctx, 14f))
        }

        bannerBox = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            background = UiTheme.rounded(ctx, UiTheme.SURFACE_LOW, UiTheme.OUTLINE_VARIANT, 8f, 1f)
            setPadding(UiTheme.dp(ctx, 14f), UiTheme.dp(ctx, 10f), UiTheme.dp(ctx, 14f), UiTheme.dp(ctx, 10f))
            isClickable = true
            setOnClickListener {
                if (listeningBtnId != null) {
                    listeningBtnId = null
                    refresh()
                }
            }
        }
        statusText = TextView(ctx).apply {
            text = tr(
                "Toque em um botão abaixo e pressione a tecla desejada no controle Bluetooth/USB.",
                "Tap a button below and press the desired key on your Bluetooth/USB controller."
            )
            textSize = 12f
            setTextColor(UiTheme.ON_SURFACE_VARIANT)
        }
        bannerBox.addView(statusText)
        body.addView(
            bannerBox,
            LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
                bottomMargin = UiTheme.dp(ctx, 14f)
            }
        )

        val scroll = ScrollView(ctx)
        val grid = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL }
        cards.clear()

        val specs = ControlLayoutManager.GAMEPAD_SPECS
        var idx = 0
        while (idx < specs.size) {
            val row = LinearLayout(ctx).apply {
                orientation = LinearLayout.HORIZONTAL
                setPadding(0, UiTheme.dp(ctx, 4f), 0, UiTheme.dp(ctx, 4f))
            }
            for (col in 0..2) {
                val itemIdx = idx + col
                if (itemIdx < specs.size) {
                    val spec = specs[itemIdx]
                    val cell = LinearLayout(ctx).apply {
                        orientation = LinearLayout.HORIZONTAL
                        gravity = Gravity.CENTER_VERTICAL
                        background = UiTheme.rounded(ctx, UiTheme.SURFACE_LOW, UiTheme.OUTLINE_VARIANT, 8f, 1f)
                        setPadding(UiTheme.dp(ctx, 14f), UiTheme.dp(ctx, 13f), UiTheme.dp(ctx, 14f), UiTheme.dp(ctx, 13f))
                        isClickable = true
                        isFocusable = true
                        setOnClickListener {
                            listeningBtnId = spec.btnId
                            refresh()
                        }
                    }
                    val nameLbl = TextView(ctx).apply {
                        text = ControlLayoutManager.gamepadLabel(spec.btnId)
                        textSize = 13f
                        typeface = Typeface.DEFAULT_BOLD
                        setTextColor(UiTheme.ON_SURFACE)
                        maxLines = 1
                    }
                    val keyLbl = TextView(ctx).apply {
                        text = ""
                        textSize = 12f
                        typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
                        setTextColor(UiTheme.SECONDARY)
                        maxLines = 1
                    }
                    cell.addView(nameLbl, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
                    cell.addView(keyLbl)
                    cards[spec.btnId] = RemapCardViews(cell, nameLbl, keyLbl)
                    row.addView(
                        cell,
                        LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
                            if (col > 0) leftMargin = UiTheme.dp(ctx, 10f)
                        }
                    )
                }
            }
            grid.addView(row)
            idx += 3
        }
        scroll.addView(grid)
        body.addView(scroll, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f))

        shell.addView(body, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f))
        backdrop.addView(
            shell,
            FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT)
        )
        rootView = backdrop
        return backdrop
    }

    fun refresh() {
        val bindings = getBindings()
        for (spec in ControlLayoutManager.GAMEPAD_SPECS) {
            val views = cards[spec.btnId] ?: continue
            val isListening = (listeningBtnId == spec.btnId)
            val keyCode = bindings[spec.btnId] ?: spec.defaultKeyCode
            val keyName = ControlLayoutManager.formatKeyCode(keyCode)
            views.keyLabel.text = if (isListening) tr("PRESSIONE...", "PRESS KEY...") else keyName
            views.keyLabel.setTextColor(if (isListening) UiTheme.ON_PRIMARY else UiTheme.SECONDARY)
            views.container.background = if (isListening) {
                UiTheme.rounded(context, UiTheme.PRIMARY_CONTAINER, UiTheme.PRIMARY, 8f, 1.5f)
            } else {
                UiTheme.rounded(context, UiTheme.SURFACE_LOW, UiTheme.OUTLINE_VARIANT, 8f, 1f)
            }
        }
        val activeSpec = ControlLayoutManager.GAMEPAD_SPECS.find { it.btnId == listeningBtnId }
        if (activeSpec != null) {
            val activeLabel = ControlLayoutManager.gamepadLabel(activeSpec.btnId)
            bannerBox.background = UiTheme.rounded(context, UiTheme.PRIMARY_CONTAINER, UiTheme.PRIMARY, 8f, 1.5f)
            statusText.text = tr(
                "Aguardando botão no controle físico para \"$activeLabel\" (toque aqui para cancelar)...",
                "Waiting for physical controller input for \"$activeLabel\" (tap here to cancel)..."
            )
            statusText.setTextColor(UiTheme.ON_PRIMARY)
        } else {
            bannerBox.background = UiTheme.rounded(context, UiTheme.SURFACE_LOW, UiTheme.OUTLINE_VARIANT, 8f, 1f)
            statusText.text = tr(
                "Toque em um botão abaixo e pressione a tecla desejada no controle Bluetooth/USB.",
                "Tap a button below and press the desired key on your Bluetooth/USB controller."
            )
            statusText.setTextColor(UiTheme.ON_SURFACE_VARIANT)
        }
    }

    fun open() {
        listeningBtnId = null
        onReloadBindings()
        refresh()
        rootView.visibility = View.VISIBLE
    }

    fun close() {
        listeningBtnId = null
        rootView.visibility = View.GONE
    }

    fun showMappedStatus(label: String, keyName: String) {
        statusText.text = tr(
            "✓  \"$label\" mapeado para $keyName",
            "✓  \"$label\" mapped to $keyName"
        )
        statusText.setTextColor(UiTheme.TERTIARY)
    }
}
