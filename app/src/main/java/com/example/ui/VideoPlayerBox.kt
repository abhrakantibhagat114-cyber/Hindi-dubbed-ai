package com.example.ui

import android.media.MediaPlayer
import android.net.Uri
import android.widget.VideoView
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.VolumeOff
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import com.example.ui.theme.CyanPulse
import com.example.ui.theme.ElectricViolet
import com.example.ui.theme.StudioCard
import com.example.ui.theme.StudioOutline
import com.example.ui.theme.TextSecondary
import com.example.util.SrtFormatter
import kotlinx.coroutines.delay

@Composable
fun VideoPlayerBox(
    videoUri: Uri,
    label: String,
    testTagPrefix: String,
    modifier: Modifier = Modifier,
) {
    var videoViewRef by remember(videoUri) { mutableStateOf<VideoView?>(null) }
    var mediaPlayerRef by remember(videoUri) { mutableStateOf<MediaPlayer?>(null) }
    var isPlaying by remember(videoUri) { mutableStateOf(false) }
    var isMuted by remember(videoUri) { mutableStateOf(false) }
    var durationMs by remember(videoUri) { mutableIntStateOf(0) }
    var positionMs by remember(videoUri) { mutableIntStateOf(0) }

    LaunchedEffect(isPlaying, videoViewRef) {
        while (isPlaying) {
            videoViewRef?.let { vv ->
                runCatching {
                    positionMs = vv.currentPosition
                    if (!vv.isPlaying) {
                        isPlaying = false
                    }
                }
            }
            delay(250L)
        }
    }

    DisposableEffect(videoUri) {
        onDispose {
            runCatching { videoViewRef?.stopPlayback() }
        }
    }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .background(StudioCard)
            .border(1.dp, StudioOutline, RoundedCornerShape(18.dp)),
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(210.dp)
                .background(Color.Black),
            contentAlignment = Alignment.Center,
        ) {
            AndroidView(
                factory = { ctx ->
                    VideoView(ctx).apply {
                        setOnPreparedListener { mp ->
                            mediaPlayerRef = mp
                            durationMs = mp.duration.coerceAtLeast(1)
                            mp.isLooping = false
                            val vol = if (isMuted) 0f else 1f
                            mp.setVolume(vol, vol)
                            seekTo(1)
                        }
                        setOnCompletionListener {
                            isPlaying = false
                            positionMs = durationMs
                        }
                        setVideoURI(videoUri)
                        videoViewRef = this
                    }
                },
                update = { vv ->
                    if (vv.tag != videoUri.toString()) {
                        vv.tag = videoUri.toString()
                        vv.setVideoURI(videoUri)
                    }
                },
                modifier = Modifier.fillMaxSize(),
            )

            Box(
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .padding(10.dp)
                    .clip(RoundedCornerShape(999.dp))
                    .background(Color.Black.copy(alpha = 0.65f))
                    .padding(horizontal = 10.dp, vertical = 4.dp),
            ) {
                Text(
                    text = label,
                    style = MaterialTheme.typography.labelSmall,
                    color = CyanPulse,
                )
            }

            IconButton(
                onClick = {
                    val vv = videoViewRef ?: return@IconButton
                    if (isPlaying) {
                        vv.pause()
                        isPlaying = false
                    } else {
                        if (positionMs >= durationMs - 200) {
                            vv.seekTo(0)
                        }
                        vv.start()
                        isPlaying = true
                    }
                },
                modifier = Modifier
                    .testTag("${testTagPrefix}_play_pause")
                    .size(56.dp)
                    .clip(CircleShape)
                    .background(Color.Black.copy(alpha = 0.58f)),
            ) {
                Icon(
                    imageVector = if (isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                    contentDescription = if (isPlaying) "Pause preview" else "Play preview",
                    tint = Color.White,
                    modifier = Modifier.size(30.dp),
                )
            }
        }

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(
                text = SrtFormatter.formatClockDuration(positionMs.toLong()),
                style = MaterialTheme.typography.labelMedium,
                color = TextSecondary,
            )

            Slider(
                value = positionMs.toFloat().coerceIn(0f, durationMs.coerceAtLeast(1).toFloat()),
                onValueChange = { target ->
                    positionMs = target.toInt()
                    videoViewRef?.seekTo(positionMs)
                },
                valueRange = 0f..durationMs.coerceAtLeast(1).toFloat(),
                colors = SliderDefaults.colors(
                    thumbColor = CyanPulse,
                    activeTrackColor = ElectricViolet,
                    inactiveTrackColor = StudioOutline,
                ),
                modifier = Modifier.weight(1f),
            )

            Text(
                text = SrtFormatter.formatClockDuration(durationMs.toLong()),
                style = MaterialTheme.typography.labelMedium,
                color = TextSecondary,
            )

            IconButton(
                onClick = {
                    isMuted = !isMuted
                    val vol = if (isMuted) 0f else 1f
                    runCatching { mediaPlayerRef?.setVolume(vol, vol) }
                },
                modifier = Modifier.testTag("${testTagPrefix}_mute"),
            ) {
                Icon(
                    imageVector = if (isMuted) Icons.AutoMirrored.Rounded.VolumeOff else Icons.AutoMirrored.Rounded.VolumeUp,
                    contentDescription = if (isMuted) "Unmute video" else "Mute video",
                    tint = if (isMuted) TextSecondary else CyanPulse,
                )
            }
        }
    }
}
