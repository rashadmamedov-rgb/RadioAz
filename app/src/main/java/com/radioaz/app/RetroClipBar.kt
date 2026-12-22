package com.radioaz.app

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.FiberManualRecord
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.util.Locale

private fun formatClipTimer(elapsedMs: Long, maxMs: Long): String {
    val curSec = (elapsedMs / 1000L).coerceAtLeast(0L)
    val maxSec = (maxMs / 1000L).coerceAtLeast(1L)
    return String.format(
        Locale.US,
        "%02d:%02d / %02d:%02d",
        curSec / 60,
        curSec % 60,
        maxSec / 60,
        maxSec % 60
    )
}

@Composable
fun RetroClipBar(
    uiState: RecorderUiState,
    compact: Boolean = false,
    onToggleRec: () -> Unit,
    onOpenClips: () -> Unit,
    modifier: Modifier = Modifier
) {
    val isRecording = uiState.state == RecorderState.RECORDING
    val recBg = if (isRecording) Color(0xFF7F1D1D) else Color(0xFF1F2937)
    val recBorder = if (isRecording) Color(0xFFEF4444) else Color(0xFF4B5563)

    Row(
        modifier = modifier,
        horizontalArrangement = Arrangement.spacedBy(if (compact) 6.dp else 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Row(
            modifier = Modifier
                .clip(RoundedCornerShape(10.dp))
                .background(recBg)
                .border(1.dp, recBorder, RoundedCornerShape(10.dp))
                .clickable(onClick = onToggleRec)
                .padding(
                    horizontal = if (compact) 8.dp else 10.dp,
                    vertical = if (compact) 6.dp else 8.dp
                ),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(if (compact) 8.dp else 10.dp)
                    .clip(CircleShape)
                    .background(if (isRecording) Color(0xFFFF4D4F) else Color(0xFFEF4444))
            )
            Spacer(modifier = Modifier.width(6.dp))
            Column {
                Text(
                    text = if (isRecording) "STOP" else "REC",
                    color = Color.White,
                    fontSize = if (compact) 11.sp else 12.sp,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    text = if (isRecording) {
                        formatClipTimer(uiState.elapsedMs, uiState.maxDurationMs)
                    } else {
                        "-30s / 05:00"
                    },
                    color = if (isRecording) Color(0xFFFECACA) else Color(0xFFCBD5E1),
                    fontSize = if (compact) 9.sp else 10.sp
                )
            }
        }

        Row(
            modifier = Modifier
                .clip(RoundedCornerShape(10.dp))
                .background(Color(0xFF18181B))
                .border(1.dp, Color(0xFF3F3F46), RoundedCornerShape(10.dp))
                .clickable(onClick = onOpenClips)
                .padding(
                    horizontal = if (compact) 8.dp else 10.dp,
                    vertical = if (compact) 6.dp else 8.dp
                ),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                imageVector = if (isRecording) Icons.Rounded.FiberManualRecord else Icons.Rounded.PlayArrow,
                contentDescription = null,
                tint = Color(0xFFF59E0B),
                modifier = Modifier.size(if (compact) 15.dp else 17.dp)
            )
            Spacer(modifier = Modifier.width(5.dp))
            Text(
                text = "KLİPLƏR (${uiState.clipsCount})",
                color = Color.White,
                fontSize = if (compact) 11.sp else 12.sp,
                fontWeight = FontWeight.SemiBold
            )
        }
    }
}
