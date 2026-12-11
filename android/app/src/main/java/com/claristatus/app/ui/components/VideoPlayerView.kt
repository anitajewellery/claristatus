package com.claristatus.app.ui.components

import android.net.Uri
import android.view.ViewGroup
import android.widget.FrameLayout
import androidx.annotation.OptIn
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.PlayerView
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.res.stringResource
import com.claristatus.app.R
import com.claristatus.app.data.model.TrimRange
import com.claristatus.app.ui.theme.ObsidianCard
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive

@OptIn(UnstableApi::class)
@Composable
fun VideoPlayerView(
    uri: Uri,
    trimRange: TrimRange,
    modifier: Modifier = Modifier,
    seekToMs: Long? = null,
    isPlaying: Boolean = true,
    rotationDegrees: Float = 0f
) {
    val context = LocalContext.current
    var isUserPlaying by remember { mutableStateOf(isPlaying) }

    val exoPlayer = remember(uri) {
        ExoPlayer.Builder(context).build().apply {
            setMediaItem(MediaItem.fromUri(uri))
            prepare()
            playWhenReady = isPlaying
            repeatMode = Player.REPEAT_MODE_OFF
        }
    }

    // Direct seek when slider is scrubbed
    LaunchedEffect(seekToMs) {
        if (seekToMs != null) {
            exoPlayer.playWhenReady = false
            isUserPlaying = false
            exoPlayer.seekTo(seekToMs)
        }
    }

    // Enforce playback looping inside the [startMs, endMs] trim interval
    LaunchedEffect(exoPlayer, trimRange.startMs, trimRange.endMs, isUserPlaying, seekToMs) {
        if (isUserPlaying && seekToMs == null) {
            exoPlayer.playWhenReady = true
            while (isActive) {
                val currentPos = exoPlayer.currentPosition
                if (currentPos >= trimRange.endMs || currentPos < trimRange.startMs - 500L) {
                    exoPlayer.seekTo(trimRange.startMs)
                }
                delay(100L)
            }
        } else {
            exoPlayer.playWhenReady = false
        }
    }

    DisposableEffect(exoPlayer) {
        onDispose {
            exoPlayer.release()
        }
    }

    Box(
        modifier = modifier
            .clip(RoundedCornerShape(16.dp))
            .background(ObsidianCard)
            .clickable {
                isUserPlaying = !isUserPlaying
            },
        contentAlignment = Alignment.Center
    ) {
        AndroidView(
            factory = { ctx ->
                PlayerView(ctx).apply {
                    player = exoPlayer
                    useController = false
                    resizeMode = AspectRatioFrameLayout.RESIZE_MODE_FIT
                    layoutParams = FrameLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.MATCH_PARENT
                    )
                }
            },
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer { rotationZ = rotationDegrees }
        )

        // Play icon overlay when paused
        if (!isUserPlaying && seekToMs == null) {
            Surface(
                color = Color.Black.copy(alpha = 0.55f),
                shape = CircleShape,
                modifier = Modifier.size(48.dp)
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = Icons.Default.PlayArrow,
                        contentDescription = stringResource(R.string.play),
                        tint = Color.White,
                        modifier = Modifier.size(28.dp)
                    )
                }
            }
        }
    }
}
