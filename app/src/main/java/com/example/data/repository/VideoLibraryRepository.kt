package com.example.data.repository

import android.net.Uri
import com.example.data.local.BookmarkDao
import com.example.data.local.PlaylistDao
import com.example.data.local.PlaylistEntity
import com.example.data.local.PlaylistVideoCrossRef
import com.example.data.local.VideoBookmarkEntity
import com.example.data.local.VideoDao
import com.example.data.local.VideoEntity
import com.example.data.media.DeviceDeleteOutcome
import com.example.data.media.DeviceVideoDeleter
import com.example.data.media.LocalVideoScanner
import com.example.data.media.PendingDeleteApproval
import com.example.data.media.VideoMetadataExtractor
import com.example.data.preferences.PlayerPreferencesRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

data class OriginSummary(
    val origin: String,
    val count: Int
)

data class PlaylistWithVideos(
    val playlist: PlaylistEntity,
    val origins: List<String>,
    val videos: List<VideoEntity>
) {
    val totalDurationMs: Long get() = videos.sumOf { it.durationMs }
}

class VideoLibraryRepository(
    private val videoDao: VideoDao,
    private val playlistDao: PlaylistDao,
    private val bookmarkDao: BookmarkDao,
    private val extractor: VideoMetadataExtractor,
    private val localVideoScanner: LocalVideoScanner,
    private val deviceVideoDeleter: DeviceVideoDeleter,
    private val preferencesRepository: PlayerPreferencesRepository? = null
) {
    private val json = Json { ignoreUnknownKeys = true }
    private val scanMutex = Mutex()

    val allVideos: Flow<List<VideoEntity>> = videoDao.observeAllVideos()

    val lastPlayedVideo: Flow<VideoEntity?> = videoDao.observeLastPlayedVideo()

    val distinctOrigins: Flow<List<OriginSummary>> = allVideos.map { videos ->
        videos.groupingBy { it.sourceOrigin }
            .eachCount()
            .entries
            .sortedByDescending { it.value }
            .map { OriginSummary(it.key, it.value) }
    }

    val allPlaylistsWithVideos: Flow<List<PlaylistWithVideos>> = combine(
        playlistDao.observeAllPlaylists(),
        allVideos,
        playlistDao.observeAllCrossRefs()
    ) { playlists, videos, crossRefs ->
        val videoMap = videos.associateBy { it.id }
        val refsByPlaylist = crossRefs.groupBy { it.playlistId }

        playlists.map { playlist ->
            val origins = decodeOrigins(playlist.originsJson)
            val resolvedVideos = if (playlist.isSmart) {
                evaluateSmartRule(
                    videos = videos,
                    nameQuery = playlist.nameFilterQuery,
                    origins = origins
                )
            } else {
                refsByPlaylist[playlist.id]
                    .orEmpty()
                    .sortedWith(compareBy({ it.sortOrder }, { it.addedAtMs }))
                    .mapNotNull { videoMap[it.videoId] }
            }
            PlaylistWithVideos(
                playlist = playlist,
                origins = origins,
                videos = resolvedVideos
            )
        }
    }

    fun observePlaylistWithVideos(playlistId: Long): Flow<PlaylistWithVideos?> {
        return allPlaylistsWithVideos.map { list -> list.find { it.playlist.id == playlistId } }
    }

    fun requiredVideoPermission(): String = localVideoScanner.requiredVideoPermission()

    fun hasVideoPermission(): Boolean = localVideoScanner.hasVideoReadPermission()

    suspend fun isVideoReadable(uriString: String): Boolean = withContext(Dispatchers.IO) {
        val uri = runCatching { Uri.parse(uriString) }.getOrNull() ?: return@withContext false
        localVideoScanner.isUriReadable(uri)
    }

    suspend fun scanAndSyncDeviceVideos(force: Boolean = true): Int = withContext(Dispatchers.IO) {
        scanMutex.withLock {
            val hasPerm = localVideoScanner.hasVideoReadPermission()
            val currentVersion = if (hasPerm) localVideoScanner.getCurrentMediaVersion() else null

            if (!force && hasPerm && currentVersion != null && preferencesRepository != null) {
                val lastVersion = preferencesRepository.getLastSyncedMediaVersion()
                val existingCount = videoDao.getVideoCount()
                val zeroDurationMediaCount = videoDao.getZeroDurationMediaStoreVideoCount()
                if (lastVersion == currentVersion && existingCount > 0 && zeroDurationMediaCount == 0) {
                    return@withLock 0
                }
            }

            val scanned = if (hasPerm) localVideoScanner.scanDeviceVideos() else emptyList()
            val scannedByUri = scanned.associateBy { it.uriString }

            val existingVideos = videoDao.getAllVideosOnce()
            val existingByUri = existingVideos.associateBy { it.uriString }.toMutableMap()
            val idsToDelete = mutableListOf<Long>()

            for (existing in existingVideos) {
                val matchedScanned = scannedByUri[existing.uriString]
                if (matchedScanned != null) {
                    // Already indexed & confirmed present in MediaStore (zero file-open IPC)
                    val needsMetadataRefresh = (existing.durationMs <= 0L && matchedScanned.durationMs > 0L) ||
                        (existing.width <= 0 && matchedScanned.width > 0) ||
                        (matchedScanned.sizeBytes > 0L && existing.sizeBytes != matchedScanned.sizeBytes) ||
                        (matchedScanned.sourcePath.isNotBlank() && existing.sourcePath != matchedScanned.sourcePath)
                    if (needsMetadataRefresh) {
                        videoDao.updateMediaStoreFields(
                            videoId = existing.id,
                            sourcePath = matchedScanned.sourcePath.ifBlank { existing.sourcePath },
                            durationMs = matchedScanned.durationMs,
                            width = matchedScanned.width,
                            height = matchedScanned.height,
                            sizeBytes = matchedScanned.sizeBytes
                        )
                    }
                    continue
                }

                val uri = runCatching { Uri.parse(existing.uriString) }.getOrNull()
                val isPicker = existing.uriString.contains("/picker")
                val isMediaStoreRow = hasPerm && existing.uriString.startsWith("content://media/")
                val isBrokenMediaStub = isMediaStoreRow && existing.durationMs <= 0L
                val isReadable = !isBrokenMediaStub && uri != null && !isPicker && localVideoScanner.isUriReadable(uri)

                if (!isReadable) {
                    val match = if (!isBrokenMediaStub) {
                        scanned.firstOrNull { candidate ->
                            candidate.displayName.equals(existing.displayName, ignoreCase = true) &&
                                ((existing.sizeBytes > 0L && candidate.sizeBytes == existing.sizeBytes) ||
                                    (existing.durationMs > 0L && candidate.durationMs == existing.durationMs))
                        }
                    } else null
                    if (match != null) {
                        val owner = existingByUri[match.uriString]
                        if (owner == null || owner.id == existing.id) {
                            videoDao.updateResolvedSource(
                                videoId = existing.id,
                                uriString = match.uriString,
                                sourcePath = match.sourcePath,
                                durationMs = match.durationMs,
                                width = match.width,
                                height = match.height,
                                sizeBytes = match.sizeBytes
                            )
                            existingByUri.remove(existing.uriString)
                            existingByUri[match.uriString] = existing.copy(uriString = match.uriString)
                        } else {
                            deviceVideoDeleter.deleteCachedThumbnail(existing.thumbnailPath)
                            idsToDelete.add(existing.id)
                        }
                    } else {
                        val isDeletedMedia = isMediaStoreRow
                        val isDeletedLocalFile = existing.uriString.startsWith("file://")
                        val isExpiredPicker = isPicker && (uri == null || !localVideoScanner.isUriReadable(uri))
                        if (isDeletedMedia || isDeletedLocalFile || isExpiredPicker) {
                            deviceVideoDeleter.deleteCachedThumbnail(existing.thumbnailPath)
                            idsToDelete.add(existing.id)
                        }
                    }
                }
            }

            if (idsToDelete.isNotEmpty()) {
                deleteVideoIndexRows(idsToDelete)
            }

            var addedCount = 0
            if (scanned.isNotEmpty()) {
                val toInsert = scanned.filter { it.uriString !in existingByUri }
                if (toInsert.isNotEmpty()) {
                    val rowIds = videoDao.insertVideos(toInsert)
                    addedCount = rowIds.count { it > 0L }
                }
            }

            if (hasPerm && currentVersion != null) {
                preferencesRepository?.setLastSyncedMediaVersion(currentVersion)
            }

            addedCount
        }
    }

    suspend fun importVideos(uris: List<Uri>): List<VideoEntity> {
        val imported = mutableListOf<VideoEntity>()
        for (uri in uris) {
            val existing = videoDao.getVideoByUri(uri.toString())
            if (existing != null && localVideoScanner.isUriReadable(uri) && !uri.toString().contains("/picker")) {
                imported.add(existing)
                continue
            }
            val entity = extractor.extract(uri)
            val alreadyByResolved = videoDao.getVideoByUri(entity.uriString)
            if (alreadyByResolved != null) {
                if (entity.thumbnailPath != null && entity.thumbnailPath != alreadyByResolved.thumbnailPath) {
                    deviceVideoDeleter.deleteCachedThumbnail(entity.thumbnailPath)
                }
                if (existing != null && existing.id != alreadyByResolved.id) {
                    deviceVideoDeleter.deleteCachedThumbnail(existing.thumbnailPath)
                    videoDao.deleteVideoById(existing.id)
                }
                imported.add(alreadyByResolved)
                continue
            }
            if (existing != null) {
                if (entity.thumbnailPath != null && entity.thumbnailPath != existing.thumbnailPath) {
                    deviceVideoDeleter.deleteCachedThumbnail(entity.thumbnailPath)
                }
                videoDao.updateResolvedSource(
                    videoId = existing.id,
                    uriString = entity.uriString,
                    sourcePath = entity.sourcePath,
                    durationMs = entity.durationMs,
                    width = entity.width,
                    height = entity.height,
                    sizeBytes = entity.sizeBytes
                )
                imported.add(existing.copy(uriString = entity.uriString))
            } else {
                val insertedId = videoDao.insertVideo(entity)
                if (insertedId > 0L) {
                    imported.add(entity.copy(id = insertedId))
                } else {
                    deviceVideoDeleter.deleteCachedThumbnail(entity.thumbnailPath)
                    videoDao.getVideoByUri(entity.uriString)?.let { imported.add(it) }
                }
            }
        }
        return imported
    }

    suspend fun getVideoById(id: Long): VideoEntity? = videoDao.getVideoById(id)

    suspend fun savePlaybackProgress(videoId: Long, positionMs: Long) {
        videoDao.updatePlaybackProgress(
            videoId = videoId,
            positionMs = positionMs.coerceAtLeast(0L),
            playedAtMs = System.currentTimeMillis()
        )
    }

    suspend fun updateDiscoveredMetadata(
        videoId: Long,
        durationMs: Long,
        width: Int,
        height: Int
    ) {
        if (durationMs <= 0L && width <= 0 && height <= 0) return
        videoDao.updateDiscoveredMetadata(
            videoId = videoId,
            durationMs = durationMs.coerceAtLeast(0L),
            width = width.coerceAtLeast(0),
            height = height.coerceAtLeast(0)
        )
    }

    suspend fun toggleFavorite(videoId: Long, current: Boolean) {
        videoDao.updateFavorite(videoId, !current)
    }

    suspend fun updateVideoNameAndOrigin(videoId: Long, newName: String, newOrigin: String) {
        val trimmedName = newName.trim().ifBlank { return }
        val trimmedOrigin = newOrigin.trim().ifBlank { "Local Files" }
        val titleNoExt = trimmedName.substringBeforeLast('.', trimmedName).ifBlank { trimmedName }
        videoDao.updateNameAndOrigin(
            videoId = videoId,
            displayName = trimmedName,
            titleWithoutExt = titleNoExt,
            sourceOrigin = trimmedOrigin
        )
    }

    suspend fun requiresInAppDeleteConfirmation(videos: List<VideoEntity>): Boolean =
        deviceVideoDeleter.requiresInAppConfirmation(videos)

    suspend fun deleteVideosFromDevice(videos: List<VideoEntity>): DeviceDeleteOutcome {
        if (videos.isEmpty()) return DeviceDeleteOutcome.Completed(emptyList())
        val outcome = deviceVideoDeleter.deleteVideos(videos)
        when (outcome) {
            is DeviceDeleteOutcome.Completed -> {
                deleteVideoIndexRows(outcome.deletedIds)
                if (outcome.deletedIds.isNotEmpty()) {
                    preferencesRepository?.setLastSyncedMediaVersion(null)
                }
            }
            is DeviceDeleteOutcome.NeedsApproval -> {
                deleteVideoIndexRows(outcome.deletedIdsSoFar)
                if (outcome.deletedIdsSoFar.isNotEmpty()) {
                    preferencesRepository?.setLastSyncedMediaVersion(null)
                }
            }
        }
        return outcome
    }

    suspend fun completeApprovedDeviceDelete(approval: PendingDeleteApproval): DeviceDeleteOutcome {
        val outcome = deviceVideoDeleter.completeApprovedDeletion(approval)
        when (outcome) {
            is DeviceDeleteOutcome.Completed -> {
                deleteVideoIndexRows(outcome.deletedIds)
                if (outcome.deletedIds.isNotEmpty()) {
                    preferencesRepository?.setLastSyncedMediaVersion(null)
                }
            }
            is DeviceDeleteOutcome.NeedsApproval -> {
                deleteVideoIndexRows(outcome.deletedIdsSoFar)
                if (outcome.deletedIdsSoFar.isNotEmpty()) {
                    preferencesRepository?.setLastSyncedMediaVersion(null)
                }
            }
        }
        return outcome
    }

    suspend fun deleteVideos(videoIds: List<Long>) {
        if (videoIds.isEmpty()) return
        for (id in videoIds) {
            videoDao.getVideoById(id)?.let { deviceVideoDeleter.deleteCachedThumbnail(it.thumbnailPath) }
        }
        deleteVideoIndexRows(videoIds)
    }

    private suspend fun deleteVideoIndexRows(videoIds: List<Long>) {
        if (videoIds.isEmpty()) return
        videoIds.distinct().chunked(500).forEach { chunk ->
            videoDao.deleteVideosByIds(chunk)
        }
    }

    fun observeBookmarksForVideo(videoId: Long): Flow<List<VideoBookmarkEntity>> =
        bookmarkDao.observeBookmarksForVideo(videoId)

    suspend fun addBookmark(videoId: Long, positionMs: Long, note: String): Long {
        return bookmarkDao.insertBookmark(
            VideoBookmarkEntity(
                videoId = videoId,
                positionMs = positionMs.coerceAtLeast(0L),
                note = note.trim()
            )
        )
    }

    suspend fun updateBookmark(bookmarkId: Long, note: String, positionMs: Long) {
        bookmarkDao.updateBookmark(
            bookmarkId = bookmarkId,
            note = note.trim(),
            positionMs = positionMs.coerceAtLeast(0L)
        )
    }

    suspend fun deleteBookmark(bookmarkId: Long) {
        bookmarkDao.deleteBookmarkById(bookmarkId)
    }

    suspend fun createManualPlaylist(
        name: String,
        description: String,
        accentColorIndex: Int,
        initialVideoIds: List<Long> = emptyList()
    ): Long {
        val playlistId = playlistDao.insertPlaylist(
            PlaylistEntity(
                name = name.trim(),
                description = description.trim(),
                isSmart = false,
                accentColorIndex = accentColorIndex
            )
        )
        if (initialVideoIds.isNotEmpty()) {
            addVideosToPlaylist(playlistId, initialVideoIds)
        }
        return playlistId
    }

    suspend fun createSmartPlaylist(
        name: String,
        description: String,
        nameFilterQuery: String,
        selectedOrigins: List<String>,
        accentColorIndex: Int
    ): Long {
        val cleanedOrigins = selectedOrigins.map { it.trim() }.filter { it.isNotEmpty() }.distinct()
        return playlistDao.insertPlaylist(
            PlaylistEntity(
                name = name.trim(),
                description = description.trim(),
                isSmart = true,
                nameFilterQuery = nameFilterQuery.trim(),
                originsJson = json.encodeToString(cleanedOrigins),
                accentColorIndex = accentColorIndex
            )
        )
    }

    suspend fun updatePlaylist(
        playlist: PlaylistEntity,
        name: String,
        description: String,
        nameFilterQuery: String,
        selectedOrigins: List<String>,
        accentColorIndex: Int
    ) {
        val cleanedOrigins = selectedOrigins.map { it.trim() }.filter { it.isNotEmpty() }.distinct()
        playlistDao.updatePlaylist(
            playlist.copy(
                name = name.trim(),
                description = description.trim(),
                nameFilterQuery = if (playlist.isSmart) nameFilterQuery.trim() else "",
                originsJson = if (playlist.isSmart) json.encodeToString(cleanedOrigins) else "[]",
                accentColorIndex = accentColorIndex
            )
        )
    }

    suspend fun deletePlaylist(playlistId: Long) {
        playlistDao.deletePlaylistById(playlistId)
    }

    suspend fun addVideosToPlaylist(playlistId: Long, videoIds: List<Long>) {
        if (videoIds.isEmpty()) return
        var nextOrder = playlistDao.getMaxSortOrder(playlistId) + 1
        val refs = videoIds.map { videoId ->
            PlaylistVideoCrossRef(
                playlistId = playlistId,
                videoId = videoId,
                sortOrder = nextOrder++
            )
        }
        playlistDao.insertCrossRefs(refs)
    }

    suspend fun removeVideoFromPlaylist(playlistId: Long, videoId: Long) {
        playlistDao.removeVideoFromPlaylist(playlistId, videoId)
    }

    suspend fun moveVideoInPlaylist(playlistId: Long, currentList: List<VideoEntity>, fromIndex: Int, toIndex: Int) {
        if (fromIndex !in currentList.indices || toIndex !in currentList.indices || fromIndex == toIndex) return
        val mutable = currentList.toMutableList()
        val moved = mutable.removeAt(fromIndex)
        mutable.add(toIndex, moved)
        playlistDao.reorderPlaylistVideos(playlistId, mutable.map { it.id })
    }

    fun decodeOrigins(originsJson: String): List<String> {
        return runCatching { json.decodeFromString<List<String>>(originsJson) }.getOrDefault(emptyList())
    }

    companion object {
        fun evaluateSmartRule(
            videos: List<VideoEntity>,
            nameQuery: String,
            origins: List<String>
        ): List<VideoEntity> {
            val nameTokens = nameQuery
                .split(',')
                .map { it.trim() }
                .filter { it.isNotEmpty() }
            val cleanedOrigins = origins
                .map { it.trim() }
                .filter { it.isNotEmpty() }

            return videos.filter { video ->
                val matchesName = if (nameTokens.isEmpty()) {
                    true
                } else {
                    nameTokens.any { token ->
                        video.displayName.contains(token, ignoreCase = true) ||
                            video.titleWithoutExt.contains(token, ignoreCase = true)
                    }
                }
                val matchesOrigin = if (cleanedOrigins.isEmpty()) {
                    true
                } else {
                    cleanedOrigins.any { origin ->
                        video.sourceOrigin.equals(origin, ignoreCase = true) ||
                            video.sourcePath.contains(origin, ignoreCase = true)
                    }
                }
                matchesName && matchesOrigin
            }
        }
    }
}
