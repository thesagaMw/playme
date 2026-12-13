package com.example.di

import android.content.Context
import coil.ImageLoader
import com.example.data.local.AppDatabase
import com.example.data.media.DeviceVideoDeleter
import com.example.data.media.LocalVideoScanner
import com.example.data.media.ScrubThumbnailExtractor
import com.example.data.media.VideoMetadataExtractor
import com.example.data.media.VideoUriThumbnailFetcher
import com.example.data.preferences.PlayerPreferencesRepository
import com.example.data.repository.VideoLibraryRepository

class VeloPlayContainer(context: Context) {
    private val appContext = context.applicationContext

    private val database: AppDatabase by lazy {
        AppDatabase.getInstance(appContext)
    }

    val localVideoScanner: LocalVideoScanner by lazy {
        LocalVideoScanner(appContext)
    }

    val deviceVideoDeleter: DeviceVideoDeleter by lazy {
        DeviceVideoDeleter(appContext, localVideoScanner)
    }

    val metadataExtractor: VideoMetadataExtractor by lazy {
        VideoMetadataExtractor(appContext, localVideoScanner)
    }

    val scrubThumbnailExtractor: ScrubThumbnailExtractor by lazy {
        ScrubThumbnailExtractor(appContext)
    }

    val imageLoader: ImageLoader by lazy {
        ImageLoader.Builder(appContext)
            .components {
                add(VideoUriThumbnailFetcher.Factory(appContext))
            }
            .crossfade(true)
            .build()
    }

    val preferencesRepository: PlayerPreferencesRepository by lazy {
        PlayerPreferencesRepository(appContext)
    }

    val videoLibraryRepository: VideoLibraryRepository by lazy {
        VideoLibraryRepository(
            videoDao = database.videoDao(),
            playlistDao = database.playlistDao(),
            bookmarkDao = database.bookmarkDao(),
            extractor = metadataExtractor,
            localVideoScanner = localVideoScanner,
            deviceVideoDeleter = deviceVideoDeleter,
            preferencesRepository = preferencesRepository
        )
    }
}
