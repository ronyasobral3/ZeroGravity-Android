package com.zerogravity.android

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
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
import android.util.Log
import android.view.Gravity
import android.view.InputDevice
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.Surface
import android.view.SurfaceHolder
import android.view.SurfaceView
import android.view.View
import android.view.WindowInsets
import android.view.WindowInsetsController
import android.view.WindowManager
import android.widget.Button
import android.widget.FrameLayout
import android.widget.ImageButton
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.ScrollView
import android.widget.TextView
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.concurrent.thread
import kotlin.math.abs
import kotlin.math.hypot

class MainActivity : Activity(), SurfaceHolder.Callback {

    companion object {
        private const val TAG = "ZeroGravityAndroid"
        private const val REQ_PICK_GAME = 1001
        private const val REQ_EXPORT_SAVES = 1002
        private const val REQ_IMPORT_SAVES = 1003
        private const val PREFS_NAME = "zg_prefs"
        private const val KEY_GAME_PATH = "selected_game_path"
        private const val KEY_GAME_URI = "selected_game_uri"
        private const val KEY_GAME_SOURCE_LABEL = "selected_game_source_label"
        private const val KEY_GAME_SIZE = "selected_game_size"

        private const val KEY_GFX_BACKEND = "pref_gfx_backend"
        private const val KEY_EFB_SCALE = "pref_efb_scale"
        private const val KEY_ASPECT_MODE = "pref_aspect_mode"
        private const val KEY_SHOW_FPS = "pref_show_fps"
        private const val KEY_OVERLAY_OPACITY = "pref_overlay_opacity"
        private const val KEY_CPU_CLOCK_PCT = "pref_cpu_clock_pct"
        private const val KEY_VBI_SKIP = "pref_vbi_skip"
        private const val KEY_GPU_TEX_DECODE = "pref_gpu_tex_decode"
        private const val KEY_ADPF_ENABLED = "pref_adpf_enabled"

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
    private lateinit var layoutEditorBackdrop: View
    private lateinit var touchOverlay: FrameLayout
    private lateinit var layoutEditorBar: LinearLayout
    private lateinit var editorStatusText: TextView
    private lateinit var inGameSettingsBtn: ImageButton
    private lateinit var inGameMenuOverlay: FrameLayout
    private lateinit var inGameMenuStatusText: TextView
    private lateinit var inGameMenuToggleTouchBtn: Button
    private val loadSlotButtons = mutableListOf<Button>()
    private lateinit var launcherScreen: LinearLayout
    private lateinit var settingsOverlay: FrameLayout
    private lateinit var gamepadRemapOverlay: FrameLayout
    private lateinit var remapStatusText: TextView
    private val remapButtons = linkedMapOf<Int, Button>()
    private val touchControlViews = linkedMapOf<String, View>()
    private lateinit var subtitleText: TextView
    private lateinit var gamePathText: TextView
    private lateinit var copyProgressBar: ProgressBar
    private lateinit var pickGameBtn: Button
    private lateinit var settingsBtn: Button
    private lateinit var runGameBtn: Button
    private lateinit var exportSavesBtn: Button
    private lateinit var importSavesBtn: Button

    private var surfaceReady = false
    private var gameStarted = false
    private var isStopping = false
    private var isCopying = false
    private var touchVisible = true
    private var isEditingControls = false
    private var editOpenedFromGame = false
    private var selectedControlId = ControlLayoutManager.CTRL_STICK
    private var dragStartRawX = 0f
    private var dragStartRawY = 0f
    private var dragStartTx = 0f
    private var dragStartTy = 0f
    private var listeningRemapBtnId: Int? = null
    private val gamepadBindings = mutableMapOf<Int, Int>()
    private val gamepadKeyToButton = mutableMapOf<Int, Int>()
    private var selectedGameFile: File? = null

    private var prefGfxBackend = "Vulkan"
    private var prefEfbScale = 1
    private var prefAspectMode = 1
    private var prefShowFps = true
    private var prefOverlayOpacity = 85
    private var prefCpuClockPct = 100
    private var prefVbiSkip = true
    private var prefGpuTexDecode = false
    private var prefAdpfEnabled = true
    private var adpfSession: PerformanceHintManager.Session? = null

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
        gpuTexDecode: Boolean
    )
    private external fun nativeGetEmulationThreadIds(): IntArray
    private external fun nativeGetLatestFps(): Double
    private external fun nativeSetSurface(surface: Surface?, width: Int, height: Int)
    private external fun nativeStartGame(gamePath: String)
    private external fun nativeStopGame()
    private external fun nativeSetPaused(paused: Boolean)
    private external fun nativeSaveState(slot: Int): Boolean
    private external fun nativeLoadState(slot: Int): Boolean
    private external fun nativeHasSaveState(slot: Int): Boolean
    private external fun nativeSetButton(buttonId: Int, pressed: Boolean)
    private external fun nativeSetStick(mainX: Float, mainY: Float, cX: Float, cY: Float)
    private external fun nativeSetTriggers(l: Float, r: Float)
    private external fun nativeUpdateDeviceTelemetry(battTempDeciC: Int, battPct: Int, thermalStatus: Int)

    private val telemetryHandler = Handler(Looper.getMainLooper())
    private val telemetryRunnable = object : Runnable {
        override fun run() {
            pushDeviceTelemetry()
            updateAdpfHint()
            if (gameStarted && !isStopping) {
                telemetryHandler.postDelayed(this, 2000L)
            }
        }
    }

    private fun startAdpfIfSupported() {
        if (!prefAdpfEnabled || Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return
        if (adpfSession != null) return
        try {
            val tids = nativeGetEmulationThreadIds()
            if (tids.isEmpty()) return
            val mgr = getSystemService(PerformanceHintManager::class.java) ?: return
            val session = mgr.createHintSession(tids, 16_666_667L)
            if (session != null) {
                adpfSession = session
                Log.i(TAG, "ADPF PerformanceHintSession active for tids=${tids.joinToString(",")}")
            }
        } catch (e: Exception) {
            Log.w(TAG, "ADPF init skipped: ${e.message}")
        }
    }

    private fun updateAdpfHint() {
        if (!prefAdpfEnabled || Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return
        if (adpfSession == null) {
            startAdpfIfSupported()
        }
        val session = adpfSession ?: return
        try {
            val fps = nativeGetLatestFps()
            val actualNs = if (fps in 5.0..59.0) {
                (1_000_000_000.0 / fps).toLong().coerceIn(16_666_667L, 50_000_000L)
            } else {
                16_666_667L
            }
            session.reportActualWorkDuration(actualNs)
        } catch (_: Exception) {
        }
    }

    private fun stopAdpfSession() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            try {
                adpfSession?.close()
            } catch (_: Exception) {
            }
        }
        adpfSession = null
    }

    private fun pushDeviceTelemetry() {
        try {
            val battIntent = registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
            val tempDeciC = battIntent?.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, 0) ?: 0
            val level = battIntent?.getIntExtra(BatteryManager.EXTRA_LEVEL, -1) ?: -1
            val scale = battIntent?.getIntExtra(BatteryManager.EXTRA_SCALE, 100) ?: 100
            val pct = if (level >= 0 && scale > 0) (level * 100) / scale else -1
            val pm = getSystemService(POWER_SERVICE) as? PowerManager
            val thermal = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q && pm != null) {
                pm.currentThermalStatus
            } else {
                -1
            }
            nativeUpdateDeviceTelemetry(tempDeciC, pct, thermal)
        } catch (_: Exception) {
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)

        loadSettings()

        val root = FrameLayout(this)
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

        layoutEditorBackdrop = View(this).apply {
            setBackgroundColor(0xD9061024.toInt())
            visibility = View.GONE
        }
        root.addView(
            layoutEditorBackdrop,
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

        layoutEditorBar = buildLayoutEditorBar()
        layoutEditorBar.visibility = View.GONE
        val d = resources.displayMetrics.density
        root.addView(
            layoutEditorBar,
            FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.WRAP_CONTENT,
                FrameLayout.LayoutParams.WRAP_CONTENT,
                Gravity.TOP or Gravity.CENTER_HORIZONTAL
            ).apply {
                topMargin = (14 * d).toInt()
            }
        )

        inGameSettingsBtn = ImageButton(this).apply {
            setImageResource(R.drawable.ic_settings)
            scaleType = ImageView.ScaleType.CENTER_INSIDE
            contentDescription = "Configurações"
            background = makeRoundedBg(0x990E2046.toInt(), 0x8893C5FD.toInt(), 20f, 1.2f)
            setPadding((9 * d).toInt(), (9 * d).toInt(), (9 * d).toInt(), (9 * d).toInt())
            alpha = 0.72f
            visibility = View.GONE
            setOnClickListener {
                openInGameMenu()
            }
        }
        val gearParams = FrameLayout.LayoutParams(
            (40 * d).toInt(),
            (40 * d).toInt(),
            Gravity.TOP or Gravity.END
        ).apply {
            setMargins(0, (28 * d).toInt(), (14 * d).toInt(), 0)
        }
        root.addView(inGameSettingsBtn, gearParams)

        inGameMenuOverlay = buildInGameMenuOverlay()
        inGameMenuOverlay.visibility = View.GONE
        root.addView(
            inGameMenuOverlay,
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
        nativeApplySettings(
            gfxBackend,
            prefEfbScale,
            prefAspectMode,
            prefShowFps,
            prefCpuClockPct,
            prefVbiSkip,
            prefGpuTexDecode
        )

        selectedGameFile = findGameFile(gameDir)
        updateLauncherUI()

        if (intent?.getBooleanExtra("auto_start", false) == true && selectedGameFile != null) {
            surfaceView.post { tryStartGame() }
        }
    }

    private fun makeRoundedBg(color: Int, strokeColor: Int, radiusDp: Float, strokeDp: Float = 1.5f): GradientDrawable {
        val d = resources.displayMetrics.density
        return GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = radiusDp * d
            setColor(color)
            setStroke((strokeDp * d).toInt(), strokeColor)
        }
    }

    private fun buildLauncherScreen(): LinearLayout {
        val d = resources.displayMetrics.density
        val padH = (32 * d).toInt()
        val padV = (18 * d).toInt()

        val container = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setBackgroundColor(0xFF08142E.toInt())
            setPadding(padH, padV, padH, padV)
            isClickable = true
            isFocusable = true
        }

        val card = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            background = makeRoundedBg(0xFF0E2046.toInt(), 0x553B82F6, 18f, 1.5f)
            setPadding((28 * d).toInt(), (20 * d).toInt(), (28 * d).toInt(), (22 * d).toInt())
        }

        val logoRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }

        val logo = ImageView(this).apply {
            setImageResource(R.drawable.app_logo)
            scaleType = ImageView.ScaleType.FIT_CENTER
        }
        logoRow.addView(logo, LinearLayout.LayoutParams((108 * d).toInt(), (108 * d).toInt()))

        val titleCol = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding((20 * d).toInt(), 0, 0, 0)
        }
        val title = TextView(this).apply {
            text = "ZeroGravity Android"
            textSize = 20f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(0xFFFFFFFF.toInt())
            maxLines = 1
        }
        subtitleText = TextView(this).apply {
            text = formatSubtitle()
            textSize = 12f
            setTextColor(0xFF93C5FD.toInt())
            setPadding(0, (4 * d).toInt(), 0, 0)
            maxLines = 1
        }
        gamePathText = TextView(this).apply {
            text = "Nenhum arquivo selecionado"
            textSize = 12f
            setTextColor(0xFFE2E8F0.toInt())
            setPadding(0, (10 * d).toInt(), 0, 0)
            maxLines = 2
        }
        titleCol.addView(title)
        titleCol.addView(subtitleText)
        titleCol.addView(gamePathText)
        logoRow.addView(
            titleCol,
            LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        )
        card.addView(
            logoRow,
            LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            )
        )

        copyProgressBar = ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal).apply {
            max = 100
            progress = 0
            visibility = View.GONE
        }
        val progLp = LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT,
            (10 * d).toInt()
        ).apply { topMargin = (14 * d).toInt() }
        card.addView(copyProgressBar, progLp)

        val btnRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
        }
        val btnRowLp = LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.WRAP_CONTENT,
            LinearLayout.LayoutParams.WRAP_CONTENT
        ).apply { topMargin = (20 * d).toInt() }

        pickGameBtn = Button(this).apply {
            text = "SELECIONAR ISO / RVZ"
            textSize = 13f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(0xFFFFFFFF.toInt())
            background = makeRoundedBg(0xFF1D4ED8.toInt(), 0x8893C5FD.toInt(), 12f, 1.5f)
            setPadding((18 * d).toInt(), (11 * d).toInt(), (18 * d).toInt(), (11 * d).toInt())
            setOnClickListener { openGamePicker() }
        }

        settingsBtn = Button(this).apply {
            text = "CONFIGURAÇÕES"
            textSize = 13f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(0xFFE2E8F0.toInt())
            background = makeRoundedBg(0xFF1E293B.toInt(), 0x8864748B.toInt(), 12f, 1.5f)
            setPadding((18 * d).toInt(), (11 * d).toInt(), (18 * d).toInt(), (11 * d).toInt())
            setOnClickListener {
                settingsOverlay.visibility = View.VISIBLE
            }
        }

        runGameBtn = Button(this).apply {
            text = "RODAR JOGO"
            textSize = 13f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(0xFFFFFFFF.toInt())
            background = makeRoundedBg(0xFF059669.toInt(), 0xAA6EE7B7.toInt(), 12f, 1.5f)
            setPadding((22 * d).toInt(), (11 * d).toInt(), (22 * d).toInt(), (11 * d).toInt())
            setOnClickListener { tryStartGame() }
        }

        btnRow.addView(pickGameBtn)
        val cfgLp = LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.WRAP_CONTENT,
            LinearLayout.LayoutParams.WRAP_CONTENT
        ).apply { leftMargin = (12 * d).toInt() }
        btnRow.addView(settingsBtn, cfgLp)
        val runLp = LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.WRAP_CONTENT,
            LinearLayout.LayoutParams.WRAP_CONTENT
        ).apply { leftMargin = (12 * d).toInt() }
        btnRow.addView(runGameBtn, runLp)
        card.addView(btnRow, btnRowLp)

        val saveRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
        }
        exportSavesBtn = Button(this).apply {
            text = "EXPORTAR SAVE (.ZIP)"
            textSize = 11.5f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(0xFF93C5FD.toInt())
            background = makeRoundedBg(0xFF10254D.toInt(), 0x663B82F6, 10f, 1.2f)
            setPadding((14 * d).toInt(), (8 * d).toInt(), (14 * d).toInt(), (8 * d).toInt())
            setOnClickListener { launchExportSaves() }
        }
        importSavesBtn = Button(this).apply {
            text = "IMPORTAR SAVE (.ZIP)"
            textSize = 11.5f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(0xFF93C5FD.toInt())
            background = makeRoundedBg(0xFF10254D.toInt(), 0x663B82F6, 10f, 1.2f)
            setPadding((14 * d).toInt(), (8 * d).toInt(), (14 * d).toInt(), (8 * d).toInt())
            setOnClickListener { launchImportSaves() }
        }
        saveRow.addView(exportSavesBtn)
        saveRow.addView(
            importSavesBtn,
            LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { leftMargin = (12 * d).toInt() }
        )
        card.addView(
            saveRow,
            LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = (12 * d).toInt() }
        )

        val hint = TextView(this).apply {
            text = "Use apenas sua própria cópia do disco (.iso, .rvz, .wbfs, .gcm ou .dol)."
            textSize = 11f
            setTextColor(0xFF94A3B8.toInt())
            setPadding(0, (10 * d).toInt(), 0, 0)
        }
        card.addView(hint)

        container.addView(
            card,
            LinearLayout.LayoutParams(
                (560 * d).toInt(),
                LinearLayout.LayoutParams.WRAP_CONTENT
            )
        )
        return container
    }

    private fun loadSettings() {
        val prefs = getSharedPreferences(PREFS_NAME, MODE_PRIVATE)
        prefGfxBackend = prefs.getString(KEY_GFX_BACKEND, "Vulkan") ?: "Vulkan"
        if (prefGfxBackend != "Vulkan" && prefGfxBackend != "OGL") prefGfxBackend = "Vulkan"
        prefEfbScale = prefs.getInt(KEY_EFB_SCALE, 1).coerceIn(1, 3)
        prefAspectMode = prefs.getInt(KEY_ASPECT_MODE, 1).coerceIn(0, 3)
        prefShowFps = prefs.getBoolean(KEY_SHOW_FPS, true)
        prefOverlayOpacity = prefs.getInt(KEY_OVERLAY_OPACITY, 85).coerceIn(35, 100)
        prefCpuClockPct = prefs.getInt(KEY_CPU_CLOCK_PCT, 100).coerceIn(60, 100)
        prefVbiSkip = prefs.getBoolean(KEY_VBI_SKIP, true)
        prefGpuTexDecode = prefs.getBoolean(KEY_GPU_TEX_DECODE, false)
        prefAdpfEnabled = prefs.getBoolean(KEY_ADPF_ENABLED, true)
        reloadGamepadBindings()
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

    private fun saveSettings() {
        getSharedPreferences(PREFS_NAME, MODE_PRIVATE).edit()
            .putString(KEY_GFX_BACKEND, prefGfxBackend)
            .putInt(KEY_EFB_SCALE, prefEfbScale)
            .putInt(KEY_ASPECT_MODE, prefAspectMode)
            .putBoolean(KEY_SHOW_FPS, prefShowFps)
            .putInt(KEY_OVERLAY_OPACITY, prefOverlayOpacity)
            .putInt(KEY_CPU_CLOCK_PCT, prefCpuClockPct)
            .putBoolean(KEY_VBI_SKIP, prefVbiSkip)
            .putBoolean(KEY_GPU_TEX_DECODE, prefGpuTexDecode)
            .putBoolean(KEY_ADPF_ENABLED, prefAdpfEnabled)
            .apply()
        if (::subtitleText.isInitialized) {
            subtitleText.text = formatSubtitle()
        }
        if (::touchOverlay.isInitialized) {
            touchOverlay.alpha = prefOverlayOpacity / 100f
        }
    }

    private fun formatSubtitle(): String {
        val backendLabel = if (prefGfxBackend == "OGL") "OpenGL ES" else "Vulkan"
        val aspectLabel = when (prefAspectMode) {
            0 -> "Auto"
            1 -> "16:9"
            2 -> "4:3"
            3 -> "Tela Cheia"
            else -> "16:9"
        }
        val clockPart = if (prefCpuClockPct != 100) ", CPU ${prefCpuClockPct}%" else ""
        return "Android ARM64  •  JITARM64 + $backendLabel (${prefEfbScale}x, $aspectLabel$clockPart)"
    }

    private fun <T> buildOptionRow(
        label: String,
        options: List<Pair<String, T>>,
        getSelected: () -> T,
        onSelect: (T) -> Unit
    ): LinearLayout {
        val d = resources.displayMetrics.density
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, (7 * d).toInt(), 0, (7 * d).toInt())
        }
        val title = TextView(this).apply {
            text = label
            textSize = 13f
            setTextColor(0xFFE2E8F0.toInt())
        }
        row.addView(title, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))

        val pills = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.END or Gravity.CENTER_VERTICAL
        }
        val buttons = mutableListOf<Pair<TextView, T>>()

        fun refreshPills() {
            val cur = getSelected()
            for ((btn, value) in buttons) {
                val selected = (value == cur)
                btn.background = if (selected) {
                    makeRoundedBg(0xFF2563EB.toInt(), 0xCC93C5FD.toInt(), 8f, 1.5f)
                } else {
                    makeRoundedBg(0xFF16274D.toInt(), 0x553B82F6, 8f, 1f)
                }
                btn.setTextColor(if (selected) 0xFFFFFFFF.toInt() else 0xFFCBD5E1.toInt())
                btn.typeface = if (selected) Typeface.DEFAULT_BOLD else Typeface.DEFAULT
            }
        }

        for ((index, pair) in options.withIndex()) {
            val (textLabel, value) = pair
            val pill = TextView(this).apply {
                text = textLabel
                textSize = 12f
                gravity = Gravity.CENTER
                setPadding((12 * d).toInt(), (7 * d).toInt(), (12 * d).toInt(), (7 * d).toInt())
                setOnClickListener {
                    onSelect(value)
                    saveSettings()
                    refreshPills()
                }
            }
            val lp = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply {
                if (index > 0) leftMargin = (6 * d).toInt()
            }
            pills.addView(pill, lp)
            buttons.add(pill to value)
        }
        refreshPills()
        row.addView(pills)
        return row
    }

    private fun buildSettingsOverlay(): FrameLayout {
        val d = resources.displayMetrics.density
        val backdrop = FrameLayout(this).apply {
            setBackgroundColor(0xCC040A18.toInt())
            isClickable = true
            isFocusable = true
            setOnClickListener { visibility = View.GONE }
        }

        val card = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = makeRoundedBg(0xFF0E2046.toInt(), 0x883B82F6.toInt(), 18f, 1.5f)
            setPadding((24 * d).toInt(), (18 * d).toInt(), (24 * d).toInt(), (18 * d).toInt())
            isClickable = true
        }

        val headerRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, 0, 0, (10 * d).toInt())
        }
        val heading = TextView(this).apply {
            text = "Configurações"
            textSize = 18f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(0xFFFFFFFF.toInt())
        }
        val closeBtn = Button(this).apply {
            text = "FECHAR"
            textSize = 12f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(0xFFFFFFFF.toInt())
            background = makeRoundedBg(0xFF1D4ED8.toInt(), 0x8893C5FD.toInt(), 10f, 1.5f)
            setPadding((16 * d).toInt(), (7 * d).toInt(), (16 * d).toInt(), (7 * d).toInt())
            setOnClickListener { backdrop.visibility = View.GONE }
        }
        headerRow.addView(heading, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        headerRow.addView(closeBtn)
        card.addView(headerRow)

        val scroll = ScrollView(this)
        val content = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
        }

        content.addView(
            buildOptionRow(
                label = "Backend gráfico",
                options = listOf("Vulkan" to "Vulkan", "OpenGL ES" to "OGL"),
                getSelected = { prefGfxBackend },
                onSelect = { prefGfxBackend = it }
            )
        )
        content.addView(
            buildOptionRow(
                label = "Resolução interna",
                options = listOf("1x (480p)" to 1, "2x (720p)" to 2, "3x (1080p)" to 3),
                getSelected = { prefEfbScale },
                onSelect = { prefEfbScale = it }
            )
        )
        content.addView(
            buildOptionRow(
                label = "Proporção da tela",
                options = listOf("16:9" to 1, "Auto" to 0, "4:3" to 2, "Esticar" to 3),
                getSelected = { prefAspectMode },
                onSelect = { prefAspectMode = it }
            )
        )
        content.addView(
            buildOptionRow(
                label = "Clock da CPU emulada",
                options = listOf("60%" to 60, "70%" to 70, "80%" to 80, "100%" to 100),
                getSelected = { prefCpuClockPct },
                onSelect = { prefCpuClockPct = it }
            )
        )
        content.addView(
            buildOptionRow(
                label = "VBI Skip (menos engasgos de áudio)",
                options = listOf("Ligado" to true, "Desligado" to false),
                getSelected = { prefVbiSkip },
                onSelect = { prefVbiSkip = it }
            )
        )
        content.addView(
            buildOptionRow(
                label = "Decodificação de texturas na GPU",
                options = listOf("Ligado" to true, "Desligado" to false),
                getSelected = { prefGpuTexDecode },
                onSelect = { prefGpuTexDecode = it }
            )
        )
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            content.addView(
                buildOptionRow(
                    label = "Modo desempenho Android (ADPF)",
                    options = listOf("Ligado" to true, "Desligado" to false),
                    getSelected = { prefAdpfEnabled },
                    onSelect = { prefAdpfEnabled = it }
                )
            )
        }
        content.addView(
            buildOptionRow(
                label = "Contador de FPS na tela",
                options = listOf("Ligado" to true, "Desligado" to false),
                getSelected = { prefShowFps },
                onSelect = { prefShowFps = it }
            )
        )
        content.addView(
            buildOptionRow(
                label = "Opacidade dos botões na tela",
                options = listOf("35%" to 35, "60%" to 60, "85%" to 85, "100%" to 100),
                getSelected = { prefOverlayOpacity },
                onSelect = { prefOverlayOpacity = it }
            )
        )

        // Custom controls action rows
        val customRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, (10 * d).toInt(), 0, (4 * d).toInt())
        }
        val editTouchBtn = Button(this).apply {
            text = "EDITAR BOTÕES NA TELA"
            textSize = 11.5f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(0xFFFFFFFF.toInt())
            background = makeRoundedBg(0xFF1E293B.toInt(), 0x8864748B.toInt(), 10f, 1.2f)
            setPadding((12 * d).toInt(), (9 * d).toInt(), (12 * d).toInt(), (9 * d).toInt())
            setOnClickListener { enterControlLayoutEditor(fromGame = false) }
        }
        val remapGamepadBtn = Button(this).apply {
            text = "REMAPEAR CONTROLE FÍSICO"
            textSize = 11.5f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(0xFFFFFFFF.toInt())
            background = makeRoundedBg(0xFF1E293B.toInt(), 0x8864748B.toInt(), 10f, 1.2f)
            setPadding((12 * d).toInt(), (9 * d).toInt(), (12 * d).toInt(), (9 * d).toInt())
            setOnClickListener { openGamepadRemapOverlay() }
        }
        customRow.addView(
            editTouchBtn,
            LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        )
        customRow.addView(
            remapGamepadBtn,
            LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
                leftMargin = (10 * d).toInt()
            }
        )
        content.addView(customRow)

        val note = TextView(this).apply {
            text = "As alterações são salvas automaticamente e aplicadas ao iniciar o jogo."
            textSize = 11f
            setTextColor(0xFF94A3B8.toInt())
            setPadding(0, (10 * d).toInt(), 0, 0)
        }
        content.addView(note)

        scroll.addView(content)
        card.addView(
            scroll,
            LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            )
        )

        val cardLp = FrameLayout.LayoutParams(
            (560 * d).toInt(),
            FrameLayout.LayoutParams.WRAP_CONTENT,
            Gravity.CENTER
        ).apply {
            topMargin = (14 * d).toInt()
            bottomMargin = (14 * d).toInt()
        }
        backdrop.addView(card, cardLp)
        return backdrop
    }

    private fun buildInGameMenuOverlay(): FrameLayout {
        val d = resources.displayMetrics.density
        val backdrop = FrameLayout(this).apply {
            setBackgroundColor(0xCC040A18.toInt())
            isClickable = true
            isFocusable = true
            setOnClickListener { closeInGameMenu() }
        }

        val card = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = makeRoundedBg(0xFF0E2046.toInt(), 0x883B82F6.toInt(), 18f, 1.5f)
            setPadding((22 * d).toInt(), (16 * d).toInt(), (22 * d).toInt(), (16 * d).toInt())
            isClickable = true
        }

        val headerRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, 0, 0, (6 * d).toInt())
        }
        val title = TextView(this).apply {
            text = "Menu rápido"
            textSize = 18f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(0xFFFFFFFF.toInt())
        }
        val continueBtn = Button(this).apply {
            text = "CONTINUAR"
            textSize = 12f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(0xFFFFFFFF.toInt())
            background = makeRoundedBg(0xFF059669.toInt(), 0xAA6EE7B7.toInt(), 10f, 1.5f)
            setPadding((16 * d).toInt(), (8 * d).toInt(), (16 * d).toInt(), (8 * d).toInt())
            setOnClickListener { closeInGameMenu() }
        }
        headerRow.addView(title, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        headerRow.addView(continueBtn)
        card.addView(headerRow)

        inGameMenuStatusText = TextView(this).apply {
            text = "Jogo pausado"
            textSize = 12f
            setTextColor(0xFF93C5FD.toInt())
            setPadding(0, 0, 0, (10 * d).toInt())
        }
        card.addView(inGameMenuStatusText)

        val scroll = ScrollView(this)
        val content = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
        }

        // Save State row (Slots 1-3)
        val saveRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, (4 * d).toInt(), 0, (4 * d).toInt())
        }
        val saveLabel = TextView(this).apply {
            text = "Salvar estado"
            textSize = 13f
            setTextColor(0xFFE2E8F0.toInt())
        }
        saveRow.addView(saveLabel, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        for (slot in 1..3) {
            val btn = Button(this).apply {
                text = "Slot $slot"
                textSize = 12f
                typeface = Typeface.DEFAULT_BOLD
                setTextColor(0xFFFFFFFF.toInt())
                background = makeRoundedBg(0xFF1D4ED8.toInt(), 0x8893C5FD.toInt(), 8f, 1.2f)
                setPadding((12 * d).toInt(), (6 * d).toInt(), (12 * d).toInt(), (6 * d).toInt())
                setOnClickListener {
                    if (nativeSaveState(slot)) {
                        inGameMenuStatusText.text = "Estado salvo no Slot $slot!"
                        refreshInGameMenuState(forceOccupiedSlot = slot)
                    } else {
                        inGameMenuStatusText.text = "Não foi possível salvar no Slot $slot."
                    }
                }
            }
            val lp = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { if (slot > 1) leftMargin = (6 * d).toInt() }
            saveRow.addView(btn, lp)
        }
        content.addView(saveRow)

        // Load State row (Slots 1-3)
        val loadRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, (4 * d).toInt(), 0, (8 * d).toInt())
        }
        val loadLabel = TextView(this).apply {
            text = "Carregar estado"
            textSize = 13f
            setTextColor(0xFFE2E8F0.toInt())
        }
        loadRow.addView(loadLabel, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        loadSlotButtons.clear()
        for (slot in 1..3) {
            val btn = Button(this).apply {
                text = "Slot $slot"
                textSize = 12f
                typeface = Typeface.DEFAULT_BOLD
                setTextColor(0xFFFFFFFF.toInt())
                background = makeRoundedBg(0xFF16274D.toInt(), 0x553B82F6, 8f, 1.2f)
                setPadding((12 * d).toInt(), (6 * d).toInt(), (12 * d).toInt(), (6 * d).toInt())
                setOnClickListener {
                    if (nativeLoadState(slot)) {
                        inGameMenuOverlay.visibility = View.GONE
                        hideSystemUI()
                        if (gameStarted) nativeSetPaused(false)
                    } else {
                        inGameMenuStatusText.text = "Slot $slot está vazio."
                    }
                }
            }
            val lp = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { if (slot > 1) leftMargin = (6 * d).toInt() }
            loadRow.addView(btn, lp)
            loadSlotButtons.add(btn)
        }
        content.addView(loadRow)

        // Controls row: toggle visibility + edit layout
        val controlsRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
        }
        inGameMenuToggleTouchBtn = Button(this).apply {
            text = "OCULTAR CONTROLES"
            textSize = 11.5f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(0xFFE2E8F0.toInt())
            background = makeRoundedBg(0xFF1E293B.toInt(), 0x8864748B.toInt(), 10f, 1.2f)
            setPadding((12 * d).toInt(), (9 * d).toInt(), (12 * d).toInt(), (9 * d).toInt())
            setOnClickListener {
                setTouchOverlayVisible(!touchVisible)
                refreshInGameMenuState()
            }
        }
        val editControlsInGameBtn = Button(this).apply {
            text = "EDITAR BOTÕES"
            textSize = 11.5f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(0xFFE2E8F0.toInt())
            background = makeRoundedBg(0xFF1E293B.toInt(), 0x8864748B.toInt(), 10f, 1.2f)
            setPadding((12 * d).toInt(), (9 * d).toInt(), (12 * d).toInt(), (9 * d).toInt())
            setOnClickListener {
                enterControlLayoutEditor(fromGame = true)
            }
        }
        controlsRow.addView(
            inGameMenuToggleTouchBtn,
            LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        )
        controlsRow.addView(
            editControlsInGameBtn,
            LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
                leftMargin = (10 * d).toInt()
            }
        )
        content.addView(
            controlsRow,
            LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = (4 * d).toInt() }
        )

        // Bottom actions: Configurações / Voltar ao Launcher
        val bottomRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
        }
        val settingsExitBtn = Button(this).apply {
            text = "CONFIGURAÇÕES"
            textSize = 12f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(0xFFFFFFFF.toInt())
            background = makeRoundedBg(0xFF1D4ED8.toInt(), 0x8893C5FD.toInt(), 10f, 1.2f)
            setPadding((14 * d).toInt(), (9 * d).toInt(), (14 * d).toInt(), (9 * d).toInt())
            setOnClickListener { exitGameToLauncher(openSettings = true) }
        }
        val launcherExitBtn = Button(this).apply {
            text = "VOLTAR AO LAUNCHER"
            textSize = 12f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(0xFFFCA5A5.toInt())
            background = makeRoundedBg(0xFF451A1A.toInt(), 0x99EF4444.toInt(), 10f, 1.2f)
            setPadding((14 * d).toInt(), (9 * d).toInt(), (14 * d).toInt(), (9 * d).toInt())
            setOnClickListener { exitGameToLauncher(openSettings = false) }
        }
        bottomRow.addView(
            settingsExitBtn,
            LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        )
        bottomRow.addView(
            launcherExitBtn,
            LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
                leftMargin = (10 * d).toInt()
            }
        )
        content.addView(
            bottomRow,
            LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = (10 * d).toInt() }
        )

        scroll.addView(content)
        card.addView(
            scroll,
            LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            )
        )

        backdrop.addView(
            card,
            FrameLayout.LayoutParams(
                (480 * d).toInt(),
                FrameLayout.LayoutParams.WRAP_CONTENT,
                Gravity.CENTER
            ).apply {
                topMargin = (12 * d).toInt()
                bottomMargin = (12 * d).toInt()
            }
        )
        return backdrop
    }

    private fun refreshInGameMenuState(forceOccupiedSlot: Int = -1) {
        inGameMenuToggleTouchBtn.text = if (touchVisible) {
            "OCULTAR CONTROLES"
        } else {
            "MOSTRAR CONTROLES"
        }
        for (i in loadSlotButtons.indices) {
            val slot = i + 1
            val hasState = (slot == forceOccupiedSlot) || nativeHasSaveState(slot)
            val btn = loadSlotButtons[i]
            btn.isEnabled = hasState
            btn.alpha = if (hasState) 1.0f else 0.4f
            btn.background = if (hasState) {
                makeRoundedBg(0xFF0F766E.toInt(), 0xAA5EEAD4.toInt(), 8f, 1.2f)
            } else {
                makeRoundedBg(0xFF16274D.toInt(), 0x553B82F6, 8f, 1.2f)
            }
        }
    }

    private fun openInGameMenu() {
        if (!gameStarted || isStopping) return
        nativeSetPaused(true)
        inGameMenuStatusText.text = "Jogo pausado"
        refreshInGameMenuState()
        inGameMenuOverlay.visibility = View.VISIBLE
    }

    private fun closeInGameMenu() {
        inGameMenuOverlay.visibility = View.GONE
        hideSystemUI()
        if (gameStarted && !isStopping) {
            nativeSetPaused(false)
        }
    }

    private fun exitGameToLauncher(openSettings: Boolean) {
        if (!gameStarted || isStopping) return
        isStopping = true
        telemetryHandler.removeCallbacks(telemetryRunnable)
        stopAdpfSession()
        inGameMenuOverlay.visibility = View.GONE
        touchOverlay.visibility = View.GONE
        inGameSettingsBtn.visibility = View.GONE
        launcherScreen.visibility = View.VISIBLE
        gamePathText.text = "Encerrando jogo..."
        pickGameBtn.isEnabled = false
        settingsBtn.isEnabled = false
        exportSavesBtn.isEnabled = false
        importSavesBtn.isEnabled = false
        runGameBtn.isEnabled = false
        runGameBtn.alpha = 0.45f

        thread(name = "StopGameThread") {
            nativeStopGame()
            runOnUiThread {
                // Replace SurfaceView so Android allocates a fresh ANativeWindow (safe for Vulkan <-> OpenGL ES switch).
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
                updateLauncherUI()
                if (openSettings) {
                    settingsOverlay.visibility = View.VISIBLE
                }
                hideSystemUI()
            }
        }
    }

    private fun updateLauncherUI() {
        val f = selectedGameFile
        if (isCopying) {
            pickGameBtn.isEnabled = false
            exportSavesBtn.isEnabled = false
            importSavesBtn.isEnabled = false
            runGameBtn.isEnabled = false
            runGameBtn.alpha = 0.45f
            copyProgressBar.visibility = View.VISIBLE
            return
        }
        copyProgressBar.visibility = View.GONE
        pickGameBtn.isEnabled = true
        exportSavesBtn.isEnabled = true
        importSavesBtn.isEnabled = true
        if (f != null && f.exists()) {
            val prefs = getSharedPreferences(PREFS_NAME, MODE_PRIVATE)
            val savedLabel = prefs.getString(KEY_GAME_SOURCE_LABEL, null)
            val routeLabel = if (!savedLabel.isNullOrEmpty()) savedLabel else f.absolutePath
            val sizeMb = f.length() / (1024.0 * 1024.0)
            gamePathText.text = "Rota salva: $routeLabel (%.1f MB)".format(sizeMb)
            pickGameBtn.text = "TROCAR ISO / RVZ"
            runGameBtn.isEnabled = true
            runGameBtn.alpha = 1.0f
        } else {
            gamePathText.text = "Nenhum arquivo selecionado. Toque em \"SELECIONAR ISO / RVZ\"."
            pickGameBtn.text = "SELECIONAR ISO / RVZ"
            runGameBtn.isEnabled = false
            runGameBtn.alpha = 0.45f
        }
    }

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
                        val type = parts[0]
                        val relPath = parts[1]
                        val candidate = if (type.equals("primary", ignoreCase = true)) {
                            File(Environment.getExternalStorageDirectory(), relPath)
                        } else {
                            File("/storage/$type/$relPath")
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
            val docId = DocumentsContract.getDocumentId(uri)
            val parts = docId.split(":")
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

    @Deprecated("Deprecated in Java")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (resultCode != RESULT_OK) return
        val uri = data?.data ?: return

        if (requestCode == REQ_EXPORT_SAVES) {
            val extDir = getExternalFilesDir(null) ?: filesDir
            val userDir = File(extDir, "user")
            gamePathText.text = "Exportando saves..."
            exportSavesBtn.isEnabled = false
            importSavesBtn.isEnabled = false
            thread(name = "ExportSavesThread") {
                val res = SaveBackupManager.exportSaves(contentResolver, uri, userDir)
                runOnUiThread {
                    exportSavesBtn.isEnabled = true
                    importSavesBtn.isEnabled = true
                    gamePathText.text = res.fold(
                        onSuccess = { n -> "Backup exportado com sucesso ($n arquivo(s))!" },
                        onFailure = { e -> "Erro ao exportar save: ${e.message}" }
                    )
                }
            }
            return
        }

        if (requestCode == REQ_IMPORT_SAVES) {
            val extDir = getExternalFilesDir(null) ?: filesDir
            val userDir = File(extDir, "user").apply { mkdirs() }
            gamePathText.text = "Importando saves..."
            exportSavesBtn.isEnabled = false
            importSavesBtn.isEnabled = false
            thread(name = "ImportSavesThread") {
                val res = SaveBackupManager.importSaves(contentResolver, uri, userDir)
                runOnUiThread {
                    exportSavesBtn.isEnabled = true
                    importSavesBtn.isEnabled = true
                    gamePathText.text = res.fold(
                        onSuccess = { n -> "Saves restaurados com sucesso ($n arquivo(s))!" },
                        onFailure = { e -> "Erro ao importar save: ${e.message}" }
                    )
                }
            }
            return
        }

        if (requestCode != REQ_PICK_GAME) return
        try {
            val takeFlags = (data.flags and Intent.FLAG_GRANT_READ_URI_PERMISSION)
            if (takeFlags != 0) {
                contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
        } catch (_: Exception) {
        }

        val displayName = getDisplayName(uri)
        val ext = displayName.substringAfterLast('.', "").lowercase()
        if (ext !in setOf("iso", "rvz", "wbfs", "gcm", "dol")) {
            gamePathText.text = "Formato não suportado ($displayName). Use .iso, .rvz, .wbfs, .gcm ou .dol."
            return
        }

        val sourceLabel = formatSourceLabel(uri, displayName)
        val totalBytes = getFileSize(uri)
        val prefs = getSharedPreferences(PREFS_NAME, MODE_PRIVATE)

        // 1) If URI points to a directly readable file path, save it and skip copying entirely.
        val directPath = resolveReadablePath(uri)
        if (directPath != null) {
            val directFile = File(directPath)
            prefs.edit()
                .putString(KEY_GAME_PATH, directFile.absolutePath)
                .putString(KEY_GAME_URI, uri.toString())
                .putString(KEY_GAME_SOURCE_LABEL, sourceLabel)
                .putLong(KEY_GAME_SIZE, directFile.length())
                .apply()
            selectedGameFile = directFile
            updateLauncherUI()
            Log.i(TAG, "Saved direct readable route (no copy): $directPath")
            return
        }

        val extDir = getExternalFilesDir(null) ?: filesDir
        val gameDir = File(extDir, "game").apply { mkdirs() }
        val safeName = displayName.replace(Regex("[^A-Za-z0-9._ -]"), "_")
        val destFile = File(gameDir, safeName)

        // 2) If this exact URI or same-sized file is already stored in app files, reuse without copying.
        val savedUri = prefs.getString(KEY_GAME_URI, null)
        val savedPath = prefs.getString(KEY_GAME_PATH, null)
        val savedSize = prefs.getLong(KEY_GAME_SIZE, -1L)
        if (savedUri == uri.toString() && !savedPath.isNullOrEmpty()) {
            val existing = File(savedPath)
            if (existing.exists() && (totalBytes <= 0 || existing.length() == totalBytes)) {
                selectedGameFile = existing
                updateLauncherUI()
                Log.i(TAG, "Reusing already saved URI route without copying: $savedPath")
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
            selectedGameFile = destFile
            updateLauncherUI()
            Log.i(TAG, "Reusing matching local game file without copying: ${destFile.absolutePath}")
            return
        }
        if (savedSize > 0 && savedSize == totalBytes && !savedPath.isNullOrEmpty()) {
            val existing = File(savedPath)
            if (existing.exists()) {
                prefs.edit()
                    .putString(KEY_GAME_URI, uri.toString())
                    .putString(KEY_GAME_SOURCE_LABEL, sourceLabel)
                    .apply()
                selectedGameFile = existing
                updateLauncherUI()
                Log.i(TAG, "Reusing matching-size saved game without copying: ${existing.absolutePath}")
                return
            }
        }

        isCopying = true
        copyProgressBar.isIndeterminate = totalBytes <= 0
        copyProgressBar.progress = 0
        gamePathText.text = "Importando $displayName..."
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
                                        gamePathText.text = "Importando $displayName: $pct%% (%.0f / %.0f MB)".format(mb, totalMb)
                                    } else {
                                        gamePathText.text = "Importando $displayName: %.0f MB".format(mb)
                                    }
                                }
                            }
                        }
                    }
                } ?: throw IllegalStateException("Não foi possível abrir o arquivo selecionado")

                if (destFile.exists()) destFile.delete()
                if (!tmpFile.renameTo(destFile)) {
                    throw IllegalStateException("Falha ao finalizar cópia para ${destFile.name}")
                }

                prefs.edit()
                    .putString(KEY_GAME_PATH, destFile.absolutePath)
                    .putString(KEY_GAME_URI, uri.toString())
                    .putString(KEY_GAME_SOURCE_LABEL, sourceLabel)
                    .putLong(KEY_GAME_SIZE, destFile.length())
                    .apply()

                runOnUiThread {
                    selectedGameFile = destFile
                    isCopying = false
                    updateLauncherUI()
                }
            } catch (e: Exception) {
                Log.e(TAG, "Failed to import game file", e)
                runOnUiThread {
                    isCopying = false
                    updateLauncherUI()
                    gamePathText.text = "Erro ao importar: ${e.message}"
                }
            }
        }
    }

    private fun tryStartGame() {
        val gameFile = selectedGameFile ?: return
        if (!gameFile.exists() || gameStarted || isStopping || isCopying) return
        if (!surfaceReady) {
            gamePathText.text = "Aguardando superfície gráfica..."
            return
        }
        gameStarted = true
        inGameMenuOverlay.visibility = View.GONE
        settingsOverlay.visibility = View.GONE
        gamepadRemapOverlay.visibility = View.GONE
        launcherScreen.visibility = View.GONE
        touchOverlay.alpha = prefOverlayOpacity / 100f
        touchOverlay.visibility = if (touchVisible) View.VISIBLE else View.GONE
        inGameSettingsBtn.visibility = View.VISIBLE
        hideSystemUI()
        val effectiveGfx = intent?.getStringExtra("gfx_backend") ?: prefGfxBackend
        nativeApplySettings(
            effectiveGfx,
            prefEfbScale,
            prefAspectMode,
            prefShowFps,
            prefCpuClockPct,
            prefVbiSkip,
            prefGpuTexDecode
        )
        telemetryHandler.removeCallbacks(telemetryRunnable)
        telemetryHandler.post(telemetryRunnable)
        Log.i(TAG, "Starting game from launcher: ${gameFile.absolutePath}")
        nativeStartGame(gameFile.absolutePath)
    }

    private fun makeTouchButton(
        ctrlId: String,
        label: String,
        btnId: Int,
        widthDp: Int = 58,
        heightDp: Int = 58,
        color: Int = 0x99202020.toInt()
    ): TextView {
        val density = resources.displayMetrics.density
        return TextView(this).apply {
            text = label
            textSize = 14f
            gravity = Gravity.CENTER
            setTextColor(0xFFFFFFFF.toInt())
            background = makeRoundedBg(color, 0xCCFFFFFF.toInt(), 12f, 1.5f)
            width = (widthDp * density).toInt()
            height = (heightDp * density).toInt()
            elevation = 8f * density
            setOnTouchListener { v, event ->
                if (isEditingControls) {
                    return@setOnTouchListener handleControlDrag(ctrlId, v, event)
                }
                when (event.actionMasked) {
                    MotionEvent.ACTION_DOWN, MotionEvent.ACTION_POINTER_DOWN -> {
                        nativeSetButton(btnId, true)
                        v.alpha = 1.0f
                        true
                    }
                    MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL, MotionEvent.ACTION_POINTER_UP -> {
                        nativeSetButton(btnId, false)
                        v.alpha = 0.8f
                        true
                    }
                    else -> true
                }
            }
            alpha = 0.8f
        }
    }

    private inner class VirtualStickView(context: Context) : View(context) {
        private val basePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = 0x66202020
            style = Paint.Style.FILL
        }
        private val ringPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = 0xCCFFFFFF.toInt()
            style = Paint.Style.STROKE
            strokeWidth = 2f * resources.displayMetrics.density
        }
        private val knobPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = 0xCCDDDDDD.toInt()
            style = Paint.Style.FILL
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
            canvas.drawCircle(cx, cy, outerR, ringPaint)
            canvas.drawCircle(cx + stickX * maxMove, cy - stickY * maxMove, knobR, knobPaint)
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
            nativeSetStick(dx, dy, 0f, 0f)
            nativeSetButton(BTN_DLEFT, dx < -0.5f)
            nativeSetButton(BTN_DRIGHT, dx > 0.5f)
            nativeSetButton(BTN_DUP, dy > 0.5f)
            nativeSetButton(BTN_DDOWN, dy < -0.5f)
            invalidate()
        }

        private fun resetStick() {
            activePointerId = MotionEvent.INVALID_POINTER_ID
            stickX = 0f
            stickY = 0f
            nativeSetStick(0f, 0f, 0f, 0f)
            nativeSetButton(BTN_DLEFT, false)
            nativeSetButton(BTN_DRIGHT, false)
            nativeSetButton(BTN_DUP, false)
            nativeSetButton(BTN_DDOWN, false)
            invalidate()
        }

        override fun onTouchEvent(event: MotionEvent): Boolean {
            if (isEditingControls) {
                return handleControlDrag(ControlLayoutManager.CTRL_STICK, this, event)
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
                    if (idx >= 0) {
                        updateFromPointer(event.getX(idx), event.getY(idx))
                    }
                    return true
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    resetStick()
                    return true
                }
                MotionEvent.ACTION_POINTER_UP -> {
                    val idx = event.actionIndex
                    if (event.getPointerId(idx) == activePointerId) {
                        resetStick()
                    }
                    return true
                }
            }
            return super.onTouchEvent(event)
        }
    }

    private fun buildTouchOverlay(): FrameLayout {
        val d = resources.displayMetrics.density
        val overlay = FrameLayout(this)
        touchControlViews.clear()

        fun addAt(ctrlId: String, view: View, gravity: Int, mxDp: Int, myDp: Int, wDp: Int = 0, hDp: Int = 0) {
            val lp = FrameLayout.LayoutParams(
                if (wDp > 0) (wDp * d).toInt() else FrameLayout.LayoutParams.WRAP_CONTENT,
                if (hDp > 0) (hDp * d).toInt() else FrameLayout.LayoutParams.WRAP_CONTENT,
                gravity
            ).apply {
                when {
                    (gravity and Gravity.START) == Gravity.START -> leftMargin = (mxDp * d).toInt()
                    (gravity and Gravity.END) == Gravity.END -> rightMargin = (mxDp * d).toInt()
                }
                when {
                    (gravity and Gravity.TOP) == Gravity.TOP -> topMargin = (myDp * d).toInt()
                    (gravity and Gravity.BOTTOM) == Gravity.BOTTOM -> bottomMargin = (myDp * d).toInt()
                }
            }
            touchControlViews[ctrlId] = view
            overlay.addView(view, lp)
        }

        addAt(ControlLayoutManager.CTRL_STICK, VirtualStickView(this), Gravity.BOTTOM or Gravity.START, 26, 26, 168, 168)
        addAt(ControlLayoutManager.CTRL_L, makeTouchButton(ControlLayoutManager.CTRL_L, "L (GC)", BTN_L, 86, 44, 0xAA0055AA.toInt()), Gravity.BOTTOM or Gravity.START, 24, 224)
        addAt(ControlLayoutManager.CTRL_R, makeTouchButton(ControlLayoutManager.CTRL_R, "R (GD)", BTN_R, 86, 44, 0xAA0055AA.toInt()), Gravity.BOTTOM or Gravity.END, 24, 224)
        addAt(ControlLayoutManager.CTRL_A, makeTouchButton(ControlLayoutManager.CTRL_A, "A", BTN_A, 66, 66, 0xAA008844.toInt()), Gravity.BOTTOM or Gravity.END, 84, 42)
        addAt(ControlLayoutManager.CTRL_B, makeTouchButton(ControlLayoutManager.CTRL_B, "B", BTN_B, 56, 56, 0xAAAA2222.toInt()), Gravity.BOTTOM or Gravity.END, 160, 74)
        addAt(ControlLayoutManager.CTRL_X, makeTouchButton(ControlLayoutManager.CTRL_X, "X", BTN_X, 54, 54, 0xAA333333.toInt()), Gravity.BOTTOM or Gravity.END, 22, 112)
        addAt(ControlLayoutManager.CTRL_Y, makeTouchButton(ControlLayoutManager.CTRL_Y, "Y", BTN_Y, 54, 54, 0xAA333333.toInt()), Gravity.BOTTOM or Gravity.END, 92, 134)
        addAt(ControlLayoutManager.CTRL_START, makeTouchButton(ControlLayoutManager.CTRL_START, "START", BTN_START, 76, 38, 0xAA333333.toInt()), Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL, 0, 20)

        applySavedControlLayout()
        return overlay
    }

    private fun applySavedControlLayout() {
        val d = resources.displayMetrics.density
        val prefs = getSharedPreferences(PREFS_NAME, MODE_PRIVATE)
        for ((id, view) in touchControlViews) {
            val t = ControlLayoutManager.loadTransform(prefs, id)
            view.translationX = t.dxDp * d
            view.translationY = t.dyDp * d
            view.scaleX = t.scale
            view.scaleY = t.scale
        }
    }

    private fun buildLayoutEditorBar(): LinearLayout {
        val d = resources.displayMetrics.density
        val bar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            background = makeRoundedBg(0xEE0E2046.toInt(), 0xCC3B82F6.toInt(), 14f, 1.5f)
            setPadding((14 * d).toInt(), (8 * d).toInt(), (14 * d).toInt(), (8 * d).toInt())
            elevation = 16f * d
            isClickable = true
        }

        editorStatusText = TextView(this).apply {
            text = "Arraste os botões  •  Analógico: 100%"
            textSize = 12f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(0xFFFFFFFF.toInt())
        }
        bar.addView(editorStatusText)

        fun makeBarBtn(label: String, bg: Int, stroke: Int, onClick: () -> Unit): Button {
            return Button(this).apply {
                text = label
                textSize = 12f
                typeface = Typeface.DEFAULT_BOLD
                setTextColor(0xFFFFFFFF.toInt())
                background = makeRoundedBg(bg, stroke, 8f, 1.2f)
                setPadding((12 * d).toInt(), (6 * d).toInt(), (12 * d).toInt(), (6 * d).toInt())
                minWidth = 0
                minimumWidth = 0
                minHeight = 0
                minimumHeight = 0
                setOnClickListener { onClick() }
            }
        }

        val minusBtn = makeBarBtn("-", 0xFF1E293B.toInt(), 0x8893C5FD.toInt()) { adjustSelectedScale(-0.1f) }
        val plusBtn = makeBarBtn("+", 0xFF1E293B.toInt(), 0x8893C5FD.toInt()) { adjustSelectedScale(0.1f) }
        val resetBtn = makeBarBtn("RESETAR", 0xFF451A1A.toInt(), 0x99EF4444.toInt()) { resetControlLayout() }
        val saveBtn = makeBarBtn("SALVAR", 0xFF059669.toInt(), 0xAA6EE7B7.toInt()) { exitControlLayoutEditor(save = true) }

        val gap = (8 * d).toInt()
        bar.addView(minusBtn, LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply { leftMargin = (12 * d).toInt() })
        bar.addView(plusBtn, LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply { leftMargin = gap })
        bar.addView(resetBtn, LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply { leftMargin = gap })
        bar.addView(saveBtn, LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply { leftMargin = gap })
        return bar
    }

    private fun updateEditorStatus() {
        val view = touchControlViews[selectedControlId] ?: return
        val label = ControlLayoutManager.CONTROL_LABELS[selectedControlId] ?: selectedControlId
        val pct = (view.scaleX * 100f).toInt()
        editorStatusText.text = "Arraste para mover  •  $label: $pct%"
        for ((id, v) in touchControlViews) {
            v.alpha = if (id == selectedControlId) 1.0f else 0.55f
        }
    }

    private fun adjustSelectedScale(delta: Float) {
        val view = touchControlViews[selectedControlId] ?: return
        val next = (view.scaleX + delta).coerceIn(0.6f, 1.6f)
        val rounded = kotlin.math.round(next * 10f) / 10f
        view.scaleX = rounded
        view.scaleY = rounded
        updateEditorStatus()
    }

    private fun resetControlLayout() {
        val prefs = getSharedPreferences(PREFS_NAME, MODE_PRIVATE)
        ControlLayoutManager.resetAllTransforms(prefs)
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
                val dx = event.rawX - dragStartRawX
                val dy = event.rawY - dragStartRawY
                val nextTx = dragStartTx + dx
                val nextTy = dragStartTy + dy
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
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                return true
            }
        }
        return true
    }

    private fun enterControlLayoutEditor(fromGame: Boolean) {
        isEditingControls = true
        editOpenedFromGame = fromGame
        if (fromGame) {
            inGameMenuOverlay.visibility = View.GONE
            inGameSettingsBtn.visibility = View.GONE
            layoutEditorBackdrop.visibility = View.GONE
        } else {
            settingsOverlay.visibility = View.GONE
            launcherScreen.visibility = View.GONE
            layoutEditorBackdrop.visibility = View.VISIBLE
        }
        touchOverlay.alpha = 1.0f
        touchOverlay.visibility = View.VISIBLE
        layoutEditorBar.visibility = View.VISIBLE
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
            view.alpha = 0.8f
        }
        isEditingControls = false
        layoutEditorBar.visibility = View.GONE
        layoutEditorBackdrop.visibility = View.GONE
        touchOverlay.alpha = prefOverlayOpacity / 100f

        if (editOpenedFromGame) {
            touchOverlay.visibility = if (touchVisible) View.VISIBLE else View.GONE
            inGameSettingsBtn.visibility = View.VISIBLE
            inGameMenuOverlay.visibility = View.VISIBLE
            inGameMenuStatusText.text = if (save) "Layout dos controles salvo!" else "Jogo pausado"
        } else {
            touchOverlay.visibility = View.GONE
            launcherScreen.visibility = View.VISIBLE
            settingsOverlay.visibility = View.VISIBLE
        }
        hideSystemUI()
    }

    private fun buildGamepadRemapOverlay(): FrameLayout {
        val d = resources.displayMetrics.density
        val backdrop = FrameLayout(this).apply {
            setBackgroundColor(0xCC040A18.toInt())
            isClickable = true
            isFocusable = true
            setOnClickListener { closeGamepadRemapOverlay() }
        }

        val card = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = makeRoundedBg(0xFF0E2046.toInt(), 0x883B82F6.toInt(), 18f, 1.5f)
            setPadding((22 * d).toInt(), (16 * d).toInt(), (22 * d).toInt(), (16 * d).toInt())
            isClickable = true
        }

        val header = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, 0, 0, (6 * d).toInt())
        }
        val title = TextView(this).apply {
            text = "Remapear controle físico"
            textSize = 17f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(0xFFFFFFFF.toInt())
        }
        val resetBtn = Button(this).apply {
            text = "PADRÃO"
            textSize = 11.5f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(0xFFFCA5A5.toInt())
            background = makeRoundedBg(0xFF451A1A.toInt(), 0x99EF4444.toInt(), 9f, 1.2f)
            setPadding((12 * d).toInt(), (6 * d).toInt(), (12 * d).toInt(), (6 * d).toInt())
            setOnClickListener {
                listeningRemapBtnId = null
                ControlLayoutManager.resetGamepadBindings(getSharedPreferences(PREFS_NAME, MODE_PRIVATE))
                reloadGamepadBindings()
                refreshRemapUI()
                remapStatusText.text = "Mapeamento restaurado para o padrão."
            }
        }
        val closeBtn = Button(this).apply {
            text = "FECHAR"
            textSize = 11.5f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(0xFFFFFFFF.toInt())
            background = makeRoundedBg(0xFF1D4ED8.toInt(), 0x8893C5FD.toInt(), 9f, 1.2f)
            setPadding((14 * d).toInt(), (6 * d).toInt(), (14 * d).toInt(), (6 * d).toInt())
            setOnClickListener { closeGamepadRemapOverlay() }
        }
        header.addView(title, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        header.addView(resetBtn)
        header.addView(
            closeBtn,
            LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
                leftMargin = (8 * d).toInt()
            }
        )
        card.addView(header)

        remapStatusText = TextView(this).apply {
            text = "Toque em um botão abaixo e pressione a tecla desejada no controle Bluetooth/USB."
            textSize = 12f
            setTextColor(0xFF93C5FD.toInt())
            setPadding(0, 0, 0, (10 * d).toInt())
            setOnClickListener {
                if (listeningRemapBtnId != null) {
                    listeningRemapBtnId = null
                    refreshRemapUI()
                }
            }
        }
        card.addView(remapStatusText)

        val scroll = ScrollView(this)
        val grid = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        remapButtons.clear()

        val specs = ControlLayoutManager.GAMEPAD_SPECS
        var idx = 0
        while (idx < specs.size) {
            val row = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                setPadding(0, (3 * d).toInt(), 0, (3 * d).toInt())
            }
            for (col in 0..1) {
                val itemIdx = idx + col
                if (itemIdx < specs.size) {
                    val spec = specs[itemIdx]
                    val btn = Button(this).apply {
                        textSize = 11.5f
                        typeface = Typeface.DEFAULT_BOLD
                        setTextColor(0xFFE2E8F0.toInt())
                        background = makeRoundedBg(0xFF16274D.toInt(), 0x553B82F6, 9f, 1.2f)
                        setPadding((12 * d).toInt(), (8 * d).toInt(), (12 * d).toInt(), (8 * d).toInt())
                        setOnClickListener {
                            listeningRemapBtnId = spec.btnId
                            refreshRemapUI()
                        }
                    }
                    remapButtons[spec.btnId] = btn
                    row.addView(
                        btn,
                        LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
                            if (col == 1) leftMargin = (8 * d).toInt()
                        }
                    )
                }
            }
            grid.addView(row)
            idx += 2
        }

        scroll.addView(grid)
        card.addView(
            scroll,
            LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            )
        )

        backdrop.addView(
            card,
            FrameLayout.LayoutParams(
                (560 * d).toInt(),
                FrameLayout.LayoutParams.WRAP_CONTENT,
                Gravity.CENTER
            ).apply {
                topMargin = (14 * d).toInt()
                bottomMargin = (14 * d).toInt()
            }
        )
        return backdrop
    }

    private fun refreshRemapUI() {
        for (spec in ControlLayoutManager.GAMEPAD_SPECS) {
            val btn = remapButtons[spec.btnId] ?: continue
            val isListening = (listeningRemapBtnId == spec.btnId)
            val keyCode = gamepadBindings[spec.btnId] ?: spec.defaultKeyCode
            val keyName = ControlLayoutManager.formatKeyCode(keyCode)
            btn.text = if (isListening) "${spec.label}  →  PRESSIONE..." else "${spec.label}  →  $keyName"
            btn.background = if (isListening) {
                makeRoundedBg(0xFFB45309.toInt(), 0xFFFDE68A.toInt(), 9f, 1.5f)
            } else {
                makeRoundedBg(0xFF16274D.toInt(), 0x553B82F6, 9f, 1.2f)
            }
            btn.setTextColor(if (isListening) 0xFFFFFFFF.toInt() else 0xFFE2E8F0.toInt())
        }
        val activeSpec = ControlLayoutManager.GAMEPAD_SPECS.find { it.btnId == listeningRemapBtnId }
        if (activeSpec != null) {
            remapStatusText.text = "Aguardando botão no controle físico para \"${activeSpec.label}\" (toque aqui para cancelar)..."
            remapStatusText.setTextColor(0xFFFDE68A.toInt())
        } else {
            remapStatusText.text = "Toque em um botão abaixo e pressione a tecla desejada no controle Bluetooth/USB."
            remapStatusText.setTextColor(0xFF93C5FD.toInt())
        }
    }

    private fun openGamepadRemapOverlay() {
        listeningRemapBtnId = null
        reloadGamepadBindings()
        refreshRemapUI()
        gamepadRemapOverlay.visibility = View.VISIBLE
    }

    private fun closeGamepadRemapOverlay() {
        listeningRemapBtnId = null
        gamepadRemapOverlay.visibility = View.GONE
    }

    private fun mapKeyCodeToButton(keyCode: Int): Int? = gamepadKeyToButton[keyCode]

    private fun isGamepadEvent(event: InputDevice?): Boolean {
        if (event == null) return false
        val src = event.sources
        return (src and InputDevice.SOURCE_GAMEPAD) == InputDevice.SOURCE_GAMEPAD ||
            (src and InputDevice.SOURCE_JOYSTICK) == InputDevice.SOURCE_JOYSTICK
    }

    private fun setTouchOverlayVisible(visible: Boolean) {
        touchVisible = visible
        if (gameStarted && !isEditingControls) {
            touchOverlay.visibility = if (visible) View.VISIBLE else View.GONE
        }
    }

    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        val targetBtnId = listeningRemapBtnId
        if (targetBtnId != null && ::gamepadRemapOverlay.isInitialized &&
            gamepadRemapOverlay.visibility == View.VISIBLE
        ) {
            if (event.action == KeyEvent.ACTION_DOWN && event.repeatCount == 0) {
                val kc = event.keyCode
                if (kc == KeyEvent.KEYCODE_BACK) {
                    listeningRemapBtnId = null
                    refreshRemapUI()
                    return true
                }
                if (kc != KeyEvent.KEYCODE_VOLUME_UP && kc != KeyEvent.KEYCODE_VOLUME_DOWN &&
                    kc != KeyEvent.KEYCODE_POWER
                ) {
                    val prefs = getSharedPreferences(PREFS_NAME, MODE_PRIVATE)
                    ControlLayoutManager.saveGamepadBinding(prefs, targetBtnId, kc)
                    reloadGamepadBindings()
                    val label = ControlLayoutManager.GAMEPAD_SPECS.find { it.btnId == targetBtnId }?.label ?: ""
                    listeningRemapBtnId = null
                    refreshRemapUI()
                    remapStatusText.text = "Botão \"$label\" mapeado para ${ControlLayoutManager.formatKeyCode(kc)}!"
                    return true
                }
            } else if (event.action == KeyEvent.ACTION_UP) {
                return true
            }
        }
        if (gameStarted && !isEditingControls && isGamepadEvent(event.device)) {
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
        if (gameStarted &&
            (event.source and InputDevice.SOURCE_JOYSTICK) == InputDevice.SOURCE_JOYSTICK &&
            event.action == MotionEvent.ACTION_MOVE
        ) {
            fun dz(v: Float): Float = if (abs(v) < 0.12f) 0f else v
            val lx = dz(event.getAxisValue(MotionEvent.AXIS_X))
            val ly = -dz(event.getAxisValue(MotionEvent.AXIS_Y))
            val rx = dz(event.getAxisValue(MotionEvent.AXIS_Z))
            val ry = -dz(event.getAxisValue(MotionEvent.AXIS_RZ))
            nativeSetStick(lx, ly, rx, ry)

            val lt = event.getAxisValue(MotionEvent.AXIS_LTRIGGER)
            val rt = event.getAxisValue(MotionEvent.AXIS_RTRIGGER)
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

    private fun findGameFile(gameDir: File): File? {
        val intentPath = intent?.getStringExtra("game_path")
        if (!intentPath.isNullOrEmpty()) {
            val f = File(intentPath)
            if (f.exists()) return f
        }
        val savedPath = getSharedPreferences(PREFS_NAME, MODE_PRIVATE).getString(KEY_GAME_PATH, null)
        if (!savedPath.isNullOrEmpty()) {
            val f = File(savedPath)
            if (f.exists() && f.isFile) return f
        }
        val candidates = listOf(
            "game.rvz",
            "game.iso",
            "game.wbfs",
            "sys/main.dol",
            "main.dol"
        )
        for (c in candidates) {
            val f = File(gameDir, c)
            if (f.exists() && f.isFile) return f
        }
        return gameDir.listFiles()?.firstOrNull {
            it.isFile && it.extension.lowercase() in setOf("rvz", "iso", "wbfs", "gcm", "dol")
        }
    }

    private fun copySysAssetsIfNeeded(targetSysDir: File) {
        val marker = File(targetSysDir, ".copied_v1")
        if (marker.exists()) return
        try {
            copyAssetDir("Sys", targetSysDir)
            marker.writeText("ok")
            Log.i(TAG, "Copied Dolphin Sys assets to ${targetSysDir.absolutePath}")
        } catch (e: Exception) {
            Log.w(TAG, "Could not copy Sys assets (may use pushed Sys/): ${e.message}")
        }
    }

    private fun copyAssetDir(assetPath: String, destDir: File) {
        val entries = assets.list(assetPath) ?: return
        if (entries.isEmpty()) {
            destDir.parentFile?.mkdirs()
            assets.open(assetPath).use { input ->
                destDir.outputStream().use { output -> input.copyTo(output) }
            }
        } else {
            destDir.mkdirs()
            for (name in entries) {
                copyAssetDir("$assetPath/$name", File(destDir, name))
            }
        }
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

    @Deprecated("Deprecated in Java")
    override fun onBackPressed() {
        if (isEditingControls) {
            exitControlLayoutEditor(save = false)
            return
        }
        if (::gamepadRemapOverlay.isInitialized && gamepadRemapOverlay.visibility == View.VISIBLE) {
            closeGamepadRemapOverlay()
            return
        }
        if (::inGameMenuOverlay.isInitialized && inGameMenuOverlay.visibility == View.VISIBLE) {
            closeInGameMenu()
            return
        }
        if (::settingsOverlay.isInitialized && settingsOverlay.visibility == View.VISIBLE) {
            settingsOverlay.visibility = View.GONE
            return
        }
        if (gameStarted) {
            openInGameMenu()
            return
        }
        super.onBackPressed()
    }

    override fun onPause() {
        if (gameStarted) nativeSetPaused(true)
        super.onPause()
    }

    override fun onResume() {
        super.onResume()
        hideSystemUI()
        if (gameStarted) nativeSetPaused(false)
    }

    override fun onDestroy() {
        Log.i(TAG, "onDestroy")
        telemetryHandler.removeCallbacks(telemetryRunnable)
        stopAdpfSession()
        nativeStopGame()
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
