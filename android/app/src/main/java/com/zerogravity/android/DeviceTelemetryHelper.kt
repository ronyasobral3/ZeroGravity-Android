package com.zerogravity.android

import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.BatteryManager
import android.os.Build
import android.os.PerformanceHintManager
import android.os.PowerManager
import android.util.Log

class DeviceTelemetryHelper(
    private val context: Context,
    private val tag: String = "ZeroGravityAndroid"
) {
    data class TelemetrySnapshot(
        val tempDeciC: Int,
        val batteryPct: Int,
        val thermalStatus: Int
    ) {
        val tempC: Double get() = tempDeciC / 10.0
    }

    private var adpfSession: PerformanceHintManager.Session? = null

    fun startAdpfIfSupported(enabled: Boolean, getThreadIds: () -> IntArray) {
        if (!enabled || Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return
        if (adpfSession != null) return
        try {
            val tids = getThreadIds()
            if (tids.isEmpty()) return
            val mgr = context.getSystemService(PerformanceHintManager::class.java) ?: return
            val session = mgr.createHintSession(tids, 16_666_667L)
            if (session != null) {
                adpfSession = session
                Log.i(tag, "ADPF PerformanceHintSession active for tids=${tids.joinToString(",")}")
            }
        } catch (e: Exception) {
            Log.w(tag, "ADPF init skipped: ${e.message}")
        }
    }

    fun updateAdpfHint(
        enabled: Boolean,
        getThreadIds: () -> IntArray,
        getLatestFps: () -> Double
    ) {
        if (!enabled || Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return
        if (adpfSession == null) startAdpfIfSupported(enabled, getThreadIds)
        val session = adpfSession ?: return
        try {
            val fps = getLatestFps()
            val actualNs = if (fps in 5.0..59.0) {
                (1_000_000_000.0 / fps).toLong().coerceIn(16_666_667L, 50_000_000L)
            } else {
                16_666_667L
            }
            session.reportActualWorkDuration(actualNs)
        } catch (_: Exception) {
        }
    }

    fun stopAdpfSession() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            try {
                adpfSession?.close()
            } catch (_: Exception) {
            }
        }
        adpfSession = null
    }

    fun readTelemetry(): TelemetrySnapshot? {
        return try {
            val battIntent = context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
            val tempDeciC = battIntent?.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, 0) ?: 0
            val level = battIntent?.getIntExtra(BatteryManager.EXTRA_LEVEL, -1) ?: -1
            val scale = battIntent?.getIntExtra(BatteryManager.EXTRA_SCALE, 100) ?: 100
            val pct = if (level >= 0 && scale > 0) (level * 100) / scale else -1
            val pm = context.getSystemService(Context.POWER_SERVICE) as? PowerManager
            val thermal = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q && pm != null) {
                pm.currentThermalStatus
            } else {
                -1
            }
            TelemetrySnapshot(tempDeciC, pct, thermal)
        } catch (_: Exception) {
            null
        }
    }
}
