package com.radioaz.app

import android.app.AlertDialog
import android.content.Context
import android.content.Intent
import android.media.MediaPlayer
import android.net.Uri
import android.widget.ArrayAdapter
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

object ClipsDialogHelper {
    fun show(context: Context, onClipsChanged: () -> Unit = {}) {
        val clips = RadioService.listClips().toMutableList()
        if (clips.isEmpty()) {
            AlertDialog.Builder(context)
                .setTitle("KLİPLƏR (0/30)")
                .setMessage("Hələ klip yoxdur. REC basanda son 30 san + efir yazılır.")
                .setPositiveButton("OK", null)
                .show()
            return
        }

        val fmt = SimpleDateFormat("dd.MM HH:mm", Locale.US)
        val labels = clips.map { c ->
            val mb = c.sizeBytes / (1024f * 1024f)
            "${c.stationName} • ${fmt.format(Date(c.createdAt))} • ${String.format(Locale.US, "%.1f MB", mb)}"
        }.toMutableList()

        val player = MediaPlayer()
        val adapter = ArrayAdapter(context, android.R.layout.simple_list_item_1, labels)

        val dialog = AlertDialog.Builder(context)
            .setTitle("KLİPLƏR (${clips.size}/30)")
            .setAdapter(adapter) { _, which ->
                val clip = clips.getOrNull(which) ?: return@setAdapter
                RadioService.pauseRadioForClipPlayback()
                runCatching {
                    player.reset()
                    player.setDataSource(context, Uri.parse(clip.uriString))
                    player.prepare()
                    player.start()
                }
            }
            .setNeutralButton("AÇ (AIMP)") { _, _ ->
                val clip = clips.firstOrNull() ?: return@setNeutralButton
                val intent = Intent(Intent.ACTION_VIEW).apply {
                    setDataAndType(Uri.parse(clip.uriString), clip.mimeType)
                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                }
                runCatching { context.startActivity(intent) }
            }
            .setPositiveButton("SİL (1-ci)") { _, _ ->
                val clip = clips.firstOrNull() ?: return@setPositiveButton
                if (RadioService.deleteClip(clip.id)) {
                    onClipsChanged()
                }
            }
            .setNegativeButton("Bağla", null)
            .create()

        dialog.setOnDismissListener {
            runCatching {
                if (player.isPlaying) player.stop()
                player.release()
            }
            onClipsChanged()
        }
        dialog.show()
    }
}
