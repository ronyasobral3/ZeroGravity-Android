package com.zerogravity.android

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Environment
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
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.TextView
import java.io.File
import kotlin.concurrent.thread
import kotlin.math.abs
import kotlin.math.hypot

class MainActivity : Activity(), SurfaceHolder.Callback {

    companion object {
        private const val TAG = "ZeroGravityAndroid"
        private const val REQ_PICK_GAME = 1001
        private const val PREFS_NAME = "zg_prefs"
        private const val KEY_GAME_PATH = "selected_game_path"
        private const val KEY_GAME_URI = "selected_game_uri"
        private const val KEY_GAME_SOURCE_LABEL = "selected_game_source_label"
        private const val KEY_GAME_SIZE = "selected_game_size"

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

    private lateinit var surfaceView: SurfaceView
    private lateinit var touchOverlay: FrameLayout
    private lateinit var togglePadBtn: Button
    private lateinit var launcherScreen: LinearLayout
    private lateinit var gamePathText: TextView
    private lateinit var copyProgressBar: ProgressBar
    private lateinit var pickGameBtn: Button
    private lateinit var runGameBtn: Button

    private var surfaceReady = false
    private var gameStarted = false
    private var isCopying = false
    private var touchVisible = true
    private var selectedGameFile: File? = null

    private external fun nativeInit(
        userDir: String,
        sysDir: String,
        gfxBackend: String,
        enableAudio: Boolean
    )
    private external fun nativeSetSurface(surface: Surface?, width: Int, height: Int)
    private external fun nativeStartGame(gamePath: String)
    private external fun nativeStopGame()
    private external fun nativeSetPaused(paused: Boolean)
    private external fun nativeSetButton(buttonId: Int, pressed: Boolean)
    private external fun nativeSetStick(mainX: Float, mainY: Float, cX: Float, cY: Float)
    private external fun nativeSetTriggers(l: Float, r: Float)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)

        val root = FrameLayout(this)

        surfaceView = SurfaceView(this)
        surfaceView.holder.addCallback(this)
        root.addView(
            surfaceView,
            FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.MATCH_PARENT
            )
        )

        touchOverlay = buildTouchOverlay()
        touchOverlay.visibility = View.GONE
        root.addView(
            touchOverlay,
            FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.MATCH_PARENT
            )
        )

        togglePadBtn = Button(this).apply {
            text = "PAD"
            textSize = 11f
            alpha = 0.6f
            visibility = View.GONE
            setOnClickListener {
                setTouchOverlayVisible(!touchVisible)
            }
        }
        val toggleParams = FrameLayout.LayoutParams(
            FrameLayout.LayoutParams.WRAP_CONTENT,
            FrameLayout.LayoutParams.WRAP_CONTENT,
            Gravity.TOP or Gravity.START
        ).apply { setMargins(16, 16, 0, 0) }
        root.addView(togglePadBtn, toggleParams)

        launcherScreen = buildLauncherScreen()
        root.addView(
            launcherScreen,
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
        val gfxBackend = intent?.getStringExtra("gfx_backend") ?: "Vulkan"
        val enableAudio = intent?.getBooleanExtra("enable_audio", true) ?: true
        nativeInit(userDir.absolutePath + "/", sysDir.absolutePath + "/", gfxBackend, enableAudio)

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
        val subtitle = TextView(this).apply {
            text = "Android ARM64  •  JITARM64 + Vulkan"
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
        titleCol.addView(subtitle)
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
            textSize = 14f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(0xFFFFFFFF.toInt())
            background = makeRoundedBg(0xFF1D4ED8.toInt(), 0x8893C5FD.toInt(), 12f, 1.5f)
            setPadding((22 * d).toInt(), (12 * d).toInt(), (22 * d).toInt(), (12 * d).toInt())
            setOnClickListener { openGamePicker() }
        }

        runGameBtn = Button(this).apply {
            text = "RODAR JOGO"
            textSize = 14f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(0xFFFFFFFF.toInt())
            background = makeRoundedBg(0xFF059669.toInt(), 0xAA6EE7B7.toInt(), 12f, 1.5f)
            setPadding((28 * d).toInt(), (12 * d).toInt(), (28 * d).toInt(), (12 * d).toInt())
            setOnClickListener { tryStartGame() }
        }

        btnRow.addView(pickGameBtn)
        val runLp = LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.WRAP_CONTENT,
            LinearLayout.LayoutParams.WRAP_CONTENT
        ).apply { leftMargin = (16 * d).toInt() }
        btnRow.addView(runGameBtn, runLp)
        card.addView(btnRow, btnRowLp)

        val hint = TextView(this).apply {
            text = "Use apenas sua própria cópia do disco (.iso, .rvz, .wbfs, .gcm ou .dol)."
            textSize = 11f
            setTextColor(0xFF94A3B8.toInt())
            setPadding(0, (12 * d).toInt(), 0, 0)
        }
        card.addView(hint)

        container.addView(
            card,
            LinearLayout.LayoutParams(
                (520 * d).toInt(),
                LinearLayout.LayoutParams.WRAP_CONTENT
            )
        )
        return container
    }

    private fun updateLauncherUI() {
        val f = selectedGameFile
        if (isCopying) {
            pickGameBtn.isEnabled = false
            runGameBtn.isEnabled = false
            runGameBtn.alpha = 0.45f
            copyProgressBar.visibility = View.VISIBLE
            return
        }
        copyProgressBar.visibility = View.GONE
        pickGameBtn.isEnabled = true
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

    @Deprecated("Deprecated in Java")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode != REQ_PICK_GAME || resultCode != RESULT_OK) return
        val uri = data?.data ?: return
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
        if (!gameFile.exists() || gameStarted || isCopying) return
        if (!surfaceReady) {
            gamePathText.text = "Aguardando superfície Vulkan..."
            return
        }
        gameStarted = true
        launcherScreen.visibility = View.GONE
        touchOverlay.visibility = if (touchVisible) View.VISIBLE else View.GONE
        togglePadBtn.visibility = View.VISIBLE
        hideSystemUI()
        Log.i(TAG, "Starting game from launcher: ${gameFile.absolutePath}")
        nativeStartGame(gameFile.absolutePath)
    }

    private fun makeTouchButton(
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

        fun addAt(view: View, gravity: Int, mxDp: Int, myDp: Int, wDp: Int = 0, hDp: Int = 0) {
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
            overlay.addView(view, lp)
        }

        addAt(VirtualStickView(this), Gravity.BOTTOM or Gravity.START, 26, 26, 168, 168)
        addAt(makeTouchButton("L (GC)", BTN_L, 86, 44, 0xAA0055AA.toInt()), Gravity.BOTTOM or Gravity.START, 24, 224)
        addAt(makeTouchButton("R (GD)", BTN_R, 86, 44, 0xAA0055AA.toInt()), Gravity.BOTTOM or Gravity.END, 24, 224)
        addAt(makeTouchButton("A", BTN_A, 66, 66, 0xAA008844.toInt()), Gravity.BOTTOM or Gravity.END, 84, 42)
        addAt(makeTouchButton("B", BTN_B, 56, 56, 0xAAAA2222.toInt()), Gravity.BOTTOM or Gravity.END, 160, 74)
        addAt(makeTouchButton("X", BTN_X, 54, 54, 0xAA333333.toInt()), Gravity.BOTTOM or Gravity.END, 22, 112)
        addAt(makeTouchButton("Y", BTN_Y, 54, 54, 0xAA333333.toInt()), Gravity.BOTTOM or Gravity.END, 92, 134)
        addAt(makeTouchButton("START", BTN_START, 76, 38, 0xAA333333.toInt()), Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL, 0, 20)

        return overlay
    }

    private fun mapKeyCodeToButton(keyCode: Int): Int? = when (keyCode) {
        KeyEvent.KEYCODE_BUTTON_A -> BTN_A
        KeyEvent.KEYCODE_BUTTON_B -> BTN_B
        KeyEvent.KEYCODE_BUTTON_X -> BTN_X
        KeyEvent.KEYCODE_BUTTON_Y -> BTN_Y
        KeyEvent.KEYCODE_BUTTON_L1 -> BTN_L
        KeyEvent.KEYCODE_BUTTON_R1 -> BTN_R
        KeyEvent.KEYCODE_BUTTON_SELECT, KeyEvent.KEYCODE_BUTTON_Z -> BTN_Z
        KeyEvent.KEYCODE_BUTTON_START -> BTN_START
        KeyEvent.KEYCODE_DPAD_UP -> BTN_DUP
        KeyEvent.KEYCODE_DPAD_DOWN -> BTN_DDOWN
        KeyEvent.KEYCODE_DPAD_LEFT -> BTN_DLEFT
        KeyEvent.KEYCODE_DPAD_RIGHT -> BTN_DRIGHT
        else -> null
    }

    private fun isGamepadEvent(event: InputDevice?): Boolean {
        if (event == null) return false
        val src = event.sources
        return (src and InputDevice.SOURCE_GAMEPAD) == InputDevice.SOURCE_GAMEPAD ||
            (src and InputDevice.SOURCE_JOYSTICK) == InputDevice.SOURCE_JOYSTICK
    }

    private fun setTouchOverlayVisible(visible: Boolean) {
        touchVisible = visible
        if (gameStarted) {
            touchOverlay.visibility = if (visible) View.VISIBLE else View.GONE
            togglePadBtn.alpha = if (visible) 0.6f else 0.35f
        }
    }

    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        if (gameStarted && isGamepadEvent(event.device)) {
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
