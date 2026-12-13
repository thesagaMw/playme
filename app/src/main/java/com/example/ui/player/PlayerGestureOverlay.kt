package com.example.ui.player

import android.graphics.Bitmap
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.BrightnessHigh
import androidx.compose.material.icons.rounded.FastForward
import androidx.compose.material.icons.rounded.FastRewind
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.SlowMotionVideo
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.data.local.VideoBookmarkEntity
import com.example.util.formatSpeed
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.roundToInt

private enum class TapSide { LEFT, RIGHT }
private enum class GestureMode { PENDING, HORIZONTAL_SEEK, VERTICAL_ADJUST, HOLD_SPEED }

@Composable
fun PlayerGestureOverlay(
    isLocked: Boolean,
    isPlaying: Boolean,
    baseSpeed: Float,
    isHoldSpeedActive: Boolean,
    activeSpeed: Float,
    currentPositionMs: Long,
    durationMs: Long,
    isScrubbing: Boolean,
    scrubPositionMs: Long,
    scrubThumbnail: Bitmap?,
    bookmarks: List<VideoBookmarkEntity> = emptyList(),
    skipIntervalSeconds: Int,
    currentBrightness: Float,
    currentVolumeRatio: Float,
    onCenterPlayPauseTap: () -> Unit,
    onToggleControlsTap: () -> Unit,
    onDoubleTapSkip: (deltaMs: Long) -> Unit,
    onGestureSeekStart: (Long) -> Unit,
    onGestureSeekMove: (Long) -> Unit,
    onGestureSeekEnd: (Long) -> Unit,
    onHoldSpeedStart: () -> Unit,
    onHoldSpeedUpdate: (Float) -> Unit,
    onHoldSpeedEnd: () -> Unit,
    onBrightnessChange: (Float) -> Unit,
    onVolumeChange: (Float) -> Unit,
    onReadLiveVolumeRatio: () -> Float = { currentVolumeRatio },
    modifier: Modifier = Modifier
) {
    val coroutineScope = rememberCoroutineScope()
    val haptic = LocalHapticFeedback.current
    val density = LocalDensity.current

    val currentIsLocked by rememberUpdatedState(isLocked)
    val currentBaseSpeed by rememberUpdatedState(baseSpeed)
    val currentPosState by rememberUpdatedState(currentPositionMs)
    val currentDurState by rememberUpdatedState(durationMs)
    val currentSkipSec by rememberUpdatedState(skipIntervalSeconds)
    val currentOnCenterPlayPause by rememberUpdatedState(onCenterPlayPauseTap)
    val currentOnToggleControls by rememberUpdatedState(onToggleControlsTap)
    val currentOnDoubleTapSkip by rememberUpdatedState(onDoubleTapSkip)
    val currentOnSeekStart by rememberUpdatedState(onGestureSeekStart)
    val currentOnSeekMove by rememberUpdatedState(onGestureSeekMove)
    val currentOnSeekEnd by rememberUpdatedState(onGestureSeekEnd)
    val currentOnHoldStart by rememberUpdatedState(onHoldSpeedStart)
    val currentOnHoldUpdate by rememberUpdatedState(onHoldSpeedUpdate)
    val currentOnHoldEnd by rememberUpdatedState(onHoldSpeedEnd)
    val currentBrightnessState by rememberUpdatedState(currentBrightness)
    val currentVolumeState by rememberUpdatedState(currentVolumeRatio)
    val currentOnBrightness by rememberUpdatedState(onBrightnessChange)
    val currentOnVolume by rememberUpdatedState(onVolumeChange)
    val currentReadLiveVolume by rememberUpdatedState(onReadLiveVolumeRatio)

    var skipPulseSide by remember { mutableStateOf<TapSide?>(null) }
    var accumulatedSkipSec by remember { mutableIntStateOf(0) }
    var skipPulseCounter by remember { mutableIntStateOf(0) }

    var showTapFeedback by remember { mutableStateOf(false) }
    var tapFeedbackCounter by remember { mutableIntStateOf(0) }

    var activeAdjustType by remember { mutableStateOf<String?>(null) }
    var activeAdjustValue by remember { mutableFloatStateOf(0.5f) }
    var adjustCounter by remember { mutableIntStateOf(0) }

    var isGestureSeeking by remember { mutableStateOf(false) }

    LaunchedEffect(skipPulseCounter) {
        if (skipPulseCounter > 0) {
            delay(700L)
            skipPulseSide = null
            accumulatedSkipSec = 0
        }
    }

    LaunchedEffect(tapFeedbackCounter) {
        if (tapFeedbackCounter > 0) {
            delay(500L)
            showTapFeedback = false
        }
    }

    LaunchedEffect(adjustCounter) {
        if (adjustCounter > 0) {
            delay(850L)
            activeAdjustType = null
        }
    }

    val primaryColor = MaterialTheme.colorScheme.primary
    val secondaryColor = MaterialTheme.colorScheme.secondary

    Box(
        modifier = modifier
            .fillMaxSize()
            .pointerInput(Unit) {
                val playButtonRadiusPx = with(density) { 56.dp.toPx() }
                val baseSpeedRangePx = with(density) { 150.dp.toPx() }
                var lastTapUpTime = 0L
                var lastTapSide: TapSide? = null
                var singleTapJob: Job? = null

                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    val downPos = down.position
                    val downTimeMs = System.currentTimeMillis()
                    val width = size.width.toFloat().coerceAtLeast(1f)
                    val height = size.height.toFloat().coerceAtLeast(1f)
                    val slop = viewConfiguration.touchSlop

                    var mode = GestureMode.PENDING
                    var verticalSide = TapSide.LEFT
                    var startBrightness = currentBrightnessState
                    var startVolume = currentVolumeState
                    var latestPos = downPos
                    var holdStartAnchorX = downPos.x
                    var lastAppliedSpeed = currentBaseSpeed.coerceIn(0.25f, 4.0f)

                    var seekAnchorX = downPos.x
                    var seekStartPosMs = currentPosState
                    var lastSeekTargetMs = seekStartPosMs
                    var maxDisplacement = 0f

                    // Hold > 500ms at rest activates variable play speed (right = +, left = -)
                    val holdTriggerJob = coroutineScope.launch {
                        delay(500L)
                        if (!currentIsLocked && mode == GestureMode.PENDING) {
                            mode = GestureMode.HOLD_SPEED
                            holdStartAnchorX = latestPos.x
                            lastAppliedSpeed = currentBaseSpeed.coerceIn(0.25f, 4.0f)
                            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                            currentOnHoldStart()
                        }
                    }

                    try {
                        while (true) {
                            val event = awaitPointerEvent()
                            val change = event.changes.firstOrNull { it.id == down.id }
                                ?: event.changes.firstOrNull()
                                ?: break

                            if (!change.pressed) {
                                break
                            }

                            val pos = change.position
                            latestPos = pos
                            val dxFromDown = pos.x - downPos.x
                            val dyFromDown = pos.y - downPos.y
                            val distFromDown = hypot(dxFromDown, dyFromDown)
                            if (distFromDown > maxDisplacement) maxDisplacement = distFromDown

                            when (mode) {
                                GestureMode.HOLD_SPEED -> {
                                    change.consume()
                                    val dx = pos.x - holdStartAnchorX
                                    val rangePx = minOf(baseSpeedRangePx, width * 0.42f).coerceAtLeast(80f)
                                    val base = currentBaseSpeed.coerceIn(0.25f, 4.0f)
                                    val rawSpeed = if (dx >= 0f) {
                                        val frac = (dx / rangePx).coerceIn(0f, 1f)
                                        base + (4.0f - base) * frac
                                    } else {
                                        val frac = (-dx / rangePx).coerceIn(0f, 1f)
                                        base - (base - 0.25f) * frac
                                    }
                                    val stepped = ((rawSpeed * 20f).roundToInt() / 20f).coerceIn(0.25f, 4.0f)
                                    if (abs(stepped - lastAppliedSpeed) >= 0.05f ||
                                        (stepped == 4.0f && lastAppliedSpeed != 4.0f) ||
                                        (stepped == 0.25f && lastAppliedSpeed != 0.25f)
                                    ) {
                                        lastAppliedSpeed = stepped
                                        currentOnHoldUpdate(stepped)
                                    }
                                }

                                GestureMode.HORIZONTAL_SEEK -> {
                                    change.consume()
                                    val safeDur = currentDurState.coerceAtLeast(1L)
                                    val spanMs = maxOf(
                                        safeDur.coerceAtMost(90_000L),
                                        (safeDur * 0.22f).toLong()
                                    ).coerceAtMost(safeDur)
                                    val dragDx = pos.x - seekAnchorX
                                    val deltaMs = ((dragDx / (width * 0.78f)) * spanMs).toLong()
                                    val target = (seekStartPosMs + deltaMs).coerceIn(0L, safeDur)
                                    lastSeekTargetMs = target
                                    currentOnSeekMove(target)
                                }

                                GestureMode.VERTICAL_ADJUST -> {
                                    change.consume()
                                    val deltaFraction = (-dyFromDown / (height * 0.55f))
                                    if (verticalSide == TapSide.LEFT) {
                                        val next = (startBrightness + deltaFraction).coerceIn(0.02f, 1.0f)
                                        activeAdjustType = "BRIGHTNESS"
                                        activeAdjustValue = next
                                        adjustCounter++
                                        currentOnBrightness(next)
                                    } else {
                                        val next = (startVolume + deltaFraction).coerceIn(0f, 1.0f)
                                        activeAdjustType = "VOLUME"
                                        activeAdjustValue = next
                                        adjustCounter++
                                        currentOnVolume(next)
                                    }
                                }

                                GestureMode.PENDING -> {
                                    if (distFromDown > slop) {
                                        holdTriggerJob.cancel()
                                        if (!currentIsLocked) {
                                            if (abs(dyFromDown) > abs(dxFromDown) * 1.25f) {
                                                mode = GestureMode.VERTICAL_ADJUST
                                                verticalSide = if (downPos.x < width * 0.5f) TapSide.LEFT else TapSide.RIGHT
                                                startBrightness = currentBrightnessState
                                                startVolume = currentReadLiveVolume()
                                                change.consume()
                                            } else {
                                                // Held < 300ms (any move before 500ms speed trigger) -> Horizontal Seek with preview
                                                mode = GestureMode.HORIZONTAL_SEEK
                                                isGestureSeeking = true
                                                seekAnchorX = pos.x
                                                seekStartPosMs = currentPosState
                                                lastSeekTargetMs = seekStartPosMs
                                                currentOnSeekStart(seekStartPosMs)
                                                change.consume()
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    } finally {
                        holdTriggerJob.cancel()
                        when (mode) {
                            GestureMode.HOLD_SPEED -> {
                                currentOnHoldEnd()
                            }

                            GestureMode.HORIZONTAL_SEEK -> {
                                isGestureSeeking = false
                                currentOnSeekEnd(lastSeekTargetMs)
                            }

                            GestureMode.VERTICAL_ADJUST -> Unit

                            GestureMode.PENDING -> {
                                if (maxDisplacement <= slop * 1.25f) {
                                    if (currentIsLocked) {
                                        currentOnToggleControls()
                                    } else {
                                        val distFromCenter = hypot(downPos.x - width / 2f, downPos.y - height / 2f)
                                        if (distFromCenter <= playButtonRadiusPx) {
                                            singleTapJob?.cancel()
                                            showTapFeedback = true
                                            tapFeedbackCounter++
                                            currentOnCenterPlayPause()
                                        } else {
                                            val now = System.currentTimeMillis()
                                            val tapSide = if (downPos.x < width * 0.5f) TapSide.LEFT else TapSide.RIGHT
                                            if (now - lastTapUpTime < 260L && lastTapSide == tapSide) {
                                                singleTapJob?.cancel()
                                                lastTapUpTime = now
                                                val deltaSec = if (tapSide == TapSide.LEFT) -currentSkipSec else currentSkipSec
                                                accumulatedSkipSec = if (skipPulseSide == tapSide) {
                                                    accumulatedSkipSec + deltaSec
                                                } else {
                                                    deltaSec
                                                }
                                                skipPulseSide = tapSide
                                                skipPulseCounter++
                                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                                currentOnDoubleTapSkip(deltaSec * 1000L)
                                            } else {
                                                lastTapUpTime = now
                                                lastTapSide = tapSide
                                                singleTapJob?.cancel()
                                                singleTapJob = coroutineScope.launch {
                                                    delay(230L)
                                                    if (!currentIsLocked) {
                                                        currentOnToggleControls()
                                                    }
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
    ) {
        // Corner Speed Badge while Hold-Speed is active (no circles on video)
        AnimatedVisibility(
            visible = isHoldSpeedActive,
            enter = fadeIn() + scaleIn(initialScale = 0.9f),
            exit = fadeOut() + scaleOut(targetScale = 0.92f),
            modifier = Modifier
                .align(Alignment.TopEnd)
                .windowInsetsPadding(WindowInsets.statusBars)
                .padding(top = 16.dp, end = 16.dp)
        ) {
            val isSlowed = activeSpeed < baseSpeed - 0.05f
            val accentTint = if (isSlowed) secondaryColor else primaryColor
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = Color.Black.copy(alpha = 0.82f),
                tonalElevation = 4.dp,
                shadowElevation = 8.dp
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Icon(
                        imageVector = if (isSlowed) Icons.Rounded.SlowMotionVideo else Icons.Rounded.Speed,
                        contentDescription = null,
                        tint = accentTint,
                        modifier = Modifier.size(18.dp)
                    )
                    Text(
                        text = formatSpeed(activeSpeed),
                        style = MaterialTheme.typography.titleMedium.copy(
                            fontFamily = MaterialTheme.typography.labelMedium.fontFamily,
                            fontWeight = FontWeight.Bold
                        ),
                        color = Color.White
                    )
                    Text(
                        text = when {
                            activeSpeed >= 3.95f -> "MAX"
                            activeSpeed <= 0.28f -> "MIN"
                            else -> "← - / + →"
                        },
                        style = MaterialTheme.typography.labelSmall,
                        color = accentTint
                    )
                }
            }
        }

        // Gesture Horizontal Seek Floating Frame Preview (shown when scrubbing from video surface)
        AnimatedVisibility(
            visible = isGestureSeeking && isScrubbing,
            enter = fadeIn() + scaleIn(initialScale = 0.9f),
            exit = fadeOut(),
            modifier = Modifier
                .align(Alignment.TopCenter)
                .windowInsetsPadding(WindowInsets.statusBars)
                .padding(top = 56.dp)
        ) {
            val safeDur = durationMs.coerceAtLeast(1L)
            val nearThresholdMs = maxOf(1200L, safeDur / 60L)
            val nearbyBookmark = if (bookmarks.isNotEmpty()) {
                bookmarks.minByOrNull { abs(it.positionMs - scrubPositionMs) }
                    ?.takeIf { abs(it.positionMs - scrubPositionMs) <= nearThresholdMs }
            } else null
            SeekThumbnailPreviewCard(
                scrubPositionMs = scrubPositionMs,
                currentPositionMs = currentPositionMs,
                scrubThumbnail = scrubThumbnail,
                nearbyBookmarkNote = nearbyBookmark?.note?.ifBlank { "Bookmarked moment" }
            )
        }

        // Double Tap Rewind / Forward Pulse
        AnimatedVisibility(
            visible = skipPulseSide != null,
            enter = fadeIn() + scaleIn(initialScale = 0.85f),
            exit = fadeOut(),
            modifier = Modifier
                .align(if (skipPulseSide == TapSide.LEFT) Alignment.CenterStart else Alignment.CenterEnd)
                .padding(horizontal = 36.dp)
        ) {
            val isRewind = skipPulseSide == TapSide.LEFT
            Surface(
                shape = CircleShape,
                color = Color.Black.copy(alpha = 0.65f),
                modifier = Modifier.size(104.dp)
            ) {
                Column(
                    modifier = Modifier.fillMaxSize(),
                    verticalArrangement = Arrangement.Center,
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Icon(
                        imageVector = if (isRewind) Icons.Rounded.FastRewind else Icons.Rounded.FastForward,
                        contentDescription = null,
                        tint = primaryColor,
                        modifier = Modifier.size(34.dp)
                    )
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(
                        text = if (accumulatedSkipSec >= 0) "+${accumulatedSkipSec}s" else "${accumulatedSkipSec}s",
                        style = MaterialTheme.typography.labelMedium,
                        color = Color.White
                    )
                }
            }
        }

        // Center Play-Radius Tap Feedback
        AnimatedVisibility(
            visible = showTapFeedback && !isHoldSpeedActive && !isGestureSeeking,
            enter = fadeIn() + scaleIn(initialScale = 0.78f),
            exit = fadeOut() + scaleOut(targetScale = 1.1f),
            modifier = Modifier.align(Alignment.Center)
        ) {
            Surface(
                shape = CircleShape,
                color = Color.Black.copy(alpha = 0.62f),
                modifier = Modifier.size(72.dp)
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = if (isPlaying) Icons.Rounded.PlayArrow else Icons.Rounded.Pause,
                        contentDescription = null,
                        tint = Color.White,
                        modifier = Modifier.size(40.dp)
                    )
                }
            }
        }

        // Brightness / Volume Vertical Drag HUD
        AnimatedVisibility(
            visible = activeAdjustType != null,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier
                .align(if (activeAdjustType == "BRIGHTNESS") Alignment.CenterStart else Alignment.CenterEnd)
                .padding(horizontal = 24.dp)
        ) {
            Surface(
                shape = RoundedCornerShape(20.dp),
                color = Color.Black.copy(alpha = 0.7f)
            ) {
                Column(
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 16.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Icon(
                        imageVector = if (activeAdjustType == "BRIGHTNESS") {
                            Icons.Rounded.BrightnessHigh
                        } else {
                            Icons.AutoMirrored.Rounded.VolumeUp
                        },
                        contentDescription = null,
                        tint = primaryColor,
                        modifier = Modifier.size(22.dp)
                    )
                    Box(
                        modifier = Modifier
                            .width(6.dp)
                            .height(110.dp)
                            .background(Color.White.copy(alpha = 0.2f), CircleShape),
                        contentAlignment = Alignment.BottomCenter
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .fillMaxHeight(activeAdjustValue.coerceIn(0.05f, 1f))
                                .background(primaryColor, CircleShape)
                        )
                    }
                    Text(
                        text = "${(activeAdjustValue * 100).roundToInt()}%",
                        style = MaterialTheme.typography.labelSmall,
                        color = Color.White
                    )
                }
            }
        }
    }
}
