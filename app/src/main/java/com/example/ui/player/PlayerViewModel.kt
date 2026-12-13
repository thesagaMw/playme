package com.example.ui.player

import android.app.Application
import android.graphics.Bitmap
import android.net.Uri
import androidx.compose.ui.layout.ContentScale
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.PlaybackParameters
import androidx.media3.common.Player
import androidx.media3.common.TrackSelectionOverride
import androidx.media3.common.Tracks
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.ExoPlayer
import com.example.data.local.VideoBookmarkEntity
import com.example.data.local.VideoEntity
import com.example.data.media.DeviceDeleteOutcome
import com.example.data.media.PendingDeleteApproval
import com.example.data.media.ScrubThumbnailExtractor
import com.example.data.preferences.PlayerPreferences
import com.example.data.preferences.PlayerPreferencesRepository
import com.example.data.repository.VideoLibraryRepository
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

enum class AspectScaleMode(val label: String, val contentScale: ContentScale) {
    FIT("Fit", ContentScale.Fit),
    CROP("Fill", ContentScale.Crop),
    STRETCH("Stretch", ContentScale.FillBounds)
}

enum class RepeatModeOption(val label: String) {
    OFF("Off"),
    ONE("Repeat One"),
    ALL("Repeat All")
}

data class TrackOption(
    val id: String,
    val label: String,
    val trackType: Int,
    val groupIndex: Int,
    val trackIndex: Int,
    val isSelected: Boolean
)

data class PlayerUiState(
    val queue: List<VideoEntity> = emptyList(),
    val currentIndex: Int = 0,
    val queueTitle: String = "Now Playing",
    val isPlaying: Boolean = false,
    val isBuffering: Boolean = false,
    val currentPositionMs: Long = 0L,
    val durationMs: Long = 0L,
    val baseSpeed: Float = 1.0f,
    val holdStartSpeed: Float = 1.75f,
    val isHoldSpeedActive: Boolean = false,
    val activeSpeed: Float = 1.0f,
    val skipIntervalSeconds: Int = 10,
    val isControlsVisible: Boolean = true,
    val isLocked: Boolean = false,
    val aspectMode: AspectScaleMode = AspectScaleMode.FIT,
    val repeatMode: RepeatModeOption = RepeatModeOption.OFF,
    val isShuffled: Boolean = false,
    val isScrubbing: Boolean = false,
    val scrubPositionMs: Long = 0L,
    val scrubThumbnail: Bitmap? = null,
    val sleepTimerRemainingSec: Int? = null,
    val sleepTimerSelectedMinutes: Int? = null,
    val sleepAtEndOfVideo: Boolean = false,
    val audioTracks: List<TrackOption> = emptyList(),
    val subtitleTracks: List<TrackOption> = emptyList(),
    val subtitlesDisabled: Boolean = true,
    val currentBookmarks: List<VideoBookmarkEntity> = emptyList(),
    val deleteAfterPlay: Boolean = false,
    val pendingDeleteApproval: PendingDeleteApproval? = null,
    val statusBannerMessage: String? = null,
    val exitAfterDeleteMessage: String? = null,
    val isMissingFileError: Boolean = false,
    val errorMessage: String? = null
) {
    val currentVideo: VideoEntity? get() = queue.getOrNull(currentIndex)
}

class PlayerViewModel(
    application: Application,
    private val repository: VideoLibraryRepository,
    private val preferencesRepository: PlayerPreferencesRepository,
    private val scrubThumbnailExtractor: ScrubThumbnailExtractor
) : AndroidViewModel(application) {

    private val _uiState = MutableStateFlow(PlayerUiState())
    val uiState: StateFlow<PlayerUiState> = _uiState.asStateFlow()
    private val activeBookmarkVideoId = MutableStateFlow<Long?>(null)

    private var prefs = PlayerPreferences()
    private var positionTickerJob: Job? = null
    private var scrubWorkerJob: Job? = null
    private var sleepTimerJob: Job? = null
    private var wasPlayingBeforeHold = true
    private var originalQueue: List<VideoEntity> = emptyList()
    private var errorRetryCount = 0
    private var fallbackThumbnailBitmap: Bitmap? = null
    private var sessionDeleteAfterPlayOverride: Boolean? = null
    private var pendingDeleteTargetVideo: VideoEntity? = null
    private var pendingDeleteIsEndOfPlayback: Boolean = false
    private var wasPlayingBeforeDeletePrompt: Boolean = false
    private val pendingAfterPlayDeletes = ArrayDeque<Pair<VideoEntity, Boolean>>()
    private var isAfterPlayDeleteInFlight: Boolean = false
    var activeSessionToken: Long = 0L
        private set
    @Volatile
    private var latestScrubPositionMs: Long = 0L

    @OptIn(UnstableApi::class)
    private fun buildExoPlayer(application: Application): ExoPlayer {
        val renderersFactory = DefaultRenderersFactory(application)
            .setEnableDecoderFallback(true)
        val loadControl = DefaultLoadControl.Builder()
            .setBufferDurationsMs(
                /* minBufferMs = */ 1500,
                /* maxBufferMs = */ 4000,
                /* bufferForPlaybackMs = */ 250,
                /* bufferForPlaybackAfterRebufferMs = */ 500
            )
            .setTargetBufferBytes(6 * 1024 * 1024)
            .setPrioritizeTimeOverSizeThresholds(false)
            .build()
        return ExoPlayer.Builder(application, renderersFactory)
            .setLoadControl(loadControl)
            .build()
    }

    val exoPlayer: ExoPlayer = buildExoPlayer(application).apply {
        addListener(object : Player.Listener {
            override fun onIsPlayingChanged(isPlaying: Boolean) {
                _uiState.update { it.copy(isPlaying = isPlaying) }
                if (!isPlaying) {
                    saveCurrentProgress()
                }
            }

            override fun onPlaybackStateChanged(playbackState: Int) {
                _uiState.update {
                    it.copy(
                        isBuffering = playbackState == Player.STATE_BUFFERING,
                        durationMs = duration.coerceAtLeast(it.currentVideo?.durationMs ?: 0L),
                        errorMessage = if (playbackState == Player.STATE_READY) null else it.errorMessage
                    )
                }
                if (playbackState == Player.STATE_READY) {
                    errorRetryCount = 0
                    val current = _uiState.value.currentVideo
                    val liveDur = duration.takeIf { it > 0L } ?: 0L
                    val vWidth = videoSize.width
                    val vHeight = videoSize.height
                    if (current != null &&
                        ((current.durationMs <= 0L && liveDur > 0L) || (current.width <= 0 && vWidth > 0))
                    ) {
                        val resolvedDur = if (current.durationMs <= 0L) liveDur else current.durationMs
                        val resolvedW = if (current.width <= 0) vWidth else current.width
                        val resolvedH = if (current.height <= 0) vHeight else current.height
                        _uiState.update { st ->
                            st.copy(
                                durationMs = resolvedDur.coerceAtLeast(st.durationMs),
                                queue = st.queue.map { v ->
                                    if (v.id == current.id) {
                                        v.copy(durationMs = resolvedDur, width = resolvedW, height = resolvedH)
                                    } else v
                                }
                            )
                        }
                        viewModelScope.launch {
                            repository.updateDiscoveredMetadata(current.id, resolvedDur, resolvedW, resolvedH)
                        }
                    }
                }
                if (playbackState == Player.STATE_ENDED) {
                    handlePlaybackEnded()
                }
            }

            override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
                errorRetryCount = 0
                fallbackThumbnailBitmap = null
                val prevState = _uiState.value
                val finishedVideo = if (
                    reason == Player.MEDIA_ITEM_TRANSITION_REASON_AUTO &&
                    prevState.deleteAfterPlay &&
                    prevState.repeatMode != RepeatModeOption.ONE
                ) {
                    prevState.queue.getOrNull(prevState.currentIndex)
                } else null

                val transitionedId = mediaItem?.mediaId?.toLongOrNull()
                val idx = if (transitionedId != null) {
                    prevState.queue.indexOfFirst { it.id == transitionedId }.takeIf { it >= 0 }
                        ?: currentMediaItemIndex
                } else {
                    currentMediaItemIndex
                }

                _uiState.update { state ->
                    if (idx in state.queue.indices) {
                        val nextVideo = state.queue[idx]
                        activeBookmarkVideoId.value = nextVideo.id
                        state.copy(
                            currentIndex = idx,
                            currentPositionMs = 0L,
                            durationMs = nextVideo.durationMs,
                            isMissingFileError = false,
                            errorMessage = null
                        )
                    } else state
                }

                val shouldPauseAutoAdvance =
                    reason == Player.MEDIA_ITEM_TRANSITION_REASON_AUTO &&
                        !prefs.autoPlayNext &&
                        prevState.repeatMode == RepeatModeOption.OFF

                if (finishedVideo != null && transitionedId != finishedVideo.id) {
                    if (prevState.sleepAtEndOfVideo) {
                        pause()
                        _uiState.update {
                            it.copy(
                                sleepAtEndOfVideo = false,
                                statusBannerMessage = "Sleep timer ended — playback paused"
                            )
                        }
                    } else if (shouldPauseAutoAdvance) {
                        pause()
                    }
                    triggerDeleteAfterPlay(finishedVideo, isEndOfPlayback = false)
                    return
                }

                if (prevState.sleepAtEndOfVideo && reason == Player.MEDIA_ITEM_TRANSITION_REASON_AUTO) {
                    pause()
                    _uiState.update {
                        it.copy(
                            sleepAtEndOfVideo = false,
                            statusBannerMessage = "Sleep timer ended — playback paused"
                        )
                    }
                } else if (shouldPauseAutoAdvance) {
                    pause()
                }
            }

            override fun onTracksChanged(tracks: Tracks) {
                updateTrackOptions(tracks)
            }

            override fun onPlayerError(error: PlaybackException) {
                val current = _uiState.value.currentVideo
                if (current == null) {
                    _uiState.update {
                        it.copy(
                            isMissingFileError = false,
                            errorMessage = "${error.localizedMessage ?: "Unable to play this video"} (${error.errorCodeName})",
                            isPlaying = false,
                            isBuffering = false
                        )
                    }
                    return
                }
                val sessionAtError = activeSessionToken
                viewModelScope.launch {
                    val readable = repository.isVideoReadable(current.uriString)
                    if (sessionAtError != activeSessionToken) return@launch
                    if (!readable) {
                        _uiState.update {
                            it.copy(
                                isMissingFileError = true,
                                errorMessage = "\"${current.titleWithoutExt}\" was deleted or moved from your device.",
                                isPlaying = false,
                                isBuffering = false
                            )
                        }
                        return@launch
                    }
                    if (errorRetryCount < 1) {
                        errorRetryCount++
                        delay(350L)
                        if (sessionAtError == activeSessionToken && exoPlayer.mediaItemCount > 0) {
                            runCatching {
                                exoPlayer.prepare()
                                exoPlayer.playWhenReady = true
                            }
                        }
                    } else {
                        _uiState.update {
                            it.copy(
                                isMissingFileError = false,
                                errorMessage = "${error.localizedMessage ?: "Unable to play this video"} (${error.errorCodeName})",
                                isPlaying = false,
                                isBuffering = false
                            )
                        }
                    }
                }
            }

            override fun onPlaybackParametersChanged(playbackParameters: PlaybackParameters) {
                _uiState.update { state ->
                    state.copy(activeSpeed = playbackParameters.speed)
                }
            }
        })
    }

    @kotlin.OptIn(ExperimentalCoroutinesApi::class)
    private fun observeBookmarks() {
        viewModelScope.launch {
            activeBookmarkVideoId
                .flatMapLatest { videoId ->
                    if (videoId == null) flowOf(emptyList())
                    else repository.observeBookmarksForVideo(videoId)
                }
                .collect { bookmarks ->
                    _uiState.update { it.copy(currentBookmarks = bookmarks) }
                }
        }
    }

    init {
        viewModelScope.launch {
            preferencesRepository.preferences.collect { loadedPrefs ->
                prefs = loadedPrefs
                _uiState.update { state ->
                    val newBase = if (state.queue.isEmpty()) loadedPrefs.defaultBaseSpeed else state.baseSpeed
                    state.copy(
                        baseSpeed = newBase,
                        activeSpeed = if (state.isHoldSpeedActive) state.activeSpeed else newBase,
                        holdStartSpeed = loadedPrefs.holdStartSpeed,
                        skipIntervalSeconds = loadedPrefs.skipIntervalSeconds,
                        deleteAfterPlay = sessionDeleteAfterPlayOverride ?: loadedPrefs.deleteAfterPlay
                    )
                }
                if (!_uiState.value.isHoldSpeedActive) {
                    exoPlayer.setPlaybackSpeed(_uiState.value.baseSpeed)
                }
            }
        }
        observeBookmarks()
    }

    fun startPlayback(
        videos: List<VideoEntity>,
        startIndex: Int,
        queueTitle: String
    ) {
        if (videos.isEmpty()) return
        activeSessionToken++
        val safeIndex = startIndex.coerceIn(0, videos.lastIndex)
        originalQueue = videos

        scrubWorkerJob?.cancel()
        sleepTimerJob?.cancel()
        sleepTimerJob = null
        errorRetryCount = 0
        fallbackThumbnailBitmap = null
        sessionDeleteAfterPlayOverride = null
        pendingDeleteTargetVideo = null
        pendingDeleteIsEndOfPlayback = false
        wasPlayingBeforeDeletePrompt = false
        pendingAfterPlayDeletes.clear()
        isAfterPlayDeleteInFlight = false

        val baseSpeed = prefs.defaultBaseSpeed
        val targetVideo = videos[safeIndex]
        val startPos = if (prefs.rememberPosition &&
            targetVideo.lastPositionMs > 1500L &&
            targetVideo.durationMs > 0L &&
            targetVideo.lastPositionMs < targetVideo.durationMs - 3000L
        ) {
            targetVideo.lastPositionMs
        } else {
            0L
        }

        val mediaItems = videos.map { video ->
            MediaItem.Builder()
                .setMediaId(video.id.toString())
                .setUri(Uri.parse(video.uriString))
                .build()
        }

        exoPlayer.stop()
        exoPlayer.repeatMode = Player.REPEAT_MODE_OFF
        exoPlayer.setMediaItems(mediaItems, safeIndex, startPos)
        exoPlayer.setPlaybackSpeed(baseSpeed)
        exoPlayer.prepare()
        exoPlayer.playWhenReady = true
        startPositionTicker()

        wasPlayingBeforeHold = true

        activeBookmarkVideoId.value = targetVideo.id

        _uiState.update {
            it.copy(
                queue = videos,
                currentIndex = safeIndex,
                queueTitle = queueTitle,
                currentPositionMs = startPos,
                durationMs = targetVideo.durationMs,
                baseSpeed = baseSpeed,
                activeSpeed = baseSpeed,
                isHoldSpeedActive = false,
                holdStartSpeed = prefs.holdStartSpeed,
                skipIntervalSeconds = prefs.skipIntervalSeconds,
                deleteAfterPlay = prefs.deleteAfterPlay,
                pendingDeleteApproval = null,
                statusBannerMessage = null,
                exitAfterDeleteMessage = null,
                isControlsVisible = true,
                isLocked = false,
                isShuffled = false,
                repeatMode = RepeatModeOption.OFF,
                scrubThumbnail = null,
                sleepTimerRemainingSec = null,
                sleepTimerSelectedMinutes = null,
                sleepAtEndOfVideo = false,
                isMissingFileError = false,
                errorMessage = null
            )
        }
    }

    fun getLivePositionMs(): Long = exoPlayer.currentPosition.coerceAtLeast(0L)

    fun addBookmark(positionMs: Long, note: String) {
        val video = _uiState.value.currentVideo ?: return
        viewModelScope.launch {
            repository.addBookmark(
                videoId = video.id,
                positionMs = positionMs.coerceAtLeast(0L),
                note = note
            )
        }
    }

    fun updateBookmark(bookmarkId: Long, note: String, positionMs: Long) {
        viewModelScope.launch {
            repository.updateBookmark(
                bookmarkId = bookmarkId,
                note = note,
                positionMs = positionMs.coerceAtLeast(0L)
            )
        }
    }

    fun deleteBookmark(bookmarkId: Long) {
        viewModelScope.launch {
            repository.deleteBookmark(bookmarkId)
        }
    }

    fun jumpToBookmark(bookmark: VideoBookmarkEntity) {
        val dur = exoPlayer.duration.takeIf { it > 0L } ?: _uiState.value.durationMs
        val target = if (dur > 0L) bookmark.positionMs.coerceIn(0L, dur) else bookmark.positionMs.coerceAtLeast(0L)
        exoPlayer.seekTo(target)
        if (!exoPlayer.isPlaying) {
            exoPlayer.play()
        }
        _uiState.update { it.copy(currentPositionMs = target) }
    }

    fun retryCurrentVideo() {
        val state = _uiState.value
        val current = state.currentVideo ?: return
        errorRetryCount = 0
        _uiState.update { it.copy(isMissingFileError = false, errorMessage = null, isBuffering = true) }
        val pos = state.currentPositionMs.coerceAtLeast(0L)
        runCatching {
            exoPlayer.stop()
            val mediaItems = state.queue.map { video ->
                MediaItem.Builder()
                    .setMediaId(video.id.toString())
                    .setUri(Uri.parse(video.uriString))
                    .build()
            }
            exoPlayer.setMediaItems(mediaItems, state.currentIndex.coerceIn(0, mediaItems.lastIndex), pos)
            exoPlayer.prepare()
            exoPlayer.playWhenReady = true
            startPositionTicker()
        }.onFailure { err ->
            _uiState.update {
                it.copy(
                    errorMessage = err.localizedMessage ?: "Unable to play this video.",
                    isBuffering = false,
                    isPlaying = false
                )
            }
        }
    }

    fun removeMissingCurrentVideo(onQueueEmpty: () -> Unit) {
        val state = _uiState.value
        val missing = state.currentVideo ?: run {
            onQueueEmpty()
            return
        }
        viewModelScope.launch {
            repository.deleteVideos(listOf(missing.id))
        }
        originalQueue = originalQueue.filter { it.id != missing.id }
        val remaining = state.queue.filter { it.id != missing.id }
        if (remaining.isEmpty()) {
            stopAndClearMedia()
            _uiState.update {
                it.copy(
                    queue = emptyList(),
                    currentIndex = 0,
                    isMissingFileError = false,
                    errorMessage = null
                )
            }
            onQueueEmpty()
            return
        }
        val nextIndex = state.currentIndex.coerceIn(0, remaining.lastIndex)
        startPlayback(remaining, nextIndex, state.queueTitle)
    }

    fun stopAndClearMediaIfSession(sessionToken: Long) {
        if (sessionToken != activeSessionToken) return
        stopAndClearMedia()
    }

    fun stopAndClearMedia() {
        resetHoldSpeedIfActive()
        saveCurrentProgress()
        positionTickerJob?.cancel()
        positionTickerJob = null
        scrubWorkerJob?.cancel()
        sleepTimerJob?.cancel()
        sleepTimerJob = null
        pendingDeleteTargetVideo = null
        pendingDeleteIsEndOfPlayback = false
        wasPlayingBeforeDeletePrompt = false
        pendingAfterPlayDeletes.clear()
        isAfterPlayDeleteInFlight = false
        exoPlayer.pause()
        exoPlayer.stop()
        exoPlayer.clearMediaItems()
        _uiState.update {
            it.copy(
                isPlaying = false,
                isBuffering = false,
                pendingDeleteApproval = null,
                sleepTimerRemainingSec = null,
                sleepTimerSelectedMinutes = null,
                sleepAtEndOfVideo = false
            )
        }
    }

    fun toggleDeleteAfterPlay() {
        val next = !_uiState.value.deleteAfterPlay
        sessionDeleteAfterPlayOverride = next
        _uiState.update {
            it.copy(
                deleteAfterPlay = next,
                statusBannerMessage = if (next) "Delete after play: On" else "Delete after play: Off"
            )
        }
    }

    fun clearStatusBannerMessage() {
        _uiState.update { it.copy(statusBannerMessage = null) }
    }

    fun consumeExitAfterDeleteMessage() {
        _uiState.update { it.copy(exitAfterDeleteMessage = null) }
    }

    fun onSystemDeleteResult(granted: Boolean) {
        val approval = _uiState.value.pendingDeleteApproval ?: return
        val targetVideo = pendingDeleteTargetVideo ?: approval.videosToDelete.firstOrNull()
        val isEndOfPlayback = pendingDeleteIsEndOfPlayback
        _uiState.update { it.copy(pendingDeleteApproval = null) }

        if (!granted) {
            pendingDeleteTargetVideo = null
            isAfterPlayDeleteInFlight = false
            val resume = wasPlayingBeforeDeletePrompt && pendingAfterPlayDeletes.isEmpty()
            wasPlayingBeforeDeletePrompt = false
            _uiState.update {
                it.copy(
                    statusBannerMessage = targetVideo?.let { v -> "Kept \"${v.titleWithoutExt}\"" }
                        ?: "Deletion cancelled"
                )
            }
            if (pendingAfterPlayDeletes.isNotEmpty()) {
                val next = pendingAfterPlayDeletes.removeFirst()
                triggerDeleteAfterPlay(next.first, next.second)
            } else if (resume && !isEndOfPlayback && _uiState.value.queue.isNotEmpty()) {
                exoPlayer.play()
            }
            return
        }

        val sessionAtStart = activeSessionToken
        viewModelScope.launch {
            when (val outcome = repository.completeApprovedDeviceDelete(approval)) {
                is DeviceDeleteOutcome.Completed -> {
                    if (sessionAtStart != activeSessionToken) return@launch
                    pendingDeleteTargetVideo = null
                    isAfterPlayDeleteInFlight = false
                    if (targetVideo != null) {
                        finishAfterPlayDeleteOutcome(
                            video = targetVideo,
                            deleted = targetVideo.id in outcome.deletedIds,
                            blocked = outcome.blockedNames.isNotEmpty(),
                            isEndOfPlayback = isEndOfPlayback
                        )
                    }
                    if (pendingAfterPlayDeletes.isNotEmpty()) {
                        val next = pendingAfterPlayDeletes.removeFirst()
                        triggerDeleteAfterPlay(next.first, next.second)
                    } else if (wasPlayingBeforeDeletePrompt && !isEndOfPlayback && _uiState.value.queue.isNotEmpty()) {
                        wasPlayingBeforeDeletePrompt = false
                        exoPlayer.play()
                    }
                }

                is DeviceDeleteOutcome.NeedsApproval -> {
                    if (sessionAtStart != activeSessionToken) return@launch
                    _uiState.update { it.copy(pendingDeleteApproval = outcome.approval) }
                }
            }
        }
    }

    fun togglePlayPause() {
        if (_uiState.value.isHoldSpeedActive) {
            onHoldSpeedEnd()
        }
        if (exoPlayer.isPlaying) {
            exoPlayer.pause()
        } else {
            if (exoPlayer.playbackState == Player.STATE_ENDED) {
                exoPlayer.seekTo(0L)
            }
            exoPlayer.play()
        }
    }

    fun play() {
        if (_uiState.value.isHoldSpeedActive) {
            onHoldSpeedEnd()
        }
        if (exoPlayer.playbackState == Player.STATE_ENDED) {
            exoPlayer.seekTo(0L)
        }
        exoPlayer.play()
    }

    fun pause() {
        resetHoldSpeedIfActive()
        wasPlayingBeforeDeletePrompt = false
        exoPlayer.pause()
    }

    fun setControlsVisible(visible: Boolean) {
        _uiState.update { it.copy(isControlsVisible = visible) }
    }

    fun toggleLock() {
        val nextLocked = !_uiState.value.isLocked
        if (nextLocked) {
            resetHoldSpeedIfActive()
        }
        _uiState.update { it.copy(isLocked = nextLocked, isControlsVisible = true) }
    }

    fun seekBy(deltaMs: Long) {
        val duration = exoPlayer.duration.takeIf { it > 0L } ?: _uiState.value.durationMs
        val target = (exoPlayer.currentPosition + deltaMs).coerceIn(0L, duration.coerceAtLeast(0L))
        exoPlayer.seekTo(target)
        _uiState.update { it.copy(currentPositionMs = target) }
    }

    fun onScrubStart(positionMs: Long) {
        val video = _uiState.value.currentVideo
        val cached = video?.uriString?.let { scrubThumbnailExtractor.getCachedOrNearestFrame(it, positionMs) }
        latestScrubPositionMs = positionMs
        _uiState.update {
            it.copy(
                isScrubbing = true,
                scrubPositionMs = positionMs,
                scrubThumbnail = cached ?: fallbackThumbnailBitmap ?: it.scrubThumbnail
            )
        }
        ensureScrubWorkerRunning()
    }

    fun onScrubMove(positionMs: Long) {
        val uri = _uiState.value.currentVideo?.uriString
        val cached = uri?.let { scrubThumbnailExtractor.getCachedOrNearestFrame(it, positionMs) }
        latestScrubPositionMs = positionMs
        _uiState.update {
            it.copy(
                scrubPositionMs = positionMs,
                scrubThumbnail = cached ?: it.scrubThumbnail ?: fallbackThumbnailBitmap
            )
        }
        ensureScrubWorkerRunning()
    }

    fun onScrubEnd(commitPositionMs: Long) {
        scrubWorkerJob?.cancel()
        scrubWorkerJob = null
        exoPlayer.seekTo(commitPositionMs.coerceAtLeast(0L))
        _uiState.update {
            it.copy(
                isScrubbing = false,
                currentPositionMs = commitPositionMs.coerceAtLeast(0L),
                scrubThumbnail = null
            )
        }
    }

    private fun ensureScrubWorkerRunning() {
        if (scrubWorkerJob?.isActive == true) return
        scrubWorkerJob = viewModelScope.launch {
            while (isActive && _uiState.value.isScrubbing) {
                val video = _uiState.value.currentVideo ?: break
                val targetPos = latestScrubPositionMs
                if (fallbackThumbnailBitmap == null) {
                    fallbackThumbnailBitmap = scrubThumbnailExtractor.loadFallbackThumbnail(
                        video.uriString,
                        video.thumbnailPath
                    )
                }
                val bitmap = scrubThumbnailExtractor.getFrameAt(
                    uriString = video.uriString,
                    positionMs = targetPos,
                    fallbackThumbnailPath = video.thumbnailPath
                )
                if (bitmap != null && isActive && _uiState.value.isScrubbing) {
                    _uiState.update { it.copy(scrubThumbnail = bitmap) }
                }
                delay(70L)
                if (latestScrubPositionMs == targetPos) {
                    break
                }
            }
        }
    }

    fun onHoldSpeedStart() {
        val state = _uiState.value
        if (state.isLocked || state.isHoldSpeedActive) return
        wasPlayingBeforeHold = exoPlayer.isPlaying
        val startSpeed = state.baseSpeed.coerceIn(0.25f, 4.0f)
        if (!exoPlayer.isPlaying) {
            if (exoPlayer.playbackState == Player.STATE_ENDED) {
                exoPlayer.seekTo(0L)
            }
            exoPlayer.play()
        }
        exoPlayer.setPlaybackSpeed(startSpeed)
        _uiState.update {
            it.copy(
                isHoldSpeedActive = true,
                activeSpeed = startSpeed
            )
        }
    }

    fun onHoldSpeedUpdate(speed: Float) {
        val state = _uiState.value
        if (!state.isHoldSpeedActive) return
        val clamped = speed.coerceIn(0.25f, 4.0f)
        exoPlayer.setPlaybackSpeed(clamped)
        _uiState.update { it.copy(activeSpeed = clamped) }
    }

    fun onHoldSpeedEnd() {
        val normal = _uiState.value.baseSpeed
        exoPlayer.setPlaybackSpeed(normal)
        if (!wasPlayingBeforeHold) {
            exoPlayer.pause()
        }
        _uiState.update {
            it.copy(
                isHoldSpeedActive = false,
                activeSpeed = normal
            )
        }
    }

    fun resetHoldSpeedIfActive() {
        if (_uiState.value.isHoldSpeedActive) {
            onHoldSpeedEnd()
        }
    }

    fun setBaseSpeed(speed: Float) {
        val clamped = speed.coerceIn(0.25f, 4.0f)
        exoPlayer.setPlaybackSpeed(clamped)
        _uiState.update {
            it.copy(
                baseSpeed = clamped,
                activeSpeed = if (it.isHoldSpeedActive) it.activeSpeed else clamped
            )
        }
    }

    fun cycleAspectMode() {
        val modes = AspectScaleMode.entries
        val next = modes[(_uiState.value.aspectMode.ordinal + 1) % modes.size]
        _uiState.update { it.copy(aspectMode = next) }
    }

    fun cycleRepeatMode() {
        val modes = RepeatModeOption.entries
        val next = modes[(_uiState.value.repeatMode.ordinal + 1) % modes.size]
        exoPlayer.repeatMode = when (next) {
            RepeatModeOption.OFF -> Player.REPEAT_MODE_OFF
            RepeatModeOption.ONE -> Player.REPEAT_MODE_ONE
            RepeatModeOption.ALL -> Player.REPEAT_MODE_ALL
        }
        _uiState.update { it.copy(repeatMode = next) }
    }

    fun toggleShuffle() {
        val state = _uiState.value
        val current = state.currentVideo ?: return
        val nextShuffle = !state.isShuffled
        val newQueue = if (nextShuffle) {
            val others = originalQueue.filter { it.id != current.id }.shuffled()
            listOf(current) + others
        } else {
            originalQueue
        }
        val newIndex = newQueue.indexOfFirst { it.id == current.id }.coerceAtLeast(0)
        val curExoIdx = exoPlayer.currentMediaItemIndex
        val currentMatchedInExo = curExoIdx in 0 until exoPlayer.mediaItemCount &&
            exoPlayer.getMediaItemAt(curExoIdx).mediaId == current.id.toString()

        if (currentMatchedInExo) {
            if (curExoIdx + 1 < exoPlayer.mediaItemCount) {
                exoPlayer.removeMediaItems(curExoIdx + 1, exoPlayer.mediaItemCount)
            }
            if (curExoIdx > 0) {
                exoPlayer.removeMediaItems(0, curExoIdx)
            }
            val beforeItems = newQueue.subList(0, newIndex).map {
                MediaItem.Builder().setMediaId(it.id.toString()).setUri(Uri.parse(it.uriString)).build()
            }
            val afterItems = newQueue.subList(newIndex + 1, newQueue.size).map {
                MediaItem.Builder().setMediaId(it.id.toString()).setUri(Uri.parse(it.uriString)).build()
            }
            if (beforeItems.isNotEmpty()) {
                exoPlayer.addMediaItems(0, beforeItems)
            }
            if (afterItems.isNotEmpty()) {
                exoPlayer.addMediaItems(newIndex + 1, afterItems)
            }
        } else {
            val pos = exoPlayer.currentPosition
            val playing = exoPlayer.isPlaying
            exoPlayer.setMediaItems(
                newQueue.map {
                    MediaItem.Builder().setMediaId(it.id.toString()).setUri(Uri.parse(it.uriString)).build()
                },
                newIndex,
                pos
            )
            exoPlayer.prepare()
            exoPlayer.playWhenReady = playing
        }
        _uiState.update {
            it.copy(
                queue = newQueue,
                currentIndex = newIndex,
                isShuffled = nextShuffle
            )
        }
    }

    fun playIndexInQueue(index: Int) {
        val state = _uiState.value
        if (index !in state.queue.indices) return
        saveCurrentProgress()
        val selectedVideo = state.queue[index]
        activeBookmarkVideoId.value = selectedVideo.id
        errorRetryCount = 0
        runCatching {
            if (index < exoPlayer.mediaItemCount) {
                exoPlayer.seekTo(index, 0L)
                exoPlayer.prepare()
                exoPlayer.play()
            } else {
                startPlayback(state.queue, index, state.queueTitle)
                return
            }
        }
        _uiState.update {
            it.copy(
                currentIndex = index,
                currentPositionMs = 0L,
                durationMs = selectedVideo.durationMs,
                isMissingFileError = false,
                errorMessage = null
            )
        }
    }

    fun skipNext() {
        val state = _uiState.value
        if (exoPlayer.hasNextMediaItem()) {
            saveCurrentProgress()
            exoPlayer.seekToNextMediaItem()
            exoPlayer.prepare()
            exoPlayer.play()
        } else if (state.currentIndex + 1 < state.queue.size) {
            playIndexInQueue(state.currentIndex + 1)
        }
    }

    fun skipPrevious() {
        val state = _uiState.value
        if (exoPlayer.currentPosition > 3500L) {
            exoPlayer.seekTo(0L)
        } else if (exoPlayer.hasPreviousMediaItem()) {
            saveCurrentProgress()
            exoPlayer.seekToPreviousMediaItem()
            exoPlayer.prepare()
            exoPlayer.play()
        } else if (state.currentIndex > 0) {
            playIndexInQueue(state.currentIndex - 1)
        } else {
            exoPlayer.seekTo(0L)
        }
    }

    fun setSleepTimerMinutes(minutes: Int?) {
        sleepTimerJob?.cancel()
        sleepTimerJob = null
        if (minutes == null) {
            _uiState.update {
                it.copy(
                    sleepTimerRemainingSec = null,
                    sleepTimerSelectedMinutes = null,
                    sleepAtEndOfVideo = false,
                    statusBannerMessage = "Sleep timer: Off"
                )
            }
            return
        }
        val totalSeconds = minutes * 60
        _uiState.update {
            it.copy(
                sleepTimerRemainingSec = totalSeconds,
                sleepTimerSelectedMinutes = minutes,
                sleepAtEndOfVideo = false,
                statusBannerMessage = "Sleep timer: ${minutes}m"
            )
        }
        sleepTimerJob = viewModelScope.launch {
            var remaining = totalSeconds
            while (remaining > 0 && isActive) {
                delay(1000L)
                remaining--
                _uiState.update { it.copy(sleepTimerRemainingSec = remaining) }
            }
            if (isActive && remaining == 0) {
                resetHoldSpeedIfActive()
                wasPlayingBeforeDeletePrompt = false
                exoPlayer.pause()
                _uiState.update {
                    it.copy(
                        sleepTimerRemainingSec = null,
                        sleepTimerSelectedMinutes = null,
                        isPlaying = false,
                        statusBannerMessage = "Sleep timer ended — playback paused"
                    )
                }
            }
        }
    }

    fun setSleepAtEndOfVideo() {
        sleepTimerJob?.cancel()
        sleepTimerJob = null
        _uiState.update {
            it.copy(
                sleepTimerRemainingSec = null,
                sleepTimerSelectedMinutes = null,
                sleepAtEndOfVideo = true,
                statusBannerMessage = "Will stop after current video"
            )
        }
    }

    fun selectTrack(option: TrackOption) {
        val tracks = exoPlayer.currentTracks
        val group = tracks.groups.getOrNull(option.groupIndex) ?: return
        val paramsBuilder = exoPlayer.trackSelectionParameters.buildUpon()
        if (option.trackType == C.TRACK_TYPE_TEXT) {
            paramsBuilder.setTrackTypeDisabled(C.TRACK_TYPE_TEXT, false)
        }
        paramsBuilder.setOverrideForType(
            TrackSelectionOverride(group.mediaTrackGroup, option.trackIndex)
        )
        exoPlayer.trackSelectionParameters = paramsBuilder.build()
    }

    fun disableSubtitles() {
        val params = exoPlayer.trackSelectionParameters.buildUpon()
            .setTrackTypeDisabled(C.TRACK_TYPE_TEXT, true)
            .build()
        exoPlayer.trackSelectionParameters = params
        _uiState.update { it.copy(subtitlesDisabled = true) }
    }

    private fun updateTrackOptions(tracks: Tracks) {
        val audioList = mutableListOf<TrackOption>()
        val textList = mutableListOf<TrackOption>()
        var anyTextSelected = false

        tracks.groups.forEachIndexed { groupIdx, group ->
            val type = group.type
            if (type == C.TRACK_TYPE_AUDIO || type == C.TRACK_TYPE_TEXT) {
                for (i in 0 until group.length) {
                    val format = group.getTrackFormat(i)
                    val selected = group.isTrackSelected(i)
                    if (type == C.TRACK_TYPE_TEXT && selected) anyTextSelected = true
                    val lang = format.language?.uppercase() ?: "UND"
                    val labelPart = format.label ?: lang
                    val option = TrackOption(
                        id = "$type-$groupIdx-$i",
                        label = if (format.label != null && format.language != null) {
                            "${format.label} (${lang})"
                        } else {
                            labelPart
                        },
                        trackType = type,
                        groupIndex = groupIdx,
                        trackIndex = i,
                        isSelected = selected
                    )
                    if (type == C.TRACK_TYPE_AUDIO) audioList.add(option) else textList.add(option)
                }
            }
        }

        _uiState.update {
            it.copy(
                audioTracks = audioList,
                subtitleTracks = textList,
                subtitlesDisabled = !anyTextSelected
            )
        }
    }

    private fun handlePlaybackEnded() {
        val state = _uiState.value
        val video = state.currentVideo
        if (video != null) {
            viewModelScope.launch {
                repository.savePlaybackProgress(video.id, 0L)
            }
        }
        if (state.deleteAfterPlay && state.repeatMode != RepeatModeOption.ONE && video != null) {
            if (state.sleepAtEndOfVideo) {
                _uiState.update { it.copy(sleepAtEndOfVideo = false) }
            }
            exoPlayer.pause()
            exoPlayer.stop()
            exoPlayer.clearMediaItems()
            triggerDeleteAfterPlay(video, isEndOfPlayback = true)
            return
        }
        if (state.sleepAtEndOfVideo) {
            exoPlayer.pause()
            _uiState.update {
                it.copy(
                    sleepAtEndOfVideo = false,
                    isPlaying = false,
                    statusBannerMessage = "Sleep timer ended — playback paused"
                )
            }
            return
        }
        if (!prefs.autoPlayNext && state.repeatMode == RepeatModeOption.OFF) {
            exoPlayer.pause()
        }
    }

    private fun triggerDeleteAfterPlay(video: VideoEntity, isEndOfPlayback: Boolean) {
        if (isAfterPlayDeleteInFlight || _uiState.value.pendingDeleteApproval != null) {
            if (pendingDeleteTargetVideo?.id != video.id &&
                pendingAfterPlayDeletes.none { it.first.id == video.id }
            ) {
                pendingAfterPlayDeletes.addLast(video to isEndOfPlayback)
            }
            return
        }
        val sessionAtTrigger = activeSessionToken
        isAfterPlayDeleteInFlight = true
        pendingDeleteTargetVideo = video
        pendingDeleteIsEndOfPlayback = isEndOfPlayback
        val wasActiveBeforeTrigger = !isEndOfPlayback &&
            (prefs.autoPlayNext || _uiState.value.repeatMode != RepeatModeOption.OFF) &&
            (exoPlayer.playWhenReady || exoPlayer.isPlaying)
        viewModelScope.launch {
            when (val outcome = repository.deleteVideosFromDevice(listOf(video))) {
                is DeviceDeleteOutcome.Completed -> {
                    if (sessionAtTrigger != activeSessionToken) return@launch
                    pendingDeleteTargetVideo = null
                    isAfterPlayDeleteInFlight = false
                    finishAfterPlayDeleteOutcome(
                        video = video,
                        deleted = video.id in outcome.deletedIds,
                        blocked = outcome.blockedNames.isNotEmpty(),
                        isEndOfPlayback = isEndOfPlayback
                    )
                    if (pendingAfterPlayDeletes.isNotEmpty()) {
                        val next = pendingAfterPlayDeletes.removeFirst()
                        triggerDeleteAfterPlay(next.first, next.second)
                    }
                }

                is DeviceDeleteOutcome.NeedsApproval -> {
                    if (sessionAtTrigger != activeSessionToken) return@launch
                    if (!isEndOfPlayback && (wasActiveBeforeTrigger || exoPlayer.playWhenReady || exoPlayer.isPlaying)) {
                        wasPlayingBeforeDeletePrompt = true
                        exoPlayer.pause()
                    } else {
                        wasPlayingBeforeDeletePrompt = false
                    }
                    _uiState.update { it.copy(pendingDeleteApproval = outcome.approval) }
                }
            }
        }
    }

    private fun finishAfterPlayDeleteOutcome(
        video: VideoEntity,
        deleted: Boolean,
        blocked: Boolean,
        isEndOfPlayback: Boolean
    ) {
        val msg = when {
            deleted -> "Deleted \"${video.titleWithoutExt}\" from device"
            blocked -> "Couldn't delete \"${video.titleWithoutExt}\" from external provider"
            else -> null
        }
        if (deleted) {
            if (!isEndOfPlayback) {
                val removeIdx = (0 until exoPlayer.mediaItemCount).firstOrNull { i ->
                    exoPlayer.getMediaItemAt(i).mediaId == video.id.toString() && i != exoPlayer.currentMediaItemIndex
                }
                if (removeIdx != null) {
                    runCatching { exoPlayer.removeMediaItem(removeIdx) }
                }
            }
            removeVideoFromQueues(video.id)
        }
        val queueNowEmpty = _uiState.value.queue.isEmpty()
        if ((isEndOfPlayback && deleted) || (deleted && queueNowEmpty)) {
            exoPlayer.clearMediaItems()
            if (pendingAfterPlayDeletes.isEmpty()) {
                _uiState.update {
                    it.copy(
                        exitAfterDeleteMessage = msg ?: "Deleted video from device"
                    )
                }
            } else {
                _uiState.update { it.copy(statusBannerMessage = msg) }
            }
        } else {
            _uiState.update { it.copy(statusBannerMessage = msg) }
        }
    }

    private fun removeVideoFromQueues(videoId: Long) {
        originalQueue = originalQueue.filter { it.id != videoId }
        _uiState.update { state ->
            val activeId = state.currentVideo?.id
            val updatedQueue = state.queue.filter { it.id != videoId }
            val updatedIdx = if (activeId != null && activeId != videoId) {
                updatedQueue.indexOfFirst { it.id == activeId }.coerceAtLeast(0)
            } else {
                state.currentIndex.coerceIn(0, (updatedQueue.size - 1).coerceAtLeast(0))
            }
            state.copy(
                queue = updatedQueue,
                currentIndex = updatedIdx
            )
        }
    }

    private fun startPositionTicker() {
        positionTickerJob?.cancel()
        positionTickerJob = viewModelScope.launch {
            var saveTick = 0
            while (isActive) {
                if (!_uiState.value.isScrubbing && exoPlayer.mediaItemCount > 0) {
                    val pos = exoPlayer.currentPosition.coerceAtLeast(0L)
                    val dur = exoPlayer.duration.takeIf { it > 0L }
                        ?: _uiState.value.currentVideo?.durationMs ?: 0L
                    if (_uiState.value.currentPositionMs != pos || _uiState.value.durationMs != dur) {
                        _uiState.update { it.copy(currentPositionMs = pos, durationMs = dur) }
                    }
                    if (exoPlayer.isPlaying && ++saveTick >= 20) {
                        saveTick = 0
                        saveCurrentProgress()
                    }
                }
                delay(150L)
            }
        }
    }

    fun saveCurrentProgress() {
        val video = _uiState.value.currentVideo ?: return
        val pos = exoPlayer.currentPosition.coerceAtLeast(0L)
        viewModelScope.launch {
            repository.savePlaybackProgress(video.id, pos)
        }
    }

    override fun onCleared() {
        super.onCleared()
        saveCurrentProgress()
        positionTickerJob?.cancel()
        scrubWorkerJob?.cancel()
        sleepTimerJob?.cancel()
        scrubThumbnailExtractor.release()
        exoPlayer.release()
    }

    companion object {
        fun provideFactory(
            application: Application,
            repository: VideoLibraryRepository,
            preferencesRepository: PlayerPreferencesRepository,
            scrubThumbnailExtractor: ScrubThumbnailExtractor
        ): ViewModelProvider.Factory = viewModelFactory {
            initializer {
                PlayerViewModel(
                    application = application,
                    repository = repository,
                    preferencesRepository = preferencesRepository,
                    scrubThumbnailExtractor = scrubThumbnailExtractor
                )
            }
        }
    }
}
