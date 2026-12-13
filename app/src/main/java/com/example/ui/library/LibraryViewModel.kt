package com.example.ui.library

import android.net.Uri
import android.os.SystemClock
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.example.data.local.VideoEntity
import com.example.data.media.DeviceDeleteOutcome
import com.example.data.media.PendingDeleteApproval
import com.example.data.repository.OriginSummary
import com.example.data.repository.PlaylistWithVideos
import com.example.data.repository.VideoLibraryRepository
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

enum class VideoSortOrder(val label: String) {
    DATE_NEWEST("Newest Added"),
    NAME_ASC("Name (A–Z)"),
    NAME_DESC("Name (Z–A)"),
    DURATION_DESC("Longest First"),
    ORIGIN("Source Origin")
}

data class LibraryUiState(
    val allVideos: List<VideoEntity> = emptyList(),
    val filteredVideos: List<VideoEntity> = emptyList(),
    val originSummaries: List<OriginSummary> = emptyList(),
    val lastPlayedVideo: VideoEntity? = null,
    val playlists: List<PlaylistWithVideos> = emptyList(),
    val searchQuery: String = "",
    val selectedOrigin: String? = null,
    val favoritesOnly: Boolean = false,
    val sortOrder: VideoSortOrder = VideoSortOrder.DATE_NEWEST,
    val isGridMode: Boolean = false,
    val selectedVideoIds: Set<Long> = emptySet(),
    val isImporting: Boolean = false,
    val isScanning: Boolean = false,
    val isCacheLoaded: Boolean = false,
    val hasScanPermission: Boolean = false,
    val hasRequestedPermissionOnce: Boolean = false,
    val confirmDeleteVideos: List<VideoEntity>? = null,
    val pendingDeleteApproval: PendingDeleteApproval? = null,
    val statusMessage: String? = null
)

private data class FilterParams(
    val searchQuery: String,
    val selectedOrigin: String?,
    val favoritesOnly: Boolean,
    val sortOrder: VideoSortOrder,
    val isGridMode: Boolean,
    val selectedVideoIds: Set<Long>,
    val isImporting: Boolean,
    val isScanning: Boolean,
    val hasScanPermission: Boolean,
    val hasRequestedPermissionOnce: Boolean,
    val confirmDeleteVideos: List<VideoEntity>?,
    val pendingDeleteApproval: PendingDeleteApproval?,
    val statusMessage: String?
)

class LibraryViewModel(
    private val repository: VideoLibraryRepository
) : ViewModel() {

    private var lastIncrementalCheckElapsedMs: Long = 0L
    private var isScanJobRunning: Boolean = false

    private val filterParams = MutableStateFlow(
        FilterParams(
            searchQuery = "",
            selectedOrigin = null,
            favoritesOnly = false,
            sortOrder = VideoSortOrder.DATE_NEWEST,
            isGridMode = false,
            selectedVideoIds = emptySet(),
            isImporting = false,
            isScanning = false,
            hasScanPermission = repository.hasVideoPermission(),
            hasRequestedPermissionOnce = false,
            confirmDeleteVideos = null,
            pendingDeleteApproval = null,
            statusMessage = null
        )
    )

    val uiState: StateFlow<LibraryUiState> = combine(
        repository.allVideos,
        repository.distinctOrigins,
        repository.lastPlayedVideo,
        repository.allPlaylistsWithVideos,
        filterParams
    ) { videos, origins, lastPlayed, playlists, params ->
        val filtered = videos
            .filter { video ->
                val matchesName = if (params.searchQuery.isBlank()) {
                    true
                } else {
                    video.displayName.contains(params.searchQuery, ignoreCase = true) ||
                        video.titleWithoutExt.contains(params.searchQuery, ignoreCase = true) ||
                        video.sourceOrigin.contains(params.searchQuery, ignoreCase = true) ||
                        video.sourcePath.contains(params.searchQuery, ignoreCase = true)
                }
                val matchesOrigin = params.selectedOrigin == null ||
                    video.sourceOrigin.equals(params.selectedOrigin, ignoreCase = true)
                val matchesFav = !params.favoritesOnly || video.isFavorite
                matchesName && matchesOrigin && matchesFav
            }
            .let { list ->
                when (params.sortOrder) {
                    VideoSortOrder.DATE_NEWEST -> list.sortedByDescending { it.dateAddedMs }
                    VideoSortOrder.NAME_ASC -> list.sortedBy { it.displayName.lowercase() }
                    VideoSortOrder.NAME_DESC -> list.sortedByDescending { it.displayName.lowercase() }
                    VideoSortOrder.DURATION_DESC -> list.sortedByDescending { it.durationMs }
                    VideoSortOrder.ORIGIN -> list.sortedWith(
                        compareBy({ it.sourceOrigin.lowercase() }, { it.displayName.lowercase() })
                    )
                }
            }

        LibraryUiState(
            allVideos = videos,
            filteredVideos = filtered,
            originSummaries = origins,
            lastPlayedVideo = lastPlayed,
            playlists = playlists,
            searchQuery = params.searchQuery,
            selectedOrigin = params.selectedOrigin,
            favoritesOnly = params.favoritesOnly,
            sortOrder = params.sortOrder,
            isGridMode = params.isGridMode,
            selectedVideoIds = params.selectedVideoIds,
            isImporting = params.isImporting,
            isScanning = params.isScanning,
            isCacheLoaded = true,
            hasScanPermission = params.hasScanPermission,
            hasRequestedPermissionOnce = params.hasRequestedPermissionOnce,
            confirmDeleteVideos = params.confirmDeleteVideos,
            pendingDeleteApproval = params.pendingDeleteApproval,
            statusMessage = params.statusMessage
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = LibraryUiState(hasScanPermission = repository.hasVideoPermission())
    )

    init {
        if (repository.hasVideoPermission()) {
            scanLocalVideos(showUpToDateMessage = false, force = false)
        }
    }

    fun requiredVideoPermission(): String = repository.requiredVideoPermission()

    fun markPermissionRequested() {
        filterParams.update { it.copy(hasRequestedPermissionOnce = true) }
    }

    fun onPermissionResult(granted: Boolean) {
        filterParams.update {
            it.copy(
                hasScanPermission = granted,
                hasRequestedPermissionOnce = true
            )
        }
        if (granted) {
            scanLocalVideos(showUpToDateMessage = false, force = true)
        }
    }

    fun syncOnResume() {
        val granted = repository.hasVideoPermission()
        filterParams.update { it.copy(hasScanPermission = granted) }
        val now = SystemClock.elapsedRealtime()
        if (granted && !isScanJobRunning && now - lastIncrementalCheckElapsedMs >= 4_000L) {
            scanLocalVideos(showUpToDateMessage = false, force = false)
        }
    }

    fun scanLocalVideos(showUpToDateMessage: Boolean = true, force: Boolean = true) {
        if (isScanJobRunning || filterParams.value.isScanning) return
        isScanJobRunning = true
        lastIncrementalCheckElapsedMs = SystemClock.elapsedRealtime()
        val showProgress = force || uiState.value.allVideos.isEmpty()
        viewModelScope.launch {
            try {
                if (showProgress) {
                    filterParams.update { it.copy(isScanning = true) }
                }
                val addedCount = repository.scanAndSyncDeviceVideos(force = force)
                val message = when {
                    addedCount > 0 -> "Loaded $addedCount new local video${if (addedCount == 1) "" else "s"}"
                    showUpToDateMessage -> "Local video library is up to date"
                    else -> null
                }
                filterParams.update {
                    it.copy(
                        isScanning = false,
                        statusMessage = message ?: it.statusMessage
                    )
                }
            } finally {
                isScanJobRunning = false
                filterParams.update { it.copy(isScanning = false) }
            }
        }
    }

    fun onSearchQueryChange(query: String) {
        filterParams.update { it.copy(searchQuery = query) }
    }

    fun onOriginSelect(origin: String?) {
        filterParams.update {
            it.copy(selectedOrigin = if (it.selectedOrigin == origin) null else origin)
        }
    }

    fun toggleFavoritesOnly() {
        filterParams.update { it.copy(favoritesOnly = !it.favoritesOnly) }
    }

    fun setSortOrder(order: VideoSortOrder) {
        filterParams.update { it.copy(sortOrder = order) }
    }

    fun toggleGridMode() {
        filterParams.update { it.copy(isGridMode = !it.isGridMode) }
    }

    fun toggleSelection(videoId: Long) {
        filterParams.update { params ->
            val updated = if (videoId in params.selectedVideoIds) {
                params.selectedVideoIds - videoId
            } else {
                params.selectedVideoIds + videoId
            }
            params.copy(selectedVideoIds = updated)
        }
    }

    fun clearSelection() {
        filterParams.update { it.copy(selectedVideoIds = emptySet()) }
    }

    fun clearStatusMessage() {
        filterParams.update { it.copy(statusMessage = null) }
    }

    fun importVideos(uris: List<Uri>) {
        if (uris.isEmpty()) return
        viewModelScope.launch {
            filterParams.update { it.copy(isImporting = true) }
            val imported = repository.importVideos(uris)
            filterParams.update {
                it.copy(
                    isImporting = false,
                    statusMessage = "Added ${imported.size} video${if (imported.size == 1) "" else "s"} to library"
                )
            }
        }
    }

    fun toggleFavorite(video: VideoEntity) {
        viewModelScope.launch {
            repository.toggleFavorite(video.id, video.isFavorite)
        }
    }

    fun updateVideoNameAndOrigin(videoId: Long, newName: String, newOrigin: String) {
        viewModelScope.launch {
            repository.updateVideoNameAndOrigin(videoId, newName, newOrigin)
            filterParams.update { it.copy(statusMessage = "Updated video info") }
        }
    }

    fun requestDeleteVideos(videos: List<VideoEntity>) {
        if (videos.isEmpty()) return
        viewModelScope.launch {
            if (repository.requiresInAppDeleteConfirmation(videos)) {
                filterParams.update { it.copy(confirmDeleteVideos = videos) }
            } else {
                executeDeviceDelete(videos)
            }
        }
    }

    fun requestDeleteSelectedVideos() {
        val selectedIds = filterParams.value.selectedVideoIds
        if (selectedIds.isEmpty()) return
        val selected = uiState.value.allVideos.filter { it.id in selectedIds }
        requestDeleteVideos(selected)
    }

    fun confirmPendingInAppDelete() {
        val targets = filterParams.value.confirmDeleteVideos ?: return
        filterParams.update { it.copy(confirmDeleteVideos = null) }
        viewModelScope.launch {
            executeDeviceDelete(targets)
        }
    }

    fun dismissInAppDeleteConfirmation() {
        filterParams.update { it.copy(confirmDeleteVideos = null) }
    }

    fun onSystemDeleteResult(granted: Boolean) {
        val approval = filterParams.value.pendingDeleteApproval ?: return
        filterParams.update { it.copy(pendingDeleteApproval = null) }
        if (!granted) {
            val msg = if (approval.alreadyDeletedIds.isNotEmpty()) {
                "Deleted ${approval.alreadyDeletedIds.size} file(s); remaining cancelled"
            } else {
                "Deletion cancelled"
            }
            filterParams.update { it.copy(statusMessage = msg) }
            return
        }
        viewModelScope.launch {
            when (val outcome = repository.completeApprovedDeviceDelete(approval)) {
                is DeviceDeleteOutcome.Completed -> {
                    filterParams.update {
                        it.copy(
                            selectedVideoIds = emptySet(),
                            statusMessage = buildDeleteStatusMessage(outcome.deletedIds.size, outcome.blockedNames)
                        )
                    }
                }

                is DeviceDeleteOutcome.NeedsApproval -> {
                    filterParams.update { it.copy(pendingDeleteApproval = outcome.approval) }
                }
            }
        }
    }

    fun removeMissingVideo(videoId: Long) {
        viewModelScope.launch {
            repository.deleteVideos(listOf(videoId))
            filterParams.update {
                it.copy(
                    selectedVideoIds = it.selectedVideoIds - videoId,
                    statusMessage = "Removed missing video entry"
                )
            }
        }
    }

    private suspend fun executeDeviceDelete(videos: List<VideoEntity>) {
        when (val outcome = repository.deleteVideosFromDevice(videos)) {
            is DeviceDeleteOutcome.Completed -> {
                filterParams.update {
                    it.copy(
                        selectedVideoIds = emptySet(),
                        pendingDeleteApproval = null,
                        statusMessage = buildDeleteStatusMessage(outcome.deletedIds.size, outcome.blockedNames)
                    )
                }
            }

            is DeviceDeleteOutcome.NeedsApproval -> {
                filterParams.update {
                    it.copy(
                        selectedVideoIds = emptySet(),
                        pendingDeleteApproval = outcome.approval
                    )
                }
            }
        }
    }

    private fun buildDeleteStatusMessage(deletedCount: Int, blockedNames: List<String>): String {
        return when {
            deletedCount > 0 && blockedNames.isEmpty() ->
                "Deleted $deletedCount video file${if (deletedCount == 1) "" else "s"} from device"
            deletedCount > 0 && blockedNames.isNotEmpty() ->
                "Deleted $deletedCount file(s); ${blockedNames.size} protected by external provider"
            blockedNames.isNotEmpty() ->
                "Storage provider does not allow deleting ${blockedNames.first()}"
            else -> "No videos deleted"
        }
    }

    fun addVideosToPlaylist(playlistId: Long, videoIds: List<Long>) {
        viewModelScope.launch {
            repository.addVideosToPlaylist(playlistId, videoIds)
            filterParams.update {
                it.copy(
                    selectedVideoIds = emptySet(),
                    statusMessage = "Added ${videoIds.size} video${if (videoIds.size == 1) "" else "s"} to playlist"
                )
            }
        }
    }

    fun createPlaylistWithVideos(
        name: String,
        description: String,
        accentIndex: Int,
        videoIds: List<Long>
    ) {
        viewModelScope.launch {
            repository.createManualPlaylist(name, description, accentIndex, videoIds)
            filterParams.update {
                it.copy(
                    selectedVideoIds = emptySet(),
                    statusMessage = "Created playlist \"$name\""
                )
            }
        }
    }

    fun createSmartPlaylist(
        name: String,
        description: String,
        nameFilterQuery: String,
        selectedOrigins: List<String>,
        accentIndex: Int
    ) {
        if (name.isBlank()) return
        viewModelScope.launch {
            repository.createSmartPlaylist(
                name = name,
                description = description.ifBlank { "Auto-filtered by name & origin" },
                nameFilterQuery = nameFilterQuery,
                selectedOrigins = selectedOrigins,
                accentColorIndex = accentIndex
            )
            filterParams.update {
                it.copy(statusMessage = "Saved Smart Playlist \"$name\"")
            }
        }
    }

    fun saveFilterAsSmartPlaylist(name: String) {
        val params = filterParams.value
        val origins = listOfNotNull(params.selectedOrigin)
        createSmartPlaylist(
            name = name,
            description = "Auto-filtered by name & origin",
            nameFilterQuery = params.searchQuery,
            selectedOrigins = origins,
            accentIndex = 1
        )
    }

    companion object {
        fun provideFactory(repository: VideoLibraryRepository): ViewModelProvider.Factory =
            viewModelFactory {
                initializer { LibraryViewModel(repository) }
            }
    }
}
