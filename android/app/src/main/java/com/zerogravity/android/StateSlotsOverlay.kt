package com.zerogravity.android

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Typeface
import android.view.Gravity
import android.view.View
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class StateSlotsOverlay(
    private val context: Context,
    private val autoSaveSlot: Int,
    private val hasSaveState: (Int) -> Boolean,
    private val saveState: (Int) -> Boolean,
    private val loadState: (Int) -> Boolean,
    private val getThumbFile: (Int) -> File,
    private val getPendingThumbnail: () -> Bitmap?,
    private val setPendingThumbnail: (Bitmap?) -> Unit,
    private val captureThumbnail: ((Bitmap?) -> Unit) -> Unit,
    private val saveThumbnailToDisk: (Int, Bitmap?) -> Unit,
    private val onBackToMenu: () -> Unit,
    private val onResumeGame: () -> Unit
) {
    private data class StateSlotCardViews(
        val slot: Int,
        val container: LinearLayout,
        val thumbBox: FrameLayout,
        val thumbImage: ImageView,
        val emptyLabel: TextView,
        val titleLabel: TextView,
        val badgeLabel: TextView,
        val timeLabel: TextView,
        val hintLabel: TextView
    )

    lateinit var rootView: FrameLayout
        private set

    private lateinit var titleText: TextView
    private lateinit var autoLoadBtn: TextView
    private lateinit var bannerBox: LinearLayout
    private lateinit var statusText: TextView
    private val cards = mutableListOf<StateSlotCardViews>()
    private var saveMode = true
    private var pendingOverwriteSlot = -1

    private fun tr(pt: String, en: String): String = AppStrings.tr(pt, en)

    fun build(): FrameLayout {
        val ctx = context
        val backdrop = FrameLayout(ctx).apply {
            setBackgroundColor(UiTheme.BACKDROP)
            isClickable = true
            isFocusable = true
            setOnClickListener { closeToMenu() }
        }

        val card = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            background = UiTheme.rounded(ctx, UiTheme.SURFACE, UiTheme.OUTLINE_VARIANT, 14f, 1f)
            setPadding(UiTheme.dp(ctx, 20f), UiTheme.dp(ctx, 16f), UiTheme.dp(ctx, 20f), UiTheme.dp(ctx, 18f))
            isClickable = true
        }

        val header = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, 0, 0, UiTheme.dp(ctx, 10f))
        }
        titleText = TextView(ctx).apply {
            text = tr("Salvar estado", "Save state")
            textSize = 18f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(UiTheme.ON_SURFACE)
        }
        autoLoadBtn = UiTheme.makeActionBtn(
            ctx, "Auto-Save",
            fillColor = UiTheme.PRIMARY, textColor = UiTheme.ON_PRIMARY,
            strokeColor = 0, radiusDp = 8f, padHDp = 14f, padVDp = 8f, textSizeSp = 12f
        ) {
            if (loadState(autoSaveSlot)) {
                onResumeGame()
            } else {
                statusText.text = tr("Nenhum Auto-Save disponível.", "No Auto-Save available.")
            }
        }.apply { visibility = View.GONE }
        val backBtn = UiTheme.makeActionBtn(
            ctx, tr("Voltar", "Back"),
            fillColor = UiTheme.SURFACE_HIGH, textColor = UiTheme.ON_SURFACE,
            strokeColor = UiTheme.OUTLINE_VARIANT, radiusDp = 8f, padHDp = 16f, padVDp = 8f, textSizeSp = 12f
        ) { closeToMenu() }
        val resumeBtn = UiTheme.makeActionBtn(
            ctx, tr("Continuar", "Resume"),
            fillColor = UiTheme.TERTIARY_CONTAINER, textColor = UiTheme.ON_TERTIARY_CONTAINER,
            strokeColor = 0, radiusDp = 8f, padHDp = 16f, padVDp = 8f, textSizeSp = 12f
        ) { onResumeGame() }

        header.addView(titleText, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        header.addView(
            autoLoadBtn,
            LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
                rightMargin = UiTheme.dp(ctx, 8f)
            }
        )
        header.addView(backBtn)
        header.addView(
            resumeBtn,
            LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
                leftMargin = UiTheme.dp(ctx, 8f)
            }
        )
        card.addView(header)

        bannerBox = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            background = UiTheme.rounded(ctx, UiTheme.SURFACE_LOW, UiTheme.OUTLINE_VARIANT, 8f, 1f)
            setPadding(UiTheme.dp(ctx, 12f), UiTheme.dp(ctx, 8f), UiTheme.dp(ctx, 12f), UiTheme.dp(ctx, 8f))
        }
        statusText = TextView(ctx).apply {
            text = tr("Escolha um slot.", "Choose a slot.")
            textSize = 12f
            setTextColor(UiTheme.ON_SURFACE)
        }
        bannerBox.addView(statusText)
        card.addView(
            bannerBox,
            LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
                bottomMargin = UiTheme.dp(ctx, 14f)
            }
        )

        val slotsRow = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
        }
        cards.clear()
        for (slot in 1..3) {
            val slotCard = LinearLayout(ctx).apply {
                orientation = LinearLayout.VERTICAL
                background = UiTheme.rounded(ctx, UiTheme.SURFACE_LOW, UiTheme.OUTLINE_VARIANT, 10f, 1.2f)
                setPadding(UiTheme.dp(ctx, 10f), UiTheme.dp(ctx, 10f), UiTheme.dp(ctx, 10f), UiTheme.dp(ctx, 10f))
                isClickable = true
                isFocusable = true
            }

            val thumbBox = FrameLayout(ctx).apply {
                background = UiTheme.rounded(ctx, UiTheme.SURFACE_LOWEST, UiTheme.OUTLINE_VARIANT, 8f, 1f, dashed = true)
            }
            val thumbImg = ImageView(ctx).apply {
                scaleType = ImageView.ScaleType.CENTER_CROP
            }
            val emptyLbl = TextView(ctx).apply {
                text = tr("Vazio", "Empty")
                textSize = 12f
                setTextColor(UiTheme.OUTLINE)
                gravity = Gravity.CENTER
            }
            thumbBox.addView(
                thumbImg,
                FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT)
            )
            thumbBox.addView(
                emptyLbl,
                FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT)
            )
            slotCard.addView(
                thumbBox,
                LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, UiTheme.dp(ctx, 102f))
            )

            val metaRow = LinearLayout(ctx).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(0, UiTheme.dp(ctx, 10f), 0, UiTheme.dp(ctx, 2f))
            }
            val titleLbl = TextView(ctx).apply {
                text = "Slot $slot"
                textSize = 14f
                typeface = Typeface.DEFAULT_BOLD
                setTextColor(UiTheme.ON_SURFACE)
            }
            val badgeLbl = TextView(ctx).apply {
                text = ""
                textSize = 11f
                typeface = Typeface.DEFAULT_BOLD
                setTextColor(UiTheme.TERTIARY)
            }
            metaRow.addView(titleLbl, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
            metaRow.addView(badgeLbl)
            slotCard.addView(metaRow)

            val timeLbl = TextView(ctx).apply {
                text = tr("Sem save", "No save")
                textSize = 11.5f
                typeface = Typeface.MONOSPACE
                setTextColor(UiTheme.ON_SURFACE_VARIANT)
            }
            val hintLbl = TextView(ctx).apply {
                text = ""
                textSize = 11f
                setTextColor(UiTheme.SECONDARY)
                setPadding(0, UiTheme.dp(ctx, 6f), 0, 0)
            }
            slotCard.addView(timeLbl)
            slotCard.addView(hintLbl)

            slotCard.setOnClickListener { onSlotClicked(slot) }

            slotsRow.addView(
                slotCard,
                LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
                    if (slot > 1) leftMargin = UiTheme.dp(ctx, 12f)
                }
            )
            cards.add(
                StateSlotCardViews(slot, slotCard, thumbBox, thumbImg, emptyLbl, titleLbl, badgeLbl, timeLbl, hintLbl)
            )
        }
        card.addView(slotsRow)

        backdrop.addView(
            card,
            FrameLayout.LayoutParams(UiTheme.dp(ctx, 650f), FrameLayout.LayoutParams.WRAP_CONTENT, Gravity.CENTER)
        )
        rootView = backdrop
        return backdrop
    }

    fun open(isSaveMode: Boolean) {
        saveMode = isSaveMode
        pendingOverwriteSlot = -1
        titleText.text = if (isSaveMode) tr("Salvar estado", "Save state") else tr("Carregar estado", "Load state")
        autoLoadBtn.visibility = if (!isSaveMode && hasSaveState(autoSaveSlot)) View.VISIBLE else View.GONE
        bannerBox.background = UiTheme.rounded(context, UiTheme.SURFACE_LOW, UiTheme.OUTLINE_VARIANT, 8f, 1f)
        statusText.text = if (isSaveMode) {
            tr("Toque em um slot para salvar o momento atual com prévia.", "Tap a slot to save the current moment with a preview.")
        } else {
            tr("Toque em um slot salvo para carregar.", "Tap a saved slot to load.")
        }
        statusText.setTextColor(UiTheme.ON_SURFACE)
        refresh()
        rootView.visibility = View.VISIBLE
    }

    fun closeToMenu() {
        rootView.visibility = View.GONE
        onBackToMenu()
    }

    fun resetPendingOverwrite() {
        pendingOverwriteSlot = -1
    }

    fun refresh(justSavedSlot: Int = -1, justSavedThumb: Bitmap? = null) {
        val fmt = SimpleDateFormat("dd/MM HH:mm", Locale.getDefault())
        for (card in cards) {
            val slot = card.slot
            val hasState = (slot == justSavedSlot) || hasSaveState(slot)
            val thumbFile = getThumbFile(slot)

            var bmp: Bitmap? = null
            if (slot == justSavedSlot && justSavedThumb != null && !justSavedThumb.isRecycled) {
                bmp = justSavedThumb
            } else if (hasState && thumbFile.exists()) {
                try {
                    bmp = BitmapFactory.decodeFile(thumbFile.absolutePath)
                } catch (_: Exception) {
                }
            }

            if (bmp != null) {
                card.thumbImage.setImageBitmap(bmp)
                card.thumbImage.visibility = View.VISIBLE
                card.emptyLabel.visibility = View.GONE
                card.thumbBox.background = UiTheme.rounded(context, UiTheme.SURFACE_LOWEST, UiTheme.OUTLINE_VARIANT, 8f, 1f)
            } else {
                card.thumbImage.setImageDrawable(null)
                card.thumbImage.visibility = View.GONE
                card.emptyLabel.visibility = View.VISIBLE
                card.emptyLabel.text = if (hasState) tr("Salvo\n(sem prévia)", "Saved\n(no preview)") else tr("Vazio", "Empty")
                card.thumbBox.background = UiTheme.rounded(context, UiTheme.SURFACE_LOWEST, UiTheme.OUTLINE_VARIANT, 8f, 1f, dashed = !hasState)
            }

            card.timeLabel.text = when {
                slot == justSavedSlot -> fmt.format(Date())
                hasState && thumbFile.exists() -> fmt.format(Date(thumbFile.lastModified()))
                hasState -> tr("Estado salvo", "Saved state")
                else -> tr("Sem save", "No save")
            }

            if (saveMode) {
                val awaitingConfirm = (pendingOverwriteSlot == slot)
                card.container.isEnabled = true
                card.container.alpha = 1.0f
                card.badgeLabel.text = when {
                    awaitingConfirm -> tr("Confirmar?", "Confirm?")
                    hasState -> tr("Salvo", "Saved")
                    else -> ""
                }
                card.badgeLabel.setTextColor(if (awaitingConfirm) UiTheme.ERROR else UiTheme.TERTIARY)
                card.hintLabel.text = when {
                    awaitingConfirm -> tr("Toque novamente para sobrescrever", "Tap again to overwrite")
                    hasState -> tr("Toque para sobrescrever", "Tap to overwrite")
                    else -> tr("Toque para salvar aqui", "Tap to save here")
                }
                card.hintLabel.setTextColor(
                    when {
                        awaitingConfirm -> UiTheme.ERROR
                        hasState -> UiTheme.ON_SURFACE_VARIANT
                        else -> UiTheme.SECONDARY
                    }
                )
                card.container.background = when {
                    awaitingConfirm -> UiTheme.rounded(context, UiTheme.ERROR_CONTAINER, UiTheme.ERROR, 10f, 1.8f)
                    hasState -> UiTheme.rounded(context, UiTheme.SURFACE_LOW, UiTheme.SECONDARY, 10f, 1.5f)
                    else -> UiTheme.rounded(context, UiTheme.SURFACE_LOW, UiTheme.OUTLINE_VARIANT, 10f, 1f)
                }
            } else {
                card.container.isEnabled = hasState
                card.container.alpha = if (hasState) 1.0f else 0.45f
                card.badgeLabel.text = if (hasState) tr("Disponível", "Available") else ""
                card.hintLabel.text = if (hasState) tr("Toque para retomar deste ponto", "Tap to resume from here") else ""
                card.hintLabel.setTextColor(UiTheme.TERTIARY)
                card.container.background = if (hasState) {
                    UiTheme.rounded(context, UiTheme.SURFACE_LOW, UiTheme.TERTIARY, 10f, 1.5f)
                } else {
                    UiTheme.rounded(context, UiTheme.SURFACE_LOW, UiTheme.OUTLINE_VARIANT, 10f, 1f)
                }
            }
        }
    }

    private fun onSlotClicked(slot: Int) {
        if (saveMode) {
            if (hasSaveState(slot) && pendingOverwriteSlot != slot) {
                pendingOverwriteSlot = slot
                bannerBox.background = UiTheme.rounded(context, UiTheme.ERROR_CONTAINER, UiTheme.ERROR, 8f, 1.2f)
                statusText.setTextColor(UiTheme.ON_ERROR_CONTAINER)
                statusText.text = tr(
                    "Slot $slot já possui um estado salvo. Toque novamente para sobrescrever.",
                    "Slot $slot already has a saved state. Tap again to overwrite."
                )
                refresh()
                return
            }
            pendingOverwriteSlot = -1
            if (!saveState(slot)) {
                statusText.text = tr("Não foi possível salvar no Slot $slot.", "Could not save to Slot $slot.")
                return
            }
            bannerBox.background = UiTheme.rounded(context, 0x33006C45, UiTheme.TERTIARY, 8f, 1.2f)
            statusText.setTextColor(UiTheme.ON_SURFACE)
            val thumb = getPendingThumbnail()
            if (thumb != null && !thumb.isRecycled) {
                saveThumbnailToDisk(slot, thumb)
                statusText.text = tr("✓  Estado e imagem salvos no Slot $slot!", "✓  State and preview saved to Slot $slot!")
                refresh(justSavedSlot = slot, justSavedThumb = thumb)
            } else {
                statusText.text = tr("✓  Estado salvo no Slot $slot!", "✓  State saved to Slot $slot!")
                refresh(justSavedSlot = slot)
                captureThumbnail { fresh ->
                    if (fresh != null) {
                        setPendingThumbnail(fresh)
                        saveThumbnailToDisk(slot, fresh)
                        refresh(justSavedSlot = slot, justSavedThumb = fresh)
                    }
                }
            }
        } else {
            if (loadState(slot)) {
                onResumeGame()
            } else {
                statusText.text = tr("Slot $slot está vazio.", "Slot $slot is empty.")
            }
        }
    }
}
