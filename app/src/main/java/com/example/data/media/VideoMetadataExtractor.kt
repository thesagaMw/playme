package com.example.data.media

import android.content.ContentResolver
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.Build
import android.provider.DocumentsContract
import android.provider.MediaStore
import android.provider.OpenableColumns
import com.example.data.local.VideoEntity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.util.UUID

class VideoMetadataExtractor(
    private val context: Context,
    private val localVideoScanner: LocalVideoScanner = LocalVideoScanner(context)
) {

    suspend fun extract(uri: Uri): VideoEntity = withContext(Dispatchers.IO) {
        var hasPersistableGrant = false
        try {
            context.contentResolver.takePersistableUriPermission(
                uri,
                Intent.FLAG_GRANT_READ_URI_PERMISSION
            )
            hasPersistableGrant = true
        } catch (_: SecurityException) {
        } catch (_: IllegalArgumentException) {
        }

        val resolver = context.contentResolver
        var displayName = ""
        var sizeBytes = 0L
        var bucketName: String? = null
        var relativePath: String? = null

        try {
            resolver.query(uri, null, null, null, null)?.use { cursor ->
                if (cursor.moveToFirst()) {
                    val nameIdx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                    if (nameIdx >= 0) {
                        displayName = cursor.getString(nameIdx).orEmpty()
                    }
                    val sizeIdx = cursor.getColumnIndex(OpenableColumns.SIZE)
                    if (sizeIdx >= 0 && !cursor.isNull(sizeIdx)) {
                        sizeBytes = cursor.getLong(sizeIdx)
                    }
                    val bucketIdx = cursor.getColumnIndex(MediaStore.Video.Media.BUCKET_DISPLAY_NAME)
                    if (bucketIdx >= 0 && !cursor.isNull(bucketIdx)) {
                        bucketName = cursor.getString(bucketIdx)
                    }
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                        val relIdx = cursor.getColumnIndex(MediaStore.MediaColumns.RELATIVE_PATH)
                        if (relIdx >= 0 && !cursor.isNull(relIdx)) {
                            relativePath = cursor.getString(relIdx)
                        }
                    }
                }
            }
        } catch (_: Exception) {
        }

        val isAlreadyPermanent = uri.scheme == ContentResolver.SCHEME_FILE ||
            (uri.authority == MediaStore.AUTHORITY && !uri.toString().contains("/picker")) ||
            hasPersistableGrant

        var playbackUri = uri
        var matchedMediaOrigin: String? = null

        if (!isAlreadyPermanent) {
            val mediaMatch = if (displayName.isNotBlank()) {
                localVideoScanner.findPermanentMediaUri(displayName, sizeBytes)
            } else null

            if (mediaMatch != null) {
                playbackUri = mediaMatch.first
                matchedMediaOrigin = mediaMatch.second
            } else {
                // Copy ephemeral Photo Picker / temporary SAF stream to app storage so it never expires
                cacheStreamLocally(uri, displayName, sizeBytes)?.let { cachedFile ->
                    playbackUri = Uri.fromFile(cachedFile)
                }
            }
        }

        var durationMs = 0L
        var width = 0
        var height = 0
        var metaTitle: String? = null
        var thumbnailPath: String? = null

        val retriever = MediaMetadataRetriever()
        try {
            val opened = try {
                retriever.setDataSource(context, playbackUri)
                true
            } catch (_: Exception) {
                try {
                    resolver.openFileDescriptor(playbackUri, "r")?.use { pfd ->
                        retriever.setDataSource(pfd.fileDescriptor)
                        true
                    } ?: false
                } catch (_: Exception) {
                    false
                }
            }
            if (opened) {
                durationMs = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)
                    ?.toLongOrNull() ?: 0L
                width = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH)
                    ?.toIntOrNull() ?: 0
                height = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT)
                    ?.toIntOrNull() ?: 0
                metaTitle = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_TITLE)

                val frameTimeUs = if (durationMs > 2000L) (durationMs * 1000L) / 5L else 0L
                val rawBitmap = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O_MR1) {
                    runCatching {
                        retriever.getScaledFrameAtTime(
                            frameTimeUs,
                            MediaMetadataRetriever.OPTION_CLOSEST_SYNC,
                            480,
                            270
                        )
                    }.getOrNull()
                } else {
                    runCatching {
                        retriever.getFrameAtTime(frameTimeUs, MediaMetadataRetriever.OPTION_CLOSEST_SYNC)
                            ?.let { raw -> scaleBitmap(raw, 480, 270) }
                    }.getOrNull()
                } ?: runCatching {
                    retriever.getFrameAtTime(-1L)?.let { raw -> scaleBitmap(raw, 480, 270) }
                }.getOrNull()

                if (rawBitmap != null) {
                    thumbnailPath = saveThumbnailBitmap(rawBitmap)
                    rawBitmap.recycle()
                }
            }
        } catch (_: Exception) {
        } finally {
            runCatching { retriever.release() }
        }

        if (thumbnailPath == null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val sysThumb = runCatching {
                resolver.loadThumbnail(playbackUri, android.util.Size(480, 270), null)
            }.getOrNull()
            if (sysThumb != null) {
                thumbnailPath = saveThumbnailBitmap(sysThumb)
                sysThumb.recycle()
            }
        }

        val resolvedName = displayName.ifBlank {
            metaTitle?.takeIf { it.isNotBlank() }
                ?: playbackUri.lastPathSegment?.substringAfterLast('/')
                ?: "Video_${System.currentTimeMillis() % 10000}"
        }
        val cleanTitle = resolvedName.substringBeforeLast('.', resolvedName).ifBlank { resolvedName }

        val (resolvedOrigin, path) = resolveOriginAndPath(
            uri = playbackUri,
            bucketName = bucketName ?: matchedMediaOrigin,
            relativePath = relativePath
        )

        VideoEntity(
            uriString = playbackUri.toString(),
            displayName = resolvedName,
            titleWithoutExt = cleanTitle,
            sourceOrigin = resolvedOrigin,
            sourcePath = path,
            durationMs = durationMs,
            width = width,
            height = height,
            sizeBytes = sizeBytes,
            thumbnailPath = thumbnailPath
        )
    }

    private fun cacheStreamLocally(uri: Uri, displayName: String, sizeBytes: Long): File? {
        if (sizeBytes > 350L * 1024 * 1024) return null
        val cacheDir = File(context.filesDir, "media_cache").apply { mkdirs() }
        if (sizeBytes > 0L && cacheDir.usableSpace < sizeBytes + 64L * 1024 * 1024) return null
        val cleanName = displayName.replace(Regex("[^A-Za-z0-9._-]"), "_").ifBlank { "video.mp4" }
        val key = "${uri.toString().hashCode().toUInt()}_${sizeBytes}_$cleanName"
        val target = File(cacheDir, key)
        if (target.exists() && target.length() > 0L && (sizeBytes <= 0L || target.length() == sizeBytes)) {
            return target
        }
        return try {
            context.contentResolver.openInputStream(uri)?.use { input ->
                FileOutputStream(target).use { output ->
                    input.copyTo(output, bufferSize = 65536)
                }
            } ?: return null
            if (target.length() > 0L) target else {
                target.delete()
                null
            }
        } catch (_: Exception) {
            target.delete()
            null
        }
    }

    private fun resolveOriginAndPath(
        uri: Uri,
        bucketName: String?,
        relativePath: String?
    ): Pair<String, String> {
        val cleanRelative = relativePath?.trim()?.trimEnd('/') ?: ""

        if (!bucketName.isNullOrBlank()) {
            val normalizedOrigin = normalizeOriginLabel(bucketName)
            val path = cleanRelative.ifBlank { bucketName }
            return normalizedOrigin to path
        }

        if (DocumentsContract.isDocumentUri(context, uri)) {
            val docId = runCatching { DocumentsContract.getDocumentId(uri) }.getOrNull().orEmpty()
            if (docId.contains(":")) {
                val afterColon = docId.substringAfter(":")
                val folderPath = afterColon.substringBeforeLast('/', "")
                if (folderPath.isNotBlank()) {
                    val topOrLeaf = folderPath.substringAfterLast('/')
                    return normalizeOriginLabel(topOrLeaf) to folderPath
                }
            }
        }

        if (cleanRelative.isNotBlank()) {
            val leaf = cleanRelative.substringAfterLast('/')
            return normalizeOriginLabel(leaf) to cleanRelative
        }

        val authority = uri.authority.orEmpty().lowercase()
        val pathSegments = uri.pathSegments.orEmpty()
        return when {
            "photos" in authority -> "Google Photos" to "Google Photos"
            "downloads" in authority -> "Downloads" to "Downloads"
            "docs.storage" in authority || "drive" in authority -> "Google Drive" to "Google Drive"
            "whatsapp" in authority -> "WhatsApp" to "WhatsApp Video"
            "telegram" in authority -> "Telegram" to "Telegram Video"
            "picker" in pathSegments || "media" in authority -> "Gallery" to "Device Gallery"
            uri.scheme == ContentResolver.SCHEME_FILE -> {
                val parent = uri.path?.substringBeforeLast('/')?.substringAfterLast('/') ?: "Local Files"
                normalizeOriginLabel(parent) to (uri.path?.substringBeforeLast('/') ?: "Local Files")
            }
            else -> "Local Files" to (uri.authority ?: "Local Storage")
        }
    }

    private fun normalizeOriginLabel(raw: String): String {
        val trimmed = raw.trim()
        val lower = trimmed.lowercase()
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
            else -> trimmed.ifBlank { "Local Files" }
        }
    }

    private fun saveThumbnailBitmap(bitmap: Bitmap): String? {
        return try {
            val thumbsDir = File(context.filesDir, "thumbs").apply { mkdirs() }
            val file = File(thumbsDir, "thumb_${UUID.randomUUID()}.jpg")
            FileOutputStream(file).use { out ->
                bitmap.compress(Bitmap.CompressFormat.JPEG, 82, out)
            }
            file.absolutePath
        } catch (_: Exception) {
            null
        }
    }

    private fun scaleBitmap(source: Bitmap, maxW: Int, maxH: Int): Bitmap {
        val ratio = minOf(maxW.toFloat() / source.width, maxH.toFloat() / source.height)
        val w = (source.width * ratio).toInt().coerceAtLeast(1)
        val h = (source.height * ratio).toInt().coerceAtLeast(1)
        val scaled = Bitmap.createScaledBitmap(source, w, h, true)
        if (scaled != source) source.recycle()
        return scaled
    }
}
