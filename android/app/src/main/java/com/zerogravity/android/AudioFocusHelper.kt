package com.zerogravity.android

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.os.Build
import android.os.Handler
import android.os.Looper

class AudioFocusHelper(
    private val context: Context,
    private val onPauseRequested: (reason: PauseReason) -> Unit
) {
    enum class PauseReason {
        HEADPHONES_DISCONNECTED,
        AUDIO_FOCUS_LOST
    }

    private val audioManager = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
    private val mainHandler = Handler(Looper.getMainLooper())
    private var focusRequest: AudioFocusRequest? = null
    private var noisyReceiverRegistered = false
    private var active = false

    private val focusListener = AudioManager.OnAudioFocusChangeListener { change ->
        if (!active) return@OnAudioFocusChangeListener
        when (change) {
            AudioManager.AUDIOFOCUS_LOSS,
            AudioManager.AUDIOFOCUS_LOSS_TRANSIENT,
            AudioManager.AUDIOFOCUS_LOSS_TRANSIENT_CAN_DUCK -> {
                mainHandler.post {
                    if (active) onPauseRequested(PauseReason.AUDIO_FOCUS_LOST)
                }
            }
        }
    }

    private val noisyReceiver = object : BroadcastReceiver() {
        override fun onReceive(ctx: Context?, intent: Intent?) {
            if (intent?.action == AudioManager.ACTION_AUDIO_BECOMING_NOISY && active) {
                mainHandler.post {
                    if (active) onPauseRequested(PauseReason.HEADPHONES_DISCONNECTED)
                }
            }
        }
    }

    fun acquire(enabled: Boolean) {
        if (!enabled) {
            release()
            return
        }
        active = true
        if (!noisyReceiverRegistered) {
            try {
                val filter = IntentFilter(AudioManager.ACTION_AUDIO_BECOMING_NOISY)
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    context.registerReceiver(noisyReceiver, filter, Context.RECEIVER_NOT_EXPORTED)
                } else {
                    context.registerReceiver(noisyReceiver, filter)
                }
                noisyReceiverRegistered = true
            } catch (_: Exception) {
            }
        }
        val am = audioManager ?: return
        try {
            if (focusRequest == null) {
                val attrs = AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_GAME)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                    .build()
                focusRequest = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN)
                    .setAudioAttributes(attrs)
                    .setAcceptsDelayedFocusGain(false)
                    .setOnAudioFocusChangeListener(focusListener, mainHandler)
                    .build()
            }
            focusRequest?.let { am.requestAudioFocus(it) }
        } catch (_: Exception) {
        }
    }

    fun release() {
        active = false
        if (noisyReceiverRegistered) {
            try {
                context.unregisterReceiver(noisyReceiver)
            } catch (_: Exception) {
            }
            noisyReceiverRegistered = false
        }
        val am = audioManager ?: return
        try {
            focusRequest?.let { am.abandonAudioFocusRequest(it) }
        } catch (_: Exception) {
        }
    }
}
