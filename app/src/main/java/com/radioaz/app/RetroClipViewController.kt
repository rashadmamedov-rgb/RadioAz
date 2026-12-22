package com.radioaz.app

import android.content.Context
import android.os.Handler
import android.os.Looper
import android.view.View
import android.widget.Button
import android.widget.TextView
import java.util.Locale

class RetroClipViewController(
    private val context: Context,
    private val recButton: Button,
    private val clipsButton: Button,
    private val timerText: TextView? = null,
    private val onClipsChanged: () -> Unit = {}
) {
    private val handler = Handler(Looper.getMainLooper())
    private val listener: () -> Unit = { render() }

    private val ticker = object : Runnable {
        override fun run() {
            render()
            handler.postDelayed(this, 250L)
        }
    }

    init {
        recButton.setOnClickListener {
            RadioService.toggleRetroRecording()
            render()
        }
        clipsButton.setOnClickListener {
            ClipsDialogHelper.show(context) {
                render()
                onClipsChanged()
            }
        }
    }

    fun attach() {
        RadioService.addStateListener(listener)
        handler.removeCallbacks(ticker)
        handler.post(ticker)
        render()
    }

    fun detach() {
        handler.removeCallbacks(ticker)
        RadioService.removeStateListener(listener)
    }

    fun render() {
        val isRec = RadioService.currentRecorderState == RecorderState.RECORDING
        val elapsedSec = (RadioService.currentRecorderElapsedMs / 1000L).coerceAtLeast(0L)
        val maxSec = (RadioService.currentRecorderMaxMs / 1000L).coerceAtLeast(1L)
        val clipsCount = RadioService.currentClipsCount

        recButton.text = if (isRec) "STOP" else "REC"
        clipsButton.text = "KLİPLƏR ($clipsCount)"

        timerText?.let { tv ->
            tv.visibility = View.VISIBLE
            tv.text = if (isRec) {
                String.format(
                    Locale.US,
                    "%02d:%02d / %02d:%02d",
                    elapsedSec / 60,
                    elapsedSec % 60,
                    maxSec / 60,
                    maxSec % 60
                )
            } else {
                "-30s / 05:00"
            }
        }
    }
}
