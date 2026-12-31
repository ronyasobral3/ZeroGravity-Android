package com.zerogravity.android

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Typeface
import android.net.Uri
import android.os.BatteryManager
import android.os.Build
import android.os.Bundle
import android.os.Environment
import android.os.Handler
import android.os.Looper
import android.os.PerformanceHintManager
import android.os.PowerManager
import android.provider.DocumentsContract
import android.provider.OpenableColumns
import android.text.TextUtils
import android.util.Log
import android.view.Gravity
import android.view.HapticFeedbackConstants
import android.view.InputDevice
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.PixelCopy
import android.view.Surface
import android.view.SurfaceHolder
import android.view.SurfaceView
import android.view.View
import android.view.WindowInsets
import android.view.WindowInsetsController
import android.view.WindowManager
import android.window.OnBackInvokedCallback
import android.window.OnBackInvokedDispatcher
import android.widget.FrameLayout
import android.widget.ImageButton
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.ScrollView
import android.widget.SeekBar
import android.widget.TextView
import java.io.File
import java.io.FileOutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.concurrent.thread
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.round

class MainActivity : Activity(), SurfaceHolder.Callback {

    companion object {
        private const val TAG = "ZeroGravityAndroid"
        private const val REQ_PICK_GAME = 1001
        private const val REQ_EXPORT_SAVES = 1002
        private const val REQ_IMPORT_SAVES = 1003
        private const val REQ_EXPORT_DIAG_CSV = 1004
        private const val REQ_IMPORT_TEXTURES = 1005
        private const val REQ_IMPORT_PATCH = 1006
        private const val AUTO_SAVE_SLOT = 8
        private const val PREFS_NAME = AppPreferences.PREFS_NAME
        private const val KEY_GAME_PATH = AppPreferences.KEY_GAME_PATH
        private const val KEY_GAME_URI = AppPreferences.KEY_GAME_URI
        private const val KEY_GAME_SOURCE_LABEL = AppPreferences.KEY_GAME_SOURCE_LABEL
        private const val KEY_GAME_SIZE = AppPreferences.KEY_GAME_SIZE

        private const val BTN_A = 0
        private const val BTN_B = 1
        private const val BTN_X = 2
        private const val BTN_Y = 3
        private const val BTN_Z = 4
        private const val BTN_START = 5
        private const val BTN_L = 6
        private const val BTN_R = 7
        private const val BTN_DUP = 8
        private const val BTN_DDOWN = 9
        private const val BTN_DLEFT = 10
        private const val BTN_DRIGHT = 11

        init {
            System.loadLibrary("zgandroid")
        }
    }

    private lateinit var rootLayout: FrameLayout
    private lateinit var surfaceView: SurfaceView
    private lateinit var editorGridView: EditorGridView
    private lateinit var touchOverlay: FrameLayout
    private lateinit var editorControlsOverlay: FrameLayout
    private val editorControlsController by lazy {
        EditorControlsOverlay(
            context = this,
            onAdjustScale = { delta -> adjustSelectedScale(delta) },
            onToggleSnap = {
                editorSnapToGrid = !editorSnapToGrid
                editorGridView.showGrid = editorSnapToGrid
                editorGridView.invalidate()
                editorSnapToGrid
            },
            onResetLayout = { resetControlLayout() },
            onSaveLayout = { exitControlLayoutEditor(save = true) }
        )
    }
    private lateinit var inGameSettingsBtn: ImageButton
    private lateinit var inGameTelemetryPill: TextView
    private lateinit var inGameHudToast: TextView
    private lateinit var nativeErrorBanner: LinearLayout
    private lateinit var nativeErrorText: TextView
    private lateinit var inGameMenuOverlay: FrameLayout
    private val inGameMenuController by lazy {
        InGameMenuOverlay(
            context = this,
            onResume = { closeInGameMenu() },
            onExitToLauncher = { openSettings -> exitGameToLauncher(openSettings) },
            onOpenStateSlots = { saveMode -> openStateSlotsOverlay(saveMode) },
            onToggleFastForward = {
                fastForwardEnabled = !fastForwardEnabled
                nativeSetEmulationSpeed(if (fastForwardEnabled) 2.0f else 1.0f)
                refreshInGameMenuState()
                updateTelemetryPill()
            },
            onResetClicked = {
                if (!pendingResetConfirm) {
                    pendingResetConfirm = true
                    refreshInGameMenuState()
                } else {
                    pendingResetConfirm = false
                    fastForwardEnabled = false
                    nativeSetEmulationSpeed(1.0f)
                    nativeResetGame()
                    closeInGameMenu()
                }
            },
            onToggleTouch = {
                setTouchOverlayVisible(!touchVisible)
                refreshInGameMenuState()
            },
            onEditControls = { enterControlLayoutEditor(fromGame = true) }
        )
    }
    private lateinit var stateSlotsOverlay: FrameLayout
    private val stateSlotsController by lazy {
        StateSlotsOverlay(
            context = this,
            autoSaveSlot = AUTO_SAVE_SLOT,
            hasSaveState = { slot -> nativeHasSaveState(slot) },
            saveState = { slot -> nativeSaveState(slot) },
            loadState = { slot -> nativeLoadState(slot) },
            getThumbFile = { slot -> getStateThumbFile(slot) },
            getPendingThumbnail = { pendingStateThumbnail },
            setPendingThumbnail = { bmp -> pendingStateThumbnail = bmp },
            captureThumbnail = { cb -> captureGameThumbnail(cb) },
            saveThumbnailToDisk = { slot, bmp -> saveThumbnailToDisk(slot, bmp) },
            onBackToMenu = {
                refreshInGameMenuState()
                inGameMenuOverlay.visibility = View.VISIBLE
            },
            onResumeGame = { closeInGameMenu() }
        )
    }
    private var pendingResetConfirm = false
    private var fastForwardEnabled = false
    private var lastBattTempC = 0.0
    private var pendingStateThumbnail: Bitmap? = null

    private lateinit var launcherScreen: LinearLayout
    private lateinit var launcherHeaderBadge: TextView
    private lateinit var discStatusBadge: TextView
    private lateinit var discFileNameText: TextView
    private lateinit var discMetaText: TextView
    private lateinit var gamePathText: TextView
    private lateinit var copyProgressBar: ProgressBar
    private lateinit var pickGameBtn: TextView
    private lateinit var settingsBtn: TextView
    private lateinit var runGameBtn: TextView
    private lateinit var exportSavesBtn: TextView
    private lateinit var importSavesBtn: TextView

    private lateinit var settingsOverlay: FrameLayout
    private lateinit var settingsSummaryBadge: TextView
    private lateinit var gamepadRemapOverlay: FrameLayout
    private val gamepadRemapController by lazy {
        GamepadRemapOverlay(
            context = this,
            getBindings = { gamepadBindings },
            onResetDefaults = { ControlLayoutManager.resetGamepadBindings(getSharedPreferences(PREFS_NAME, MODE_PRIVATE)) },
            onReloadBindings = { reloadGamepadBindings() }
        )
    }
    private val touchControlViews = linkedMapOf<String, View>()

    private var surfaceReady = false
    private var gameStarted = false
    private var isStopping = false
    private var isCopying = false
    private var touchVisible = true
    private var isEditingControls = false
    private var editOpenedFromGame = false
    private var editorSnapToGrid = true
    private var selectedControlId = ControlLayoutManager.CTRL_STICK
    private var dragStartRawX = 0f
    private var dragStartRawY = 0f
    private var dragStartTx = 0f
    private var dragStartTy = 0f
    private val gamepadBindings = mutableMapOf<Int, Int>()
    private val gamepadKeyToButton = mutableMapOf<Int, Int>()
    private var selectedGame: SelectedGame? = null
    private var selectedGameAvailable = false
    private var gameBootTimestampMs = 0L

    private var prefGfxBackend = "Vulkan"
    private var prefEfbScale = 1
    private var prefAspectMode = 1
    private var prefShowFps = true
    private var prefOverlayOpacity = 85
    private var prefCpuClockPct = 100
    private var prefVbiSkip = true
    private var prefGpuTexDecode = false
    private var prefAdpfEnabled = true
    private var prefControllerProfile = 0   // 0=GC pure, 1=GC+Wiimote, 2=Classic
    private var prefAudioStretch = true
    private var prefAudioVolume = 100
    private var prefAudioLatencyMs = 60
    private var prefStickDeadzonePct = 12
    private var prefHapticFeedback = true
    private var prefGameRumble = true
    private var prefRumbleIntensityPct = 80
    private var prefGamepadHotkeys = true
    private var prefAudioFocusPause = true
    private var prefDisplayCutout = true
    private var prefMsaaLevel = 0
    private var prefHiresTextures = false
    private var prefCacheHiresTextures = false
    private var prefEnableCheats = false
    private var prefShowTouchZ = false
    private var prefShowTouchDpad = false
    private var prefShowTouchCstick = false
    private var prefGraphicsProfile = 0     // 0=Desempenho, 1=Equilibrado, 2=Precisão
    private var prefShaderMode = 0          // 0=Assíncrono, 1=Híbrido, 2=Síncrono
    private var prefAnisotropyLevel = 0     // 0=1x, 1=2x, 2=4x, 3=8x, 4=16x
    private var prefWidescreenHack = false
    private var prefVsync = false
    private var prefTelemetryMode = 1       // 0=Desligado, 1=FPS, 2=Completo
    private var prefPerfLogCsv = false
    private var prefAutoSaveExit = false
    private var prefEnglish = false
    private var touchMainX = 0f

    private fun tr(pt: String, en: String): String = AppStrings.tr(pt, en)
    private var touchMainY = 0f
    private var touchCX = 0f
    private var touchCY = 0f
    private val telemetryHelper by lazy { DeviceTelemetryHelper(this, TAG) }
    private val rumbleController by lazy { RumbleController(this) }
    private val hotkeyHandler = GamepadHotkeyHandler()
    private val audioFocusHelper by lazy {
        AudioFocusHelper(this) { reason -> onAudioPauseRequested(reason) }
    }
    private val hideHudToastRunnable = Runnable {
        if (::inGameHudToast.isInitialized) {
            inGameHudToast.visibility = View.GONE
        }
    }
    private var backInvokedCallback: OnBackInvokedCallback? = null

    private external fun nativeInit(
        userDir: String,
        sysDir: String,
        gfxBackend: String,
        enableAudio: Boolean
    )
    private external fun nativeApplySettings(
        gfxBackend: String,
        efbScale: Int,
        aspectMode: Int,
        showFps: Boolean,
        cpuClockPct: Int,
        vbiSkip: Boolean,
        gpuTexDecode: Boolean,
        controllerProfile: Int,
        audioStretch: Boolean,
        audioVolume: Int,
        audioLatencyMs: Int,
        graphicsProfile: Int,
        shaderMode: Int,
        anisotropyLevel: Int,
        widescreenHack: Boolean,
        vsync: Boolean,
        perfLogCsv: Boolean,
        msaaLevel: Int,
        hiresTextures: Boolean,
        cacheHiresTextures: Boolean,
        enableCheats: Boolean
    )
    private external fun nativeSetEmulationSpeed(speed: Float)
    private external fun nativeResetGame()
    private external fun nativeGetLatestMetrics(): DoubleArray
    private external fun nativeConsumeLastError(): String?
    private external fun nativeRequestStop()
    private external fun nativeGetEmulationThreadIds(): IntArray
    private external fun nativeGetRumbleStrength(): Float
    private external fun nativeGetLatestFps(): Double
    private external fun nativeSetSurface(surface: Surface?, width: Int, height: Int)
    private external fun nativeStartGame(gamePath: String)
    private external fun nativeStopGame()
    private external fun nativeSetPaused(paused: Boolean)
    private external fun nativeSaveState(slot: Int): Boolean
    private external fun nativeSaveStateSync(slot: Int): Boolean
    private external fun nativeIsRunning(): Boolean
    private external fun nativeLoadState(slot: Int): Boolean
    private external fun nativeHasSaveState(slot: Int): Boolean
    private external fun nativeSetButton(buttonId: Int, pressed: Boolean)
    private external fun nativeSetStick(mainX: Float, mainY: Float, cX: Float, cY: Float)
    private external fun nativeSetTriggers(l: Float, r: Float)
    private external fun nativeUpdateDeviceTelemetry(battTempDeciC: Int, battPct: Int, thermalStatus: Int)

    private val telemetryHandler = Handler(Looper.getMainLooper())
    private val rumbleRunnable = object : Runnable {
        override fun run() {
            if (gameStarted && !isStopping &&
                inGameMenuOverlay.visibility != View.VISIBLE &&
                stateSlotsOverlay.visibility != View.VISIBLE &&
                !isEditingControls
            ) {
                rumbleController.update(prefGameRumble, nativeGetRumbleStrength(), prefRumbleIntensityPct)
                telemetryHandler.postDelayed(this, 40L)
            } else {
                rumbleController.stop()
                if (gameStarted && !isStopping) {
                    telemetryHandler.postDelayed(this, 120L)
                }
            }
        }
    }
    private val telemetryRunnable = object : Runnable {
        override fun run() {
            pushDeviceTelemetry()
            updateAdpfHint()
            updateTelemetryPill()
            pollNativeErrors()
            if (gameStarted && !isStopping) {
                val elapsed = System.currentTimeMillis() - gameBootTimestampMs
                if (elapsed > 1500L && !nativeIsRunning()) {
                    recoverFromUnexpectedCoreStop()
                    return
                }
                telemetryHandler.postDelayed(this, 1000L)
            }
        }
    }

    private fun recoverFromUnexpectedCoreStop() {
        Log.w(TAG, "Core stopped unexpectedly; recovering to Launcher")
        telemetryHandler.removeCallbacks(telemetryRunnable)
        telemetryHandler.removeCallbacks(rumbleRunnable)
        rumbleController.stop()
        stopAdpfSession()
        fastForwardEnabled = false
        gameStarted = false
        isStopping = false
        stateSlotsOverlay.visibility = View.GONE
        inGameMenuOverlay.visibility = View.GONE
        touchOverlay.visibility = View.GONE
        inGameSettingsBtn.visibility = View.GONE
        inGameTelemetryPill.visibility = View.GONE
        launcherScreen.visibility = View.VISIBLE
        refreshSelectedGameAvailability()
        updateLauncherUI()
        pollNativeErrors()
        hideSystemUI()
    }

    private fun updateTelemetryPill() {
        if (!::inGameTelemetryPill.isInitialized) return
        if (!gameStarted || isEditingControls || prefTelemetryMode == 0) {
            inGameTelemetryPill.visibility = View.GONE
            return
        }
        val metrics = try {
            nativeGetLatestMetrics()
        } catch (_: Exception) {
            doubleArrayOf(0.0, 0.0, 0.0)
        }
        val fps = if (metrics.isNotEmpty()) metrics[0] else 0.0
        val speedPct = if (metrics.size >= 3) metrics[2] else 100.0
        val ffTag = if (fastForwardEnabled) "  •  2x" else ""
        inGameTelemetryPill.text = if (prefTelemetryMode >= 2) {
            val tempTxt = if (lastBattTempC > 0.5) "  •  %.0f°C".format(lastBattTempC) else ""
            "%.1f FPS  •  %.0f%%%s%s".format(fps, speedPct, tempTxt, ffTag)
        } else {
            "%.1f FPS%s".format(fps, ffTag)
        }
        inGameTelemetryPill.setTextColor(
            when {
                fastForwardEnabled -> UiTheme.SECONDARY
                fps >= 55.0 -> UiTheme.TERTIARY
                fps >= 45.0 -> UiTheme.SECONDARY
                else -> UiTheme.ERROR
            }
        )
        inGameTelemetryPill.visibility = View.VISIBLE
    }

    private fun pollNativeErrors() {
        val err = try {
            nativeConsumeLastError()
        } catch (_: Exception) {
            null
        }
        if (!err.isNullOrBlank()) {
            showNativeError(err)
        }
    }

    private fun showNativeError(message: String) {
        if (!::nativeErrorBanner.isInitialized) return
        nativeErrorText.text = message
        nativeErrorBanner.visibility = View.VISIBLE
    }

    private fun startAdpfIfSupported() {
        telemetryHelper.startAdpfIfSupported(prefAdpfEnabled) { nativeGetEmulationThreadIds() }
    }

    private fun updateAdpfHint() {
        telemetryHelper.updateAdpfHint(
            prefAdpfEnabled,
            { nativeGetEmulationThreadIds() },
            { nativeGetLatestFps() }
        )
    }

    private fun stopAdpfSession() {
        telemetryHelper.stopAdpfSession()
    }

    private fun pushDeviceTelemetry() {
        val snap = telemetryHelper.readTelemetry() ?: return
        lastBattTempC = snap.tempC
        nativeUpdateDeviceTelemetry(snap.tempDeciC, snap.batteryPct, snap.thermalStatus)
    }

    private fun applyDisplayCutoutMode() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            @Suppress("DEPRECATION")
            window.setDecorFitsSystemWindows(false)
            val lp = window.attributes
            lp.layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS
            window.attributes = lp
            window.decorView.requestApplyInsets()
        } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            val lp = window.attributes
            lp.layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
            window.attributes = lp
        }
    }

    private fun showHudToast(message: String, accentColor: Int = UiTheme.TERTIARY) {
        if (!::inGameHudToast.isInitialized) return
        inGameHudToast.text = message
        inGameHudToast.setTextColor(accentColor)
        inGameHudToast.visibility = View.VISIBLE
        telemetryHandler.removeCallbacks(hideHudToastRunnable)
        telemetryHandler.postDelayed(hideHudToastRunnable, 1800L)
    }

    private fun onAudioPauseRequested(reason: AudioFocusHelper.PauseReason) {
        if (!gameStarted || isStopping) return
        if (inGameMenuOverlay.visibility == View.VISIBLE || stateSlotsOverlay.visibility == View.VISIBLE) return
        openInGameMenu()
        inGameMenuController.setStatusText(
            when (reason) {
                AudioFocusHelper.PauseReason.HEADPHONES_DISCONNECTED ->
                    tr("● Pausado (fone desconectado)", "● Paused (headphones disconnected)")
                AudioFocusHelper.PauseReason.AUDIO_FOCUS_LOST ->
                    tr("● Pausado (áudio interrompido)", "● Paused (audio interrupted)")
            }
        )
    }

    private fun handleGamepadHotkeyAction(action: GamepadHotkeyHandler.Action) {
        if (!gameStarted || isStopping) return
        nativeSetButton(BTN_Z, false)
        when (action) {
            GamepadHotkeyHandler.Action.TOGGLE_MENU -> {
                if (stateSlotsOverlay.visibility == View.VISIBLE) {
                    closeStateSlotsToMenu()
                } else if (inGameMenuOverlay.visibility == View.VISIBLE) {
                    closeInGameMenu()
                } else {
                    openInGameMenu()
                }
            }
            GamepadHotkeyHandler.Action.QUICK_SAVE -> {
                if (nativeSaveState(1)) {
                    captureGameThumbnail { bmp ->
                        if (bmp != null) {
                            pendingStateThumbnail = bmp
                            saveThumbnailToDisk(1, bmp)
                        }
                    }
                    showHudToast(tr("✓  Quick Save (Slot 1)", "✓  Quick Save (Slot 1)"), UiTheme.TERTIARY)
                } else {
                    showHudToast(tr("Falha no Quick Save", "Quick Save failed"), UiTheme.ERROR)
                }
            }
            GamepadHotkeyHandler.Action.QUICK_LOAD -> {
                if (nativeLoadState(1)) {
                    if (inGameMenuOverlay.visibility == View.VISIBLE || stateSlotsOverlay.visibility == View.VISIBLE) {
                        closeInGameMenu()
                    }
                    showHudToast(tr("✓  Quick Load (Slot 1)", "✓  Quick Load (Slot 1)"), UiTheme.SECONDARY)
                } else {
                    showHudToast(tr("Slot 1 vazio", "Slot 1 is empty"), UiTheme.ON_SURFACE_VARIANT)
                }
            }
            GamepadHotkeyHandler.Action.TOGGLE_FAST_FORWARD -> {
                fastForwardEnabled = !fastForwardEnabled
                nativeSetEmulationSpeed(if (fastForwardEnabled) 2.0f else 1.0f)
                updateTelemetryPill()
                refreshInGameMenuState()
                showHudToast(
                    if (fastForwardEnabled) tr("⚡ Avanço rápido 2x", "⚡ Fast-Forward 2x")
                    else tr("▶ Velocidade normal 1x", "▶ Normal speed 1x"),
                    if (fastForwardEnabled) UiTheme.SECONDARY else UiTheme.ON_SURFACE
                )
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        ContentBridge.init(applicationContext)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)

        loadSettings()
        applyDisplayCutoutMode()

        val root = FrameLayout(this).apply {
            setBackgroundColor(UiTheme.BG)
        }
        rootLayout = root

        surfaceView = SurfaceView(this)
        surfaceView.holder.addCallback(this)
        root.addView(
            surfaceView,
            FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.MATCH_PARENT
            )
        )

        editorGridView = EditorGridView(this).apply {
            visibility = View.GONE
        }
        root.addView(
            editorGridView,
            FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.MATCH_PARENT
            )
        )

        touchOverlay = buildTouchOverlay()
        touchOverlay.alpha = prefOverlayOpacity / 100f
        touchOverlay.visibility = View.GONE
        root.addView(
            touchOverlay,
            FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.MATCH_PARENT
            )
        )

        editorControlsOverlay = buildEditorControlsOverlay()
        editorControlsOverlay.visibility = View.GONE
        root.addView(
            editorControlsOverlay,
            FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.MATCH_PARENT
            )
        )

        inGameSettingsBtn = ImageButton(this).apply {
            setImageResource(R.drawable.ic_settings)
            scaleType = ImageView.ScaleType.CENTER_INSIDE
            contentDescription = tr("Menu rápido", "Quick menu")
            background = UiTheme.circle(this@MainActivity, 0xCC2E292B.toInt(), UiTheme.OUTLINE_VARIANT, 1.2f)
            val pad = UiTheme.dp(this@MainActivity, 9f)
            setPadding(pad, pad, pad, pad)
            alpha = 0.85f
            visibility = View.GONE
            setOnClickListener { openInGameMenu() }
        }
        val gearSize = UiTheme.dp(this, 40f)
        root.addView(
            inGameSettingsBtn,
            FrameLayout.LayoutParams(gearSize, gearSize, Gravity.TOP or Gravity.END).apply {
                setMargins(0, UiTheme.dp(this@MainActivity, 24f), UiTheme.dp(this@MainActivity, 14f), 0)
            }
        )

        inGameTelemetryPill = TextView(this).apply {
            text = "60.0 FPS"
            textSize = 11.5f
            typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
            setTextColor(UiTheme.TERTIARY)
            background = UiTheme.rounded(this@MainActivity, 0xCC1F1A1C.toInt(), UiTheme.OUTLINE_VARIANT, 8f, 1f)
            setPadding(UiTheme.dp(this@MainActivity, 10f), UiTheme.dp(this@MainActivity, 6f), UiTheme.dp(this@MainActivity, 10f), UiTheme.dp(this@MainActivity, 6f))
            visibility = View.GONE
        }
        root.addView(
            inGameTelemetryPill,
            FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.WRAP_CONTENT,
                FrameLayout.LayoutParams.WRAP_CONTENT,
                Gravity.TOP or Gravity.END
            ).apply {
                setMargins(0, UiTheme.dp(this@MainActivity, 28f), UiTheme.dp(this@MainActivity, 62f), 0)
            }
        )

        inGameHudToast = TextView(this).apply {
            text = ""
            textSize = 12f
            typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
            setTextColor(UiTheme.TERTIARY)
            background = UiTheme.rounded(this@MainActivity, 0xDD1F1A1C.toInt(), UiTheme.OUTLINE_VARIANT, 10f, 1.2f)
            setPadding(UiTheme.dp(this@MainActivity, 14f), UiTheme.dp(this@MainActivity, 7f), UiTheme.dp(this@MainActivity, 14f), UiTheme.dp(this@MainActivity, 7f))
            visibility = View.GONE
        }
        root.addView(
            inGameHudToast,
            FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.WRAP_CONTENT,
                FrameLayout.LayoutParams.WRAP_CONTENT,
                Gravity.TOP or Gravity.CENTER_HORIZONTAL
            ).apply {
                setMargins(0, UiTheme.dp(this@MainActivity, 24f), 0, 0)
            }
        )

        inGameMenuOverlay = buildInGameMenuOverlay()
        inGameMenuOverlay.visibility = View.GONE
        root.addView(
            inGameMenuOverlay,
            FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.MATCH_PARENT
            )
        )

        stateSlotsOverlay = buildStateSlotsOverlay()
        stateSlotsOverlay.visibility = View.GONE
        root.addView(
            stateSlotsOverlay,
            FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.MATCH_PARENT
            )
        )

        launcherScreen = buildLauncherScreen()
        root.addView(
            launcherScreen,
            FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.MATCH_PARENT
            )
        )

        settingsOverlay = buildSettingsOverlay()
        settingsOverlay.visibility = View.GONE
        root.addView(
            settingsOverlay,
            FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.MATCH_PARENT
            )
        )

        gamepadRemapOverlay = buildGamepadRemapOverlay()
        gamepadRemapOverlay.visibility = View.GONE
        root.addView(
            gamepadRemapOverlay,
            FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.MATCH_PARENT
            )
        )

        // Dismissible native error banner (receives Host_Error / boot failures)
        nativeErrorBanner = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            background = UiTheme.rounded(this@MainActivity, UiTheme.ERROR_CONTAINER, UiTheme.ERROR, 10f, 1.2f)
            setPadding(UiTheme.dp(this@MainActivity, 14f), UiTheme.dp(this@MainActivity, 10f), UiTheme.dp(this@MainActivity, 12f), UiTheme.dp(this@MainActivity, 10f))
            visibility = View.GONE
            isClickable = true
        }
        nativeErrorText = TextView(this).apply {
            text = ""
            textSize = 12.5f
            setTextColor(UiTheme.ON_ERROR_CONTAINER)
        }
        val dismissErrBtn = UiTheme.makeActionBtn(
            this, "OK",
            fillColor = 0x44000000, textColor = UiTheme.ON_ERROR_CONTAINER,
            strokeColor = UiTheme.ERROR, radiusDp = 6f, padHDp = 10f, padVDp = 4f, textSizeSp = 11.5f
        ) { nativeErrorBanner.visibility = View.GONE }
        nativeErrorBanner.addView(nativeErrorText, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        nativeErrorBanner.addView(
            dismissErrBtn,
            LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
                leftMargin = UiTheme.dp(this@MainActivity, 10f)
            }
        )
        root.addView(
            nativeErrorBanner,
            FrameLayout.LayoutParams(UiTheme.dp(this, 560f), FrameLayout.LayoutParams.WRAP_CONTENT, Gravity.TOP or Gravity.CENTER_HORIZONTAL).apply {
                topMargin = UiTheme.dp(this@MainActivity, 16f)
            }
        )

        setContentView(root)
        hideSystemUI()

        val extDir = getExternalFilesDir(null) ?: filesDir
        val userDir = File(extDir, "user").apply { mkdirs() }
        val sysDir = File(extDir, "Sys").apply { mkdirs() }
        val gameDir = File(extDir, "game").apply { mkdirs() }

        copySysAssetsIfNeeded(sysDir)
        val gfxBackend = intent?.getStringExtra("gfx_backend") ?: prefGfxBackend
        val enableAudio = intent?.getBooleanExtra("enable_audio", true) ?: true
        nativeInit(userDir.absolutePath + "/", sysDir.absolutePath + "/", gfxBackend, enableAudio)
        applyNativeSettingsNow(gfxBackend)

        // Clean up any interrupted .part copy files in background
        thread(name = "CleanupPartsThread") {
            try {
                gameDir.listFiles()?.forEach { f ->
                    if (f.isFile && f.name.endsWith(".part")) f.delete()
                }
            } catch (_: Exception) {
            }
        }

        selectedGame = findSavedGame(gameDir)
        refreshSelectedGameAvailability()
        updateLauncherUI()

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val cb = OnBackInvokedCallback {
                if (!handleBackAction()) {
                    finish()
                }
            }
            backInvokedCallback = cb
            onBackInvokedDispatcher.registerOnBackInvokedCallback(
                OnBackInvokedDispatcher.PRIORITY_DEFAULT,
                cb
            )
        }

        if (intent?.getBooleanExtra("auto_start", false) == true && selectedGame != null) {
            surfaceView.post { tryStartGame() }
        }
    }

    // -------------------------------------------------------------------------
    // 1. TELA INICIAL (LAUNCHER) — Crimson Racing & Carbon 2-column landscape
    // -------------------------------------------------------------------------
    private fun buildLauncherScreen(): LinearLayout {
        val ctx = this
        val root = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(UiTheme.BG)
            isClickable = true
            isFocusable = true
        }

        // Top Header Bar
        val header = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setBackgroundColor(UiTheme.SURFACE)
            setPadding(UiTheme.dp(ctx, 20f), UiTheme.dp(ctx, 10f), UiTheme.dp(ctx, 20f), UiTheme.dp(ctx, 10f))
        }
        val logoBox = FrameLayout(ctx).apply {
            background = UiTheme.rounded(ctx, UiTheme.SURFACE_HIGH, UiTheme.OUTLINE_VARIANT, 8f, 1f)
            val p = UiTheme.dp(ctx, 3f)
            setPadding(p, p, p, p)
        }
        val logoImg = ImageView(ctx).apply {
            setImageResource(R.drawable.app_logo)
            scaleType = ImageView.ScaleType.CENTER_CROP
        }
        logoBox.addView(
            logoImg,
            FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.MATCH_PARENT
            )
        )
        header.addView(logoBox, LinearLayout.LayoutParams(UiTheme.dp(ctx, 36f), UiTheme.dp(ctx, 36f)))

        val brandTitle = TextView(ctx).apply {
            text = "ZeroGravity Android"
            textSize = 18f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(UiTheme.ON_SURFACE)
            setPadding(UiTheme.dp(ctx, 12f), 0, 0, 0)
            maxLines = 1
        }
        launcherHeaderBadge = TextView(ctx).apply {
            text = formatHeaderBadge()
            textSize = 11.5f
            typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
            setTextColor(UiTheme.SECONDARY)
            setPadding(UiTheme.dp(ctx, 12f), 0, 0, 0)
            maxLines = 1
        }
        val titleWrap = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        titleWrap.addView(brandTitle)
        titleWrap.addView(launcherHeaderBadge)
        header.addView(titleWrap, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))

        val langSwitch = UiTheme.makeSegmented(
            ctx,
            listOf("PT-BR" to false, "EN" to true),
            getSelected = { prefEnglish },
            mono = true
        ) { english ->
            if (prefEnglish != english) {
                prefEnglish = english
                AppStrings.isEnglish = english
                saveSettings()
                rebuildUiForLanguage()
            }
        }
        header.addView(
            langSwitch,
            LinearLayout.LayoutParams(UiTheme.dp(ctx, 134f), LinearLayout.LayoutParams.WRAP_CONTENT).apply {
                rightMargin = UiTheme.dp(ctx, 10f)
            }
        )

        val headerGear = ImageButton(ctx).apply {
            setImageResource(R.drawable.ic_settings)
            scaleType = ImageView.ScaleType.CENTER_INSIDE
            contentDescription = tr("Configurações", "Settings")
            background = UiTheme.rounded(ctx, UiTheme.SURFACE_HIGH, UiTheme.OUTLINE_VARIANT, 8f, 1f)
            val p = UiTheme.dp(ctx, 9f)
            setPadding(p, p, p, p)
            setOnClickListener { openSettingsOverlay() }
        }
        header.addView(headerGear, LinearLayout.LayoutParams(UiTheme.dp(ctx, 38f), UiTheme.dp(ctx, 38f)))

        root.addView(header)
        root.addView(UiTheme.divider(ctx))

        // Main 2-column content area
        val body = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(UiTheme.dp(ctx, 20f), UiTheme.dp(ctx, 14f), UiTheme.dp(ctx, 20f), UiTheme.dp(ctx, 10f))
        }

        // LEFT CARD: Selected Disc + Saved Route + Actions
        val leftCard = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            background = UiTheme.rounded(ctx, UiTheme.SURFACE_LOW, UiTheme.OUTLINE_VARIANT, 10f, 1f)
            setPadding(UiTheme.dp(ctx, 16f), UiTheme.dp(ctx, 14f), UiTheme.dp(ctx, 16f), UiTheme.dp(ctx, 14f))
        }

        val discHeaderRow = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        val discIcon = TextView(ctx).apply {
            text = "◎"
            textSize = 24f
            gravity = Gravity.CENTER
            setTextColor(UiTheme.SECONDARY)
            background = UiTheme.rounded(ctx, UiTheme.SURFACE_HIGH, UiTheme.OUTLINE_VARIANT, 10f, 1f)
        }
        discHeaderRow.addView(discIcon, LinearLayout.LayoutParams(UiTheme.dp(ctx, 52f), UiTheme.dp(ctx, 52f)))

        val discInfoCol = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(UiTheme.dp(ctx, 14f), 0, 0, 0)
        }
        discStatusBadge = TextView(ctx).apply {
            text = tr("○ Nenhum disco selecionado", "○ No disc selected")
            textSize = 11.5f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(UiTheme.OUTLINE)
        }
        discFileNameText = TextView(ctx).apply {
            text = tr("Selecione sua imagem de disco", "Select your disc image")
            textSize = 17f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(UiTheme.ON_SURFACE)
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.MIDDLE
            setPadding(0, UiTheme.dp(ctx, 2f), 0, UiTheme.dp(ctx, 2f))
        }
        discMetaText = TextView(ctx).apply {
            text = formatDiscMeta(null)
            textSize = 11.5f
            typeface = Typeface.MONOSPACE
            setTextColor(UiTheme.ON_SURFACE_VARIANT)
            maxLines = 1
        }
        discInfoCol.addView(discStatusBadge)
        discInfoCol.addView(discFileNameText)
        discInfoCol.addView(discMetaText)
        discHeaderRow.addView(
            discInfoCol,
            LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        )
        leftCard.addView(discHeaderRow)

        copyProgressBar = ProgressBar(ctx, null, android.R.attr.progressBarStyleHorizontal).apply {
            max = 100
            progress = 0
            visibility = View.GONE
        }
        leftCard.addView(
            copyProgressBar,
            LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, UiTheme.dp(ctx, 8f)).apply {
                topMargin = UiTheme.dp(ctx, 10f)
            }
        )

        // Recessed saved path box
        val routeBox = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            background = UiTheme.rounded(ctx, UiTheme.SURFACE_LOWEST, UiTheme.OUTLINE_VARIANT, 8f, 1f)
            setPadding(UiTheme.dp(ctx, 12f), UiTheme.dp(ctx, 10f), UiTheme.dp(ctx, 12f), UiTheme.dp(ctx, 10f))
        }
        val routeCaption = TextView(ctx).apply {
            text = tr("Caminho salvo", "Saved path")
            textSize = 11f
            setTextColor(UiTheme.OUTLINE)
        }
        gamePathText = TextView(ctx).apply {
            text = tr(
                "Nenhum arquivo selecionado. Toque em \"Selecionar ISO / RVZ\".",
                "No file selected. Tap \"Select ISO / RVZ\"."
            )
            textSize = 11.5f
            typeface = Typeface.MONOSPACE
            setTextColor(UiTheme.ON_SURFACE)
            maxLines = 3
            ellipsize = TextUtils.TruncateAt.MIDDLE
            setPadding(0, UiTheme.dp(ctx, 4f), 0, 0)
        }
        routeBox.addView(routeCaption)
        routeBox.addView(gamePathText)
        leftCard.addView(
            routeBox,
            LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f).apply {
                topMargin = UiTheme.dp(ctx, 12f)
                bottomMargin = UiTheme.dp(ctx, 12f)
            }
        )

        // Bottom row inside left card: Trocar ISO / Configurações
        val leftBtns = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        pickGameBtn = UiTheme.makeActionBtn(
            ctx, tr("Selecionar ISO / RVZ", "Select ISO / RVZ"),
            fillColor = UiTheme.SURFACE_HIGH, textColor = UiTheme.ON_SURFACE,
            strokeColor = UiTheme.OUTLINE_VARIANT, radiusDp = 8f, padHDp = 12f, padVDp = 12f
        ) { openGamePicker() }
        settingsBtn = UiTheme.makeActionBtn(
            ctx, tr("Configurações", "Settings"),
            fillColor = UiTheme.SURFACE_HIGH, textColor = UiTheme.ON_SURFACE,
            strokeColor = UiTheme.OUTLINE_VARIANT, radiusDp = 8f, padHDp = 12f, padVDp = 12f
        ) { openSettingsOverlay() }
        leftBtns.addView(pickGameBtn, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        leftBtns.addView(
            settingsBtn,
            LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
                leftMargin = UiTheme.dp(ctx, 10f)
            }
        )
        leftCard.addView(leftBtns)

        // RIGHT COLUMN: Hero Rodar jogo + Backup de saves (.ZIP)
        val rightCol = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
        }

        runGameBtn = UiTheme.makeActionBtn(
            ctx, tr("▶   Rodar jogo", "▶   Launch game"),
            fillColor = UiTheme.PRIMARY, textColor = UiTheme.ON_PRIMARY,
            strokeColor = 0, radiusDp = 10f, padHDp = 18f, padVDp = 18f, textSizeSp = 17f
        ) { tryStartGame() }
        rightCol.addView(
            runGameBtn,
            LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f)
        )

        val backupCard = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            background = UiTheme.rounded(ctx, UiTheme.SURFACE_LOW, UiTheme.OUTLINE_VARIANT, 10f, 1f)
            setPadding(UiTheme.dp(ctx, 14f), UiTheme.dp(ctx, 12f), UiTheme.dp(ctx, 14f), UiTheme.dp(ctx, 12f))
        }
        val backupHdr = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, 0, 0, UiTheme.dp(ctx, 10f))
        }
        val backupTitle = TextView(ctx).apply {
            text = tr("Backup de saves", "Save backup")
            textSize = 14f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(UiTheme.ON_SURFACE)
        }
        val backupTag = TextView(ctx).apply {
            text = ".ZIP"
            textSize = 11.5f
            typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
            setTextColor(UiTheme.SECONDARY)
        }
        backupHdr.addView(backupTitle, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        backupHdr.addView(backupTag)
        backupCard.addView(backupHdr)

        val backupBtns = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
        }
        exportSavesBtn = UiTheme.makeActionBtn(
            ctx, tr("Exportar", "Export"),
            fillColor = UiTheme.SURFACE_HIGH, textColor = UiTheme.ON_SURFACE,
            strokeColor = UiTheme.OUTLINE_VARIANT, radiusDp = 8f, padHDp = 10f, padVDp = 11f, textSizeSp = 12.5f
        ) { launchExportSaves() }
        importSavesBtn = UiTheme.makeActionBtn(
            ctx, tr("Importar", "Import"),
            fillColor = UiTheme.SURFACE_HIGH, textColor = UiTheme.ON_SURFACE,
            strokeColor = UiTheme.OUTLINE_VARIANT, radiusDp = 8f, padHDp = 10f, padVDp = 11f, textSizeSp = 12.5f
        ) { launchImportSaves() }
        backupBtns.addView(exportSavesBtn, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        backupBtns.addView(
            importSavesBtn,
            LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
                leftMargin = UiTheme.dp(ctx, 8f)
            }
        )
        backupCard.addView(backupBtns)

        rightCol.addView(
            backupCard,
            LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = UiTheme.dp(ctx, 12f) }
        )

        body.addView(leftCard, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, 1.38f))
        body.addView(
            rightCol,
            LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, 1.0f).apply {
                leftMargin = UiTheme.dp(ctx, 14f)
            }
        )
        root.addView(body, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f))

        // Legal footer strip
        root.addView(UiTheme.divider(ctx))
        val footer = TextView(ctx).apply {
            text = tr(
                "Use apenas sua própria cópia do disco (.iso, .rvz, .wbfs, .gcm ou .dol).",
                "Use only your own disc copy (.iso, .rvz, .wbfs, .gcm, or .dol)."
            )
            textSize = 11f
            gravity = Gravity.CENTER
            setTextColor(UiTheme.OUTLINE)
            setBackgroundColor(UiTheme.SURFACE)
            setPadding(UiTheme.dp(ctx, 16f), UiTheme.dp(ctx, 7f), UiTheme.dp(ctx, 16f), UiTheme.dp(ctx, 7f))
        }
        root.addView(footer)
        return root
    }

    private fun loadSettings() {
        val s = AppPreferences.load(this)
        prefGfxBackend = s.gfxBackend
        prefEfbScale = s.efbScale
        prefAspectMode = s.aspectMode
        prefShowFps = s.showFps
        prefOverlayOpacity = s.overlayOpacity
        prefCpuClockPct = s.cpuClockPct
        prefVbiSkip = s.vbiSkip
        prefGpuTexDecode = s.gpuTexDecode
        prefAdpfEnabled = s.adpfEnabled
        prefControllerProfile = s.controllerProfile
        prefAudioStretch = s.audioStretch
        prefAudioVolume = s.audioVolume
        prefAudioLatencyMs = s.audioLatencyMs
        prefStickDeadzonePct = s.stickDeadzonePct
        prefHapticFeedback = s.hapticFeedback
        prefGameRumble = s.gameRumble
        prefRumbleIntensityPct = s.rumbleIntensityPct
        prefGamepadHotkeys = s.gamepadHotkeys
        prefAudioFocusPause = s.audioFocusPause
        prefDisplayCutout = s.displayCutout
        prefMsaaLevel = s.msaaLevel
        prefHiresTextures = s.hiresTextures
        prefCacheHiresTextures = s.cacheHiresTextures
        prefEnableCheats = s.enableCheats
        prefShowTouchZ = s.showTouchZ
        prefShowTouchDpad = s.showTouchDpad
        prefShowTouchCstick = s.showTouchCstick
        prefGraphicsProfile = s.graphicsProfile
        prefShaderMode = s.shaderMode
        prefAnisotropyLevel = s.anisotropyLevel
        prefWidescreenHack = s.widescreenHack
        prefVsync = s.vsync
        prefTelemetryMode = s.telemetryMode
        prefPerfLogCsv = s.perfLogCsv
        prefAutoSaveExit = s.autoSaveExit
        prefEnglish = s.english
        AppStrings.isEnglish = prefEnglish
        reloadGamepadBindings()
    }

    private fun rebuildUiForLanguage() {
        fun swapView(oldView: View, newView: View) {
            val idx = rootLayout.indexOfChild(oldView)
            val lp = oldView.layoutParams
            val vis = oldView.visibility
            if (idx >= 0) {
                rootLayout.removeViewAt(idx)
                newView.visibility = vis
                rootLayout.addView(newView, idx, lp)
            }
        }
        val newEditorCtrl = buildEditorControlsOverlay()
        swapView(editorControlsOverlay, newEditorCtrl)
        editorControlsOverlay = newEditorCtrl

        val newInGameMenu = buildInGameMenuOverlay()
        swapView(inGameMenuOverlay, newInGameMenu)
        inGameMenuOverlay = newInGameMenu

        val newStateSlots = buildStateSlotsOverlay()
        swapView(stateSlotsOverlay, newStateSlots)
        stateSlotsOverlay = newStateSlots

        val newLauncher = buildLauncherScreen()
        swapView(launcherScreen, newLauncher)
        launcherScreen = newLauncher

        val newSettings = buildSettingsOverlay()
        swapView(settingsOverlay, newSettings)
        settingsOverlay = newSettings

        val newRemap = buildGamepadRemapOverlay()
        swapView(gamepadRemapOverlay, newRemap)
        gamepadRemapOverlay = newRemap

        inGameSettingsBtn.contentDescription = tr("Menu rápido", "Quick menu")
        editorGridView.invalidate()
        updateLauncherUI()
        hideSystemUI()
    }

    private fun applyNativeSettingsNow(gfxOverride: String? = null) {
        val effectiveGfx = gfxOverride ?: intent?.getStringExtra("gfx_backend") ?: prefGfxBackend
        nativeApplySettings(
            effectiveGfx,
            prefEfbScale,
            prefAspectMode,
            false, // Telemetry handled cleanly by native HUD pill
            prefCpuClockPct,
            prefVbiSkip,
            prefGpuTexDecode,
            prefControllerProfile,
            prefAudioStretch,
            prefAudioVolume,
            prefAudioLatencyMs,
            prefGraphicsProfile,
            prefShaderMode,
            prefAnisotropyLevel,
            prefWidescreenHack,
            prefVsync,
            prefPerfLogCsv,
            prefMsaaLevel,
            prefHiresTextures,
            prefCacheHiresTextures,
            prefEnableCheats
        )
        if (::inGameTelemetryPill.isInitialized) {
            updateTelemetryPill()
        }
    }

    private fun applyExtraHudButtonsVisibility() {
        touchControlViews[ControlLayoutManager.CTRL_Z]?.visibility =
            if (prefShowTouchZ) View.VISIBLE else View.GONE
        touchControlViews[ControlLayoutManager.CTRL_DPAD]?.visibility =
            if (prefShowTouchDpad) View.VISIBLE else View.GONE
        touchControlViews[ControlLayoutManager.CTRL_CSTICK]?.visibility =
            if (prefShowTouchCstick) View.VISIBLE else View.GONE
    }

    private fun pushTouchSticks() {
        nativeSetStick(touchMainX, touchMainY, touchCX, touchCY)
    }

    private fun triggerHaptic(view: View) {
        if (prefHapticFeedback) {
            view.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)
        }
    }

    private fun saveSettings() {
        AppPreferences.save(
            this,
            AppSettings(
                gfxBackend = prefGfxBackend,
                efbScale = prefEfbScale,
                aspectMode = prefAspectMode,
                showFps = prefShowFps,
                overlayOpacity = prefOverlayOpacity,
                cpuClockPct = prefCpuClockPct,
                vbiSkip = prefVbiSkip,
                gpuTexDecode = prefGpuTexDecode,
                adpfEnabled = prefAdpfEnabled,
                controllerProfile = prefControllerProfile,
                audioStretch = prefAudioStretch,
                audioVolume = prefAudioVolume,
                audioLatencyMs = prefAudioLatencyMs,
                stickDeadzonePct = prefStickDeadzonePct,
                hapticFeedback = prefHapticFeedback,
                gameRumble = prefGameRumble,
                rumbleIntensityPct = prefRumbleIntensityPct,
                gamepadHotkeys = prefGamepadHotkeys,
                audioFocusPause = prefAudioFocusPause,
                displayCutout = prefDisplayCutout,
                msaaLevel = prefMsaaLevel,
                hiresTextures = prefHiresTextures,
                cacheHiresTextures = prefCacheHiresTextures,
                enableCheats = prefEnableCheats,
                showTouchZ = prefShowTouchZ,
                showTouchDpad = prefShowTouchDpad,
                showTouchCstick = prefShowTouchCstick,
                graphicsProfile = prefGraphicsProfile,
                shaderMode = prefShaderMode,
                anisotropyLevel = prefAnisotropyLevel,
                widescreenHack = prefWidescreenHack,
                vsync = prefVsync,
                telemetryMode = prefTelemetryMode,
                perfLogCsv = prefPerfLogCsv,
                autoSaveExit = prefAutoSaveExit,
                english = prefEnglish
            )
        )
        if (::launcherHeaderBadge.isInitialized) {
            launcherHeaderBadge.text = formatHeaderBadge()
        }
        if (::discMetaText.isInitialized) {
            discMetaText.text = formatDiscMeta(selectedGame)
        }
        if (::settingsSummaryBadge.isInitialized) {
            settingsSummaryBadge.text = formatSettingsSummary()
        }
        if (::touchOverlay.isInitialized) {
            touchOverlay.alpha = prefOverlayOpacity / 100f
            applyExtraHudButtonsVisibility()
        }
    }

    private fun reloadGamepadBindings() {
        val prefs = getSharedPreferences(PREFS_NAME, MODE_PRIVATE)
        gamepadBindings.clear()
        gamepadBindings.putAll(ControlLayoutManager.loadGamepadBindings(prefs))
        gamepadKeyToButton.clear()
        for ((btnId, keyCode) in gamepadBindings) {
            gamepadKeyToButton[keyCode] = btnId
        }
        if (KeyEvent.KEYCODE_BUTTON_Z !in gamepadKeyToButton) {
            gamepadKeyToButton[KeyEvent.KEYCODE_BUTTON_Z] = BTN_Z
        }
    }

    private fun formatHeaderBadge(): String {
        val backend = if (prefGfxBackend == "OGL") "OPENGL ES" else "VULKAN"
        return "ARM64  •  JITARM64  •  $backend"
    }

    private fun formatSettingsSummary(): String {
        val backend = if (prefGfxBackend == "OGL") "OpenGL ES" else "Vulkan"
        val res = when (prefEfbScale) {
            2 -> "2x (720p)"
            3 -> "3x (1080p)"
            else -> "1x (480p)"
        }
        val cpu = if (prefCpuClockPct != 100) "  •  CPU ${prefCpuClockPct}%" else ""
        return "$backend  •  $res$cpu"
    }

    private fun formatDiscMeta(game: SelectedGame?): String {
        val backend = if (prefGfxBackend == "OGL") "OpenGL ES" else "Vulkan"
        val aspect = when (prefAspectMode) {
            0 -> "Auto"
            1 -> "16:9"
            2 -> "4:3"
            3 -> "20:9"
            else -> "16:9"
        }
        val clock = if (prefCpuClockPct != 100) "  •  CPU ${prefCpuClockPct}%" else ""
        return if (game != null && game.sizeBytes > 0L) {
            val sizeMb = game.sizeBytes / (1024.0 * 1024.0)
            "%.1f MB  •  %s %dx  •  %s%s".format(sizeMb, backend, prefEfbScale, aspect, clock)
        } else {
            "$backend ${prefEfbScale}x  •  $aspect$clock"
        }
    }

    // -------------------------------------------------------------------------
    // 2. CONFIGURAÇÕES — Left Category Rail (Vídeo / Desempenho / Controles)
    // -------------------------------------------------------------------------
    private fun openSettingsOverlay() {
        if (::settingsSummaryBadge.isInitialized) {
            settingsSummaryBadge.text = formatSettingsSummary()
        }
        settingsOverlay.visibility = View.VISIBLE
    }

    private fun buildSettingsOverlay(): FrameLayout {
        val ctx = this
        val backdrop = FrameLayout(ctx).apply {
            setBackgroundColor(UiTheme.SURFACE)
            isClickable = true
            isFocusable = true
        }

        val shell = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
        }

        // Top Header
        val header = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setBackgroundColor(UiTheme.SURFACE)
            setPadding(UiTheme.dp(ctx, 20f), UiTheme.dp(ctx, 10f), UiTheme.dp(ctx, 20f), UiTheme.dp(ctx, 10f))
        }
        val heading = TextView(ctx).apply {
            text = tr("Configurações", "Settings")
            textSize = 18f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(UiTheme.ON_SURFACE)
        }
        settingsSummaryBadge = TextView(ctx).apply {
            text = formatSettingsSummary()
            textSize = 12f
            typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
            setTextColor(UiTheme.SECONDARY)
            setPadding(UiTheme.dp(ctx, 14f), 0, 0, 0)
        }
        val hdrLeft = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        hdrLeft.addView(heading)
        hdrLeft.addView(settingsSummaryBadge)

        val closeBtn = UiTheme.makeActionBtn(
            ctx, tr("Fechar", "Close"),
            fillColor = UiTheme.SURFACE_HIGH, textColor = UiTheme.ON_SURFACE,
            strokeColor = UiTheme.OUTLINE_VARIANT, radiusDp = 8f, padHDp = 18f, padVDp = 9f, textSizeSp = 12.5f
        ) {
            applyNativeSettingsNow()
            backdrop.visibility = View.GONE
        }

        header.addView(hdrLeft, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        header.addView(closeBtn)
        shell.addView(header)
        shell.addView(UiTheme.divider(ctx))

        // Split Body: Left Category Rail + Right Content Pane
        val split = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
        }

        val leftRail = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(UiTheme.SURFACE_LOWEST)
            setPadding(UiTheme.dp(ctx, 10f), UiTheme.dp(ctx, 12f), UiTheme.dp(ctx, 10f), UiTheme.dp(ctx, 12f))
        }
        val railDivider = View(ctx).apply {
            setBackgroundColor(UiTheme.OUTLINE_VARIANT)
        }

        val rightScroll = ScrollView(ctx).apply {
            setBackgroundColor(UiTheme.BG)
        }
        val rightContainer = FrameLayout(ctx).apply {
            setPadding(UiTheme.dp(ctx, 16f), UiTheme.dp(ctx, 14f), UiTheme.dp(ctx, 16f), UiTheme.dp(ctx, 14f))
        }

        // --- TAB 1: VÍDEO ---
        val panelVideo = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
        }
        val videoCoreCard = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            background = UiTheme.rounded(ctx, UiTheme.SURFACE_CONTAINER, UiTheme.OUTLINE_VARIANT, 10f, 1f)
            setPadding(UiTheme.dp(ctx, 16f), UiTheme.dp(ctx, 14f), UiTheme.dp(ctx, 16f), UiTheme.dp(ctx, 14f))
        }

        // Backend gráfico
        val backendRow = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, 0, 0, UiTheme.dp(ctx, 12f))
        }
        val backendInfo = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL }
        backendInfo.addView(TextView(ctx).apply {
            text = tr("Backend gráfico", "Graphics backend")
            textSize = 14.5f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(UiTheme.ON_SURFACE)
        })
        backendInfo.addView(TextView(ctx).apply {
            text = tr(
                "Vulkan reduz latência; use OpenGL ES se notar artefatos.",
                "Vulkan lowers latency; switch to OpenGL ES if you see artifacts."
            )
            textSize = 11.5f
            setTextColor(UiTheme.ON_SURFACE_VARIANT)
            setPadding(0, UiTheme.dp(ctx, 2f), UiTheme.dp(ctx, 12f), 0)
        })
        val backendSeg = UiTheme.makeSegmented(
            ctx,
            listOf("Vulkan" to "Vulkan", "OpenGL ES" to "OGL"),
            getSelected = { prefGfxBackend }
        ) {
            prefGfxBackend = it
            saveSettings()
        }
        backendRow.addView(backendInfo, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        backendRow.addView(backendSeg, LinearLayout.LayoutParams(UiTheme.dp(ctx, 210f), LinearLayout.LayoutParams.WRAP_CONTENT))
        videoCoreCard.addView(backendRow)
        videoCoreCard.addView(UiTheme.divider(ctx))

        // Resolução interna
        val resHdr = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, UiTheme.dp(ctx, 12f), 0, UiTheme.dp(ctx, 8f))
        }
        resHdr.addView(TextView(ctx).apply {
            text = tr("Resolução interna", "Internal resolution")
            textSize = 14.5f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(UiTheme.ON_SURFACE)
        }, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        resHdr.addView(TextView(ctx).apply {
            text = tr("1x prioriza 60 FPS; 2x equilibra nitidez em 3D.", "1x prioritizes 60 FPS; 2x balances 3D clarity.")
            textSize = 11.5f
            setTextColor(UiTheme.ON_SURFACE_VARIANT)
        })
        videoCoreCard.addView(resHdr)
        val resSeg = UiTheme.makeSegmented(
            ctx,
            listOf("1x 480p" to 1, "2x 720p" to 2, "3x 1080p" to 3),
            getSelected = { prefEfbScale },
            mono = true
        ) {
            prefEfbScale = it
            saveSettings()
        }
        videoCoreCard.addView(
            resSeg,
            LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
                bottomMargin = UiTheme.dp(ctx, 12f)
            }
        )
        videoCoreCard.addView(UiTheme.divider(ctx))

        // Proporção da tela
        val aspHdr = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, UiTheme.dp(ctx, 12f), 0, UiTheme.dp(ctx, 8f))
        }
        aspHdr.addView(TextView(ctx).apply {
            text = tr("Proporção da tela", "Aspect ratio")
            textSize = 14.5f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(UiTheme.ON_SURFACE)
        }, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        aspHdr.addView(TextView(ctx).apply {
            text = tr("Enquadramento do quadro no visor.", "How the game frame fits the screen.")
            textSize = 11.5f
            setTextColor(UiTheme.ON_SURFACE_VARIANT)
        })
        videoCoreCard.addView(aspHdr)
        val aspSeg = UiTheme.makeSegmented(
            ctx,
            listOf("16:9" to 1, tr("20:9 / Cheia", "20:9 / Full") to 3, "Auto" to 0, "4:3" to 2),
            getSelected = { prefAspectMode },
            mono = true
        ) {
            prefAspectMode = it
            saveSettings()
            applyNativeSettingsNow()
        }
        videoCoreCard.addView(aspSeg)
        panelVideo.addView(videoCoreCard)

        // Card 2 em Vídeo: Precisão, Shaders, Anisotrópico, Widescreen Hack e VSync
        val videoAdvCard = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            background = UiTheme.rounded(ctx, UiTheme.SURFACE_CONTAINER, UiTheme.OUTLINE_VARIANT, 10f, 1f)
            setPadding(UiTheme.dp(ctx, 16f), UiTheme.dp(ctx, 14f), UiTheme.dp(ctx, 16f), UiTheme.dp(ctx, 10f))
        }
        videoAdvCard.addView(TextView(ctx).apply {
            text = tr("Perfil de precisão gráfica", "Graphics accuracy preset")
            textSize = 14.5f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(UiTheme.ON_SURFACE)
        })
        videoAdvCard.addView(TextView(ctx).apply {
            text = tr(
                "Desempenho ativa hacks de EFB/XFB; Precisão corrige efeitos e minimapas.",
                "Performance enables EFB/XFB hacks; Accuracy fixes effects and minimaps."
            )
            textSize = 11.5f
            setTextColor(UiTheme.ON_SURFACE_VARIANT)
            setPadding(0, UiTheme.dp(ctx, 2f), 0, UiTheme.dp(ctx, 8f))
        })
        videoAdvCard.addView(
            UiTheme.makeSegmented(
                ctx,
                listOf(
                    tr("Desempenho", "Performance") to 0,
                    tr("Equilibrado", "Balanced") to 1,
                    tr("Precisão", "Accuracy") to 2
                ),
                getSelected = { prefGraphicsProfile }
            ) {
                prefGraphicsProfile = it
                saveSettings()
            },
            LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
                bottomMargin = UiTheme.dp(ctx, 12f)
            }
        )
        videoAdvCard.addView(UiTheme.divider(ctx))

        videoAdvCard.addView(TextView(ctx).apply {
            text = tr("Compilação de shaders", "Shader compilation")
            textSize = 14.5f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(UiTheme.ON_SURFACE)
            setPadding(0, UiTheme.dp(ctx, 12f), 0, UiTheme.dp(ctx, 2f))
        })
        videoAdvCard.addView(TextView(ctx).apply {
            text = tr(
                "Assíncrono evita travadas; Híbrido usa Ubershaders em GPUs mais fortes.",
                "Async avoids stutters; Hybrid uses Ubershaders on faster GPUs."
            )
            textSize = 11.5f
            setTextColor(UiTheme.ON_SURFACE_VARIANT)
            setPadding(0, 0, 0, UiTheme.dp(ctx, 8f))
        })
        videoAdvCard.addView(
            UiTheme.makeSegmented(
                ctx,
                listOf(
                    tr("Assíncrono", "Async") to 0,
                    tr("Híbrido", "Hybrid") to 1,
                    tr("Síncrono", "Sync") to 2
                ),
                getSelected = { prefShaderMode }
            ) {
                prefShaderMode = it
                saveSettings()
            },
            LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
                bottomMargin = UiTheme.dp(ctx, 12f)
            }
        )
        videoAdvCard.addView(UiTheme.divider(ctx))

        videoAdvCard.addView(TextView(ctx).apply {
            text = tr("Filtro anisotrópico", "Anisotropic filtering")
            textSize = 14.5f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(UiTheme.ON_SURFACE)
            setPadding(0, UiTheme.dp(ctx, 12f), 0, UiTheme.dp(ctx, 2f))
        })
        videoAdvCard.addView(TextView(ctx).apply {
            text = tr(
                "Melhora nitidez de texturas em ângulo (pistas e pisos).",
                "Sharpens textures viewed at steep angles (tracks and floors)."
            )
            textSize = 11.5f
            setTextColor(UiTheme.ON_SURFACE_VARIANT)
            setPadding(0, 0, 0, UiTheme.dp(ctx, 8f))
        })
        videoAdvCard.addView(
            UiTheme.makeSegmented(
                ctx,
                listOf("1x" to 0, "2x" to 1, "4x" to 2, "8x" to 3, "16x" to 4),
                getSelected = { prefAnisotropyLevel },
                mono = true
            ) {
                prefAnisotropyLevel = it
                saveSettings()
            },
            LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
                bottomMargin = UiTheme.dp(ctx, 10f)
            }
        )

        fun addVideoToggle(title: String, desc: String, initial: Boolean, onChange: (Boolean) -> Unit) {
            videoAdvCard.addView(UiTheme.divider(ctx))
            val row = LinearLayout(ctx).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(0, UiTheme.dp(ctx, 11f), 0, UiTheme.dp(ctx, 11f))
            }
            val info = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL }
            info.addView(TextView(ctx).apply {
                text = title
                textSize = 14f
                typeface = Typeface.DEFAULT_BOLD
                setTextColor(UiTheme.ON_SURFACE)
            })
            info.addView(TextView(ctx).apply {
                text = desc
                textSize = 11.5f
                setTextColor(UiTheme.ON_SURFACE_VARIANT)
                setPadding(0, UiTheme.dp(ctx, 2f), UiTheme.dp(ctx, 12f), 0)
            })
            val sw = UiTheme.makeSwitch(ctx, initial) {
                onChange(it)
                saveSettings()
            }
            row.addView(info, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
            row.addView(sw)
            videoAdvCard.addView(row)
        }

        addVideoToggle(
            "Widescreen Hack",
            tr("Expande a câmera 3D para 16:9 em jogos 4:3.", "Expands 3D camera to 16:9 in 4:3 games."),
            prefWidescreenHack
        ) { prefWidescreenHack = it }
        addVideoToggle(
            "VSync",
            tr("Sincroniza quadros com a tela (pode aumentar leve atraso).", "Syncs frames with display (may add slight input lag)."),
            prefVsync
        ) { prefVsync = it }

        videoAdvCard.addView(UiTheme.divider(ctx))
        videoAdvCard.addView(TextView(ctx).apply {
            text = "Anti-Aliasing (MSAA)"
            textSize = 14.5f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(UiTheme.ON_SURFACE)
            setPadding(0, UiTheme.dp(ctx, 12f), 0, UiTheme.dp(ctx, 2f))
        })
        videoAdvCard.addView(TextView(ctx).apply {
            text = tr(
                "Suaviza serrilhados em GPUs mais fortes (pode reduzir FPS em Mali).",
                "Smooths jagged edges on faster GPUs (may lower FPS on Mali)."
            )
            textSize = 11.5f
            setTextColor(UiTheme.ON_SURFACE_VARIANT)
            setPadding(0, 0, 0, UiTheme.dp(ctx, 8f))
        })
        videoAdvCard.addView(
            UiTheme.makeSegmented(
                ctx,
                listOf(tr("Desligado", "Off") to 0, "2x MSAA" to 1, "4x MSAA" to 2),
                getSelected = { prefMsaaLevel },
                mono = true
            ) {
                prefMsaaLevel = it
                saveSettings()
            },
            LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
                bottomMargin = UiTheme.dp(ctx, 12f)
            }
        )

        addVideoToggle(
            tr("Texturas HD (Custom Textures)", "HD Texture Packs"),
            tr("Carrega texturas personalizadas de user/Load/Textures/.", "Loads custom texture packs from user/Load/Textures/."),
            prefHiresTextures
        ) { prefHiresTextures = it }
        addVideoToggle(
            tr("Pré-carregar texturas HD na RAM", "Prefetch HD textures to RAM"),
            tr("Evita engasgos ao carregar texturas HD (usa mais memória RAM).", "Avoids stutters with HD textures (uses more RAM)."),
            prefCacheHiresTextures
        ) { prefCacheHiresTextures = it }
        addVideoToggle(
            tr("Patches / Códigos Gecko (Cheats)", "Gecko Patches / Cheats"),
            tr("Ativa códigos .ini em user/GameSettings/ (ex.: patches 16:9/20:9 e câmera).", "Enables .ini codes in user/GameSettings/ (e.g., 16:9/20:9 HUD & camera patches)."),
            prefEnableCheats
        ) { prefEnableCheats = it }

        videoAdvCard.addView(UiTheme.divider(ctx))
        val modButtonsRow = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(0, UiTheme.dp(ctx, 12f), 0, UiTheme.dp(ctx, 4f))
        }
        val importTexBtn = UiTheme.makeActionBtn(
            ctx,
            tr("Importar Texturas (.zip)", "Import Textures (.zip)"),
            fillColor = UiTheme.SURFACE_HIGH,
            textColor = UiTheme.ON_SURFACE,
            strokeColor = UiTheme.OUTLINE_VARIANT,
            radiusDp = 8f,
            padHDp = 12f,
            padVDp = 9f,
            textSizeSp = 12f
        ) { launchImportTextures() }
        val importPatchBtn = UiTheme.makeActionBtn(
            ctx,
            tr("Importar Patch (.ini)", "Import Patch (.ini)"),
            fillColor = UiTheme.SURFACE_HIGH,
            textColor = UiTheme.ON_SURFACE,
            strokeColor = UiTheme.OUTLINE_VARIANT,
            radiusDp = 8f,
            padHDp = 12f,
            padVDp = 9f,
            textSizeSp = 12f
        ) { launchImportPatch() }
        modButtonsRow.addView(importTexBtn, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        modButtonsRow.addView(
            importPatchBtn,
            LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
                leftMargin = UiTheme.dp(ctx, 10f)
            }
        )
        videoAdvCard.addView(modButtonsRow)

        panelVideo.addView(
            videoAdvCard,
            LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
                topMargin = UiTheme.dp(ctx, 12f)
            }
        )

        // --- TAB 2: DESEMPENHO ---
        val panelPerf = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            background = UiTheme.rounded(ctx, UiTheme.SURFACE_CONTAINER, UiTheme.OUTLINE_VARIANT, 10f, 1f)
            setPadding(UiTheme.dp(ctx, 16f), UiTheme.dp(ctx, 12f), UiTheme.dp(ctx, 16f), UiTheme.dp(ctx, 12f))
            visibility = View.GONE
        }

        // Clock da CPU stepper
        val clockRow = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, UiTheme.dp(ctx, 4f), 0, UiTheme.dp(ctx, 12f))
        }
        val clockInfo = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL }
        clockInfo.addView(TextView(ctx).apply {
            text = tr("Clock da CPU", "CPU Clock")
            textSize = 14.5f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(UiTheme.ON_SURFACE)
        })
        clockInfo.addView(TextView(ctx).apply {
            text = tr(
                "60%–100% emulado (70%–80% ajuda celulares intermediários).",
                "60%–100% emulated clock (70%–80% helps mid-range phones)."
            )
            textSize = 11.5f
            setTextColor(UiTheme.ON_SURFACE_VARIANT)
            setPadding(0, UiTheme.dp(ctx, 2f), UiTheme.dp(ctx, 10f), 0)
        })
        val clockStepper = UiTheme.makeStepper(
            ctx,
            getValueText = { "${prefCpuClockPct}%" },
            onMinus = {
                prefCpuClockPct = (prefCpuClockPct - 10).coerceIn(60, 100)
                saveSettings()
            },
            onPlus = {
                prefCpuClockPct = (prefCpuClockPct + 10).coerceIn(60, 100)
                saveSettings()
            }
        )
        clockRow.addView(clockInfo, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        clockRow.addView(clockStepper)
        panelPerf.addView(clockRow)

        fun addToggleRow(parent: LinearLayout, title: String, desc: String, initial: Boolean, onChange: (Boolean) -> Unit) {
            parent.addView(UiTheme.divider(ctx))
            val row = LinearLayout(ctx).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(0, UiTheme.dp(ctx, 11f), 0, UiTheme.dp(ctx, 11f))
            }
            val info = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL }
            info.addView(TextView(ctx).apply {
                text = title
                textSize = 14f
                typeface = Typeface.DEFAULT_BOLD
                setTextColor(UiTheme.ON_SURFACE)
            })
            info.addView(TextView(ctx).apply {
                text = desc
                textSize = 11.5f
                setTextColor(UiTheme.ON_SURFACE_VARIANT)
                setPadding(0, UiTheme.dp(ctx, 2f), UiTheme.dp(ctx, 12f), 0)
            })
            val sw = UiTheme.makeSwitch(ctx, initial) {
                onChange(it)
                saveSettings()
            }
            row.addView(info, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
            row.addView(sw)
            parent.addView(row)
        }

        addToggleRow(
            panelPerf, "VBI Skip",
            tr("Menos engasgos de áudio abaixo de 60 FPS.", "Reduces audio stutter below 60 FPS."),
            prefVbiSkip
        ) { prefVbiSkip = it }
        addToggleRow(
            panelPerf, tr("Texturas na GPU", "GPU Texture Decoding"),
            tr("Acelera carregamento em Adreno e Mali compatíveis.", "Speeds up texture loading on supported Adreno/Mali GPUs."),
            prefGpuTexDecode
        ) { prefGpuTexDecode = it }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            addToggleRow(
                panelPerf, tr("Modo ADPF", "ADPF Performance Mode"),
                tr("Prioridade térmica e de clock no Android 12+.", "Thermal and clock hint priority on Android 12+."),
                prefAdpfEnabled
            ) { prefAdpfEnabled = it }
        }
        // Telemetria na tela (Desligado / FPS / Completo)
        panelPerf.addView(UiTheme.divider(ctx))
        panelPerf.addView(TextView(ctx).apply {
            text = tr("Telemetria na tela", "On-screen telemetry")
            textSize = 14f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(UiTheme.ON_SURFACE)
            setPadding(0, UiTheme.dp(ctx, 11f), 0, UiTheme.dp(ctx, 2f))
        })
        panelPerf.addView(TextView(ctx).apply {
            text = tr(
                "Pílula de FPS, velocidade (%) e temperatura no topo direito.",
                "Top-right pill showing FPS, speed (%), and temperature."
            )
            textSize = 11.5f
            setTextColor(UiTheme.ON_SURFACE_VARIANT)
            setPadding(0, 0, 0, UiTheme.dp(ctx, 8f))
        })
        panelPerf.addView(
            UiTheme.makeSegmented(
                ctx,
                listOf(tr("Desligado", "Off") to 0, "FPS" to 1, tr("Completo", "Full") to 2),
                getSelected = { prefTelemetryMode }
            ) {
                prefTelemetryMode = it
                prefShowFps = (it > 0)
                saveSettings()
            },
            LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
                bottomMargin = UiTheme.dp(ctx, 10f)
            }
        )

        addToggleRow(
            panelPerf, tr("Auto-Save ao sair", "Auto-Save on exit"),
            tr("Salva automaticamente no slot Auto-Save ao voltar ao Launcher.", "Automatically saves to the Auto-Save slot when returning to Launcher."),
            prefAutoSaveExit
        ) { prefAutoSaveExit = it }

        addToggleRow(
            panelPerf, tr("Log de diagnóstico (CSV)", "Diagnostic log (CSV)"),
            tr("Grava métricas a 1 Hz em perf_diag_latest.csv para análise.", "Records 1 Hz metrics to perf_diag_latest.csv for profiling."),
            prefPerfLogCsv
        ) { prefPerfLogCsv = it }

        panelPerf.addView(
            UiTheme.makeActionBtn(
                ctx, tr("Exportar último log CSV", "Export latest CSV log"),
                fillColor = UiTheme.SURFACE_HIGH, textColor = UiTheme.SECONDARY,
                strokeColor = UiTheme.OUTLINE_VARIANT, radiusDp = 8f, padHDp = 14f, padVDp = 10f, textSizeSp = 12.5f
            ) { launchExportDiagCsv() },
            LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
                topMargin = UiTheme.dp(ctx, 4f)
                bottomMargin = UiTheme.dp(ctx, 4f)
            }
        )

        // Manutenção: Limpar cache de shaders & Limpar cópia local antiga
        panelPerf.addView(UiTheme.divider(ctx))
        val maintRow = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(0, UiTheme.dp(ctx, 10f), 0, UiTheme.dp(ctx, 4f))
        }
        val clearShadersBtn = UiTheme.makeActionBtn(
            ctx, tr("Limpar cache de shaders", "Clear shader cache"),
            fillColor = UiTheme.SURFACE_HIGH, textColor = UiTheme.ON_SURFACE,
            strokeColor = UiTheme.OUTLINE_VARIANT, radiusDp = 8f, padHDp = 10f, padVDp = 10f, textSizeSp = 12f
        ) { clearShaderCache() }
        val clearCopyBtn = UiTheme.makeActionBtn(
            ctx, tr("Limpar cópias locais", "Clear local copies"),
            fillColor = UiTheme.SURFACE_HIGH, textColor = UiTheme.ON_SURFACE,
            strokeColor = UiTheme.OUTLINE_VARIANT, radiusDp = 8f, padHDp = 10f, padVDp = 10f, textSizeSp = 12f
        ) { clearUnusedLocalDiscCopies() }
        maintRow.addView(clearShadersBtn, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        maintRow.addView(
            clearCopyBtn,
            LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
                leftMargin = UiTheme.dp(ctx, 8f)
            }
        )
        panelPerf.addView(maintRow)

        // --- TAB 3: ÁUDIO ---
        val panelAudio = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            background = UiTheme.rounded(ctx, UiTheme.SURFACE_CONTAINER, UiTheme.OUTLINE_VARIANT, 10f, 1f)
            setPadding(UiTheme.dp(ctx, 16f), UiTheme.dp(ctx, 12f), UiTheme.dp(ctx, 16f), UiTheme.dp(ctx, 12f))
            visibility = View.GONE
        }

        // Audio Stretching toggle (first row without top divider)
        val stretchRow = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, UiTheme.dp(ctx, 4f), 0, UiTheme.dp(ctx, 12f))
        }
        val stretchInfo = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL }
        stretchInfo.addView(TextView(ctx).apply {
            text = "Audio Stretching"
            textSize = 14.5f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(UiTheme.ON_SURFACE)
        })
        stretchInfo.addView(TextView(ctx).apply {
            text = tr(
                "Suaviza o som e evita estalos quando o FPS cai abaixo de 60.",
                "Smooths sound and avoids crackling when FPS dips below 60."
            )
            textSize = 11.5f
            setTextColor(UiTheme.ON_SURFACE_VARIANT)
            setPadding(0, UiTheme.dp(ctx, 2f), UiTheme.dp(ctx, 12f), 0)
        })
        val stretchSw = UiTheme.makeSwitch(ctx, prefAudioStretch) {
            prefAudioStretch = it
            saveSettings()
        }
        stretchRow.addView(stretchInfo, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        stretchRow.addView(stretchSw)
        panelAudio.addView(stretchRow)

        fun addStepperRow(
            parent: LinearLayout,
            title: String,
            desc: String,
            getValueText: () -> String,
            onMinus: () -> Unit,
            onPlus: () -> Unit
        ) {
            parent.addView(UiTheme.divider(ctx))
            val row = LinearLayout(ctx).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(0, UiTheme.dp(ctx, 12f), 0, UiTheme.dp(ctx, 12f))
            }
            val info = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL }
            info.addView(TextView(ctx).apply {
                text = title
                textSize = 14f
                typeface = Typeface.DEFAULT_BOLD
                setTextColor(UiTheme.ON_SURFACE)
            })
            info.addView(TextView(ctx).apply {
                text = desc
                textSize = 11.5f
                setTextColor(UiTheme.ON_SURFACE_VARIANT)
                setPadding(0, UiTheme.dp(ctx, 2f), UiTheme.dp(ctx, 12f), 0)
            })
            val stepper = UiTheme.makeStepper(ctx, getValueText, onMinus, onPlus)
            row.addView(info, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
            row.addView(stepper)
            parent.addView(row)
        }

        addStepperRow(
            panelAudio,
            tr("Volume do áudio", "Audio volume"),
            tr("0% a 100% da saída Cubeb.", "0% to 100% Cubeb output level."),
            getValueText = { "${prefAudioVolume}%" },
            onMinus = {
                prefAudioVolume = (prefAudioVolume - 10).coerceIn(0, 100)
                saveSettings()
            },
            onPlus = {
                prefAudioVolume = (prefAudioVolume + 10).coerceIn(0, 100)
                saveSettings()
            }
        )
        addStepperRow(
            panelAudio,
            tr("Latência do áudio", "Audio latency"),
            tr(
                "20 ms (menor atraso) a 120 ms (mais estabilidade em celulares simples).",
                "20 ms (lower lag) to 120 ms (more stability on entry-level phones)."
            ),
            getValueText = { "${prefAudioLatencyMs} ms" },
            onMinus = {
                prefAudioLatencyMs = (prefAudioLatencyMs - 10).coerceIn(20, 120)
                saveSettings()
            },
            onPlus = {
                prefAudioLatencyMs = (prefAudioLatencyMs + 10).coerceIn(20, 120)
                saveSettings()
            }
        )
        addToggleRow(
            panelAudio,
            tr("Pausa inteligente de áudio", "Smart audio pause"),
            tr("Pausa o jogo automaticamente se o fone Bluetooth desconectar ou outro app usar o áudio.", "Automatically pauses the game when Bluetooth headphones disconnect or audio focus is lost."),
            prefAudioFocusPause
        ) {
            prefAudioFocusPause = it
            if (!it) audioFocusHelper.release()
        }

        // --- TAB 4: CONTROLES ---
        val panelControls = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            visibility = View.GONE
        }

        // Perfil de entrada card (GameCube puro / GC + Wiimote / Classic Controller)
        val profileCard = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            background = UiTheme.rounded(ctx, UiTheme.SURFACE_CONTAINER, UiTheme.OUTLINE_VARIANT, 10f, 1f)
            setPadding(UiTheme.dp(ctx, 16f), UiTheme.dp(ctx, 14f), UiTheme.dp(ctx, 16f), UiTheme.dp(ctx, 14f))
        }
        profileCard.addView(TextView(ctx).apply {
            text = tr("Perfil de controle", "Controller profile")
            textSize = 14.5f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(UiTheme.ON_SURFACE)
        })
        profileCard.addView(TextView(ctx).apply {
            text = tr(
                "GameCube puro desliga o Wiimote 1 (prompts GC nativos); Classic usa extensão Classic Controller.",
                "GameCube disables Wiimote 1 (native GC prompts); Classic uses the Classic Controller extension."
            )
            textSize = 11.5f
            setTextColor(UiTheme.ON_SURFACE_VARIANT)
            setPadding(0, UiTheme.dp(ctx, 3f), 0, UiTheme.dp(ctx, 10f))
        })
        val profileSeg = UiTheme.makeSegmented(
            ctx,
            listOf("GameCube" to 0, "GC + Wiimote" to 1, "Classic" to 2),
            getSelected = { prefControllerProfile }
        ) {
            prefControllerProfile = it
            saveSettings()
        }
        profileCard.addView(profileSeg)
        panelControls.addView(profileCard)

        // Opacidade + Deadzone + Vibração tátil card
        val touchTuneCard = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            background = UiTheme.rounded(ctx, UiTheme.SURFACE_CONTAINER, UiTheme.OUTLINE_VARIANT, 10f, 1f)
            setPadding(UiTheme.dp(ctx, 16f), UiTheme.dp(ctx, 10f), UiTheme.dp(ctx, 16f), UiTheme.dp(ctx, 10f))
        }
        val opRow = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, UiTheme.dp(ctx, 4f), 0, UiTheme.dp(ctx, 10f))
        }
        val opInfo = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL }
        opInfo.addView(TextView(ctx).apply {
            text = tr("Opacidade na tela", "On-screen opacity")
            textSize = 14f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(UiTheme.ON_SURFACE)
        })
        opInfo.addView(TextView(ctx).apply {
            text = tr("Transparência dos controles virtuais (35% a 100%).", "Virtual controls transparency (35% to 100%).")
            textSize = 11.5f
            setTextColor(UiTheme.ON_SURFACE_VARIANT)
            setPadding(0, UiTheme.dp(ctx, 2f), 0, 0)
        })
        val opStepper = UiTheme.makeStepper(
            ctx,
            getValueText = { "${prefOverlayOpacity}%" },
            onMinus = {
                prefOverlayOpacity = (prefOverlayOpacity - 5).coerceIn(35, 100)
                saveSettings()
            },
            onPlus = {
                prefOverlayOpacity = (prefOverlayOpacity + 5).coerceIn(35, 100)
                saveSettings()
            }
        )
        opRow.addView(opInfo, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        opRow.addView(opStepper)
        touchTuneCard.addView(opRow)

        addStepperRow(
            touchTuneCard,
            tr("Zona morta (Deadzone)", "Analog deadzone"),
            tr(
                "Reduz drift no analógico de controles Bluetooth/USB (5%–30%).",
                "Reduces stick drift on Bluetooth/USB controllers (5%–30%)."
            ),
            getValueText = { "${prefStickDeadzonePct}%" },
            onMinus = {
                prefStickDeadzonePct = (prefStickDeadzonePct - 2).coerceIn(5, 30)
                saveSettings()
            },
            onPlus = {
                prefStickDeadzonePct = (prefStickDeadzonePct + 2).coerceIn(5, 30)
                saveSettings()
            }
        )
        addToggleRow(
            touchTuneCard,
            tr("Vibração tátil nos botões", "Haptic button feedback"),
            tr("Retorno tátil curto ao tocar nos botões virtuais.", "Short tactile feedback when pressing virtual buttons."),
            prefHapticFeedback
        ) { prefHapticFeedback = it }
        addToggleRow(
            touchTuneCard,
            tr("Vibração do jogo (Rumble)", "Game vibration (Rumble)"),
            tr("Vibra o aparelho quando o jogo aciona o motor de rumble (colisões, Gravity Dive).", "Vibrates the device when the game triggers the rumble motor (impacts, Gravity Dive)."),
            prefGameRumble
        ) {
            prefGameRumble = it
            if (!it) rumbleController.stop()
        }

        // Barra de intensidade + botão Testar vibração
        touchTuneCard.addView(UiTheme.divider(ctx))
        val rumbleBarRow = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(0, UiTheme.dp(ctx, 10f), 0, UiTheme.dp(ctx, 4f))
        }
        val rumbleHeaderRow = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        val rumbleIntLabel = TextView(ctx).apply {
            text = tr("Intensidade da vibração", "Vibration intensity")
            textSize = 13.5f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(UiTheme.ON_SURFACE)
        }
        val rumblePctLabel = TextView(ctx).apply {
            text = "${prefRumbleIntensityPct}%"
            textSize = 12.5f
            typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
            setTextColor(UiTheme.SECONDARY)
            setPadding(0, 0, UiTheme.dp(ctx, 10f), 0)
        }
        val testRumbleBtn = UiTheme.makeActionBtn(
            ctx,
            tr("Testar vibração", "Test vibration"),
            fillColor = UiTheme.SURFACE_HIGH,
            textColor = UiTheme.ON_SURFACE,
            strokeColor = UiTheme.OUTLINE_VARIANT,
            radiusDp = 8f,
            padHDp = 12f,
            padVDp = 6f,
            textSizeSp = 11.5f
        ) {
            rumbleController.testPulse(prefRumbleIntensityPct)
        }
        rumbleHeaderRow.addView(rumbleIntLabel, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        rumbleHeaderRow.addView(rumblePctLabel)
        rumbleHeaderRow.addView(testRumbleBtn)
        rumbleBarRow.addView(rumbleHeaderRow)

        val rumbleSeek = SeekBar(ctx).apply {
            max = 80 // 20%..100%
            progress = (prefRumbleIntensityPct - 20).coerceIn(0, 80)
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(seekBar: SeekBar?, progress: Int, fromUser: Boolean) {
                    prefRumbleIntensityPct = (20 + progress).coerceIn(20, 100)
                    rumblePctLabel.text = "${prefRumbleIntensityPct}%"
                }
                override fun onStartTrackingTouch(seekBar: SeekBar?) {}
                override fun onStopTrackingTouch(seekBar: SeekBar?) {
                    saveSettings()
                    rumbleController.testPulse(prefRumbleIntensityPct)
                }
            })
        }
        rumbleBarRow.addView(
            rumbleSeek,
            LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
                topMargin = UiTheme.dp(ctx, 6f)
            }
        )
        touchTuneCard.addView(rumbleBarRow)
        addToggleRow(
            touchTuneCard,
            tr("Atalhos no controle físico (Hotkeys)", "Controller hotkeys"),
            tr(
                "SELECT+START ou L3+R3: Menu  •  SELECT+R1: Quick Save  •  SELECT+L1: Quick Load  •  SELECT+Y: 2x",
                "SELECT+START or L3+R3: Menu  •  SELECT+R1: Quick Save  •  SELECT+L1: Quick Load  •  SELECT+Y: 2x"
            ),
            prefGamepadHotkeys
        ) { prefGamepadHotkeys = it }
        panelControls.addView(
            touchTuneCard,
            LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
                topMargin = UiTheme.dp(ctx, 12f)
            }
        )

        // Botões extras opcionais no HUD card
        val extrasCard = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            background = UiTheme.rounded(ctx, UiTheme.SURFACE_CONTAINER, UiTheme.OUTLINE_VARIANT, 10f, 1f)
            setPadding(UiTheme.dp(ctx, 16f), UiTheme.dp(ctx, 12f), UiTheme.dp(ctx, 16f), UiTheme.dp(ctx, 6f))
        }
        extrasCard.addView(TextView(ctx).apply {
            text = tr("Botões extras na tela", "Extra on-screen buttons")
            textSize = 14.5f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(UiTheme.ON_SURFACE)
            setPadding(0, 0, 0, UiTheme.dp(ctx, 6f))
        })
        addToggleRow(
            extrasCard, tr("Botão Z", "Z Button"),
            tr("Exibe o botão Z no HUD (editável no editor visual).", "Shows the Z button on HUD (adjustable in visual editor)."),
            prefShowTouchZ
        ) { prefShowTouchZ = it }
        addToggleRow(
            extrasCard, tr("D-Pad dedicado", "Dedicated D-Pad"),
            tr("Adiciona cruz direcional própria (desvincula D-Pad do analógico).", "Adds a dedicated D-Pad (detaches D-Pad from main stick)."),
            prefShowTouchDpad
        ) { prefShowTouchDpad = it }
        addToggleRow(
            extrasCard, "C-Stick",
            tr("Adiciona analógico secundário amarelo (câmera / manobras).", "Adds yellow secondary stick (camera / tricks)."),
            prefShowTouchCstick
        ) { prefShowTouchCstick = it }
        panelControls.addView(
            extrasCard,
            LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
                topMargin = UiTheme.dp(ctx, 12f)
            }
        )

        // Action cards: Editar botões na tela & Remapear controle físico
        fun makeControlActionCard(
            title: String,
            desc: String,
            btnLabel: String,
            btnBg: Int,
            btnFg: Int,
            btnStroke: Int,
            onClick: () -> Unit
        ): LinearLayout {
            return LinearLayout(ctx).apply {
                orientation = LinearLayout.VERTICAL
                background = UiTheme.rounded(ctx, UiTheme.SURFACE_CONTAINER, UiTheme.OUTLINE_VARIANT, 10f, 1f)
                setPadding(UiTheme.dp(ctx, 16f), UiTheme.dp(ctx, 14f), UiTheme.dp(ctx, 16f), UiTheme.dp(ctx, 14f))
                addView(TextView(ctx).apply {
                    text = title
                    textSize = 14.5f
                    typeface = Typeface.DEFAULT_BOLD
                    setTextColor(UiTheme.ON_SURFACE)
                })
                addView(TextView(ctx).apply {
                    text = desc
                    textSize = 11.5f
                    setTextColor(UiTheme.ON_SURFACE_VARIANT)
                    setPadding(0, UiTheme.dp(ctx, 3f), 0, UiTheme.dp(ctx, 12f))
                })
                addView(
                    UiTheme.makeActionBtn(
                        ctx, btnLabel,
                        fillColor = btnBg, textColor = btnFg, strokeColor = btnStroke,
                        radiusDp = 8f, padHDp = 14f, padVDp = 11f, textSizeSp = 13f, onClick = onClick
                    ),
                    LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT)
                )
            }
        }

        panelControls.addView(
            makeControlActionCard(
                tr("Posição e tamanho dos botões", "Button position & size"),
                tr("Arraste e ajuste a escala (60%–160%) de cada botão virtual.", "Drag and resize (60%–160%) each on-screen control."),
                tr("Editar botões na tela", "Edit on-screen buttons"),
                UiTheme.SECONDARY_CONTAINER, UiTheme.ON_SECONDARY_CONTAINER, 0
            ) { enterControlLayoutEditor(fromGame = false) },
            LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
                topMargin = UiTheme.dp(ctx, 12f)
            }
        )

        panelControls.addView(
            makeControlActionCard(
                tr("Controle físico (Bluetooth / USB)", "External controller (Bluetooth / USB)"),
                tr("Mapeie os 12 botões físicos com captura ao vivo.", "Map all 12 physical buttons with live key capture."),
                tr("Remapear controle físico", "Remap physical controller"),
                UiTheme.SURFACE_HIGH, UiTheme.ON_SURFACE, UiTheme.OUTLINE_VARIANT
            ) { openGamepadRemapOverlay() },
            LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
                topMargin = UiTheme.dp(ctx, 12f)
            }
        )

        rightContainer.addView(panelVideo)
        rightContainer.addView(panelPerf)
        rightContainer.addView(panelAudio)
        rightContainer.addView(panelControls)
        rightScroll.addView(rightContainer)

        // Left rail tabs
        val tabDefs = listOf(
            Triple(tr("Vídeo", "Video"), panelVideo, 0),
            Triple(tr("Desempenho", "Performance"), panelPerf, 1),
            Triple(tr("Áudio", "Audio"), panelAudio, 2),
            Triple(tr("Controles", "Controls"), panelControls, 3)
        )
        val tabViews = mutableListOf<TextView>()
        var activeTabIndex = 0

        fun selectTab(index: Int) {
            activeTabIndex = index
            for ((i, triple) in tabDefs.withIndex()) {
                val (_, panel, _) = triple
                val tv = tabViews[i]
                val selected = (i == index)
                panel.visibility = if (selected) View.VISIBLE else View.GONE
                if (selected) {
                    tv.background = UiTheme.rounded(ctx, UiTheme.PRIMARY, 0, 8f, 0f)
                    tv.setTextColor(UiTheme.ON_PRIMARY)
                    tv.typeface = Typeface.DEFAULT_BOLD
                } else {
                    tv.background = null
                    tv.setTextColor(UiTheme.ON_SURFACE_VARIANT)
                    tv.typeface = Typeface.DEFAULT
                }
            }
            rightScroll.scrollTo(0, 0)
        }

        for ((i, triple) in tabDefs.withIndex()) {
            val (label, _, _) = triple
            val tv = TextView(ctx).apply {
                text = label
                textSize = 13.5f
                gravity = Gravity.CENTER_VERTICAL or Gravity.START
                setPadding(UiTheme.dp(ctx, 14f), UiTheme.dp(ctx, 12f), UiTheme.dp(ctx, 14f), UiTheme.dp(ctx, 12f))
                isClickable = true
                isFocusable = true
                setOnClickListener { selectTab(i) }
            }
            tabViews.add(tv)
            leftRail.addView(
                tv,
                LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
                    if (i > 0) topMargin = UiTheme.dp(ctx, 6f)
                }
            )
        }
        selectTab(activeTabIndex)

        split.addView(leftRail, LinearLayout.LayoutParams(UiTheme.dp(ctx, 178f), LinearLayout.LayoutParams.MATCH_PARENT))
        split.addView(railDivider, LinearLayout.LayoutParams(UiTheme.dp(ctx, 1f).coerceAtLeast(1), LinearLayout.LayoutParams.MATCH_PARENT))
        split.addView(rightScroll, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, 1f))

        shell.addView(split, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f))
        backdrop.addView(
            shell,
            FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.MATCH_PARENT
            )
        )
        return backdrop
    }

    // -------------------------------------------------------------------------
    // 3. MENU RÁPIDO IN-GAME — 2-column Console Overlay
    // -------------------------------------------------------------------------
    private fun buildInGameMenuOverlay(): FrameLayout = inGameMenuController.build()

    // -------------------------------------------------------------------------
    // 4 & 5. SALVAR / CARREGAR ESTADO (3 SLOTS COM MINIATURA)
    // -------------------------------------------------------------------------
    private fun getStateThumbFile(slot: Int): File = StateThumbHelper.getThumbFile(this, slot)

    private fun captureGameThumbnail(onDone: (Bitmap?) -> Unit) {
        StateThumbHelper.captureThumbnail(surfaceReady, surfaceView, telemetryHandler, onDone)
    }

    private fun saveThumbnailToDisk(slot: Int, bmp: Bitmap?) {
        StateThumbHelper.saveThumbnailToDisk(this, slot, bmp)
    }

    private fun buildStateSlotsOverlay(): FrameLayout = stateSlotsController.build()

    private fun openStateSlotsOverlay(saveMode: Boolean) {
        inGameMenuOverlay.visibility = View.GONE
        stateSlotsController.open(saveMode)
    }

    private fun closeStateSlotsToMenu() {
        stateSlotsController.closeToMenu()
    }

    private fun refreshInGameMenuState() {
        inGameMenuController.refresh(
            touchVisible = touchVisible,
            gameName = selectedGame?.displayName ?: "",
            fastForwardEnabled = fastForwardEnabled,
            pendingResetConfirm = pendingResetConfirm
        )
    }

    private fun openInGameMenu() {
        if (!gameStarted || isStopping) return
        pendingResetConfirm = false
        captureGameThumbnail { bmp ->
            if (bmp != null) pendingStateThumbnail = bmp
        }
        nativeSetPaused(true)
        audioFocusHelper.release()
        refreshInGameMenuState()
        stateSlotsOverlay.visibility = View.GONE
        inGameMenuOverlay.visibility = View.VISIBLE
    }

    private fun closeInGameMenu() {
        pendingResetConfirm = false
        stateSlotsController.resetPendingOverwrite()
        stateSlotsOverlay.visibility = View.GONE
        inGameMenuOverlay.visibility = View.GONE
        hideSystemUI()
        if (gameStarted && !isStopping) {
            nativeSetPaused(false)
            audioFocusHelper.acquire(prefAudioFocusPause)
        }
    }

    private fun exitGameToLauncher(openSettings: Boolean) {
        if (!gameStarted || isStopping) return
        val doAutoSave = prefAutoSaveExit
        val autoThumb = pendingStateThumbnail
        fastForwardEnabled = false
        nativeSetEmulationSpeed(1.0f)
        isStopping = true
        telemetryHandler.removeCallbacks(telemetryRunnable)
        telemetryHandler.removeCallbacks(rumbleRunnable)
        telemetryHandler.removeCallbacks(hideHudToastRunnable)
        inGameHudToast.visibility = View.GONE
        rumbleController.stop()
        audioFocusHelper.release()
        hotkeyHandler.reset()
        stopAdpfSession()
        stateSlotsOverlay.visibility = View.GONE
        inGameMenuOverlay.visibility = View.GONE
        touchOverlay.visibility = View.GONE
        inGameSettingsBtn.visibility = View.GONE
        inGameTelemetryPill.visibility = View.GONE
        launcherScreen.visibility = View.VISIBLE
        gamePathText.text = if (doAutoSave) {
            tr("Salvando Auto-Save e encerrando...", "Saving Auto-Save and closing...")
        } else {
            tr("Encerrando jogo...", "Closing game...")
        }
        pickGameBtn.isEnabled = false
        settingsBtn.isEnabled = false
        exportSavesBtn.isEnabled = false
        importSavesBtn.isEnabled = false
        runGameBtn.isEnabled = false
        runGameBtn.alpha = 0.45f

        thread(name = "StopGameThread") {
            if (doAutoSave) {
                nativeSaveStateSync(AUTO_SAVE_SLOT)
                saveThumbnailToDisk(AUTO_SAVE_SLOT, autoThumb)
            }
            nativeStopGame()
            runOnUiThread {
                val oldSurface = surfaceView
                oldSurface.holder.removeCallback(this)
                surfaceReady = false
                nativeSetSurface(null, 0, 0)
                rootLayout.removeView(oldSurface)

                val freshSurface = SurfaceView(this)
                freshSurface.holder.addCallback(this)
                surfaceView = freshSurface
                rootLayout.addView(
                    freshSurface,
                    0,
                    FrameLayout.LayoutParams(
                        FrameLayout.LayoutParams.MATCH_PARENT,
                        FrameLayout.LayoutParams.MATCH_PARENT
                    )
                )

                gameStarted = false
                isStopping = false
                settingsBtn.isEnabled = true
                exportSavesBtn.isEnabled = true
                importSavesBtn.isEnabled = true
                refreshSelectedGameAvailability()
                updateLauncherUI()
                if (openSettings) openSettingsOverlay()
                hideSystemUI()
            }
        }
    }

    private fun refreshSelectedGameAvailability() {
        val game = selectedGame
        selectedGameAvailable = when {
            game == null -> false
            game.isContentUri -> ContentBridge.canOpenDirectly(Uri.parse(game.pathOrUri))
            else -> File(game.pathOrUri).let { it.exists() && it.isFile }
        }
    }

    private fun clearShaderCache() {
        if (gameStarted) {
            showNativeError(tr("Volte ao Launcher antes de limpar o cache de shaders.", "Return to the Launcher before clearing the shader cache."))
            return
        }
        val extDir = getExternalFilesDir(null) ?: filesDir
        val cacheDir = File(extDir, "user/Cache")
        thread(name = "ClearShadersThread") {
            var bytes = 0L
            var files = 0
            if (cacheDir.exists()) {
                cacheDir.walkBottomUp().forEach { f ->
                    if (f != cacheDir) {
                        if (f.isFile) {
                            bytes += f.length()
                            files++
                        }
                        f.delete()
                    }
                }
            }
            val mb = bytes / (1024.0 * 1024.0)
            runOnUiThread {
                gamePathText.text = if (files > 0) {
                    tr(
                        "Cache de shaders limpo ($files arquivo(s), %.1f MB liberados).".format(mb),
                        "Shader cache cleared ($files file(s), %.1f MB freed).".format(mb)
                    )
                } else {
                    tr("Cache de shaders já está vazio.", "Shader cache is already empty.")
                }
            }
        }
    }

    private fun clearUnusedLocalDiscCopies() {
        if (gameStarted) {
            showNativeError(tr("Volte ao Launcher antes de limpar cópias locais.", "Return to the Launcher before clearing local copies."))
            return
        }
        val extDir = getExternalFilesDir(null) ?: filesDir
        val gameDir = File(extDir, "game")
        val activeLocalPath = selectedGame?.takeIf { !it.isContentUri }?.pathOrUri
        thread(name = "ClearCopiesThread") {
            var bytes = 0L
            var files = 0
            gameDir.listFiles()?.forEach { f ->
                if (f.isFile && f.absolutePath != activeLocalPath) {
                    bytes += f.length()
                    if (f.delete()) files++
                }
            }
            val mb = bytes / (1024.0 * 1024.0)
            runOnUiThread {
                gamePathText.text = if (files > 0) {
                    tr(
                        "Cópias antigas removidas ($files arquivo(s), %.0f MB liberados).".format(mb),
                        "Old local copies removed ($files file(s), %.0f MB freed).".format(mb)
                    )
                } else {
                    tr("Nenhuma cópia local antiga para remover.", "No old local copies to remove.")
                }
            }
        }
    }

    private fun updateLauncherUI() {
        val g = selectedGame
        launcherHeaderBadge.text = formatHeaderBadge()
        if (isCopying) {
            pickGameBtn.isEnabled = false
            exportSavesBtn.isEnabled = false
            importSavesBtn.isEnabled = false
            runGameBtn.isEnabled = false
            runGameBtn.alpha = 0.4f
            copyProgressBar.visibility = View.VISIBLE
            return
        }
        copyProgressBar.visibility = View.GONE
        pickGameBtn.isEnabled = true
        exportSavesBtn.isEnabled = true
        importSavesBtn.isEnabled = true

        if (g != null && selectedGameAvailable) {
            val prefs = getSharedPreferences(PREFS_NAME, MODE_PRIVATE)
            val savedLabel = prefs.getString(KEY_GAME_SOURCE_LABEL, null)
            val routeLabel = if (!savedLabel.isNullOrEmpty()) savedLabel else g.pathOrUri
            discStatusBadge.text = if (g.isContentUri) {
                tr("● Disco pronto (leitura direta)", "● Disc ready (direct read)")
            } else {
                tr("● Disco pronto", "● Disc ready")
            }
            discStatusBadge.setTextColor(UiTheme.TERTIARY)
            discFileNameText.text = g.displayName
            discMetaText.text = formatDiscMeta(g)
            gamePathText.text = routeLabel
            pickGameBtn.text = tr("Trocar ISO / RVZ", "Change ISO / RVZ")
            runGameBtn.isEnabled = true
            runGameBtn.alpha = 1.0f
        } else {
            discStatusBadge.text = tr("○ Nenhum disco selecionado", "○ No disc selected")
            discStatusBadge.setTextColor(UiTheme.OUTLINE)
            discFileNameText.text = tr("Selecione sua imagem de disco", "Select your disc image")
            discMetaText.text = formatDiscMeta(null)
            gamePathText.text = tr(
                "Toque em \"Selecionar ISO / RVZ\" para escolher seu arquivo.",
                "Tap \"Select ISO / RVZ\" to choose your disc file."
            )
            pickGameBtn.text = tr("Selecionar ISO / RVZ", "Select ISO / RVZ")
            runGameBtn.isEnabled = false
            runGameBtn.alpha = 0.4f
        }
    }

    // -------------------------------------------------------------------------
    // FILE PICKER & SAVE BACKUP (.ZIP)
    // -------------------------------------------------------------------------
    private fun openGamePicker() {
        val pickIntent = Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
            addCategory(Intent.CATEGORY_OPENABLE)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION)
            type = "*/*"
            val savedUriStr = getSharedPreferences(PREFS_NAME, MODE_PRIVATE).getString(KEY_GAME_URI, null)
            if (!savedUriStr.isNullOrEmpty() && Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                try {
                    putExtra(DocumentsContract.EXTRA_INITIAL_URI, Uri.parse(savedUriStr))
                } catch (_: Exception) {
                }
            }
        }
        startActivityForResult(pickIntent, REQ_PICK_GAME)
    }

    private fun resolveReadablePath(uri: Uri): String? {
        try {
            if (DocumentsContract.isDocumentUri(this, uri)) {
                val docId = DocumentsContract.getDocumentId(uri)
                if (uri.authority == "com.android.externalstorage.documents") {
                    val parts = docId.split(":")
                    if (parts.size == 2) {
                        val candidate = if (parts[0].equals("primary", ignoreCase = true)) {
                            File(Environment.getExternalStorageDirectory(), parts[1])
                        } else {
                            File("/storage/${parts[0]}/${parts[1]}")
                        }
                        if (candidate.exists() && candidate.isFile && candidate.canRead()) {
                            return candidate.absolutePath
                        }
                    }
                }
            } else if (uri.scheme.equals("file", ignoreCase = true)) {
                val p = uri.path
                if (!p.isNullOrEmpty()) {
                    val candidate = File(p)
                    if (candidate.exists() && candidate.isFile && candidate.canRead()) {
                        return candidate.absolutePath
                    }
                }
            }
        } catch (_: Exception) {
        }
        return null
    }

    private fun formatSourceLabel(uri: Uri, displayName: String): String {
        if (DocumentsContract.isDocumentUri(this, uri) &&
            uri.authority == "com.android.externalstorage.documents"
        ) {
            val parts = DocumentsContract.getDocumentId(uri).split(":")
            if (parts.size == 2) return parts[1]
        }
        return displayName
    }

    private fun getDisplayName(uri: Uri): String {
        contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
            if (c.moveToFirst()) {
                val idx = c.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                if (idx >= 0) return c.getString(idx) ?: "game.iso"
            }
        }
        return uri.lastPathSegment?.substringAfterLast('/') ?: "game.iso"
    }

    private fun getFileSize(uri: Uri): Long {
        contentResolver.query(uri, arrayOf(OpenableColumns.SIZE), null, null, null)?.use { c ->
            if (c.moveToFirst()) {
                val idx = c.getColumnIndex(OpenableColumns.SIZE)
                if (idx >= 0 && !c.isNull(idx)) return c.getLong(idx)
            }
        }
        return -1L
    }

    private fun launchExportSaves() {
        if (isCopying || isStopping) return
        val stamp = SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date())
        val intent = Intent(Intent.ACTION_CREATE_DOCUMENT).apply {
            addCategory(Intent.CATEGORY_OPENABLE)
            type = "application/zip"
            putExtra(Intent.EXTRA_TITLE, "ZeroGravity-Saves-$stamp.zip")
        }
        startActivityForResult(intent, REQ_EXPORT_SAVES)
    }

    private fun launchImportSaves() {
        if (isCopying || isStopping) return
        val intent = Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
            addCategory(Intent.CATEGORY_OPENABLE)
            type = "*/*"
        }
        startActivityForResult(intent, REQ_IMPORT_SAVES)
    }

    private fun launchExportDiagCsv() {
        val extDir = getExternalFilesDir(null) ?: filesDir
        val csvFile = File(extDir, "user/Logs/perf_diag_latest.csv")
        if (!csvFile.exists() || csvFile.length() == 0L) {
            showNativeError(
                tr(
                    "Nenhum log CSV gravado ainda. Ative \"Log de diagnóstico (CSV)\" e jogue uma partida primeiro.",
                    "No CSV log recorded yet. Enable \"Diagnostic log (CSV)\" and play a session first."
                )
            )
            return
        }
        val stamp = SimpleDateFormat("yyyy-MM-dd_HHmm", Locale.US).format(Date())
        val intent = Intent(Intent.ACTION_CREATE_DOCUMENT).apply {
            addCategory(Intent.CATEGORY_OPENABLE)
            type = "text/csv"
            putExtra(Intent.EXTRA_TITLE, "ZeroGravity-Diag-$stamp.csv")
        }
        startActivityForResult(intent, REQ_EXPORT_DIAG_CSV)
    }

    private fun launchImportTextures() {
        val intent = Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
            addCategory(Intent.CATEGORY_OPENABLE)
            type = "*/*"
        }
        startActivityForResult(intent, REQ_IMPORT_TEXTURES)
    }

    private fun launchImportPatch() {
        val intent = Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
            addCategory(Intent.CATEGORY_OPENABLE)
            type = "*/*"
        }
        startActivityForResult(intent, REQ_IMPORT_PATCH)
    }

    @Deprecated("Deprecated in Java")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (resultCode != RESULT_OK) return
        val uri = data?.data ?: return

        if (requestCode == REQ_IMPORT_TEXTURES) {
            val extDir = getExternalFilesDir(null) ?: filesDir
            val userDir = File(extDir, "user")
            gamePathText.text = tr("Importando pacote de texturas (.zip)...", "Importing texture pack (.zip)...")
            thread(name = "ImportTexturesThread") {
                val res = ModImportHelper.importTexturePackZip(this, uri, userDir)
                runOnUiThread {
                    if (res.ok) {
                        prefHiresTextures = true
                        saveSettings()
                        applyNativeSettingsNow()
                        gamePathText.text = tr("Texturas HD importadas: ${res.message}", "HD textures imported: ${res.message}")
                    } else {
                        showNativeError(res.message)
                    }
                }
            }
            return
        }

        if (requestCode == REQ_IMPORT_PATCH) {
            val extDir = getExternalFilesDir(null) ?: filesDir
            val userDir = File(extDir, "user")
            thread(name = "ImportPatchThread") {
                val res = ModImportHelper.importPatchIni(this, uri, userDir)
                runOnUiThread {
                    if (res.ok) {
                        prefEnableCheats = true
                        saveSettings()
                        applyNativeSettingsNow()
                        gamePathText.text = tr("Patch importado: ${res.message}", "Patch imported: ${res.message}")
                    } else {
                        showNativeError(res.message)
                    }
                }
            }
            return
        }

        if (requestCode == REQ_EXPORT_DIAG_CSV) {
            val extDir = getExternalFilesDir(null) ?: filesDir
            val csvFile = File(extDir, "user/Logs/perf_diag_latest.csv")
            thread(name = "ExportDiagCsvThread") {
                val msg = try {
                    contentResolver.openOutputStream(uri)?.use { out ->
                        csvFile.inputStream().use { inp -> inp.copyTo(out) }
                    } ?: error(tr("Não foi possível abrir o destino.", "Could not open destination."))
                    null
                } catch (e: Exception) {
                    tr("Erro ao exportar CSV: ${e.message}", "Failed to export CSV: ${e.message}")
                }
                runOnUiThread {
                    if (msg != null) showNativeError(msg)
                    else gamePathText.text = tr("Log diagnóstico CSV exportado com sucesso!", "Diagnostic CSV log exported successfully!")
                }
            }
            return
        }

        if (requestCode == REQ_EXPORT_SAVES) {
            val extDir = getExternalFilesDir(null) ?: filesDir
            val userDir = File(extDir, "user")
            gamePathText.text = tr("Exportando saves...", "Exporting saves...")
            exportSavesBtn.isEnabled = false
            importSavesBtn.isEnabled = false
            thread(name = "ExportSavesThread") {
                val res = SaveBackupManager.exportSaves(contentResolver, uri, userDir)
                runOnUiThread {
                    exportSavesBtn.isEnabled = true
                    importSavesBtn.isEnabled = true
                    gamePathText.text = res.fold(
                        onSuccess = { n -> tr("Backup exportado com sucesso ($n arquivo(s))!", "Backup exported successfully ($n file(s))!") },
                        onFailure = { e -> tr("Erro ao exportar save: ${e.message}", "Failed to export save: ${e.message}") }
                    )
                }
            }
            return
        }

        if (requestCode == REQ_IMPORT_SAVES) {
            val extDir = getExternalFilesDir(null) ?: filesDir
            val userDir = File(extDir, "user").apply { mkdirs() }
            gamePathText.text = tr("Importando saves...", "Importing saves...")
            exportSavesBtn.isEnabled = false
            importSavesBtn.isEnabled = false
            thread(name = "ImportSavesThread") {
                val res = SaveBackupManager.importSaves(contentResolver, uri, userDir)
                runOnUiThread {
                    exportSavesBtn.isEnabled = true
                    importSavesBtn.isEnabled = true
                    gamePathText.text = res.fold(
                        onSuccess = { n -> tr("Saves restaurados com sucesso ($n arquivo(s))!", "Saves restored successfully ($n file(s))!") },
                        onFailure = { e -> tr("Erro ao importar save: ${e.message}", "Failed to import save: ${e.message}") }
                    )
                }
            }
            return
        }

        if (requestCode != REQ_PICK_GAME) return
        try {
            if ((data.flags and Intent.FLAG_GRANT_READ_URI_PERMISSION) != 0) {
                contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
        } catch (_: Exception) {
        }

        val displayName = getDisplayName(uri)
        val ext = displayName.substringAfterLast('.', "").lowercase()
        if (ext !in setOf("iso", "rvz", "wbfs", "gcm", "dol")) {
            gamePathText.text = tr(
                "Formato não suportado ($displayName). Use .iso, .rvz, .wbfs, .gcm ou .dol.",
                "Unsupported format ($displayName). Use .iso, .rvz, .wbfs, .gcm, or .dol."
            )
            return
        }

        val sourceLabel = formatSourceLabel(uri, displayName)
        val totalBytes = getFileSize(uri)
        val prefs = getSharedPreferences(PREFS_NAME, MODE_PRIVATE)

        val directPath = resolveReadablePath(uri)
        if (directPath != null) {
            val directFile = File(directPath)
            prefs.edit()
                .putString(KEY_GAME_PATH, directFile.absolutePath)
                .putString(KEY_GAME_URI, uri.toString())
                .putString(KEY_GAME_SOURCE_LABEL, sourceLabel)
                .putLong(KEY_GAME_SIZE, directFile.length())
                .apply()
            selectedGame = SelectedGame(directFile.absolutePath, directFile.name, directFile.length())
            selectedGameAvailable = true
            updateLauncherUI()
            return
        }

        // Zero-copy SAF: open content:// directly via ContentBridge / POSIX FD (no 3 GB duplication!)
        if (ContentBridge.canOpenDirectly(uri)) {
            val sz = if (totalBytes > 0L) totalBytes else ContentBridge.getSizeAndIsDirectory(uri.toString()).coerceAtLeast(0L)
            prefs.edit()
                .putString(KEY_GAME_PATH, uri.toString())
                .putString(KEY_GAME_URI, uri.toString())
                .putString(KEY_GAME_SOURCE_LABEL, sourceLabel)
                .putLong(KEY_GAME_SIZE, sz)
                .apply()
            selectedGame = SelectedGame(uri.toString(), displayName, sz)
            selectedGameAvailable = true
            updateLauncherUI()
            return
        }

        val extDir = getExternalFilesDir(null) ?: filesDir
        val gameDir = File(extDir, "game").apply { mkdirs() }
        val safeName = displayName.replace(Regex("[^A-Za-z0-9._ -]"), "_")
        val destFile = File(gameDir, safeName)

        val savedUri = prefs.getString(KEY_GAME_URI, null)
        val savedPath = prefs.getString(KEY_GAME_PATH, null)
        val savedSize = prefs.getLong(KEY_GAME_SIZE, -1L)
        if (savedUri == uri.toString() && !savedPath.isNullOrEmpty() && !savedPath.startsWith("content://")) {
            val existing = File(savedPath)
            if (existing.exists() && (totalBytes <= 0 || existing.length() == totalBytes)) {
                selectedGame = SelectedGame(existing.absolutePath, existing.name, existing.length())
                selectedGameAvailable = true
                updateLauncherUI()
                return
            }
        }
        if (destFile.exists() && totalBytes > 0 && destFile.length() == totalBytes) {
            prefs.edit()
                .putString(KEY_GAME_PATH, destFile.absolutePath)
                .putString(KEY_GAME_URI, uri.toString())
                .putString(KEY_GAME_SOURCE_LABEL, sourceLabel)
                .putLong(KEY_GAME_SIZE, destFile.length())
                .apply()
            selectedGame = SelectedGame(destFile.absolutePath, destFile.name, destFile.length())
            selectedGameAvailable = true
            updateLauncherUI()
            return
        }
        if (savedSize > 0 && savedSize == totalBytes && !savedPath.isNullOrEmpty() && !savedPath.startsWith("content://")) {
            val existing = File(savedPath)
            if (existing.exists()) {
                prefs.edit()
                    .putString(KEY_GAME_URI, uri.toString())
                    .putString(KEY_GAME_SOURCE_LABEL, sourceLabel)
                    .apply()
                selectedGame = SelectedGame(existing.absolutePath, existing.name, existing.length())
                selectedGameAvailable = true
                updateLauncherUI()
                return
            }
        }

        isCopying = true
        copyProgressBar.isIndeterminate = totalBytes <= 0
        copyProgressBar.progress = 0
        gamePathText.text = tr("Importando $displayName...", "Importing $displayName...")
        updateLauncherUI()

        thread(name = "GameCopyThread") {
            try {
                val tmpFile = File(gameDir, "$safeName.part")
                contentResolver.openInputStream(uri)?.use { input ->
                    tmpFile.outputStream().use { output ->
                        val buf = ByteArray(1024 * 1024)
                        var copied = 0L
                        var lastUi = 0L
                        while (true) {
                            val n = input.read(buf)
                            if (n <= 0) break
                            output.write(buf, 0, n)
                            copied += n
                            val now = System.currentTimeMillis()
                            if (now - lastUi > 150) {
                                lastUi = now
                                val mb = copied / (1024.0 * 1024.0)
                                runOnUiThread {
                                    if (totalBytes > 0) {
                                        val pct = ((copied * 100L) / totalBytes).toInt().coerceIn(0, 100)
                                        copyProgressBar.progress = pct
                                        val totalMb = totalBytes / (1024.0 * 1024.0)
                                        gamePathText.text = tr(
                                            "Importando $displayName: $pct%% (%.0f / %.0f MB)".format(mb, totalMb),
                                            "Importing $displayName: $pct%% (%.0f / %.0f MB)".format(mb, totalMb)
                                        )
                                    } else {
                                        gamePathText.text = tr(
                                            "Importando $displayName: %.0f MB".format(mb),
                                            "Importing $displayName: %.0f MB".format(mb)
                                        )
                                    }
                                }
                            }
                        }
                    }
                } ?: throw IllegalStateException(tr("Não foi possível abrir o arquivo selecionado", "Could not open selected file"))

                if (destFile.exists()) destFile.delete()
                if (!tmpFile.renameTo(destFile)) {
                    throw IllegalStateException(tr("Falha ao finalizar cópia para ${destFile.name}", "Failed to finish copying to ${destFile.name}"))
                }

                prefs.edit()
                    .putString(KEY_GAME_PATH, destFile.absolutePath)
                    .putString(KEY_GAME_URI, uri.toString())
                    .putString(KEY_GAME_SOURCE_LABEL, sourceLabel)
                    .putLong(KEY_GAME_SIZE, destFile.length())
                    .apply()

                runOnUiThread {
                    selectedGame = SelectedGame(destFile.absolutePath, destFile.name, destFile.length())
                    selectedGameAvailable = true
                    isCopying = false
                    updateLauncherUI()
                }
            } catch (e: Exception) {
                Log.e(TAG, "Failed to import game file", e)
                runOnUiThread {
                    isCopying = false
                    updateLauncherUI()
                    gamePathText.text = tr("Erro ao importar: ${e.message}", "Import failed: ${e.message}")
                }
            }
        }
    }

    private fun tryStartGame() {
        val game = selectedGame ?: return
        refreshSelectedGameAvailability()
        if (!selectedGameAvailable || gameStarted || isStopping || isCopying) {
            updateLauncherUI()
            return
        }
        if (!surfaceReady) {
            gamePathText.text = tr("Aguardando superfície gráfica...", "Waiting for graphics surface...")
            return
        }
        gameStarted = true
        gameBootTimestampMs = System.currentTimeMillis()
        fastForwardEnabled = false
        nativeSetEmulationSpeed(1.0f)
        stateSlotsOverlay.visibility = View.GONE
        inGameMenuOverlay.visibility = View.GONE
        settingsOverlay.visibility = View.GONE
        gamepadRemapOverlay.visibility = View.GONE
        launcherScreen.visibility = View.GONE
        touchOverlay.alpha = prefOverlayOpacity / 100f
        applyExtraHudButtonsVisibility()
        touchOverlay.visibility = if (touchVisible) View.VISIBLE else View.GONE
        inGameSettingsBtn.visibility = View.VISIBLE
        updateTelemetryPill()
        hideSystemUI()
        applyNativeSettingsNow()
        telemetryHandler.removeCallbacks(telemetryRunnable)
        telemetryHandler.removeCallbacks(rumbleRunnable)
        rumbleController.stop()
        telemetryHandler.post(telemetryRunnable)
        telemetryHandler.postDelayed(rumbleRunnable, 100L)
        audioFocusHelper.acquire(prefAudioFocusPause)
        Log.i(TAG, "Starting game from launcher: ${game.pathOrUri}")
        nativeStartGame(game.pathOrUri)
    }

    // -------------------------------------------------------------------------
    // 6. HUD IN-GAME — Hardware Circular/Pill GameCube Touch Controls
    // -------------------------------------------------------------------------
    private fun makeTouchButton(
        ctrlId: String,
        label: String,
        btnId: Int,
        widthDp: Int,
        heightDp: Int,
        fillColor: Int,
        strokeColor: Int,
        radiusDp: Float,
        isCircle: Boolean = false,
        textSizeSp: Float = 14f,
        mono: Boolean = false
    ): TextView {
        val ctx = this
        return TextView(ctx).apply {
            text = label
            textSize = textSizeSp
            gravity = Gravity.CENTER
            setTextColor(UiTheme.ON_SURFACE)
            typeface = if (mono) Typeface.create(Typeface.MONOSPACE, Typeface.BOLD) else Typeface.DEFAULT_BOLD
            background = if (isCircle) {
                UiTheme.circle(ctx, fillColor, strokeColor, 1.8f)
            } else {
                UiTheme.rounded(ctx, fillColor, strokeColor, radiusDp, 1.5f)
            }
            width = UiTheme.dp(ctx, widthDp.toFloat())
            height = UiTheme.dp(ctx, heightDp.toFloat())
            elevation = UiTheme.dpF(ctx, 6f)
            setOnTouchListener { v, event ->
                if (isEditingControls) {
                    return@setOnTouchListener handleControlDrag(ctrlId, v, event)
                }
                when (event.actionMasked) {
                    MotionEvent.ACTION_DOWN, MotionEvent.ACTION_POINTER_DOWN -> {
                        triggerHaptic(v)
                        nativeSetButton(btnId, true)
                        v.alpha = 1.0f
                        true
                    }
                    MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL, MotionEvent.ACTION_POINTER_UP -> {
                        nativeSetButton(btnId, false)
                        v.alpha = 0.88f
                        true
                    }
                    else -> true
                }
            }
            alpha = 0.88f
        }
    }

    private fun buildTouchOverlay(): FrameLayout {
        val ctx = this
        val overlay = FrameLayout(ctx)
        touchControlViews.clear()

        fun addAt(ctrlId: String, view: View, gravity: Int, mxDp: Int, myDp: Int, wDp: Int = 0, hDp: Int = 0) {
            val lp = FrameLayout.LayoutParams(
                if (wDp > 0) UiTheme.dp(ctx, wDp.toFloat()) else FrameLayout.LayoutParams.WRAP_CONTENT,
                if (hDp > 0) UiTheme.dp(ctx, hDp.toFloat()) else FrameLayout.LayoutParams.WRAP_CONTENT,
                gravity
            ).apply {
                when {
                    (gravity and Gravity.START) == Gravity.START -> leftMargin = UiTheme.dp(ctx, mxDp.toFloat())
                    (gravity and Gravity.END) == Gravity.END -> rightMargin = UiTheme.dp(ctx, mxDp.toFloat())
                }
                when {
                    (gravity and Gravity.TOP) == Gravity.TOP -> topMargin = UiTheme.dp(ctx, myDp.toFloat())
                    (gravity and Gravity.BOTTOM) == Gravity.BOTTOM -> bottomMargin = UiTheme.dp(ctx, myDp.toFloat())
                }
            }
            touchControlViews[ctrlId] = view
            overlay.addView(view, lp)
        }

        addAt(
            ControlLayoutManager.CTRL_STICK,
            VirtualStickView(
                ctx,
                isEditing = { isEditingControls },
                isSelected = { selectedControlId == ControlLayoutManager.CTRL_STICK },
                onDrag = { v, ev -> handleControlDrag(ControlLayoutManager.CTRL_STICK, v, ev) },
                onStickMoved = { dx, dy ->
                    touchMainX = dx
                    touchMainY = dy
                    pushTouchSticks()
                    if (!prefShowTouchDpad) {
                        nativeSetButton(BTN_DLEFT, dx < -0.5f)
                        nativeSetButton(BTN_DRIGHT, dx > 0.5f)
                        nativeSetButton(BTN_DUP, dy > 0.5f)
                        nativeSetButton(BTN_DDOWN, dy < -0.5f)
                    }
                }
            ),
            Gravity.BOTTOM or Gravity.START, 24, 24, 166, 166
        )
        addAt(
            ControlLayoutManager.CTRL_L,
            makeTouchButton(
                ControlLayoutManager.CTRL_L, "L (GC)", BTN_L, 92, 42,
                0xCC2E292B.toInt(), UiTheme.OUTLINE, 10f, mono = true, textSizeSp = 13f
            ),
            Gravity.TOP or Gravity.START, 20, 82
        )
        addAt(
            ControlLayoutManager.CTRL_R,
            makeTouchButton(
                ControlLayoutManager.CTRL_R, "R (GD)", BTN_R, 92, 42,
                0xCC2E292B.toInt(), UiTheme.OUTLINE, 10f, mono = true, textSizeSp = 13f
            ),
            Gravity.TOP or Gravity.END, 20, 82
        )
        addAt(
            ControlLayoutManager.CTRL_A,
            makeTouchButton(
                ControlLayoutManager.CTRL_A, "A", BTN_A, 68, 68,
                0xDD006C45.toInt(), UiTheme.TERTIARY, 999f, isCircle = true, textSizeSp = 18f
            ),
            Gravity.BOTTOM or Gravity.END, 66, 36
        )
        addAt(
            ControlLayoutManager.CTRL_B,
            makeTouchButton(
                ControlLayoutManager.CTRL_B, "B", BTN_B, 54, 54,
                0xDD93000A.toInt(), UiTheme.ERROR, 999f, isCircle = true, textSizeSp = 15f
            ),
            Gravity.BOTTOM or Gravity.END, 146, 44
        )
        addAt(
            ControlLayoutManager.CTRL_Y,
            makeTouchButton(
                ControlLayoutManager.CTRL_Y, "Y", BTN_Y, 64, 40,
                0xCC2E292B.toInt(), UiTheme.OUTLINE, 999f, textSizeSp = 14f
            ),
            Gravity.BOTTOM or Gravity.END, 76, 122
        )
        addAt(
            ControlLayoutManager.CTRL_X,
            makeTouchButton(
                ControlLayoutManager.CTRL_X, "X", BTN_X, 42, 64,
                0xCC2E292B.toInt(), UiTheme.OUTLINE, 999f, textSizeSp = 14f
            ),
            Gravity.BOTTOM or Gravity.END, 14, 78
        )
        addAt(
            ControlLayoutManager.CTRL_START,
            makeTouchButton(
                ControlLayoutManager.CTRL_START, "START", BTN_START, 96, 38,
                0xCC2E292B.toInt(), UiTheme.OUTLINE, 999f, mono = true, textSizeSp = 12f
            ),
            Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL, 0, 22
        )
        addAt(
            ControlLayoutManager.CTRL_Z,
            makeTouchButton(
                ControlLayoutManager.CTRL_Z, "Z", BTN_Z, 54, 34,
                0xDD4338CA.toInt(), UiTheme.PRIMARY, 999f, mono = true, textSizeSp = 13f
            ),
            Gravity.TOP or Gravity.END, 122, 86
        )
        addAt(
            ControlLayoutManager.CTRL_DPAD,
            VirtualDPadView(
                ctx,
                isEditing = { isEditingControls },
                isSelected = { selectedControlId == ControlLayoutManager.CTRL_DPAD },
                onDrag = { v, ev -> handleControlDrag(ControlLayoutManager.CTRL_DPAD, v, ev) },
                onHaptic = { v -> triggerHaptic(v) },
                onDirectionChanged = { up, down, left, right ->
                    nativeSetButton(BTN_DUP, up)
                    nativeSetButton(BTN_DDOWN, down)
                    nativeSetButton(BTN_DLEFT, left)
                    nativeSetButton(BTN_DRIGHT, right)
                }
            ),
            Gravity.BOTTOM or Gravity.START, 206, 26, 114, 114
        )
        addAt(
            ControlLayoutManager.CTRL_CSTICK,
            VirtualCStickView(
                ctx,
                isEditing = { isEditingControls },
                isSelected = { selectedControlId == ControlLayoutManager.CTRL_CSTICK },
                onDrag = { v, ev -> handleControlDrag(ControlLayoutManager.CTRL_CSTICK, v, ev) },
                onStickMoved = { dx, dy ->
                    touchCX = dx
                    touchCY = dy
                    pushTouchSticks()
                }
            ),
            Gravity.BOTTOM or Gravity.END, 214, 24, 96, 96
        )

        applySavedControlLayout()
        applyExtraHudButtonsVisibility()
        return overlay
    }

    private fun applySavedControlLayout() {
        val d = resources.displayMetrics.density
        val prefs = getSharedPreferences(PREFS_NAME, MODE_PRIVATE)
        ControlLayoutManager.migrateLayoutIfNeeded(prefs)
        for ((id, view) in touchControlViews) {
            val t = ControlLayoutManager.loadTransform(prefs, id)
            view.translationX = t.dxDp * d
            view.translationY = t.dyDp * d
            view.scaleX = t.scale
            view.scaleY = t.scale
        }
    }

    // -------------------------------------------------------------------------
    // 7. EDITOR VISUAL DE CONTROLES NA TELA
    // -------------------------------------------------------------------------
    private fun buildEditorControlsOverlay(): FrameLayout = editorControlsController.build()

    private fun updateEditorStatus() {
        val view = touchControlViews[selectedControlId] ?: return
        val label = ControlLayoutManager.controlLabel(selectedControlId)
        val pct = round(view.scaleX * 100f).toInt()
        editorControlsController.updateStatus(label, pct)
        for ((id, v) in touchControlViews) {
            v.alpha = if (id == selectedControlId) 1.0f else 0.52f
            v.invalidate()
        }
    }

    private fun adjustSelectedScale(delta: Float) {
        val view = touchControlViews[selectedControlId] ?: return
        val next = (view.scaleX + delta).coerceIn(0.6f, 1.6f)
        val rounded = round(next * 10f) / 10f
        view.scaleX = rounded
        view.scaleY = rounded
        updateEditorStatus()
    }

    private fun resetControlLayout() {
        ControlLayoutManager.resetAllTransforms(getSharedPreferences(PREFS_NAME, MODE_PRIVATE))
        applySavedControlLayout()
        updateEditorStatus()
    }

    private fun handleControlDrag(ctrlId: String, view: View, event: MotionEvent): Boolean {
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                selectedControlId = ctrlId
                dragStartRawX = event.rawX
                dragStartRawY = event.rawY
                dragStartTx = view.translationX
                dragStartTy = view.translationY
                updateEditorStatus()
                return true
            }
            MotionEvent.ACTION_MOVE -> {
                var nextTx = dragStartTx + (event.rawX - dragStartRawX)
                var nextTy = dragStartTy + (event.rawY - dragStartRawY)
                if (editorSnapToGrid) {
                    val snapPx = 12f * resources.displayMetrics.density
                    nextTx = round(nextTx / snapPx) * snapPx
                    nextTy = round(nextTy / snapPx) * snapPx
                }
                val maxX = (touchOverlay.width.takeIf { it > 0 } ?: 2400).toFloat()
                val maxY = (touchOverlay.height.takeIf { it > 0 } ?: 1080).toFloat()
                val minTx = -view.left.toFloat()
                val maxTx = (maxX - view.right).coerceAtLeast(minTx)
                val minTy = -view.top.toFloat()
                val maxTy = (maxY - view.bottom).coerceAtLeast(minTy)
                view.translationX = nextTx.coerceIn(minTx, maxTx)
                view.translationY = nextTy.coerceIn(minTy, maxTy)
                return true
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> return true
        }
        return true
    }

    private fun enterControlLayoutEditor(fromGame: Boolean) {
        isEditingControls = true
        editOpenedFromGame = fromGame
        if (fromGame) {
            inGameMenuOverlay.visibility = View.GONE
            inGameSettingsBtn.visibility = View.GONE
            inGameTelemetryPill.visibility = View.GONE
            editorGridView.drawSolidBackdrop = false
        } else {
            settingsOverlay.visibility = View.GONE
            launcherScreen.visibility = View.GONE
            editorGridView.drawSolidBackdrop = true
        }
        editorGridView.showGrid = editorSnapToGrid
        editorGridView.visibility = View.VISIBLE
        editorGridView.invalidate()
        touchOverlay.alpha = 1.0f
        touchOverlay.visibility = View.VISIBLE
        editorControlsOverlay.visibility = View.VISIBLE
        selectedControlId = ControlLayoutManager.CTRL_STICK
        updateEditorStatus()
        hideSystemUI()
    }

    private fun exitControlLayoutEditor(save: Boolean) {
        if (!isEditingControls) return
        val d = resources.displayMetrics.density
        val prefs = getSharedPreferences(PREFS_NAME, MODE_PRIVATE)
        if (save) {
            for ((id, view) in touchControlViews) {
                ControlLayoutManager.saveTransform(
                    prefs,
                    id,
                    ControlTransform(view.translationX / d, view.translationY / d, view.scaleX)
                )
            }
        } else {
            applySavedControlLayout()
        }
        for ((_, view) in touchControlViews) {
            view.alpha = 0.88f
            view.invalidate()
        }
        isEditingControls = false
        editorControlsOverlay.visibility = View.GONE
        editorGridView.visibility = View.GONE
        touchOverlay.alpha = prefOverlayOpacity / 100f

        if (editOpenedFromGame) {
            touchOverlay.visibility = if (touchVisible) View.VISIBLE else View.GONE
            inGameSettingsBtn.visibility = View.VISIBLE
            updateTelemetryPill()
            inGameMenuOverlay.visibility = View.VISIBLE
            if (save) inGameMenuController.setStatusText(tr("● Layout dos controles salvo", "● Control layout saved"))
        } else {
            touchOverlay.visibility = View.GONE
            launcherScreen.visibility = View.VISIBLE
            settingsOverlay.visibility = View.VISIBLE
        }
        hideSystemUI()
    }

    // -------------------------------------------------------------------------
    // 8. REMAPEAMENTO DE CONTROLE FÍSICO — 3×4 Hardware Grid
    // -------------------------------------------------------------------------
    private fun buildGamepadRemapOverlay(): FrameLayout = gamepadRemapController.build()

    private fun refreshRemapUI() = gamepadRemapController.refresh()

    private fun openGamepadRemapOverlay() = gamepadRemapController.open()

    private fun closeGamepadRemapOverlay() = gamepadRemapController.close()

    // -------------------------------------------------------------------------
    // INPUT & LIFECYCLE
    // -------------------------------------------------------------------------
    private fun mapKeyCodeToButton(keyCode: Int): Int? = gamepadKeyToButton[keyCode]

    private fun isGamepadEvent(event: InputDevice?): Boolean {
        if (event == null) return false
        val src = event.sources
        return (src and InputDevice.SOURCE_GAMEPAD) == InputDevice.SOURCE_GAMEPAD ||
            (src and InputDevice.SOURCE_JOYSTICK) == InputDevice.SOURCE_JOYSTICK
    }

    private fun setTouchOverlayVisible(visible: Boolean) {
        touchVisible = visible
        if (visible) {
            rumbleController.setActiveGamepad(-1)
        }
        if (gameStarted && !isEditingControls) {
            touchOverlay.visibility = if (visible) View.VISIBLE else View.GONE
        }
    }

    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        val targetBtnId = gamepadRemapController.listeningBtnId
        if (targetBtnId != null && ::gamepadRemapOverlay.isInitialized &&
            gamepadRemapOverlay.visibility == View.VISIBLE
        ) {
            if (event.action == KeyEvent.ACTION_DOWN && event.repeatCount == 0) {
                val kc = event.keyCode
                if (kc == KeyEvent.KEYCODE_BACK) {
                    gamepadRemapController.listeningBtnId = null
                    refreshRemapUI()
                    return true
                }
                if (kc != KeyEvent.KEYCODE_VOLUME_UP && kc != KeyEvent.KEYCODE_VOLUME_DOWN &&
                    kc != KeyEvent.KEYCODE_POWER
                ) {
                    ControlLayoutManager.saveGamepadBinding(getSharedPreferences(PREFS_NAME, MODE_PRIVATE), targetBtnId, kc)
                    reloadGamepadBindings()
                    val label = ControlLayoutManager.gamepadLabel(targetBtnId)
                    gamepadRemapController.listeningBtnId = null
                    refreshRemapUI()
                    gamepadRemapController.showMappedStatus(label, ControlLayoutManager.formatKeyCode(kc))
                    return true
                }
            } else if (event.action == KeyEvent.ACTION_UP) {
                return true
            }
        }
        if (gameStarted && !isEditingControls && isGamepadEvent(event.device)) {
            rumbleController.setActiveGamepad(event.deviceId)
            val (hotkeyAction, consumeHotkey) = hotkeyHandler.onKeyEvent(prefGamepadHotkeys, event)
            if (hotkeyAction != null) {
                handleGamepadHotkeyAction(hotkeyAction)
                return true
            }
            if (consumeHotkey) {
                return true
            }
            if ((inGameMenuOverlay.visibility == View.VISIBLE || stateSlotsOverlay.visibility == View.VISIBLE) &&
                event.action == KeyEvent.ACTION_DOWN && event.repeatCount == 0 &&
                event.keyCode == KeyEvent.KEYCODE_BUTTON_B
            ) {
                handleBackAction()
                return true
            }
            val btn = mapKeyCodeToButton(event.keyCode)
            if (btn != null) {
                if (event.action == KeyEvent.ACTION_DOWN && touchVisible) {
                    setTouchOverlayVisible(false)
                }
                if (event.repeatCount == 0) {
                    nativeSetButton(btn, event.action == KeyEvent.ACTION_DOWN)
                }
                return true
            }
        }
        return super.dispatchKeyEvent(event)
    }

    override fun onGenericMotionEvent(event: MotionEvent): Boolean {
        if (gameStarted && !isEditingControls &&
            (event.source and InputDevice.SOURCE_JOYSTICK) == InputDevice.SOURCE_JOYSTICK &&
            event.action == MotionEvent.ACTION_MOVE
        ) {
            rumbleController.setActiveGamepad(event.deviceId)
            val dzThresh = prefStickDeadzonePct / 100f
            fun dz(v: Float): Float = if (abs(v) < dzThresh) 0f else v
            val lx = dz(event.getAxisValue(MotionEvent.AXIS_X))
            val ly = -dz(event.getAxisValue(MotionEvent.AXIS_Y))
            val rx = dz(event.getAxisValue(MotionEvent.AXIS_Z))
            val ry = -dz(event.getAxisValue(MotionEvent.AXIS_RZ))
            nativeSetStick(lx, ly, rx, ry)

            val lt = maxOf(
                event.getAxisValue(MotionEvent.AXIS_LTRIGGER),
                event.getAxisValue(MotionEvent.AXIS_BRAKE)
            )
            val rt = maxOf(
                event.getAxisValue(MotionEvent.AXIS_RTRIGGER),
                event.getAxisValue(MotionEvent.AXIS_GAS)
            )
            nativeSetTriggers(lt, rt)

            val hatX = event.getAxisValue(MotionEvent.AXIS_HAT_X)
            val hatY = event.getAxisValue(MotionEvent.AXIS_HAT_Y)
            nativeSetButton(BTN_DLEFT, hatX < -0.5f)
            nativeSetButton(BTN_DRIGHT, hatX > 0.5f)
            nativeSetButton(BTN_DUP, hatY < -0.5f)
            nativeSetButton(BTN_DDOWN, hatY > 0.5f)
            return true
        }
        return super.onGenericMotionEvent(event)
    }

    private fun findSavedGame(gameDir: File): SelectedGame? {
        return GameFileHelper.findSavedGame(this, intent, gameDir, PREFS_NAME, KEY_GAME_PATH, KEY_GAME_SIZE)
    }

    private fun copySysAssetsIfNeeded(targetSysDir: File) {
        GameFileHelper.copySysAssetsIfNeeded(this, targetSysDir)
    }

    override fun surfaceCreated(holder: SurfaceHolder) {
        val frame = holder.surfaceFrame
        surfaceReady = true
        Log.i(TAG, "surfaceCreated ${frame.width()}x${frame.height()}")
        nativeSetSurface(holder.surface, frame.width(), frame.height())
    }

    override fun surfaceChanged(holder: SurfaceHolder, format: Int, width: Int, height: Int) {
        Log.i(TAG, "surfaceChanged ${width}x${height}")
        nativeSetSurface(holder.surface, width, height)
    }

    override fun surfaceDestroyed(holder: SurfaceHolder) {
        surfaceReady = false
        Log.i(TAG, "surfaceDestroyed")
        nativeSetSurface(null, 0, 0)
    }

    private fun handleBackAction(): Boolean {
        if (isEditingControls) {
            exitControlLayoutEditor(save = false)
            return true
        }
        if (::gamepadRemapOverlay.isInitialized && gamepadRemapOverlay.visibility == View.VISIBLE) {
            closeGamepadRemapOverlay()
            return true
        }
        if (::stateSlotsOverlay.isInitialized && stateSlotsOverlay.visibility == View.VISIBLE) {
            closeStateSlotsToMenu()
            return true
        }
        if (::inGameMenuOverlay.isInitialized && inGameMenuOverlay.visibility == View.VISIBLE) {
            closeInGameMenu()
            return true
        }
        if (::settingsOverlay.isInitialized && settingsOverlay.visibility == View.VISIBLE) {
            applyNativeSettingsNow()
            settingsOverlay.visibility = View.GONE
            return true
        }
        if (gameStarted) {
            openInGameMenu()
            return true
        }
        return false
    }

    @Deprecated("Deprecated in Java")
    @Suppress("DEPRECATION")
    override fun onBackPressed() {
        if (!handleBackAction()) {
            super.onBackPressed()
        }
    }

    override fun onPause() {
        rumbleController.stop()
        audioFocusHelper.release()
        hotkeyHandler.reset()
        if (gameStarted) nativeSetPaused(true)
        super.onPause()
    }

    override fun onResume() {
        super.onResume()
        hideSystemUI()
        if (gameStarted &&
            inGameMenuOverlay.visibility != View.VISIBLE &&
            stateSlotsOverlay.visibility != View.VISIBLE &&
            !isEditingControls
        ) {
            nativeSetPaused(false)
            audioFocusHelper.acquire(prefAudioFocusPause)
        }
    }

    override fun onDestroy() {
        Log.i(TAG, "onDestroy")
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            backInvokedCallback?.let { onBackInvokedDispatcher.unregisterOnBackInvokedCallback(it) }
            backInvokedCallback = null
        }
        telemetryHandler.removeCallbacks(telemetryRunnable)
        telemetryHandler.removeCallbacks(rumbleRunnable)
        telemetryHandler.removeCallbacks(hideHudToastRunnable)
        rumbleController.stop()
        audioFocusHelper.release()
        hotkeyHandler.reset()
        stopAdpfSession()
        nativeRequestStop()
        super.onDestroy()
    }

    private fun hideSystemUI() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            window.insetsController?.let { controller ->
                controller.hide(WindowInsets.Type.statusBars() or WindowInsets.Type.navigationBars())
                controller.systemBarsBehavior =
                    WindowInsetsController.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            }
        } else {
            @Suppress("DEPRECATION")
            window.decorView.systemUiVisibility = (
                View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY
                    or View.SYSTEM_UI_FLAG_FULLSCREEN
                    or View.SYSTEM_UI_FLAG_HIDE_NAVIGATION
                    or View.SYSTEM_UI_FLAG_LAYOUT_STABLE
                    or View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN
                    or View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION
                )
        }
    }
}
