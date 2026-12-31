package com.zerogravity.android

import android.content.Context
import android.media.AudioAttributes
import android.os.Build
import android.os.VibrationAttributes
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import android.view.InputDevice

class RumbleController(context: Context) {
    private val phoneVibrator: Vibrator? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
        val mgr = context.getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as? VibratorManager
        mgr?.defaultVibrator
    } else {
        @Suppress("DEPRECATION")
        context.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
    }

    private var activeGamepadDeviceId: Int = -1
    private var wasRumbling = false

    fun setActiveGamepad(deviceId: Int) {
        if (activeGamepadDeviceId != deviceId) {
            stop()
            activeGamepadDeviceId = deviceId
        }
    }

    private fun resolveGamepadVibrator(): Vibrator? {
        if (activeGamepadDeviceId <= 0 || Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return null
        return try {
            val dev = InputDevice.getDevice(activeGamepadDeviceId) ?: return null
            val v = dev.vibratorManager.defaultVibrator
            if (v.hasVibrator()) v else null
        } catch (_: Exception) {
            null
        }
    }

    private fun resolveActiveVibrator(): Vibrator? {
        return resolveGamepadVibrator() ?: phoneVibrator?.takeIf { it.hasVibrator() }
    }

    private fun vibrateWithEffect(vib: Vibrator, effect: VibrationEffect) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val attrs = VibrationAttributes.Builder()
                .setUsage(VibrationAttributes.USAGE_MEDIA)
                .build()
            vib.vibrate(effect, attrs)
        } else {
            @Suppress("DEPRECATION")
            val attrs = AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_GAME)
                .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                .build()
            @Suppress("DEPRECATION")
            vib.vibrate(effect, attrs)
        }
    }

    fun update(enabled: Boolean, strength: Float, intensityPct: Int) {
        val vib = resolveActiveVibrator() ?: return
        if (!enabled || strength <= 0.05f) {
            if (wasRumbling) {
                stop()
            }
            return
        }
        try {
            val scale = (intensityPct.coerceIn(20, 100) / 100f)
            val amplitude = (strength.coerceIn(0.2f, 1.0f) * scale * 255f).toInt().coerceIn(32, 255)
            val effect = if (vib.hasAmplitudeControl()) {
                VibrationEffect.createOneShot(65L, amplitude)
            } else {
                VibrationEffect.createOneShot(65L, VibrationEffect.DEFAULT_AMPLITUDE)
            }
            vibrateWithEffect(vib, effect)
            wasRumbling = true
        } catch (_: Exception) {
        }
    }

    fun testPulse(intensityPct: Int): Boolean {
        val vib = resolveActiveVibrator() ?: return false
        return try {
            val amplitude = ((intensityPct.coerceIn(20, 100) / 100f) * 255f).toInt().coerceIn(32, 255)
            val effect = if (vib.hasAmplitudeControl()) {
                VibrationEffect.createOneShot(220L, amplitude)
            } else {
                VibrationEffect.createOneShot(220L, VibrationEffect.DEFAULT_AMPLITUDE)
            }
            vibrateWithEffect(vib, effect)
            true
        } catch (_: Exception) {
            false
        }
    }

    fun stop() {
        if (!wasRumbling) return
        try {
            resolveGamepadVibrator()?.cancel()
        } catch (_: Exception) {
        }
        try {
            phoneVibrator?.cancel()
        } catch (_: Exception) {
        }
        wasRumbling = false
    }
}
