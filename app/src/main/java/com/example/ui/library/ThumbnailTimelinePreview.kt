package com.example.ui.library

import android.net.Uri
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.VolumeOff
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.rounded.BrokenImage
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.Fullscreen
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Replay
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.annotation.OptIn
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.SeekParameters
import androidx.media3.ui.compose.ContentFrame
import coil.compose.AsyncImage
import com.example.data.local.VideoEntity
import com.example.util.formatDuration
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

data class SkipPreviewPlan(
    val startPositionsMs: List<Long>,
    val segmentDurationMs: Long
)

fun buildFiveSkipPlan(durationMs: Long): SkipPreviewPlan {
    val safeDuration = durationMs.coerceAtLeast(0L)
    if (safeDuration <= 0L) {
        return SkipPreviewPlan(
            startPositionsMs = listOf(0L, 0L, 0L, 0L, 0L),
            segmentDurationMs = 2000L
        )
    }
    if (safeDuration <= 10_000L) {
        val segDur = (safeDuration / 5L).coerceIn(700L, 2000L)
        val maxStart = (safeDuration - segDur).coerceAtLeast(0L)
        val positions = (0 until 5).map { idx -> (maxStart * idx) / 4L }
        return SkipPreviewPlan(
            startPositionsMs = positions,
            segmentDurationMs = segDur
        )
    }
    val segmentDuration = 2000L
    val usableEnd = (safeDuration - segmentDuration).coerceAtLeast(0L)
    val positions = (0 until 5).map { idx -> (usableEnd * idx) / 4L }
    return SkipPreviewPlan(
        startPositionsMs = positions,
        segmentDurationMs = segmentDuration
    )
}

fun buildPercentSkipPositions(
    durationMs: Long,
    percentages: List<Int> = listOf(0, 20, 40, 60, 80)
): List<Long> {
    val safeDuration = durationMs.coerceAtLeast(0L)
    if (safeDuration <= 0L) return percentages.map { 0L }
    return percentages.map { pct ->
        ((safeDuration * pct.coerceIn(0, 99)) / 100L).coerceIn(0L, safeDuration)
    }
}

@Stable
class ThumbnailPreviewController {
    var activeVideo by mutableStateOf<VideoEntity?>(null)
        private set

    val activeVideoId: Long? get() = activeVideo?.id

    fun togglePreview(video: VideoEntity) {
        activeVideo = if (activeVideo?.id == video.id) null else video
    }

    fun start(video: VideoEntity) {
        activeVideo = video
    }

    fun stop() {
        activeVideo = null
    }
}

@Composable
fun rememberThumbnailPreviewController(): ThumbnailPreviewController {
    return remember { ThumbnailPreviewController() }
}

@Composable
fun VideoThumbnailWithPreview(
    video: VideoEntity,
    previewController: ThumbnailPreviewController?,
    modifier: Modifier = Modifier,
    overlayContent: @Composable BoxScope.() -> Unit = {}
) {
    val isPreviewActive = previewController?.activeVideoId == video.id

    Box(
        modifier = modifier.background(Color.Black)
    ) {
        AsyncImage(
            model = video.thumbnailPath ?: video.uriString,
            contentDescription = video.displayName,
            contentScale = ContentScale.Crop,
            modifier = Modifier.fillMaxSize()
        )

        overlayContent()

        // Bottom-left Replay / 20%-Step Overlay Mini-Player Trigger
        if (previewController != null) {
            Surface(
                shape = CircleShape,
                color = if (isPreviewActive) {
                    MaterialTheme.colorScheme.primary.copy(alpha = 0.92f)
                } else {
                    Color.Black.copy(alpha = 0.78f)
                },
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .padding(5.dp)
                    .size(28.dp)
                    .clip(CircleShape)
                    .clickable { previewController.togglePreview(video) }
                    .testTag("thumbnail_replay_preview_${video.id}")
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = Icons.Rounded.Replay,
                        contentDescription = "Preview video at 20% intervals",
                        tint = if (isPreviewActive) MaterialTheme.colorScheme.onPrimary else Color.White,
                        modifier = Modifier.size(16.dp)
                    )
                }
            }
        }
    }
}

@OptIn(UnstableApi::class)
@Composable
fun MiniReplayOverlayHost(
    previewController: ThumbnailPreviewController,
    onOpenFullPlayer: (VideoEntity) -> Unit,
    onRemoveMissingVideo: ((VideoEntity) -> Unit)? = null
) {
    val video = previewController.activeVideo ?: return
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val percentages = remember { listOf(0, 20, 40, 60, 80) }

    var isMuted by remember(video.id) { mutableStateOf(true) }
    var isBuffering by remember(video.id) { mutableStateOf(true) }
    var isPlaying by remember(video.id) { mutableStateOf(true) }
    var activeStepIndex by remember(video.id) { mutableIntStateOf(0) }
    var tourGeneration by remember(video.id) { mutableIntStateOf(0) }
    var tourCompleted by remember(video.id) { mutableStateOf(false) }
    var isAutoTourPaused by remember(video.id) { mutableStateOf(false) }
    var resolvedDurationMs by remember(video.id) { mutableLongStateOf(video.durationMs) }
    var currentPosMs by remember(video.id) { mutableLongStateOf(0L) }
    var isMissingFile by remember(video.id) { mutableStateOf(false) }
    var errorMessage by remember(video.id) { mutableStateOf<String?>(null) }
    var isReleased by remember(video.id) { mutableStateOf(false) }

    val exoPlayer = remember(video.id) {
        val appCtx = context.applicationContext
        val renderersFactory = DefaultRenderersFactory(appCtx)
            .setEnableDecoderFallback(true)
        val loadControl = DefaultLoadControl.Builder()
            .setBufferDurationsMs(1000, 2500, 200, 400)
            .setTargetBufferBytes(4 * 1024 * 1024)
            .setPrioritizeTimeOverSizeThresholds(false)
            .build()
        ExoPlayer.Builder(appCtx, renderersFactory)
            .setLoadControl(loadControl)
            .build()
            .apply {
                setSeekParameters(SeekParameters.CLOSEST_SYNC)
                repeatMode = Player.REPEAT_MODE_OFF
                volume = 0f
            }
    }

    fun releaseOverlayPlayer() {
        if (isReleased) return
        isReleased = true
        runCatching {
            exoPlayer.stop()
            exoPlayer.clearMediaItems()
            exoPlayer.release()
        }
    }

    DisposableEffect(exoPlayer, video.id) {
        val listener = object : Player.Listener {
            override fun onPlaybackStateChanged(playbackState: Int) {
                if (isReleased) return
                isBuffering = playbackState == Player.STATE_BUFFERING
                if (playbackState == Player.STATE_READY) {
                    val dur = runCatching { exoPlayer.duration }.getOrDefault(0L)
                    if (dur > 0L) {
                        resolvedDurationMs = dur
                    }
                    isMissingFile = false
                    errorMessage = null
                }
                if (playbackState == Player.STATE_ENDED) {
                    tourCompleted = true
                }
            }

            override fun onIsPlayingChanged(playing: Boolean) {
                if (!isReleased) {
                    isPlaying = playing
                }
            }

            override fun onPlayerError(error: PlaybackException) {
                if (isReleased) return
                isBuffering = false
                isPlaying = false
                scope.launch {
                    val readable = withContext(Dispatchers.IO) {
                        runCatching {
                            val uri = Uri.parse(video.uriString)
                            if (uri.scheme == "file") {
                                uri.path?.let { java.io.File(it).let { f -> f.exists() && f.canRead() } } ?: false
                            } else {
                                context.contentResolver.openAssetFileDescriptor(uri, "r")?.use { true } ?: false
                            }
                        }.getOrDefault(false)
                    }
                    if (isReleased) return@launch
                    if (!readable) {
                        isMissingFile = true
                        errorMessage = "This video file was deleted or moved."
                    } else {
                        isMissingFile = false
                        errorMessage = "${error.localizedMessage ?: "Unable to preview this video"} (${error.errorCodeName})"
                    }
                }
            }
        }
        exoPlayer.addListener(listener)
        runCatching {
            exoPlayer.setMediaItem(MediaItem.fromUri(Uri.parse(video.uriString)))
            exoPlayer.volume = if (isMuted) 0f else 1f
            exoPlayer.prepare()
            exoPlayer.playWhenReady = true
        }.onFailure { err ->
            isMissingFile = true
            errorMessage = err.localizedMessage ?: "This video file could not be opened."
            isBuffering = false
        }

        onDispose {
            exoPlayer.removeListener(listener)
            releaseOverlayPlayer()
        }
    }

    LaunchedEffect(isMuted, exoPlayer) {
        if (!isReleased) {
            runCatching { exoPlayer.volume = if (isMuted) 0f else 1f }
        }
    }

    // Track live playhead position inside the overlay player
    LaunchedEffect(exoPlayer, video.id) {
        while (isActive && !isReleased) {
            if (errorMessage == null) {
                runCatching {
                    val dur = exoPlayer.duration
                    if (dur > 0L) {
                        resolvedDurationMs = dur
                    }
                    currentPosMs = exoPlayer.currentPosition.coerceAtLeast(0L)
                }
            }
            delay(150L)
        }
    }

    // Automatic playthrough script: plays 2s from each 20% mark (0%, 20%, 40%, 60%, 80%)
    LaunchedEffect(video.id, tourGeneration, isAutoTourPaused) {
        if (isAutoTourPaused || isReleased || errorMessage != null) return@LaunchedEffect
        tourCompleted = false
        var readyWaits = 0
        while (isActive && !isReleased && errorMessage == null && readyWaits < 50) {
            val ready = runCatching { exoPlayer.playbackState == Player.STATE_READY }.getOrDefault(false)
            if (ready) break
            delay(100L)
            readyWaits++
        }
        if (!isActive || isReleased || errorMessage != null) return@LaunchedEffect

        val dur = runCatching { exoPlayer.duration }.getOrDefault(0L).takeIf { it > 0L } ?: resolvedDurationMs
        val positions = buildPercentSkipPositions(dur, percentages)
        val segmentWindowMs = if (dur in 1L..10_000L) {
            (dur / 5L).coerceIn(800L, 2000L)
        } else {
            2000L
        }

        val startIdx = activeStepIndex.coerceIn(0, percentages.lastIndex)
        for (idx in startIdx until positions.size) {
            if (!isActive || isReleased || errorMessage != null || isAutoTourPaused || tourCompleted) break
            activeStepIndex = idx
            val targetMs = positions[idx]
            val currentPos = runCatching { exoPlayer.currentPosition }.getOrDefault(0L)
            val alreadyInsideWindow = idx == startIdx && currentPos in targetMs..(targetMs + segmentWindowMs)
            runCatching {
                if (!alreadyInsideWindow && kotlin.math.abs(currentPos - targetMs) > 600L) {
                    exoPlayer.seekTo(targetMs)
                }
                exoPlayer.play()
            }

            // Wait briefly if buffering after seek, then let the segment play naturally
            var bufWaits = 0
            while (isActive && !isReleased && errorMessage == null && !tourCompleted && bufWaits < 15) {
                val buffering = runCatching { exoPlayer.playbackState == Player.STATE_BUFFERING }.getOrDefault(false)
                if (!buffering) break
                delay(80L)
                bufWaits++
            }
            if (tourCompleted) break
            delay(segmentWindowMs)
        }

        if (isActive && !isReleased && !isAutoTourPaused && errorMessage == null) {
            tourCompleted = true
            runCatching { exoPlayer.pause() }
        }
    }

    Dialog(
        onDismissRequest = { previewController.stop() },
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        val dialogView = LocalView.current
        val keepOverlayAwake = isPlaying && !isAutoTourPaused && !tourCompleted && errorMessage == null
        DisposableEffect(dialogView, keepOverlayAwake) {
            dialogView.keepScreenOn = keepOverlayAwake
            onDispose {
                dialogView.keepScreenOn = false
            }
        }
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black.copy(alpha = 0.74f))
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = { previewController.stop() }
                )
                .testTag("mini_replay_overlay_backdrop"),
            contentAlignment = Alignment.Center
        ) {
            Surface(
                shape = RoundedCornerShape(22.dp),
                color = MaterialTheme.colorScheme.surface,
                tonalElevation = 8.dp,
                shadowElevation = 20.dp,
                modifier = Modifier
                    .fillMaxWidth(0.92f)
                    .widthIn(max = 460.dp)
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = {}
                    )
                    .testTag("mini_replay_overlay_card")
            ) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    // Header: Title, Origin & Mute / Close
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = video.titleWithoutExt,
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = "${video.sourceOrigin} • 20% Timeline Preview",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.secondary,
                                maxLines = 1
                            )
                        }
                        IconButton(
                            onClick = { isMuted = !isMuted },
                            modifier = Modifier.testTag("mini_replay_mute_button")
                        ) {
                            Icon(
                                imageVector = if (isMuted) {
                                    Icons.AutoMirrored.Rounded.VolumeOff
                                } else {
                                    Icons.AutoMirrored.Rounded.VolumeUp
                                },
                                contentDescription = if (isMuted) "Unmute preview" else "Mute preview"
                            )
                        }
                        IconButton(
                            onClick = { previewController.stop() },
                            modifier = Modifier.testTag("mini_replay_close_button")
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Close,
                                contentDescription = "Close preview"
                            )
                        }
                    }

                    // Larger 16:9 Live Video Viewport (Media3 ContentFrame)
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .aspectRatio(16f / 9f)
                            .clip(RoundedCornerShape(14.dp))
                            .background(Color.Black),
                        contentAlignment = Alignment.Center
                    ) {
                        ContentFrame(
                            player = exoPlayer,
                            modifier = Modifier.fillMaxSize(),
                            contentScale = ContentScale.Fit
                        )

                        if (isBuffering && errorMessage == null) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(32.dp),
                                color = MaterialTheme.colorScheme.primary,
                                strokeWidth = 3.dp
                            )
                        }

                        if (errorMessage != null) {
                            Box(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .background(Color.Black.copy(alpha = 0.78f))
                                    .padding(16.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Column(
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    verticalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Icon(
                                        imageVector = if (isMissingFile) {
                                            Icons.Rounded.BrokenImage
                                        } else {
                                            Icons.Rounded.ErrorOutline
                                        },
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.error,
                                        modifier = Modifier.size(28.dp)
                                    )
                                    Text(
                                        text = errorMessage ?: "Preview unavailable",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = Color.White,
                                        textAlign = TextAlign.Center
                                    )
                                    if (isMissingFile && onRemoveMissingVideo != null) {
                                        FilledTonalButton(
                                            onClick = {
                                                releaseOverlayPlayer()
                                                previewController.stop()
                                                onRemoveMissingVideo(video)
                                            },
                                            modifier = Modifier.testTag("mini_replay_remove_missing")
                                        ) {
                                            Text("Remove")
                                        }
                                    } else {
                                        FilledTonalButton(
                                            onClick = {
                                                if (!isReleased) {
                                                    isMissingFile = false
                                                    errorMessage = null
                                                    isBuffering = true
                                                    runCatching {
                                                        exoPlayer.prepare()
                                                        exoPlayer.playWhenReady = true
                                                    }
                                                    activeStepIndex = 0
                                                    tourGeneration++
                                                }
                                            },
                                            modifier = Modifier.testTag("mini_replay_retry")
                                        ) {
                                            Text("Retry")
                                        }
                                    }
                                }
                            }
                        }

                        // Current 20% step badge + timestamp overlay
                        Row(
                            modifier = Modifier
                                .align(Alignment.BottomCenter)
                                .fillMaxWidth()
                                .background(Color.Black.copy(alpha = 0.55f))
                                .padding(horizontal = 10.dp, vertical = 6.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "${percentages[activeStepIndex]}% mark",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.secondary,
                                fontWeight = FontWeight.Bold
                            )
                            Text(
                                text = "${formatDuration(currentPosMs)} / ${formatDuration(resolvedDurationMs)}",
                                style = MaterialTheme.typography.labelSmall,
                                color = Color.White
                            )
                        }
                    }

                    // 20%-interval interactive jump pills (0%, 20%, 40%, 60%, 80%)
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        val skipPositions = buildPercentSkipPositions(resolvedDurationMs, percentages)
                        percentages.forEachIndexed { idx, pct ->
                            val isActive = idx == activeStepIndex
                            val isPassed = idx < activeStepIndex || tourCompleted
                            Surface(
                                shape = RoundedCornerShape(10.dp),
                                color = when {
                                    isActive -> MaterialTheme.colorScheme.primary
                                    isPassed -> MaterialTheme.colorScheme.primary.copy(alpha = 0.24f)
                                    else -> MaterialTheme.colorScheme.surfaceVariant
                                },
                                modifier = Modifier
                                    .weight(1f)
                                    .clip(RoundedCornerShape(10.dp))
                                    .clickable {
                                        if (!isReleased && errorMessage == null) {
                                            activeStepIndex = idx
                                            tourCompleted = false
                                            isAutoTourPaused = false
                                            runCatching {
                                                exoPlayer.seekTo(skipPositions[idx])
                                                exoPlayer.play()
                                            }
                                            tourGeneration++
                                        }
                                    }
                                    .testTag("mini_replay_step_$pct")
                            ) {
                                Box(
                                    modifier = Modifier.padding(vertical = 7.dp),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text(
                                        text = "$pct%",
                                        style = MaterialTheme.typography.labelMedium,
                                        fontWeight = if (isActive) FontWeight.Bold else FontWeight.Medium,
                                        color = if (isActive) {
                                            MaterialTheme.colorScheme.onPrimary
                                        } else {
                                            MaterialTheme.colorScheme.onSurface
                                        }
                                    )
                                }
                            }
                        }
                    }

                    // Bottom actions: Icon-only Pause/Resume, Replay from 0%, Open Full Player
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        FilledTonalIconButton(
                            onClick = {
                                if (!isReleased && errorMessage == null) {
                                    if (tourCompleted) {
                                        activeStepIndex = 0
                                        tourCompleted = false
                                        isAutoTourPaused = false
                                        tourGeneration++
                                    } else {
                                        isAutoTourPaused = !isAutoTourPaused
                                        runCatching {
                                            if (isAutoTourPaused) {
                                                exoPlayer.pause()
                                            } else {
                                                exoPlayer.play()
                                            }
                                        }
                                    }
                                }
                            },
                            modifier = Modifier.testTag("mini_replay_pause_resume")
                        ) {
                            Icon(
                                imageVector = when {
                                    tourCompleted -> Icons.Rounded.Replay
                                    isPlaying && !isAutoTourPaused -> Icons.Rounded.Pause
                                    else -> Icons.Rounded.PlayArrow
                                },
                                contentDescription = when {
                                    tourCompleted -> "Replay tour"
                                    isPlaying && !isAutoTourPaused -> "Pause preview"
                                    else -> "Resume preview"
                                }
                            )
                        }

                        if (!tourCompleted) {
                            FilledTonalIconButton(
                                onClick = {
                                    if (!isReleased && errorMessage == null) {
                                        activeStepIndex = 0
                                        tourCompleted = false
                                        isAutoTourPaused = false
                                        runCatching {
                                            exoPlayer.seekTo(0L)
                                            exoPlayer.play()
                                        }
                                        tourGeneration++
                                    }
                                },
                                modifier = Modifier.testTag("mini_replay_restart_button")
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Replay,
                                    contentDescription = "Restart 20% tour"
                                )
                            }
                        }

                        Spacer(modifier = Modifier.weight(1f))

                        FilledIconButton(
                            onClick = {
                                releaseOverlayPlayer()
                                previewController.stop()
                                onOpenFullPlayer(video)
                            },
                            modifier = Modifier.testTag("mini_replay_open_full_player")
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Fullscreen,
                                contentDescription = "Open full player"
                            )
                        }
                    }
                }
            }
        }
    }
}
