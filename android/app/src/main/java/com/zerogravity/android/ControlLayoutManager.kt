package com.zerogravity.android

import android.content.SharedPreferences
import android.view.KeyEvent

data class ControlTransform(
    val dxDp: Float = 0f,
    val dyDp: Float = 0f,
    val scale: Float = 1.0f
)

data class GamepadBindingSpec(
    val btnId: Int,
    val label: String,
    val defaultKeyCode: Int
)

object ControlLayoutManager {

    const val CTRL_STICK = "stick"
    const val CTRL_L = "l"
    const val CTRL_R = "r"
    const val CTRL_A = "a"
    const val CTRL_B = "b"
    const val CTRL_X = "x"
    const val CTRL_Y = "y"
    const val CTRL_START = "start"

    val ALL_CONTROLS = listOf(
        CTRL_STICK, CTRL_L, CTRL_R, CTRL_A, CTRL_B, CTRL_X, CTRL_Y, CTRL_START
    )

    val CONTROL_LABELS = mapOf(
        CTRL_STICK to "Analógico",
        CTRL_L to "L (GC)",
        CTRL_R to "R (GD)",
        CTRL_A to "A",
        CTRL_B to "B",
        CTRL_X to "X",
        CTRL_Y to "Y",
        CTRL_START to "START"
    )

    val GAMEPAD_SPECS = listOf(
        GamepadBindingSpec(0, "A", KeyEvent.KEYCODE_BUTTON_A),
        GamepadBindingSpec(1, "B", KeyEvent.KEYCODE_BUTTON_B),
        GamepadBindingSpec(2, "X", KeyEvent.KEYCODE_BUTTON_X),
        GamepadBindingSpec(3, "Y", KeyEvent.KEYCODE_BUTTON_Y),
        GamepadBindingSpec(6, "L (GC)", KeyEvent.KEYCODE_BUTTON_L1),
        GamepadBindingSpec(7, "R (GD)", KeyEvent.KEYCODE_BUTTON_R1),
        GamepadBindingSpec(5, "START", KeyEvent.KEYCODE_BUTTON_START),
        GamepadBindingSpec(4, "Z / Select", KeyEvent.KEYCODE_BUTTON_SELECT),
        GamepadBindingSpec(8, "D-Pad Cima", KeyEvent.KEYCODE_DPAD_UP),
        GamepadBindingSpec(9, "D-Pad Baixo", KeyEvent.KEYCODE_DPAD_DOWN),
        GamepadBindingSpec(10, "D-Pad Esquerda", KeyEvent.KEYCODE_DPAD_LEFT),
        GamepadBindingSpec(11, "D-Pad Direita", KeyEvent.KEYCODE_DPAD_RIGHT)
    )

    fun loadTransform(prefs: SharedPreferences, id: String): ControlTransform {
        val dx = prefs.getFloat("ctrl_${id}_dx", 0f)
        val dy = prefs.getFloat("ctrl_${id}_dy", 0f)
        val scale = prefs.getFloat("ctrl_${id}_scale", 1.0f).coerceIn(0.6f, 1.6f)
        return ControlTransform(dx, dy, scale)
    }

    fun saveTransform(prefs: SharedPreferences, id: String, t: ControlTransform) {
        prefs.edit()
            .putFloat("ctrl_${id}_dx", t.dxDp)
            .putFloat("ctrl_${id}_dy", t.dyDp)
            .putFloat("ctrl_${id}_scale", t.scale.coerceIn(0.6f, 1.6f))
            .apply()
    }

    fun resetAllTransforms(prefs: SharedPreferences) {
        val ed = prefs.edit()
        for (id in ALL_CONTROLS) {
            ed.remove("ctrl_${id}_dx")
            ed.remove("ctrl_${id}_dy")
            ed.remove("ctrl_${id}_scale")
        }
        ed.apply()
    }

    fun loadGamepadBindings(prefs: SharedPreferences): MutableMap<Int, Int> {
        val map = mutableMapOf<Int, Int>()
        for (spec in GAMEPAD_SPECS) {
            map[spec.btnId] = prefs.getInt("gp_btn_${spec.btnId}", spec.defaultKeyCode)
        }
        return map
    }

    fun saveGamepadBinding(prefs: SharedPreferences, btnId: Int, keyCode: Int) {
        prefs.edit().putInt("gp_btn_$btnId", keyCode).apply()
    }

    fun resetGamepadBindings(prefs: SharedPreferences) {
        val ed = prefs.edit()
        for (spec in GAMEPAD_SPECS) {
            ed.remove("gp_btn_${spec.btnId}")
        }
        ed.apply()
    }

    fun formatKeyCode(keyCode: Int): String {
        val raw = KeyEvent.keyCodeToString(keyCode)
        return raw.removePrefix("KEYCODE_")
            .removePrefix("BUTTON_")
            .replace('_', ' ')
    }
}
