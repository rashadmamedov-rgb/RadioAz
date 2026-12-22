package com.radioaz.app

import android.content.Intent
import android.media.MediaPlayer
import android.net.Uri
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun ClipsSheetDialog(
    onDismiss: () -> Unit,
    onClipsChanged: () -> Unit
) {
    val context = LocalContext.current
    var clips by remember { mutableStateOf(RadioService.listClips()) }
    var playingId by remember { mutableStateOf<Long?>(null) }
    val mediaPlayer = remember { MediaPlayer() }

    fun stopClipPlayback() {
        try {
            if (mediaPlayer.isPlaying) mediaPlayer.stop()
            mediaPlayer.reset()
        } catch (_: Exception) {
        }
        playingId = null
    }

    DisposableEffect(Unit) {
        onDispose {
            stopClipPlayback()
            try {
                mediaPlayer.release()
            } catch (_: Exception) {
            }
        }
    }

    Dialog(onDismissRequest = {
        stopClipPlayback()
        onDismiss()
    }) {
        Surface(
            shape = RoundedCornerShape(16.dp),
            color = Color(0xFF111318),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(modifier = Modifier.padding(14.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "KLİPLƏR (${clips.size}/30)",
                        color = Color.White,
                        fontSize = 16.sp,
                        fontWeight = FontWeight.Bold
                    )
                    IconButton(onClick = {
                        stopClipPlayback()
                        onDismiss()
                    }) {
                        Icon(
                            imageVector = Icons.Rounded.Close,
                            contentDescription = null,
                            tint = Color.White
                        )
                    }
                }

                Spacer(modifier = Modifier.height(6.dp))

                if (clips.isEmpty()) {
                    Text(
                        text = "Hələ klip yoxdur. REC basanda son 30 san + efir yazılır.",
                        color = Color(0xFF9CA3AF),
                        fontSize = 13.sp,
                        modifier = Modifier.padding(vertical = 24.dp)
                    )
                } else {
                    LazyColumn(
                        modifier = Modifier.heightIn(max = 380.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        items(clips, key = { it.id }) { clip ->
                            val isPlayingThis = playingId == clip.id
                            val dateStr = SimpleDateFormat("dd.MM HH:mm", Locale.US)
                                .format(Date(clip.createdAt))
                            val sizeMb = String.format(
                                Locale.US,
                                "%.1f MB",
                                clip.sizeBytes / (1024f * 1024f)
                            )

                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .background(Color(0xFF1C2029), RoundedCornerShape(12.dp))
                                    .padding(horizontal = 10.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                TextButton(
                                    contentPadding = PaddingValues(horizontal = 6.dp, vertical = 2.dp),
                                    onClick = {
                                        if (isPlayingThis) {
                                            stopClipPlayback()
                                        } else {
                                            RadioService.pauseRadioForClipPlayback()
                                            stopClipPlayback()
                                            try {
                                                mediaPlayer.setDataSource(context, Uri.parse(clip.uriString))
                                                mediaPlayer.setOnCompletionListener { playingId = null }
                                                mediaPlayer.prepare()
                                                mediaPlayer.start()
                                                playingId = clip.id
                                            } catch (_: Exception) {
                                                playingId = null
                                            }
                                        }
                                    }
                                ) {
                                    Text(
                                        text = if (isPlayingThis) "❚❚" else "▶",
                                        color = Color(0xFF22C55E),
                                        fontSize = 14.sp,
                                        fontWeight = FontWeight.Bold
                                    )
                                }

                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = clip.stationName,
                                        color = Color.White,
                                        fontSize = 13.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        text = "$dateStr • $sizeMb",
                                        color = Color(0xFF9CA3AF),
                                        fontSize = 11.sp
                                    )
                                }

                                TextButton(
                                    contentPadding = PaddingValues(horizontal = 6.dp, vertical = 2.dp),
                                    onClick = {
                                        stopClipPlayback()
                                        val intent = Intent(Intent.ACTION_VIEW).apply {
                                            setDataAndType(Uri.parse(clip.uriString), clip.mimeType)
                                            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                                        }
                                        runCatching { context.startActivity(intent) }
                                    }
                                ) {
                                    Text(
                                        text = "AÇ",
                                        color = Color(0xFF93C5FD),
                                        fontSize = 11.sp,
                                        fontWeight = FontWeight.SemiBold
                                    )
                                }

                                Spacer(modifier = Modifier.width(2.dp))

                                TextButton(
                                    contentPadding = PaddingValues(horizontal = 6.dp, vertical = 2.dp),
                                    onClick = {
                                        if (isPlayingThis) stopClipPlayback()
                                        if (RadioService.deleteClip(clip.id)) {
                                            clips = RadioService.listClips()
                                            onClipsChanged()
                                        }
                                    }
                                ) {
                                    Text(
                                        text = "SİL",
                                        color = Color(0xFFF87171),
                                        fontSize = 11.sp,
                                        fontWeight = FontWeight.SemiBold
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
