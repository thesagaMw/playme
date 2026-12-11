package com.example.ui.player

import android.graphics.Bitmap
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.wrapContentSize
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.zIndex
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Movie
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import com.example.data.local.VideoBookmarkEntity
import com.example.util.formatDuration
import com.example.util.formatSignedDelta
import kotlin.math.abs
import kotlin.math.roundToInt

@Composable
fun SeekThumbnailPreviewCard(
    scrubPositionMs: Long,
    currentPositionMs: Long,
    scrubThumbnail: Bitmap?,
    nearbyBookmarkNote: String? = null,
    modifier: Modifier = Modifier
) {
    val primaryColor = MaterialTheme.colorScheme.primary
    val secondaryColor = MaterialTheme.colorScheme.secondary

    Surface(
        modifier = modifier.width(164.dp),
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.5.dp, primaryColor.copy(alpha = 0.85f)),
        shadowElevation = 14.dp
    ) {
        Column(modifier = Modifier.padding(4.dp)) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(16f / 9f)
                    .background(Color.Black, RoundedCornerShape(10.dp)),
                contentAlignment = Alignment.Center
            ) {
                if (scrubThumbnail != null && !scrubThumbnail.isRecycled) {
                    Image(
                        bitmap = scrubThumbnail.asImageBitmap(),
                        contentDescription = "Seek frame preview",
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize()
                    )
                } else {
                    Icon(
                        imageVector = Icons.Rounded.Movie,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f),
                        modifier = Modifier.size(28.dp)
                    )
                }
            }
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 6.dp, vertical = 4.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = formatDuration(scrubPositionMs),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Text(
                    text = formatSignedDelta(scrubPositionMs - currentPositionMs),
                    style = MaterialTheme.typography.labelSmall,
                    color = secondaryColor
                )
            }
            if (!nearbyBookmarkNote.isNullOrBlank()) {
                Text(
                    text = nearbyBookmarkNote,
                    style = MaterialTheme.typography.labelSmall,
                    color = primaryColor,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(start = 6.dp, end = 6.dp, bottom = 4.dp)
                )
            }
        }
    }
}

@Composable
fun PreviewSeekBar(
    currentPositionMs: Long,
    durationMs: Long,
    isScrubbing: Boolean,
    scrubPositionMs: Long,
    scrubThumbnail: Bitmap?,
    bookmarks: List<VideoBookmarkEntity> = emptyList(),
    onScrubStart: (Long) -> Unit,
    onScrubMove: (Long) -> Unit,
    onScrubEnd: (Long) -> Unit,
    modifier: Modifier = Modifier
) {
    val safeDuration = durationMs.coerceAtLeast(1L)
    val displayPosMs = if (isScrubbing) scrubPositionMs else currentPositionMs
    val progress = (displayPosMs.toFloat() / safeDuration.toFloat()).coerceIn(0f, 1f)

    val currentDuration by rememberUpdatedState(safeDuration)
    val currentOnStart by rememberUpdatedState(onScrubStart)
    val currentOnMove by rememberUpdatedState(onScrubMove)
    val currentOnEnd by rememberUpdatedState(onScrubEnd)

    val density = LocalDensity.current
    val primaryColor = MaterialTheme.colorScheme.primary

    BoxWithConstraints(
        modifier = modifier
            .fillMaxWidth()
            .height(48.dp)
            .zIndex(20f)
            .testTag("player_preview_seekbar")
    ) {
        val trackWidthPx = with(density) { maxWidth.toPx() }.coerceAtLeast(1f)
        val previewCardWidth = 164.dp
        val previewWidthPx = with(density) { previewCardWidth.toPx() }

        val secondaryColor = MaterialTheme.colorScheme.secondary
        val nearThresholdMs = maxOf(1200L, safeDuration / 60L)
        val nearbyBookmark = if (isScrubbing && bookmarks.isNotEmpty()) {
            bookmarks.minByOrNull { abs(it.positionMs - scrubPositionMs) }
                ?.takeIf { abs(it.positionMs - scrubPositionMs) <= nearThresholdMs }
        } else null

        val nearbyBookmarkNoteText = nearbyBookmark?.note?.ifBlank { "Bookmarked moment" }
        val previewOffsetY = if (nearbyBookmarkNoteText != null) (-154).dp else (-136).dp

        // Floating Video Frame Thumbnail Preview Popover (unbounded so seekbar never jumps vertically)
        AnimatedVisibility(
            visible = isScrubbing,
            enter = fadeIn() + scaleIn(initialScale = 0.88f),
            exit = fadeOut() + scaleOut(targetScale = 0.9f),
            modifier = Modifier
                .wrapContentSize(unbounded = true, align = Alignment.TopStart)
                .offset {
                    val centerX = (trackWidthPx * progress)
                    val clampedX = (centerX - previewWidthPx / 2f)
                        .coerceIn(0f, (trackWidthPx - previewWidthPx).coerceAtLeast(0f))
                    IntOffset(clampedX.roundToInt(), with(density) { previewOffsetY.roundToPx() })
                }
        ) {
            SeekThumbnailPreviewCard(
                scrubPositionMs = scrubPositionMs,
                currentPositionMs = currentPositionMs,
                scrubThumbnail = scrubThumbnail,
                nearbyBookmarkNote = nearbyBookmarkNoteText
            )
        }

        // Single unified pointer handler: touch down anywhere starts scrub immediately and drags effortlessly
        Box(
            modifier = Modifier
                .fillMaxSize()
                .pointerInput(Unit) {
                    awaitEachGesture {
                        val down = awaitFirstDown(requireUnconsumed = false)
                        down.consume()
                        val trackW = size.width.toFloat().coerceAtLeast(1f)
                        var lastTarget = (currentDuration * (down.position.x / trackW).coerceIn(0f, 1f)).toLong()
                        currentOnStart(lastTarget)

                        try {
                            while (true) {
                                val event = awaitPointerEvent()
                                val change = event.changes.firstOrNull { it.id == down.id }
                                    ?: event.changes.firstOrNull()
                                    ?: break
                                if (!change.pressed) break
                                change.consume()
                                val frac = (change.position.x / trackW).coerceIn(0f, 1f)
                                lastTarget = (currentDuration * frac).toLong()
                                currentOnMove(lastTarget)
                            }
                        } finally {
                            currentOnEnd(lastTarget)
                        }
                    }
                },
            contentAlignment = Alignment.Center
        ) {
            Canvas(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(24.dp)
            ) {
                val trackHeight = if (isScrubbing) 6.dp.toPx() else 4.dp.toPx()
                val cy = size.height / 2f
                val corner = CornerRadius(trackHeight / 2f, trackHeight / 2f)

                drawRoundRect(
                    color = Color.White.copy(alpha = 0.25f),
                    topLeft = Offset(0f, cy - trackHeight / 2f),
                    size = Size(size.width, trackHeight),
                    cornerRadius = corner
                )

                val activeWidth = size.width * progress
                if (activeWidth > 0f) {
                    drawRoundRect(
                        color = primaryColor,
                        topLeft = Offset(0f, cy - trackHeight / 2f),
                        size = Size(activeWidth, trackHeight),
                        cornerRadius = corner
                    )
                }

                // Time-stamped bookmark markers along the timeline
                if (durationMs > 0L) {
                    val tickW = 3.dp.toPx()
                    val tickH = (trackHeight + 8.dp.toPx())
                    bookmarks.forEach { bm ->
                        val frac = (bm.positionMs.toFloat() / safeDuration.toFloat()).coerceIn(0f, 1f)
                        val bx = (size.width * frac).coerceIn(tickW / 2f, size.width - tickW / 2f)
                        drawRoundRect(
                            color = secondaryColor,
                            topLeft = Offset(bx - tickW / 2f, cy - tickH / 2f),
                            size = Size(tickW, tickH),
                            cornerRadius = CornerRadius(tickW / 2f, tickW / 2f)
                        )
                    }
                }

                val thumbRadius = if (isScrubbing) 10.dp.toPx() else 7.dp.toPx()
                if (isScrubbing) {
                    drawCircle(
                        color = primaryColor.copy(alpha = 0.28f),
                        radius = 18.dp.toPx(),
                        center = Offset(activeWidth, cy)
                    )
                }
                drawCircle(
                    color = Color.White,
                    radius = thumbRadius,
                    center = Offset(activeWidth, cy)
                )
                drawCircle(
                    color = primaryColor,
                    radius = thumbRadius * 0.62f,
                    center = Offset(activeWidth, cy)
                )
            }
        }
    }
}
