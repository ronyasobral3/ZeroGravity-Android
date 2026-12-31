package com.zerogravity.android

import android.view.KeyEvent

class GamepadHotkeyHandler {
    enum class Action {
        TOGGLE_MENU,
        QUICK_SAVE,
        QUICK_LOAD,
        TOGGLE_FAST_FORWARD
    }

    private var selectHeld = false
    private var l3Held = false
    private var r3Held = false
    private val consumedKeys = mutableSetOf<Int>()

    fun reset() {
        selectHeld = false
        l3Held = false
        r3Held = false
        consumedKeys.clear()
    }

    /**
     * Returns a Pair(action, consumeEvent):
     * - action != null when a hotkey chord was triggered on ACTION_DOWN.
     * - consumeEvent == true when the key event should not be forwarded to the game.
     */
    fun onKeyEvent(enabled: Boolean, event: KeyEvent): Pair<Action?, Boolean> {
        if (!enabled) {
            reset()
            return null to false
        }
        val kc = event.keyCode
        val isDown = event.action == KeyEvent.ACTION_DOWN
        val isUp = event.action == KeyEvent.ACTION_UP

        if (isUp) {
            if (kc == KeyEvent.KEYCODE_BUTTON_SELECT) selectHeld = false
            if (kc == KeyEvent.KEYCODE_BUTTON_THUMBL) l3Held = false
            if (kc == KeyEvent.KEYCODE_BUTTON_THUMBR) r3Held = false
            if (consumedKeys.remove(kc)) {
                return null to true
            }
            return null to false
        }

        if (!isDown) return null to false

        if (kc == KeyEvent.KEYCODE_BUTTON_SELECT) {
            selectHeld = true
            return null to false
        }
        if (kc == KeyEvent.KEYCODE_BUTTON_THUMBL) {
            l3Held = true
            if (r3Held && event.repeatCount == 0) {
                consumedKeys.add(kc)
                return Action.TOGGLE_MENU to true
            }
            return null to false
        }
        if (kc == KeyEvent.KEYCODE_BUTTON_THUMBR) {
            r3Held = true
            if (l3Held && event.repeatCount == 0) {
                consumedKeys.add(kc)
                return Action.TOGGLE_MENU to true
            }
            return null to false
        }

        if (selectHeld) {
            val action = when (kc) {
                KeyEvent.KEYCODE_BUTTON_START -> Action.TOGGLE_MENU
                KeyEvent.KEYCODE_BUTTON_R1, KeyEvent.KEYCODE_BUTTON_R2 -> Action.QUICK_SAVE
                KeyEvent.KEYCODE_BUTTON_L1, KeyEvent.KEYCODE_BUTTON_L2 -> Action.QUICK_LOAD
                KeyEvent.KEYCODE_BUTTON_Y -> Action.TOGGLE_FAST_FORWARD
                else -> null
            }
            if (action != null) {
                consumedKeys.add(kc)
                return (if (event.repeatCount == 0) action else null) to true
            }
        }
        return null to false
    }
}
