package com.example.data.media

import android.app.RecoverableSecurityException
import android.content.ContentResolver
import android.content.Context
import android.content.IntentSender
import android.media.MediaScannerConnection
import android.net.Uri
import android.os.Build
import android.provider.DocumentsContract
import android.provider.MediaStore
import androidx.annotation.RequiresApi
import com.example.data.local.VideoEntity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

data class PendingDeleteApproval(
    val intentSender: IntentSender,
    val videosToDelete: List<VideoEntity>,
    val isBulkMediaStoreRequest: Boolean,
    val remainingForQ: List<VideoEntity> = emptyList(),
    val alreadyDeletedIds: List<Long> = emptyList(),
    val blockedNames: List<String> = emptyList()
)

sealed interface DeviceDeleteOutcome {
    data class Completed(
        val deletedIds: List<Long>,
        val blockedNames: List<String> = emptyList()
    ) : DeviceDeleteOutcome

    data class NeedsApproval(
        val deletedIdsSoFar: List<Long>,
        val approval: PendingDeleteApproval,
        val blockedNames: List<String> = emptyList()
    ) : DeviceDeleteOutcome
}

class DeviceVideoDeleter(
    private val context: Context,
    private val localVideoScanner: LocalVideoScanner
) {
    private sealed interface SingleAttempt {
        data object DeletedDirectly : SingleAttempt
        data class NeedsMediaStoreApproval(val mediaUri: Uri) : SingleAttempt
        data class NeedsRecoverableIntent(val intentSender: IntentSender) : SingleAttempt
        data object BlockedExternal : SingleAttempt
    }

    suspend fun requiresInAppConfirmation(videos: List<VideoEntity>): Boolean =
        withContext(Dispatchers.IO) {
            if (videos.isEmpty()) return@withContext false
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) return@withContext true
            videos.any { video ->
                val uri = runCatching { Uri.parse(video.uriString) }.getOrNull() ?: return@any false
                uri.scheme == ContentResolver.SCHEME_FILE
            }
        }

    suspend fun deleteVideos(videos: List<VideoEntity>): DeviceDeleteOutcome =
        withContext(Dispatchers.IO) {
            val directDeletedIds = mutableListOf<Long>()
            val blockedNames = mutableListOf<String>()
            val mediaStoreApprovalItems = mutableListOf<Pair<VideoEntity, Uri>>()
            val qRecoverableItems = mutableListOf<Pair<VideoEntity, IntentSender>>()

            for (video in videos) {
                when (val result = attemptDeleteSingle(video)) {
                    SingleAttempt.DeletedDirectly -> {
                        deleteCachedThumbnail(video.thumbnailPath)
                        directDeletedIds.add(video.id)
                    }

                    is SingleAttempt.NeedsMediaStoreApproval -> {
                        mediaStoreApprovalItems.add(video to result.mediaUri)
                    }

                    is SingleAttempt.NeedsRecoverableIntent -> {
                        qRecoverableItems.add(video to result.intentSender)
                    }

                    SingleAttempt.BlockedExternal -> {
                        blockedNames.add(video.titleWithoutExt)
                    }
                }
            }

            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R && mediaStoreApprovalItems.isNotEmpty()) {
                val uris = mediaStoreApprovalItems.map { it.second }
                val pendingIntent = runCatching {
                    MediaStore.createDeleteRequest(context.contentResolver, uris)
                }.getOrNull()

                if (pendingIntent != null) {
                    return@withContext DeviceDeleteOutcome.NeedsApproval(
                        deletedIdsSoFar = directDeletedIds,
                        approval = PendingDeleteApproval(
                            intentSender = pendingIntent.intentSender,
                            videosToDelete = mediaStoreApprovalItems.map { it.first },
                            isBulkMediaStoreRequest = true,
                            alreadyDeletedIds = directDeletedIds,
                            blockedNames = blockedNames
                        ),
                        blockedNames = blockedNames
                    )
                } else {
                    blockedNames.addAll(mediaStoreApprovalItems.map { it.first.titleWithoutExt })
                }
            }

            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q && qRecoverableItems.isNotEmpty()) {
                val (firstVideo, firstSender) = qRecoverableItems.first()
                val remaining = qRecoverableItems.drop(1).map { it.first }
                return@withContext DeviceDeleteOutcome.NeedsApproval(
                    deletedIdsSoFar = directDeletedIds,
                    approval = PendingDeleteApproval(
                        intentSender = firstSender,
                        videosToDelete = listOf(firstVideo),
                        isBulkMediaStoreRequest = false,
                        remainingForQ = remaining,
                        alreadyDeletedIds = directDeletedIds,
                        blockedNames = blockedNames
                    ),
                    blockedNames = blockedNames
                )
            }

            DeviceDeleteOutcome.Completed(
                deletedIds = directDeletedIds,
                blockedNames = blockedNames
            )
        }

    suspend fun completeApprovedDeletion(approval: PendingDeleteApproval): DeviceDeleteOutcome =
        withContext(Dispatchers.IO) {
            val completedIds = approval.alreadyDeletedIds.toMutableList()
            val blocked = approval.blockedNames.toMutableList()

            if (approval.isBulkMediaStoreRequest) {
                approval.videosToDelete.forEach { video ->
                    val uri = runCatching { Uri.parse(video.uriString) }.getOrNull()
                    val resolvedUri = if (uri != null) {
                        resolveDeletableMediaStoreUri(video, uri) ?: uri
                    } else null
                    val stillExists = resolvedUri != null && localVideoScanner.isUriReadable(resolvedUri)
                    if (!stillExists) {
                        deleteCachedThumbnail(video.thumbnailPath)
                        completedIds.add(video.id)
                    } else {
                        blocked.add(video.titleWithoutExt)
                    }
                }
                return@withContext DeviceDeleteOutcome.Completed(
                    deletedIds = completedIds.distinct(),
                    blockedNames = blocked
                )
            }

            // Android 10 (API 29) RecoverableSecurityException flow: perform actual delete now that permission was granted
            for (video in approval.videosToDelete) {
                val uri = runCatching { Uri.parse(video.uriString) }.getOrNull()
                val targetUri = if (uri != null) {
                    resolveDeletableMediaStoreUri(video, uri) ?: uri
                } else null

                val deleted = if (targetUri != null) {
                    val rows = runCatching {
                        context.contentResolver.delete(targetUri, null, null)
                    }.getOrDefault(0)
                    rows > 0 || !localVideoScanner.isUriReadable(targetUri)
                } else {
                    true
                }

                if (deleted) {
                    deleteCachedThumbnail(video.thumbnailPath)
                    completedIds.add(video.id)
                } else {
                    blocked.add(video.titleWithoutExt)
                }
            }

            if (approval.remainingForQ.isNotEmpty()) {
                val nextOutcome = deleteVideos(approval.remainingForQ)
                return@withContext when (nextOutcome) {
                    is DeviceDeleteOutcome.Completed -> DeviceDeleteOutcome.Completed(
                        deletedIds = (completedIds + nextOutcome.deletedIds).distinct(),
                        blockedNames = blocked + nextOutcome.blockedNames
                    )

                    is DeviceDeleteOutcome.NeedsApproval -> DeviceDeleteOutcome.NeedsApproval(
                        deletedIdsSoFar = (completedIds + nextOutcome.deletedIdsSoFar).distinct(),
                        approval = nextOutcome.approval.copy(
                            alreadyDeletedIds = (completedIds + nextOutcome.deletedIdsSoFar).distinct(),
                            blockedNames = blocked + nextOutcome.blockedNames
                        ),
                        blockedNames = blocked + nextOutcome.blockedNames
                    )
                }
            }

            DeviceDeleteOutcome.Completed(
                deletedIds = completedIds.distinct(),
                blockedNames = blocked
            )
        }

    private suspend fun attemptDeleteSingle(video: VideoEntity): SingleAttempt {
        val uri = runCatching { Uri.parse(video.uriString) }.getOrNull()
            ?: return SingleAttempt.DeletedDirectly

        if (uri.scheme == ContentResolver.SCHEME_FILE) {
            val path = uri.path ?: return SingleAttempt.DeletedDirectly
            val file = File(path)
            if (!file.exists()) {
                notifyMediaScannerIfExternal(path)
                return SingleAttempt.DeletedDirectly
            }
            return if (runCatching { file.delete() }.getOrDefault(false) || !file.exists()) {
                notifyMediaScannerIfExternal(path)
                SingleAttempt.DeletedDirectly
            } else {
                SingleAttempt.BlockedExternal
            }
        }

        if (uri.scheme != ContentResolver.SCHEME_CONTENT) {
            return SingleAttempt.DeletedDirectly
        }

        val resolver = context.contentResolver
        val isPicker = uri.toString().contains("/picker")

        if (!localVideoScanner.isUriReadable(uri)) {
            return SingleAttempt.DeletedDirectly
        }

        if (isPicker) {
            val mediaUri = resolveDeletableMediaStoreUri(video, uri)
                ?: return SingleAttempt.DeletedDirectly
            return attemptDeleteMediaStoreUri(mediaUri)
        }

        if (DocumentsContract.isDocumentUri(context, uri)) {
            val mediaUriBeforeDelete = resolveDeletableMediaStoreUri(video, uri)
            val docDeleted = runCatching {
                DocumentsContract.deleteDocument(resolver, uri)
            }.getOrDefault(false)
            if (docDeleted || !localVideoScanner.isUriReadable(uri)) {
                if (mediaUriBeforeDelete != null && !localVideoScanner.isUriReadable(mediaUriBeforeDelete)) {
                    runCatching { resolver.delete(mediaUriBeforeDelete, null, null) }
                }
                return SingleAttempt.DeletedDirectly
            }
            val mediaUri = mediaUriBeforeDelete
                ?: return SingleAttempt.BlockedExternal
            return attemptDeleteMediaStoreUri(mediaUri)
        }

        val resolvedMediaUri = resolveDeletableMediaStoreUri(video, uri) ?: uri
        return attemptDeleteMediaStoreUri(resolvedMediaUri)
    }

    private fun notifyMediaScannerIfExternal(path: String) {
        if (!path.startsWith(context.filesDir.absolutePath)) {
            runCatching {
                MediaScannerConnection.scanFile(context, arrayOf(path), null, null)
            }
        }
    }

    private fun attemptDeleteMediaStoreUri(targetUri: Uri): SingleAttempt {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            attemptDeleteMediaStoreUriApi29Plus(targetUri)
        } else {
            attemptDeleteMediaStoreUriLegacy(targetUri)
        }
    }

    @RequiresApi(Build.VERSION_CODES.Q)
    private fun attemptDeleteMediaStoreUriApi29Plus(targetUri: Uri): SingleAttempt {
        val resolver = context.contentResolver
        return try {
            val deletedRows = resolver.delete(targetUri, null, null)
            if (deletedRows > 0 || !localVideoScanner.isUriReadable(targetUri)) {
                SingleAttempt.DeletedDirectly
            } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R && targetUri.authority == MediaStore.AUTHORITY) {
                SingleAttempt.NeedsMediaStoreApproval(targetUri)
            } else {
                SingleAttempt.BlockedExternal
            }
        } catch (rse: RecoverableSecurityException) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R && targetUri.authority == MediaStore.AUTHORITY) {
                SingleAttempt.NeedsMediaStoreApproval(targetUri)
            } else {
                SingleAttempt.NeedsRecoverableIntent(rse.userAction.actionIntent.intentSender)
            }
        } catch (_: SecurityException) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R && targetUri.authority == MediaStore.AUTHORITY) {
                SingleAttempt.NeedsMediaStoreApproval(targetUri)
            } else {
                SingleAttempt.BlockedExternal
            }
        } catch (_: Exception) {
            if (!localVideoScanner.isUriReadable(targetUri)) {
                SingleAttempt.DeletedDirectly
            } else {
                SingleAttempt.BlockedExternal
            }
        }
    }

    private fun attemptDeleteMediaStoreUriLegacy(targetUri: Uri): SingleAttempt {
        val resolver = context.contentResolver
        return try {
            val deletedRows = resolver.delete(targetUri, null, null)
            if (deletedRows > 0 || !localVideoScanner.isUriReadable(targetUri)) {
                SingleAttempt.DeletedDirectly
            } else if (deleteLegacyMediaPath(resolver, targetUri)) {
                SingleAttempt.DeletedDirectly
            } else {
                SingleAttempt.BlockedExternal
            }
        } catch (_: Exception) {
            if (!localVideoScanner.isUriReadable(targetUri) || deleteLegacyMediaPath(resolver, targetUri)) {
                SingleAttempt.DeletedDirectly
            } else {
                SingleAttempt.BlockedExternal
            }
        }
    }

    @Suppress("DEPRECATION")
    private fun deleteLegacyMediaPath(resolver: ContentResolver, uri: Uri): Boolean {
        val path = runCatching {
            resolver.query(uri, arrayOf(MediaStore.Video.Media.DATA), null, null, null)?.use { c ->
                val idx = c.getColumnIndex(MediaStore.Video.Media.DATA)
                if (idx >= 0 && c.moveToFirst()) c.getString(idx) else null
            }
        }.getOrNull()

        if (!path.isNullOrBlank()) {
            val file = File(path)
            if (!file.exists() || runCatching { file.delete() }.getOrDefault(false)) {
                runCatching { resolver.delete(uri, null, null) }
                return true
            }
        }
        return false
    }

    private suspend fun resolveDeletableMediaStoreUri(video: VideoEntity, uri: Uri): Uri? {
        if (uri.authority == MediaStore.AUTHORITY && !uri.toString().contains("/picker")) {
            return uri
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val mediaUri = runCatching { MediaStore.getMediaUri(context, uri) }.getOrNull()
            if (mediaUri != null && mediaUri.authority == MediaStore.AUTHORITY) {
                return mediaUri
            }
        }
        if (video.displayName.isNotBlank()) {
            return localVideoScanner.findPermanentMediaUri(video.displayName, video.sizeBytes)?.first
        }
        return null
    }

    fun deleteCachedThumbnail(thumbnailPath: String?) {
        if (thumbnailPath.isNullOrBlank()) return
        runCatching {
            val file = File(thumbnailPath)
            val thumbsDirPath = File(context.filesDir, "thumbs").absolutePath
            if (file.absolutePath.startsWith(thumbsDirPath) && file.exists()) {
                file.delete()
            }
        }
    }
}
