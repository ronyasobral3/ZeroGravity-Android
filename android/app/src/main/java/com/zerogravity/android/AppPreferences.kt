package com.zerogravity.android

import android.content.Context

data class AppSettings(
    var gfxBackend: String = "Vulkan",
    var efbScale: Int = 1,
    var aspectMode: Int = 1,
    var showFps: Boolean = true,
    var overlayOpacity: Int = 85,
    var cpuClockPct: Int = 100,
    var vbiSkip: Boolean = true,
    var gpuTexDecode: Boolean = false,
    var adpfEnabled: Boolean = true,
    var controllerProfile: Int = 0,
    var audioStretch: Boolean = true,
    var audioVolume: Int = 100,
    var audioLatencyMs: Int = 60,
    var stickDeadzonePct: Int = 12,
    var hapticFeedback: Boolean = true,
    var gameRumble: Boolean = true,
    var rumbleIntensityPct: Int = 80,
    var gamepadHotkeys: Boolean = true,
    var audioFocusPause: Boolean = true,
    var displayCutout: Boolean = true,
    var msaaLevel: Int = 0,          // 0=Off (1x), 1=2x, 2=4x
    var hiresTextures: Boolean = false,
    var cacheHiresTextures: Boolean = false,
    var enableCheats: Boolean = false,
    var showTouchZ: Boolean = false,
    var showTouchDpad: Boolean = false,
    var showTouchCstick: Boolean = false,
    var graphicsProfile: Int = 0,
    var shaderMode: Int = 0,
    var anisotropyLevel: Int = 0,
    var widescreenHack: Boolean = false,
    var vsync: Boolean = false,
    var telemetryMode: Int = 1,
    var perfLogCsv: Boolean = false,
    var autoSaveExit: Boolean = false,
    var english: Boolean = false
)

object AppPreferences {
    const val PREFS_NAME = "zg_prefs"

    const val KEY_GAME_PATH = "selected_game_path"
    const val KEY_GAME_URI = "selected_game_uri"
    const val KEY_GAME_SOURCE_LABEL = "selected_game_source_label"
    const val KEY_GAME_SIZE = "selected_game_size"

    private const val KEY_GFX_BACKEND = "pref_gfx_backend"
    private const val KEY_EFB_SCALE = "pref_efb_scale"
    private const val KEY_ASPECT_MODE = "pref_aspect_mode"
    private const val KEY_SHOW_FPS = "pref_show_fps"
    private const val KEY_OVERLAY_OPACITY = "pref_overlay_opacity"
    private const val KEY_CPU_CLOCK_PCT = "pref_cpu_clock_pct"
    private const val KEY_VBI_SKIP = "pref_vbi_skip"
    private const val KEY_GPU_TEX_DECODE = "pref_gpu_tex_decode"
    private const val KEY_ADPF_ENABLED = "pref_adpf_enabled"
    private const val KEY_CONTROLLER_PROFILE = "pref_controller_profile"
    private const val KEY_AUDIO_STRETCH = "pref_audio_stretch"
    private const val KEY_AUDIO_VOLUME = "pref_audio_volume"
    private const val KEY_AUDIO_LATENCY_MS = "pref_audio_latency_ms"
    private const val KEY_STICK_DEADZONE_PCT = "pref_stick_deadzone_pct"
    private const val KEY_HAPTIC_FEEDBACK = "pref_haptic_feedback"
    private const val KEY_GAME_RUMBLE = "pref_game_rumble"
    private const val KEY_RUMBLE_INTENSITY_PCT = "pref_rumble_intensity_pct"
    private const val KEY_GAMEPAD_HOTKEYS = "pref_gamepad_hotkeys"
    private const val KEY_AUDIO_FOCUS_PAUSE = "pref_audio_focus_pause"
    private const val KEY_DISPLAY_CUTOUT = "pref_display_cutout"
    private const val KEY_MSAA_LEVEL = "pref_msaa_level"
    private const val KEY_HIRES_TEXTURES = "pref_hires_textures"
    private const val KEY_CACHE_HIRES_TEXTURES = "pref_cache_hires_textures"
    private const val KEY_ENABLE_CHEATS = "pref_enable_cheats"
    private const val KEY_SHOW_TOUCH_Z = "pref_show_touch_z"
    private const val KEY_SHOW_TOUCH_DPAD = "pref_show_touch_dpad"
    private const val KEY_SHOW_TOUCH_CSTICK = "pref_show_touch_cstick"
    private const val KEY_GRAPHICS_PROFILE = "pref_graphics_profile"
    private const val KEY_SHADER_MODE = "pref_shader_mode"
    private const val KEY_ANISOTROPY_LEVEL = "pref_anisotropy_level"
    private const val KEY_WIDESCREEN_HACK = "pref_widescreen_hack"
    private const val KEY_VSYNC = "pref_vsync"
    private const val KEY_TELEMETRY_MODE = "pref_telemetry_mode"
    private const val KEY_PERF_LOG_CSV = "pref_perf_log_csv"
    private const val KEY_AUTO_SAVE_EXIT = "pref_auto_save_exit"
    private const val KEY_LANG_EN = "pref_lang_en"

    fun load(context: Context): AppSettings {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        var backend = prefs.getString(KEY_GFX_BACKEND, "Vulkan") ?: "Vulkan"
        if (backend != "Vulkan" && backend != "OGL") backend = "Vulkan"
        val showFps = prefs.getBoolean(KEY_SHOW_FPS, true)
        return AppSettings(
            gfxBackend = backend,
            efbScale = prefs.getInt(KEY_EFB_SCALE, 1).coerceIn(1, 3),
            aspectMode = prefs.getInt(KEY_ASPECT_MODE, 1).coerceIn(0, 3),
            showFps = showFps,
            overlayOpacity = prefs.getInt(KEY_OVERLAY_OPACITY, 85).coerceIn(35, 100),
            cpuClockPct = prefs.getInt(KEY_CPU_CLOCK_PCT, 100).coerceIn(60, 100),
            vbiSkip = prefs.getBoolean(KEY_VBI_SKIP, true),
            gpuTexDecode = prefs.getBoolean(KEY_GPU_TEX_DECODE, false),
            adpfEnabled = prefs.getBoolean(KEY_ADPF_ENABLED, true),
            controllerProfile = prefs.getInt(KEY_CONTROLLER_PROFILE, 0).coerceIn(0, 2),
            audioStretch = prefs.getBoolean(KEY_AUDIO_STRETCH, true),
            audioVolume = prefs.getInt(KEY_AUDIO_VOLUME, 100).coerceIn(0, 100),
            audioLatencyMs = prefs.getInt(KEY_AUDIO_LATENCY_MS, 60).coerceIn(20, 120),
            stickDeadzonePct = prefs.getInt(KEY_STICK_DEADZONE_PCT, 12).coerceIn(5, 30),
            hapticFeedback = prefs.getBoolean(KEY_HAPTIC_FEEDBACK, true),
            gameRumble = prefs.getBoolean(KEY_GAME_RUMBLE, true),
            rumbleIntensityPct = prefs.getInt(KEY_RUMBLE_INTENSITY_PCT, 80).coerceIn(20, 100),
            gamepadHotkeys = prefs.getBoolean(KEY_GAMEPAD_HOTKEYS, true),
            audioFocusPause = prefs.getBoolean(KEY_AUDIO_FOCUS_PAUSE, true),
            displayCutout = prefs.getBoolean(KEY_DISPLAY_CUTOUT, true),
            msaaLevel = prefs.getInt(KEY_MSAA_LEVEL, 0).coerceIn(0, 2),
            hiresTextures = prefs.getBoolean(KEY_HIRES_TEXTURES, false),
            cacheHiresTextures = prefs.getBoolean(KEY_CACHE_HIRES_TEXTURES, false),
            enableCheats = prefs.getBoolean(KEY_ENABLE_CHEATS, false),
            showTouchZ = prefs.getBoolean(KEY_SHOW_TOUCH_Z, false),
            showTouchDpad = prefs.getBoolean(KEY_SHOW_TOUCH_DPAD, false),
            showTouchCstick = prefs.getBoolean(KEY_SHOW_TOUCH_CSTICK, false),
            graphicsProfile = prefs.getInt(KEY_GRAPHICS_PROFILE, 0).coerceIn(0, 2),
            shaderMode = prefs.getInt(KEY_SHADER_MODE, 0).coerceIn(0, 2),
            anisotropyLevel = prefs.getInt(KEY_ANISOTROPY_LEVEL, 0).coerceIn(0, 4),
            widescreenHack = prefs.getBoolean(KEY_WIDESCREEN_HACK, false),
            vsync = prefs.getBoolean(KEY_VSYNC, false),
            telemetryMode = prefs.getInt(KEY_TELEMETRY_MODE, if (showFps) 1 else 0).coerceIn(0, 2),
            perfLogCsv = prefs.getBoolean(KEY_PERF_LOG_CSV, false),
            autoSaveExit = prefs.getBoolean(KEY_AUTO_SAVE_EXIT, false),
            english = prefs.getBoolean(KEY_LANG_EN, false)
        )
    }

    fun save(context: Context, s: AppSettings) {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE).edit()
            .putString(KEY_GFX_BACKEND, s.gfxBackend)
            .putInt(KEY_EFB_SCALE, s.efbScale)
            .putInt(KEY_ASPECT_MODE, s.aspectMode)
            .putBoolean(KEY_SHOW_FPS, s.showFps)
            .putInt(KEY_OVERLAY_OPACITY, s.overlayOpacity)
            .putInt(KEY_CPU_CLOCK_PCT, s.cpuClockPct)
            .putBoolean(KEY_VBI_SKIP, s.vbiSkip)
            .putBoolean(KEY_GPU_TEX_DECODE, s.gpuTexDecode)
            .putBoolean(KEY_ADPF_ENABLED, s.adpfEnabled)
            .putInt(KEY_CONTROLLER_PROFILE, s.controllerProfile)
            .putBoolean(KEY_AUDIO_STRETCH, s.audioStretch)
            .putInt(KEY_AUDIO_VOLUME, s.audioVolume)
            .putInt(KEY_AUDIO_LATENCY_MS, s.audioLatencyMs)
            .putInt(KEY_STICK_DEADZONE_PCT, s.stickDeadzonePct)
            .putBoolean(KEY_HAPTIC_FEEDBACK, s.hapticFeedback)
            .putBoolean(KEY_GAME_RUMBLE, s.gameRumble)
            .putInt(KEY_RUMBLE_INTENSITY_PCT, s.rumbleIntensityPct)
            .putBoolean(KEY_GAMEPAD_HOTKEYS, s.gamepadHotkeys)
            .putBoolean(KEY_AUDIO_FOCUS_PAUSE, s.audioFocusPause)
            .putBoolean(KEY_DISPLAY_CUTOUT, s.displayCutout)
            .putInt(KEY_MSAA_LEVEL, s.msaaLevel)
            .putBoolean(KEY_HIRES_TEXTURES, s.hiresTextures)
            .putBoolean(KEY_CACHE_HIRES_TEXTURES, s.cacheHiresTextures)
            .putBoolean(KEY_ENABLE_CHEATS, s.enableCheats)
            .putBoolean(KEY_SHOW_TOUCH_Z, s.showTouchZ)
            .putBoolean(KEY_SHOW_TOUCH_DPAD, s.showTouchDpad)
            .putBoolean(KEY_SHOW_TOUCH_CSTICK, s.showTouchCstick)
            .putInt(KEY_GRAPHICS_PROFILE, s.graphicsProfile)
            .putInt(KEY_SHADER_MODE, s.shaderMode)
            .putInt(KEY_ANISOTROPY_LEVEL, s.anisotropyLevel)
            .putBoolean(KEY_WIDESCREEN_HACK, s.widescreenHack)
            .putBoolean(KEY_VSYNC, s.vsync)
            .putInt(KEY_TELEMETRY_MODE, s.telemetryMode)
            .putBoolean(KEY_PERF_LOG_CSV, s.perfLogCsv)
            .putBoolean(KEY_AUTO_SAVE_EXIT, s.autoSaveExit)
            .putBoolean(KEY_LANG_EN, s.english)
            .apply()
    }
}
