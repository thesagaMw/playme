package com.example.data.media

import android.Manifest
import android.content.ContentUris
import android.content.Context
import android.content.pm.PackageManager
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import androidx.core.content.ContextCompat
import com.example.data.local.VideoEntity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

class LocalVideoScanner(private val context: Context) {

    fun requiredVideoPermission(): String {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            Manifest.permission.READ_MEDIA_VIDEO
        } else {
            Manifest.permission.READ_EXTERNAL_STORAGE
        }
    }

    fun hasVideoReadPermission(): Boolean {
        return ContextCompat.checkSelfPermission(
            context,
            requiredVideoPermission()
        ) == PackageManager.PERMISSION_GRANTED
    }

    fun getCurrentMediaVersion(): String? {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            runCatching { MediaStore.getVersion(context, MediaStore.VOLUME_EXTERNAL) }.getOrNull()
        } else {
            null
        }
    }

    fun isUriReadable(uri: Uri): Boolean {
        return try {
            context.contentResolver.openAssetFileDescriptor(uri, "r")?.use { true } ?: false
        } catch (_: Exception) {
            try {
                context.contentResolver.openFileDescriptor(uri, "r")?.use { true } ?: false
            } catch (_: Exception) {
                false
            }
        }
    }

    suspend fun findPermanentMediaUri(displayName: String, sizeBytes: Long): Pair<Uri, String?>? =
        withContext(Dispatchers.IO) {
            if (!hasVideoReadPermission() || displayName.isBlank()) return@withContext null
            val collection = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                MediaStore.Video.Media.getContentUri(MediaStore.VOLUME_EXTERNAL)
            } else {
                MediaStore.Video.Media.EXTERNAL_CONTENT_URI
            }
            val projection = buildList {
                add(MediaStore.Video.Media._ID)
                add(MediaStore.Video.Media.SIZE)
                add(MediaStore.Video.Media.BUCKET_DISPLAY_NAME)
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    add(MediaStore.Video.Media.RELATIVE_PATH)
                }
            }.toTypedArray()
            val selection = buildList {
                add("${MediaStore.Video.Media.DISPLAY_NAME} = ?")
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    add("${MediaStore.MediaColumns.IS_PENDING} = 0")
                }
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                    add("${MediaStore.MediaColumns.IS_TRASHED} = 0")
                }
            }.joinToString(" AND ")
            try {
                context.contentResolver.query(
                    collection,
                    projection,
                    selection,
                    arrayOf(displayName),
                    "${MediaStore.Video.Media.DATE_ADDED} DESC"
                )?.use { cursor ->
                    val idCol = cursor.getColumnIndexOrThrow(MediaStore.Video.Media._ID)
                    val sizeCol = cursor.getColumnIndex(MediaStore.Video.Media.SIZE)
                    val bucketCol = cursor.getColumnIndex(MediaStore.Video.Media.BUCKET_DISPLAY_NAME)
                    val relCol = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                        cursor.getColumnIndex(MediaStore.Video.Media.RELATIVE_PATH)
                    } else -1

                    var fallbackMatch: Pair<Uri, String?>? = null
                    while (cursor.moveToNext()) {
                        val id = cursor.getLong(idCol)
                        val rowSize = if (sizeCol >= 0 && !cursor.isNull(sizeCol)) cursor.getLong(sizeCol) else 0L
                        val bucket = if (bucketCol >= 0 && !cursor.isNull(bucketCol)) cursor.getString(bucketCol) else null
                        val rel = if (relCol >= 0 && !cursor.isNull(relCol)) cursor.getString(relCol)?.trim()?.trimEnd('/') else null
                        val contentUri = ContentUris.withAppendedId(
                            MediaStore.Video.Media.EXTERNAL_CONTENT_URI,
                            id
                        )
                        val origin = normalizeOrigin(bucket, rel)
                        if (sizeBytes > 0L && rowSize == sizeBytes) {
                            return@withContext contentUri to origin
                        }
                        if (fallbackMatch == null && rowSize > 0L) {
                            fallbackMatch = contentUri to origin
                        }
                    }
                    fallbackMatch
                }
            } catch (_: Exception) {
                null
            }
        }

    suspend fun scanDeviceVideos(): List<VideoEntity> = withContext(Dispatchers.IO) {
        val results = mutableListOf<VideoEntity>()
        val collection = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            MediaStore.Video.Media.getContentUri(MediaStore.VOLUME_EXTERNAL)
        } else {
            MediaStore.Video.Media.EXTERNAL_CONTENT_URI
        }

        val projection = buildList {
            add(MediaStore.Video.Media._ID)
            add(MediaStore.Video.Media.DISPLAY_NAME)
            add(MediaStore.Video.Media.TITLE)
            add(MediaStore.Video.Media.BUCKET_DISPLAY_NAME)
            add(MediaStore.Video.Media.DURATION)
            add(MediaStore.Video.Media.WIDTH)
            add(MediaStore.Video.Media.HEIGHT)
            add(MediaStore.Video.Media.SIZE)
            add(MediaStore.Video.Media.DATE_ADDED)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                add(MediaStore.Video.Media.RELATIVE_PATH)
            }
        }.toTypedArray()

        val selection = buildList {
            add("${MediaStore.Video.Media.SIZE} > 0")
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                add("${MediaStore.MediaColumns.IS_PENDING} = 0")
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                add("${MediaStore.MediaColumns.IS_TRASHED} = 0")
            }
        }.joinToString(" AND ")
        val sortOrder = "${MediaStore.Video.Media.DATE_ADDED} DESC"

        try {
            context.contentResolver.query(
                collection,
                projection,
                selection,
                null,
                sortOrder
            )?.use { cursor ->
                val idCol = cursor.getColumnIndexOrThrow(MediaStore.Video.Media._ID)
                val nameCol = cursor.getColumnIndex(MediaStore.Video.Media.DISPLAY_NAME)
                val titleCol = cursor.getColumnIndex(MediaStore.Video.Media.TITLE)
                val bucketCol = cursor.getColumnIndex(MediaStore.Video.Media.BUCKET_DISPLAY_NAME)
                val durationCol = cursor.getColumnIndex(MediaStore.Video.Media.DURATION)
                val widthCol = cursor.getColumnIndex(MediaStore.Video.Media.WIDTH)
                val heightCol = cursor.getColumnIndex(MediaStore.Video.Media.HEIGHT)
                val sizeCol = cursor.getColumnIndex(MediaStore.Video.Media.SIZE)
                val dateCol = cursor.getColumnIndex(MediaStore.Video.Media.DATE_ADDED)
                val relPathCol = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    cursor.getColumnIndex(MediaStore.Video.Media.RELATIVE_PATH)
                } else -1

                while (cursor.moveToNext()) {
                    val id = cursor.getLong(idCol)
                    val contentUri = ContentUris.withAppendedId(
                        MediaStore.Video.Media.EXTERNAL_CONTENT_URI,
                        id
                    )
                    val rawName = if (nameCol >= 0 && !cursor.isNull(nameCol)) cursor.getString(nameCol).orEmpty() else ""
                    val rawTitle = if (titleCol >= 0 && !cursor.isNull(titleCol)) cursor.getString(titleCol).orEmpty() else ""
                    val displayName = rawName.ifBlank { rawTitle }
                    if (displayName.isBlank()) continue

                    val bucket = if (bucketCol >= 0 && !cursor.isNull(bucketCol)) {
                        cursor.getString(bucketCol)
                    } else null
                    val relPath = if (relPathCol >= 0 && !cursor.isNull(relPathCol)) {
                        cursor.getString(relPathCol)?.trim()?.trimEnd('/')
                    } else null

                    var durationMs = if (durationCol >= 0 && !cursor.isNull(durationCol)) {
                        cursor.getLong(durationCol)
                    } else 0L
                    var width = if (widthCol >= 0 && !cursor.isNull(widthCol)) {
                        cursor.getInt(widthCol)
                    } else 0
                    var height = if (heightCol >= 0 && !cursor.isNull(heightCol)) {
                        cursor.getInt(heightCol)
                    } else 0
                    val sizeBytes = if (sizeCol >= 0 && !cursor.isNull(sizeCol)) {
                        cursor.getLong(sizeCol)
                    } else 0L
                    val dateAddedSec = if (dateCol >= 0 && !cursor.isNull(dateCol)) {
                        cursor.getLong(dateCol)
                    } else 0L

                    // MediaStore sometimes leaves DURATION = 0 for freshly downloaded/incomplete/broken files.
                    // Probe via MediaMetadataRetriever: recover real duration if valid, or skip broken 0:00 stubs.
                    if (durationMs <= 0L) {
                        val probed = probePlayableVideo(contentUri) ?: continue
                        durationMs = probed.durationMs
                        if (width <= 0) width = probed.width
                        if (height <= 0) height = probed.height
                    }

                    val origin = normalizeOrigin(bucket, relPath)
                    val path = relPath ?: bucket ?: "Device Storage"
                    val titleNoExt = displayName.substringBeforeLast('.', displayName)
                        .ifBlank { displayName }

                    results.add(
                        VideoEntity(
                            uriString = contentUri.toString(),
                            displayName = displayName,
                            titleWithoutExt = titleNoExt,
                            sourceOrigin = origin,
                            sourcePath = path,
                            durationMs = durationMs,
                            width = width,
                            height = height,
                            sizeBytes = sizeBytes,
                            thumbnailPath = null,
                            dateAddedMs = if (dateAddedSec > 0L) dateAddedSec * 1000L else System.currentTimeMillis()
                        )
                    )
                }
            }
        } catch (_: SecurityException) {
            // Permission not granted yet
        } catch (_: Exception) {
        }

        results
    }

    private data class ProbedVideoInfo(
        val durationMs: Long,
        val width: Int,
        val height: Int
    )

    private fun probePlayableVideo(uri: Uri): ProbedVideoInfo? {
        val retriever = MediaMetadataRetriever()
        return try {
            val opened = try {
                retriever.setDataSource(context, uri)
                true
            } catch (_: Exception) {
                try {
                    context.contentResolver.openFileDescriptor(uri, "r")?.use { pfd ->
                        retriever.setDataSource(pfd.fileDescriptor)
                        true
                    } ?: false
                } catch (_: Exception) {
                    false
                }
            }
            if (!opened) return null

            val durationMs = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)
                ?.toLongOrNull() ?: 0L
            if (durationMs <= 0L) return null

            val hasVideo = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_HAS_VIDEO)
            if (hasVideo != null && !hasVideo.equals("yes", ignoreCase = true)) {
                return null
            }

            val width = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH)
                ?.toIntOrNull() ?: 0
            val height = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT)
                ?.toIntOrNull() ?: 0
            ProbedVideoInfo(durationMs = durationMs, width = width, height = height)
        } catch (_: Exception) {
            null
        } finally {
            runCatching { retriever.release() }
        }
    }

    private fun normalizeOrigin(bucket: String?, relPath: String?): String {
        val raw = bucket?.takeIf { it.isNotBlank() }
            ?: relPath?.substringAfterLast('/')?.takeIf { it.isNotBlank() }
            ?: return "Device Storage"
        val lower = raw.trim().lowercase()
        return when {
            lower == "download" || lower == "downloads" -> "Downloads"
            lower == "camera" -> "Camera"
            lower.contains("whatsapp") -> "WhatsApp"
            lower.contains("telegram") -> "Telegram"
            lower.contains("screen") && lower.contains("record") -> "Screen Recordings"
            lower.contains("screenshot") -> "Screenshots"
            lower == "movies" -> "Movies"
            lower == "dcim" -> "DCIM"
            lower == "pictures" -> "Pictures"
            lower.contains("instagram") -> "Instagram"
            lower.contains("tiktok") -> "TikTok"
            else -> raw.trim()
        }
    }
}
