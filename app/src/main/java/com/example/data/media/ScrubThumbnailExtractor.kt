package com.example.data.media

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.Build
import android.util.LruCache
import android.util.Size
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlin.math.abs

class ScrubThumbnailExtractor(private val context: Context) {

    private val mutex = Mutex()

    // Bounded to 4 MB so scrub thumbnails never cause memory pressure on mobile devices
    private val cache = object : LruCache<String, Bitmap>(4 * 1024) {
        override fun sizeOf(key: String, value: Bitmap): Int {
            return (value.byteCount / 1024).coerceAtLeast(1)
        }
    }

    fun getCachedOrNearestFrame(uriString: String, positionMs: Long): Bitmap? {
        val bucketMs = (positionMs.coerceAtLeast(0L) / 500L) * 500L
        cache.get("$uriString#$bucketMs")?.let { exact ->
            if (!exact.isRecycled) return exact
        }
        val prefix = "$uriString#"
        val snapshot = cache.snapshot()
        var bestBitmap: Bitmap? = null
        var bestDiff = Long.MAX_VALUE
        for ((key, bmp) in snapshot) {
            if (!key.startsWith(prefix) || bmp.isRecycled) continue
            val ts = key.removePrefix(prefix).toLongOrNull() ?: continue
            val diff = abs(ts - positionMs)
            if (diff < bestDiff) {
                bestDiff = diff
                bestBitmap = bmp
            }
        }
        return bestBitmap
    }

    suspend fun loadFallbackThumbnail(uriString: String, thumbnailPath: String?): Bitmap? =
        withContext(Dispatchers.IO) {
            if (!thumbnailPath.isNullOrBlank()) {
                val fromDisk = runCatching { BitmapFactory.decodeFile(thumbnailPath) }.getOrNull()
                if (fromDisk != null && !fromDisk.isRecycled) {
                    return@withContext ensureSoftwareBitmap(fromDisk)
                }
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                val sysThumb = runCatching {
                    context.contentResolver.loadThumbnail(Uri.parse(uriString), Size(240, 135), null)
                }.getOrNull()
                if (sysThumb != null && !sysThumb.isRecycled) {
                    return@withContext ensureSoftwareBitmap(sysThumb)
                }
            }
            null
        }

    suspend fun getFrameAt(
        uriString: String,
        positionMs: Long,
        fallbackThumbnailPath: String? = null
    ): Bitmap? = withContext(Dispatchers.IO) {
        val bucketMs = (positionMs.coerceAtLeast(0L) / 500L) * 500L
        val cacheKey = "$uriString#$bucketMs"
        cache.get(cacheKey)?.let { cached ->
            if (!cached.isRecycled) return@withContext cached
        }

        val frame = mutex.withLock {
            cache.get(cacheKey)?.let { cached ->
                if (!cached.isRecycled) return@withLock cached
            }

            val localRetriever = MediaMetadataRetriever()
            try {
                if (openDataSource(localRetriever, uriString)) {
                    decodeSingleKeyframe(localRetriever, bucketMs)?.also { decoded ->
                        cache.put(cacheKey, decoded)
                    }
                } else {
                    null
                }
            } catch (_: Exception) {
                null
            } finally {
                runCatching { localRetriever.release() }
            }
        }

        frame
            ?: getCachedOrNearestFrame(uriString, positionMs)
            ?: loadFallbackThumbnail(uriString, fallbackThumbnailPath)
    }

    private fun openDataSource(r: MediaMetadataRetriever, uriString: String): Boolean {
        val uri = Uri.parse(uriString)
        return try {
            r.setDataSource(context, uri)
            true
        } catch (_: Exception) {
            try {
                context.contentResolver.openFileDescriptor(uri, "r")?.use { pfd ->
                    r.setDataSource(pfd.fileDescriptor)
                    true
                } ?: false
            } catch (_: Exception) {
                false
            }
        }
    }

    private fun decodeSingleKeyframe(r: MediaMetadataRetriever, positionMs: Long): Bitmap? {
        val timeUs = positionMs.coerceAtLeast(0L) * 1000L
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O_MR1) {
            val scaledSync = runCatching {
                r.getScaledFrameAtTime(
                    timeUs,
                    MediaMetadataRetriever.OPTION_CLOSEST_SYNC,
                    240,
                    135
                )
            }.getOrNull()
            if (scaledSync != null) return ensureSoftwareBitmap(scaledSync)

            val scaledPrev = runCatching {
                r.getScaledFrameAtTime(
                    timeUs,
                    MediaMetadataRetriever.OPTION_PREVIOUS_SYNC,
                    240,
                    135
                )
            }.getOrNull()
            if (scaledPrev != null) return ensureSoftwareBitmap(scaledPrev)
            return null
        }

        val raw = runCatching {
            r.getFrameAtTime(timeUs, MediaMetadataRetriever.OPTION_CLOSEST_SYNC)
                ?: r.getFrameAtTime(timeUs, MediaMetadataRetriever.OPTION_PREVIOUS_SYNC)
        }.getOrNull() ?: return null

        val ratio = minOf(240f / raw.width.coerceAtLeast(1), 135f / raw.height.coerceAtLeast(1))
        val w = (raw.width * ratio).toInt().coerceAtLeast(1)
        val h = (raw.height * ratio).toInt().coerceAtLeast(1)
        val scaled = Bitmap.createScaledBitmap(raw, w, h, true).also {
            if (it != raw) raw.recycle()
        }
        return ensureSoftwareBitmap(scaled)
    }

    private fun ensureSoftwareBitmap(bitmap: Bitmap): Bitmap {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && bitmap.config == Bitmap.Config.HARDWARE) {
            val copy = bitmap.copy(Bitmap.Config.ARGB_8888, false)
            if (copy != null) {
                bitmap.recycle()
                return copy
            }
        }
        return bitmap
    }

    fun release() {
        cache.evictAll()
    }
}
