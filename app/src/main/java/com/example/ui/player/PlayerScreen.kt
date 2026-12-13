package com.example.ui.player

import android.app.Activity
import android.app.PictureInPictureParams
import android.content.Context
import android.content.pm.ActivityInfo
import android.content.res.Configuration
import android.media.AudioManager
import android.os.Build
import android.util.Rational
import android.view.WindowManager
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.QueueMusic
import androidx.compose.material.icons.rounded.AspectRatio
import androidx.compose.material.icons.rounded.AutoDelete
import androidx.compose.material.icons.rounded.Bedtime
import androidx.compose.material.icons.rounded.BookmarkAdd
import androidx.compose.material.icons.rounded.Bookmarks
import androidx.compose.material.icons.rounded.BrokenImage
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.LockOpen
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PictureInPictureAlt
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Repeat
import androidx.compose.material.icons.rounded.RepeatOne
import androidx.compose.material.icons.rounded.ScreenRotation
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material.icons.rounded.Subtitles
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilledTonalIconToggleButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.ui.compose.ContentFrame
import coil.compose.AsyncImage
import com.example.data.local.VideoBookmarkEntity
import com.example.util.formatDuration
import com.example.util.formatSpeed
import kotlinx.coroutines.delay

@androidx.annotation.OptIn(UnstableApi::class)
@Composable
private fun PlayerVideoSurface(
    player: Player,
    contentScale: ContentScale,
    modifier: Modifier = Modifier
) {
    ContentFrame(
        player = player,
        modifier = modifier,
        contentScale = contentScale
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PlayerScreen(
    viewModel: PlayerViewModel,
    onBack: () -> Unit,
    onPlaybackMessage: (String) -> Unit = {}
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val view = LocalView.current
    val activity = context as? Activity
    val audioManager = remember { context.getSystemService(Context.AUDIO_SERVICE) as AudioManager }

    val deleteApprovalLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartIntentSenderForResult(),
        onResult = { result ->
            viewModel.onSystemDeleteResult(result.resultCode == Activity.RESULT_OK)
        }
    )

    LaunchedEffect(state.pendingDeleteApproval) {
        val approval = state.pendingDeleteApproval ?: return@LaunchedEffect
        runCatching {
            deleteApprovalLauncher.launch(IntentSenderRequest.Builder(approval.intentSender).build())
        }.onFailure {
            viewModel.onSystemDeleteResult(false)
        }
    }

    LaunchedEffect(state.exitAfterDeleteMessage) {
        val msg = state.exitAfterDeleteMessage ?: return@LaunchedEffect
        viewModel.consumeExitAfterDeleteMessage()
        onPlaybackMessage(msg)
        onBack()
    }

    LaunchedEffect(state.statusBannerMessage) {
        if (state.statusBannerMessage != null) {
            delay(2200L)
            viewModel.clearStatusBannerMessage()
        }
    }

    var showSpeedSheet by remember { mutableStateOf(false) }
    var showQueueSheet by remember { mutableStateOf(false) }
    var showSleepSheet by remember { mutableStateOf(false) }
    var showTracksSheet by remember { mutableStateOf(false) }
    var showBookmarksSheet by remember { mutableStateOf(false) }
    var showAddEditBookmarkDialog by remember { mutableStateOf(false) }
    var editingBookmark by remember { mutableStateOf<VideoBookmarkEntity?>(null) }
    var bookmarkTimestampMs by remember { mutableLongStateOf(0L) }
    var bookmarkNoteText by remember { mutableStateOf("") }
    var resumePlaybackAfterBookmarkDialog by remember { mutableStateOf(false) }

    fun openAddBookmarkAtCurrentPosition() {
        val livePos = viewModel.getLivePositionMs()
        val wasPlaying = state.isPlaying
        if (wasPlaying) {
            viewModel.pause()
        }
        editingBookmark = null
        bookmarkTimestampMs = livePos
        bookmarkNoteText = ""
        resumePlaybackAfterBookmarkDialog = wasPlaying
        showAddEditBookmarkDialog = true
    }

    fun openEditBookmark(bookmark: VideoBookmarkEntity) {
        val wasPlaying = state.isPlaying
        if (wasPlaying) {
            viewModel.pause()
        }
        editingBookmark = bookmark
        bookmarkTimestampMs = bookmark.positionMs
        bookmarkNoteText = bookmark.note
        resumePlaybackAfterBookmarkDialog = wasPlaying
        showAddEditBookmarkDialog = true
    }

    var brightness by remember {
        val current = activity?.window?.attributes?.screenBrightness ?: 0.5f
        mutableFloatStateOf(if (current < 0f) 0.5f else current)
    }
    var volumeRatio by remember {
        val max = audioManager.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1)
        val cur = audioManager.getStreamVolume(AudioManager.STREAM_MUSIC)
        mutableFloatStateOf(cur.toFloat() / max.toFloat())
    }

    // Immersive system bars & lifecycle hold-speed safety
    val lifecycleOwner = LocalLifecycleOwner.current
    val sessionToken = remember { viewModel.activeSessionToken }
    DisposableEffect(activity, lifecycleOwner) {
        val window = activity?.window
        val controller = window?.let { WindowCompat.getInsetsController(it, it.decorView) }
        controller?.systemBarsBehavior =
            WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        controller?.hide(WindowInsetsCompat.Type.systemBars())

        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_PAUSE) {
                viewModel.resetHoldSpeedIfActive()
                viewModel.saveCurrentProgress()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)

        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
            controller?.show(WindowInsetsCompat.Type.systemBars())
            activity?.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
            viewModel.stopAndClearMediaIfSession(sessionToken)
        }
    }

    // Keep screen awake only while video playback is active; release when paused, timed out, or exited
    val keepScreenAwake = (state.isPlaying || state.isBuffering) &&
        !state.isMissingFileError &&
        state.errorMessage == null
    DisposableEffect(activity, view, keepScreenAwake) {
        view.keepScreenOn = keepScreenAwake
        val window = activity?.window
        if (keepScreenAwake) {
            window?.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        } else {
            window?.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        }
        onDispose {
            view.keepScreenOn = false
            window?.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        }
    }

    // Auto-hide controls after 3.2s when playing and no overlay sheet/dialog is open
    LaunchedEffect(
        state.isControlsVisible,
        state.isPlaying,
        state.isScrubbing,
        state.isHoldSpeedActive,
        showBookmarksSheet,
        showAddEditBookmarkDialog,
        showSpeedSheet,
        showQueueSheet,
        showSleepSheet,
        showTracksSheet
    ) {
        val anyOverlayOpen = showBookmarksSheet || showAddEditBookmarkDialog ||
            showSpeedSheet || showQueueSheet || showSleepSheet || showTracksSheet
        if (state.isControlsVisible && state.isPlaying && !state.isScrubbing && !state.isHoldSpeedActive && !anyOverlayOpen) {
            delay(3200L)
            viewModel.setControlsVisible(false)
        }
    }

    val configuration = LocalConfiguration.current
    val isInPictureInPicture = remember(configuration, activity) {
        Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && (activity?.isInPictureInPictureMode == true)
    }

    BackHandler {
        onBack()
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black)
    ) {
        // Video Surface via Media3 ContentFrame
        PlayerVideoSurface(
            player = viewModel.exoPlayer,
            modifier = Modifier.fillMaxSize(),
            contentScale = state.aspectMode.contentScale
        )

        // Interactive Gesture Overlay (Quick swipe <300ms = seek preview, Hold >500ms + slide = 0.25x-4x speed, Center tap = pause/play)
        PlayerGestureOverlay(
            isLocked = state.isLocked,
            isPlaying = state.isPlaying,
            baseSpeed = state.baseSpeed,
            isHoldSpeedActive = state.isHoldSpeedActive,
            activeSpeed = state.activeSpeed,
            currentPositionMs = state.currentPositionMs,
            durationMs = state.durationMs,
            isScrubbing = state.isScrubbing,
            scrubPositionMs = state.scrubPositionMs,
            scrubThumbnail = state.scrubThumbnail,
            bookmarks = state.currentBookmarks,
            skipIntervalSeconds = state.skipIntervalSeconds,
            currentBrightness = brightness,
            currentVolumeRatio = volumeRatio,
            onCenterPlayPauseTap = {
                viewModel.togglePlayPause()
                viewModel.setControlsVisible(true)
            },
            onToggleControlsTap = {
                viewModel.setControlsVisible(!state.isControlsVisible)
            },
            onDoubleTapSkip = { deltaMs ->
                viewModel.seekBy(deltaMs)
            },
            onGestureSeekStart = viewModel::onScrubStart,
            onGestureSeekMove = viewModel::onScrubMove,
            onGestureSeekEnd = viewModel::onScrubEnd,
            onHoldSpeedStart = viewModel::onHoldSpeedStart,
            onHoldSpeedUpdate = viewModel::onHoldSpeedUpdate,
            onHoldSpeedEnd = viewModel::onHoldSpeedEnd,
            onBrightnessChange = { next ->
                brightness = next
                activity?.window?.let { win ->
                    val lp = win.attributes
                    lp.screenBrightness = next
                    win.attributes = lp
                }
            },
            onVolumeChange = { next ->
                volumeRatio = next
                val max = audioManager.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1)
                audioManager.setStreamVolume(
                    AudioManager.STREAM_MUSIC,
                    (next * max).toInt().coerceIn(0, max),
                    0
                )
            },
            onReadLiveVolumeRatio = {
                val max = audioManager.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1)
                val cur = audioManager.getStreamVolume(AudioManager.STREAM_MUSIC)
                (cur.toFloat() / max.toFloat()).also { volumeRatio = it }
            }
        )

        // Error overlay with Missing-File removal, Retry & Next fallback
        if (state.errorMessage != null) {
            Surface(
                modifier = Modifier
                    .align(Alignment.Center)
                    .padding(24.dp)
                    .widthIn(max = 380.dp),
                shape = RoundedCornerShape(18.dp),
                color = MaterialTheme.colorScheme.surface.copy(alpha = 0.95f)
            ) {
                Column(
                    modifier = Modifier.padding(20.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Icon(
                        imageVector = if (state.isMissingFileError) {
                            Icons.Rounded.BrokenImage
                        } else {
                            Icons.Rounded.ErrorOutline
                        },
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.error,
                        modifier = Modifier.size(34.dp)
                    )
                    Text(
                        text = state.errorMessage ?: "",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                        textAlign = TextAlign.Center
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        if (state.isMissingFileError) {
                            FilledTonalButton(
                                onClick = { viewModel.removeMissingCurrentVideo(onBack) },
                                modifier = Modifier.testTag("player_remove_missing_button")
                            ) {
                                Text("Remove")
                            }
                        } else {
                            FilledTonalButton(
                                onClick = viewModel::retryCurrentVideo,
                                modifier = Modifier.testTag("player_retry_button")
                            ) {
                                Text("Retry")
                            }
                        }
                        if (state.queue.size > 1) {
                            OutlinedButton(
                                onClick = viewModel::skipNext,
                                modifier = Modifier.testTag("player_error_next_button")
                            ) {
                                Text("Next")
                            }
                        }
                        TextButton(
                            onClick = onBack,
                            modifier = Modifier.testTag("player_error_close_button")
                        ) {
                            Text("Close")
                        }
                    }
                }
            }
        }

        // Transient feedback pill for delete-after-play toggles or completed deletions
        AnimatedVisibility(
            visible = state.statusBannerMessage != null && !isInPictureInPicture,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier
                .align(Alignment.TopCenter)
                .windowInsetsPadding(WindowInsets.statusBars)
                .padding(top = 64.dp, start = 20.dp, end = 20.dp)
        ) {
            Surface(
                shape = RoundedCornerShape(50),
                color = Color.Black.copy(alpha = 0.82f)
            ) {
                Text(
                    text = state.statusBannerMessage ?: "",
                    style = MaterialTheme.typography.labelLarge,
                    color = Color.White,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)
                )
            }
        }

        // Lock-only floating unlock button
        AnimatedVisibility(
            visible = state.isLocked && state.isControlsVisible && !isInPictureInPicture,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier
                .align(Alignment.CenterStart)
                .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal))
                .padding(start = 20.dp)
        ) {
            Surface(
                shape = CircleShape,
                color = Color.Black.copy(alpha = 0.72f),
                modifier = Modifier
                    .size(52.dp)
                    .testTag("player_unlock_button")
            ) {
                IconButton(onClick = viewModel::toggleLock) {
                    Icon(
                        imageVector = Icons.Rounded.Lock,
                        contentDescription = "Unlock player controls",
                        tint = MaterialTheme.colorScheme.primary
                    )
                }
            }
        }

        // Full Controls HUD
        AnimatedVisibility(
            visible = state.isControlsVisible && !state.isLocked && !state.isHoldSpeedActive && !isInPictureInPicture,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier.fillMaxSize()
        ) {
            Box(modifier = Modifier.fillMaxSize()) {
                // Top Bar Gradient & Actions
                Column(
                    modifier = Modifier
                        .align(Alignment.TopCenter)
                        .fillMaxWidth()
                        .background(
                            Brush.verticalGradient(
                                listOf(Color.Black.copy(alpha = 0.82f), Color.Transparent)
                            )
                        )
                        .windowInsetsPadding(WindowInsets.statusBars)
                        .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal))
                        .padding(horizontal = 12.dp, vertical = 10.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        IconButton(
                            onClick = onBack,
                            modifier = Modifier.testTag("player_back_button")
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                                contentDescription = "Back to library",
                                tint = Color.White
                            )
                        }

                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = state.currentVideo?.titleWithoutExt ?: "Video",
                                style = MaterialTheme.typography.titleMedium,
                                color = Color.White,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                state.currentVideo?.sourceOrigin?.let { origin ->
                                    Text(
                                        text = origin,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.secondary
                                    )
                                }
                                if (state.queue.size > 1) {
                                    Text(
                                        text = "${state.currentIndex + 1}/${state.queue.size} • ${state.queueTitle}",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = Color.White.copy(alpha = 0.72f),
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                        }

                        IconButton(
                            onClick = { showTracksSheet = true },
                            modifier = Modifier.testTag("player_tracks_button")
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Subtitles,
                                contentDescription = "Audio & Subtitles",
                                tint = Color.White
                            )
                        }

                        IconButton(
                            onClick = { showSleepSheet = true },
                            modifier = Modifier.testTag("player_sleep_button")
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Bedtime,
                                contentDescription = "Sleep Timer",
                                tint = if (state.sleepTimerRemainingSec != null || state.sleepAtEndOfVideo) {
                                    MaterialTheme.colorScheme.primary
                                } else {
                                    Color.White
                                }
                            )
                        }

                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && activity != null) {
                            IconButton(
                                onClick = {
                                    val vw = state.currentVideo?.width ?: 16
                                    val vh = state.currentVideo?.height ?: 9
                                    val ratio = if (vw > 0 && vh > 0) {
                                        val raw = vw.toFloat() / vh.toFloat()
                                        when {
                                            raw > 2.35f -> Rational(235, 100)
                                            raw < 0.45f -> Rational(45, 100)
                                            else -> Rational(vw, vh)
                                        }
                                    } else {
                                        Rational(16, 9)
                                    }
                                    val params = PictureInPictureParams.Builder()
                                        .setAspectRatio(ratio)
                                        .build()
                                    runCatching { activity.enterPictureInPictureMode(params) }
                                },
                                modifier = Modifier.testTag("player_pip_button")
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.PictureInPictureAlt,
                                    contentDescription = "Picture in Picture",
                                    tint = Color.White
                                )
                            }
                        }

                        IconButton(
                            onClick = { showQueueSheet = true },
                            modifier = Modifier.testTag("player_queue_button")
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Rounded.QueueMusic,
                                contentDescription = "Up Next Queue",
                                tint = Color.White
                            )
                        }
                    }

                    // Subtle Gesture Tips
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "Swipe to seek • Hold >0.5s & slide for 0.25x–4.0x speed",
                            style = MaterialTheme.typography.labelSmall,
                            color = Color.White.copy(alpha = 0.65f)
                        )
                        if (state.sleepTimerRemainingSec != null) {
                            Text(
                                text = "Sleep ${formatDuration((state.sleepTimerRemainingSec ?: 0) * 1000L)}",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.primary
                            )
                        }
                    }
                }

                // Exact Center Transport Controls (Play/Pause aligns with the center tap-to-pause radius)
                Row(
                    modifier = Modifier.align(Alignment.Center),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(20.dp)
                ) {
                    Surface(
                        shape = CircleShape,
                        color = Color.Black.copy(alpha = 0.52f),
                        modifier = Modifier
                            .size(48.dp)
                            .testTag("player_prev_button")
                    ) {
                        IconButton(onClick = viewModel::skipPrevious) {
                            Icon(
                                imageVector = Icons.Rounded.SkipPrevious,
                                contentDescription = "Previous video",
                                tint = Color.White,
                                modifier = Modifier.size(28.dp)
                            )
                        }
                    }

                    Surface(
                        shape = CircleShape,
                        color = MaterialTheme.colorScheme.primary.copy(alpha = 0.92f),
                        modifier = Modifier
                            .size(64.dp)
                            .testTag("player_play_pause_button")
                    ) {
                        IconButton(onClick = viewModel::togglePlayPause) {
                            Icon(
                                imageVector = if (state.isPlaying) {
                                    Icons.Rounded.Pause
                                } else {
                                    Icons.Rounded.PlayArrow
                                },
                                contentDescription = if (state.isPlaying) "Pause" else "Play",
                                tint = MaterialTheme.colorScheme.onPrimary,
                                modifier = Modifier.size(34.dp)
                            )
                        }
                    }

                    Surface(
                        shape = CircleShape,
                        color = Color.Black.copy(alpha = 0.52f),
                        modifier = Modifier
                            .size(48.dp)
                            .testTag("player_next_button")
                    ) {
                        IconButton(onClick = viewModel::skipNext) {
                            Icon(
                                imageVector = Icons.Rounded.SkipNext,
                                contentDescription = "Next video",
                                tint = Color.White,
                                modifier = Modifier.size(28.dp)
                            )
                        }
                    }
                }

                // Bottom Controls Bar
                Column(
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .fillMaxWidth()
                        .background(
                            Brush.verticalGradient(
                                listOf(Color.Transparent, Color.Black.copy(alpha = 0.88f))
                            )
                        )
                        .windowInsetsPadding(WindowInsets.navigationBars)
                        .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal))
                        .padding(horizontal = 16.dp, vertical = 12.dp)
                ) {
                    // Time labels + Icon-only Bookmarks button + Seekbar with Frame Thumbnail Preview
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = formatDuration(
                                if (state.isScrubbing) state.scrubPositionMs else state.currentPositionMs
                            ),
                            style = MaterialTheme.typography.labelMedium,
                            color = Color.White
                        )

                        IconButton(
                            onClick = { showBookmarksSheet = true },
                            modifier = Modifier.testTag("player_bookmarks_button")
                        ) {
                            BadgedBox(
                                badge = {
                                    if (state.currentBookmarks.isNotEmpty()) {
                                        Badge(
                                            containerColor = MaterialTheme.colorScheme.secondary,
                                            contentColor = MaterialTheme.colorScheme.onSecondary
                                        ) {
                                            Text("${state.currentBookmarks.size}")
                                        }
                                    }
                                }
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Bookmarks,
                                    contentDescription = "Open bookmarks and notes",
                                    tint = if (state.currentBookmarks.isNotEmpty()) {
                                        MaterialTheme.colorScheme.secondary
                                    } else {
                                        Color.White
                                    }
                                )
                            }
                        }

                        Text(
                            text = formatDuration(state.durationMs),
                            style = MaterialTheme.typography.labelMedium,
                            color = Color.White.copy(alpha = 0.72f)
                        )
                    }

                    PreviewSeekBar(
                        currentPositionMs = state.currentPositionMs,
                        durationMs = state.durationMs,
                        isScrubbing = state.isScrubbing,
                        scrubPositionMs = state.scrubPositionMs,
                        scrubThumbnail = state.scrubThumbnail,
                        bookmarks = state.currentBookmarks,
                        onScrubStart = viewModel::onScrubStart,
                        onScrubMove = viewModel::onScrubMove,
                        onScrubEnd = viewModel::onScrubEnd
                    )

                    // Bottom Feature Controls: Lock, Speed, Add Bookmark, Repeat, Aspect, Rotate
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            IconButton(
                                onClick = viewModel::toggleLock,
                                modifier = Modifier.testTag("player_lock_button")
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.LockOpen,
                                    contentDescription = "Lock controls",
                                    tint = Color.White
                                )
                            }

                            Surface(
                                shape = RoundedCornerShape(50),
                                color = Color.White.copy(alpha = 0.14f),
                                modifier = Modifier
                                    .clip(RoundedCornerShape(50))
                                    .clickable { showSpeedSheet = true }
                                    .testTag("player_speed_chip")
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.Speed,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.size(16.dp)
                                    )
                                    Text(
                                        text = formatSpeed(state.baseSpeed),
                                        style = MaterialTheme.typography.labelMedium,
                                        color = Color.White
                                    )
                                }
                            }

                            IconButton(
                                onClick = { openAddBookmarkAtCurrentPosition() },
                                modifier = Modifier.testTag("player_add_bookmark_button")
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.BookmarkAdd,
                                    contentDescription = "Pin timestamp bookmark and note",
                                    tint = MaterialTheme.colorScheme.secondary
                                )
                            }

                            IconButton(
                                onClick = viewModel::toggleDeleteAfterPlay,
                                modifier = Modifier.testTag("player_delete_after_play_button")
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.AutoDelete,
                                    contentDescription = if (state.deleteAfterPlay) {
                                        "Delete after play enabled"
                                    } else {
                                        "Delete after play disabled"
                                    },
                                    tint = if (state.deleteAfterPlay) {
                                        MaterialTheme.colorScheme.error
                                    } else {
                                        Color.White
                                    }
                                )
                            }
                        }

                        val isLandscape = LocalConfiguration.current.orientation == Configuration.ORIENTATION_LANDSCAPE

                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            IconButton(
                                onClick = viewModel::cycleRepeatMode,
                                modifier = Modifier.testTag("player_repeat_button")
                            ) {
                                Icon(
                                    imageVector = if (state.repeatMode == RepeatModeOption.ONE) {
                                        Icons.Rounded.RepeatOne
                                    } else {
                                        Icons.Rounded.Repeat
                                    },
                                    contentDescription = "Repeat: ${state.repeatMode.label}",
                                    tint = if (state.repeatMode != RepeatModeOption.OFF) {
                                        MaterialTheme.colorScheme.primary
                                    } else {
                                        Color.White
                                    }
                                )
                            }

                            IconButton(
                                onClick = viewModel::cycleAspectMode,
                                modifier = Modifier.testTag("player_aspect_button")
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.AspectRatio,
                                    contentDescription = "Aspect Ratio: ${state.aspectMode.label}",
                                    tint = if (state.aspectMode != AspectScaleMode.FIT) {
                                        MaterialTheme.colorScheme.secondary
                                    } else {
                                        Color.White
                                    }
                                )
                            }

                            IconButton(
                                onClick = {
                                    activity?.let { act ->
                                        act.requestedOrientation = if (isLandscape) {
                                            ActivityInfo.SCREEN_ORIENTATION_SENSOR_PORTRAIT
                                        } else {
                                            ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
                                        }
                                    }
                                },
                                modifier = Modifier.testTag("player_rotate_button")
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.ScreenRotation,
                                    contentDescription = if (isLandscape) "Switch to Portrait" else "Switch to Landscape",
                                    tint = Color.White
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    // Speed Selection Sheet
    if (showSpeedSheet) {
        ModalBottomSheet(onDismissRequest = { showSpeedSheet = false }) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 8.dp)
            ) {
                Text(
                    text = "Base Playback Speed",
                    style = MaterialTheme.typography.titleLarge
                )
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = "Hold >0.5s & slide right (+) or left (-) for 0.25x–4.0x speed.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(modifier = Modifier.height(14.dp))
                val speeds = listOf(0.25f, 0.5f, 0.75f, 1.0f, 1.25f, 1.5f, 2.0f, 2.5f, 3.0f, 4.0f)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    speeds.take(5).forEach { speed ->
                        FilterChip(
                            selected = kotlin.math.abs(state.baseSpeed - speed) < 0.05f,
                            onClick = {
                                viewModel.setBaseSpeed(speed)
                                showSpeedSheet = false
                            },
                            label = { Text(formatSpeed(speed)) },
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    speeds.drop(5).forEach { speed ->
                        FilterChip(
                            selected = kotlin.math.abs(state.baseSpeed - speed) < 0.05f,
                            onClick = {
                                viewModel.setBaseSpeed(speed)
                                showSpeedSheet = false
                            },
                            label = { Text(formatSpeed(speed)) },
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
                Spacer(modifier = Modifier.height(24.dp))
            }
        }
    }

    // Up Next Queue Sheet
    if (showQueueSheet) {
        ModalBottomSheet(onDismissRequest = { showQueueSheet = false }) {
            Column(modifier = Modifier.fillMaxWidth()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 20.dp, vertical = 8.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = state.queueTitle,
                            style = MaterialTheme.typography.titleLarge,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = "${state.queue.size} videos in queue",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    FilledTonalIconToggleButton(
                        checked = state.isShuffled,
                        onCheckedChange = { viewModel.toggleShuffle() }
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Shuffle,
                            contentDescription = "Shuffle queue"
                        )
                    }
                }

                LazyColumn(
                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.height(340.dp)
                ) {
                    itemsIndexed(state.queue, key = { idx, v -> "${v.id}-$idx" }) { index, video ->
                        val isCurrent = index == state.currentIndex
                        Surface(
                            shape = RoundedCornerShape(14.dp),
                            color = if (isCurrent) {
                                MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f)
                            } else {
                                MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f)
                            },
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(14.dp))
                                .clickable {
                                    viewModel.playIndexInQueue(index)
                                    showQueueSheet = false
                                }
                        ) {
                            Row(
                                modifier = Modifier.padding(10.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                AsyncImage(
                                    model = video.thumbnailPath ?: video.uriString,
                                    contentDescription = video.titleWithoutExt,
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier
                                        .width(72.dp)
                                        .height(44.dp)
                                        .clip(RoundedCornerShape(8.dp))
                                        .background(Color.Black)
                                )
                                Spacer(modifier = Modifier.width(12.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = video.titleWithoutExt,
                                        style = MaterialTheme.typography.titleSmall,
                                        fontWeight = if (isCurrent) FontWeight.Bold else FontWeight.Medium,
                                        color = if (isCurrent) {
                                            MaterialTheme.colorScheme.primary
                                        } else {
                                            MaterialTheme.colorScheme.onSurface
                                        },
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        text = "${video.sourceOrigin} • ${formatDuration(video.durationMs)}",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 1
                                    )
                                }
                            }
                        }
                    }
                }
                Spacer(modifier = Modifier.height(16.dp))
            }
        }
    }

    // Sleep Timer Sheet
    if (showSleepSheet) {
        ModalBottomSheet(onDismissRequest = { showSleepSheet = false }) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                val remaining = state.sleepTimerRemainingSec
                Text(
                    text = when {
                        remaining != null -> "Sleep Timer • ${formatDuration(remaining * 1000L)} left"
                        state.sleepAtEndOfVideo -> "Sleep Timer • End of video"
                        else -> "Sleep Timer"
                    },
                    style = MaterialTheme.typography.titleLarge
                )
                listOf(
                    null to "Off",
                    15 to "15 minutes",
                    30 to "30 minutes",
                    60 to "60 minutes"
                ).forEach { (mins, label) ->
                    val isSelected = if (mins == null) {
                        state.sleepTimerRemainingSec == null && !state.sleepAtEndOfVideo
                    } else {
                        state.sleepTimerSelectedMinutes == mins &&
                            state.sleepTimerRemainingSec != null &&
                            !state.sleepAtEndOfVideo
                    }
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .clickable {
                                viewModel.setSleepTimerMinutes(mins)
                                showSleepSheet = false
                            }
                            .padding(vertical = 10.dp, horizontal = 8.dp)
                            .testTag(if (mins == null) "sleep_timer_off" else "sleep_timer_$mins"),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        RadioButton(
                            selected = isSelected,
                            onClick = null
                        )
                        Spacer(modifier = Modifier.width(10.dp))
                        Text(label, style = MaterialTheme.typography.bodyLarge)
                    }
                }
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .clickable {
                            viewModel.setSleepAtEndOfVideo()
                            showSleepSheet = false
                        }
                        .padding(vertical = 10.dp, horizontal = 8.dp)
                        .testTag("sleep_timer_end_of_video"),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    RadioButton(selected = state.sleepAtEndOfVideo, onClick = null)
                    Spacer(modifier = Modifier.width(10.dp))
                    Text("Stop at end of current video", style = MaterialTheme.typography.bodyLarge)
                }
                Spacer(modifier = Modifier.height(20.dp))
            }
        }
    }

    // Audio & Subtitles Sheet
    if (showTracksSheet) {
        ModalBottomSheet(onDismissRequest = { showTracksSheet = false }) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text("Audio & Subtitles", style = MaterialTheme.typography.titleLarge)

                Text("Audio Track", style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary)
                if (state.audioTracks.isEmpty()) {
                    Text(
                        text = "Default audio track",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                } else {
                    state.audioTracks.forEach { track ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    viewModel.selectTrack(track)
                                    showTracksSheet = false
                                }
                                .padding(vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            RadioButton(selected = track.isSelected, onClick = null)
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(track.label, style = MaterialTheme.typography.bodyLarge)
                        }
                    }
                }

                Spacer(modifier = Modifier.height(4.dp))
                Text("Subtitles", style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable {
                            viewModel.disableSubtitles()
                            showTracksSheet = false
                        }
                        .padding(vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    RadioButton(selected = state.subtitlesDisabled, onClick = null)
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("Off", style = MaterialTheme.typography.bodyLarge)
                }
                state.subtitleTracks.forEach { track ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable {
                                viewModel.selectTrack(track)
                                showTracksSheet = false
                            }
                            .padding(vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        RadioButton(selected = track.isSelected && !state.subtitlesDisabled, onClick = null)
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(track.label, style = MaterialTheme.typography.bodyLarge)
                    }
                }
                Spacer(modifier = Modifier.height(20.dp))
            }
        }
    }

    // Bookmarks & Notes Sheet
    if (showBookmarksSheet) {
        PlayerBookmarksSheet(
            bookmarks = state.currentBookmarks,
            currentPositionMs = state.currentPositionMs,
            onDismiss = { showBookmarksSheet = false },
            onAddBookmarkNow = {
                showBookmarksSheet = false
                openAddBookmarkAtCurrentPosition()
            },
            onJumpToBookmark = { bookmark ->
                viewModel.jumpToBookmark(bookmark)
                showBookmarksSheet = false
            },
            onEditBookmark = { bookmark ->
                showBookmarksSheet = false
                openEditBookmark(bookmark)
            },
            onDeleteBookmark = { bookmark ->
                viewModel.deleteBookmark(bookmark.id)
            }
        )
    }

    // Add / Edit Bookmark & Note Dialog
    if (showAddEditBookmarkDialog) {
        AddEditBookmarkDialog(
            isEditing = editingBookmark != null,
            timestampMs = bookmarkTimestampMs,
            durationMs = state.durationMs,
            noteText = bookmarkNoteText,
            onTimestampChange = { bookmarkTimestampMs = it },
            onNoteChange = { bookmarkNoteText = it },
            onDismiss = {
                showAddEditBookmarkDialog = false
                editingBookmark = null
                if (resumePlaybackAfterBookmarkDialog) {
                    viewModel.play()
                }
                resumePlaybackAfterBookmarkDialog = false
            },
            onSave = {
                val target = editingBookmark
                if (target != null) {
                    viewModel.updateBookmark(
                        bookmarkId = target.id,
                        note = bookmarkNoteText,
                        positionMs = bookmarkTimestampMs
                    )
                } else {
                    viewModel.addBookmark(
                        positionMs = bookmarkTimestampMs,
                        note = bookmarkNoteText
                    )
                }
                showAddEditBookmarkDialog = false
                editingBookmark = null
                if (resumePlaybackAfterBookmarkDialog) {
                    viewModel.play()
                }
                resumePlaybackAfterBookmarkDialog = false
            }
        )
    }
}
