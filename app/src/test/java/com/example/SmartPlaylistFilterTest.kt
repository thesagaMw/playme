package com.example

import com.example.data.local.VideoEntity
import com.example.data.repository.VideoLibraryRepository
import com.example.ui.library.buildFiveSkipPlan
import com.example.util.formatDuration
import com.example.util.formatSpeed
import org.junit.Assert.assertEquals
import org.junit.Test

class SmartPlaylistFilterTest {

    private val sampleVideos = listOf(
        VideoEntity(
            id = 1L,
            uriString = "content://media/1",
            displayName = "Physics_Lecture_01.mp4",
            titleWithoutExt = "Physics_Lecture_01",
            sourceOrigin = "Downloads",
            sourcePath = "Download/Lectures",
            durationMs = 125_000L,
            width = 1920,
            height = 1080,
            sizeBytes = 24_000_000L
        ),
        VideoEntity(
            id = 2L,
            uriString = "content://media/2",
            displayName = "VID_20261210_Kyoto.mp4",
            titleWithoutExt = "VID_20261210_Kyoto",
            sourceOrigin = "Camera",
            sourcePath = "DCIM/Camera",
            durationMs = 45_000L,
            width = 3840,
            height = 2160,
            sizeBytes = 82_000_000L
        ),
        VideoEntity(
            id = 3L,
            uriString = "content://media/3",
            displayName = "Lecture_Summary_Clip.mp4",
            titleWithoutExt = "Lecture_Summary_Clip",
            sourceOrigin = "WhatsApp",
            sourcePath = "WhatsApp/Media/WhatsApp Video",
            durationMs = 60_000L,
            width = 1280,
            height = 720,
            sizeBytes = 8_000_000L
        )
    )

    @Test
    fun smartRule_filtersByNameContains_caseInsensitive() {
        val matched = VideoLibraryRepository.evaluateSmartRule(
            videos = sampleVideos,
            nameQuery = "lecture",
            origins = emptyList()
        )
        assertEquals(listOf(1L, 3L), matched.map { it.id })
    }

    @Test
    fun smartRule_filtersByOrigin_and_nameCombined() {
        val matched = VideoLibraryRepository.evaluateSmartRule(
            videos = sampleVideos,
            nameQuery = "lecture",
            origins = listOf("Downloads")
        )
        assertEquals(listOf(1L), matched.map { it.id })
    }

    @Test
    fun smartRule_filtersByMultipleOrigins() {
        val matched = VideoLibraryRepository.evaluateSmartRule(
            videos = sampleVideos,
            nameQuery = "",
            origins = listOf("Camera", "WhatsApp")
        )
        assertEquals(listOf(2L, 3L), matched.map { it.id })
    }

    @Test
    fun smartRule_filtersByCommaSeparatedNameKeywords() {
        val matched = VideoLibraryRepository.evaluateSmartRule(
            videos = sampleVideos,
            nameQuery = "kyoto, summary",
            origins = emptyList()
        )
        assertEquals(listOf(2L, 3L), matched.map { it.id })
    }

    @Test
    fun smartRule_filtersByNameOnlyWhenOriginsContainBlankStrings() {
        val matched = VideoLibraryRepository.evaluateSmartRule(
            videos = sampleVideos,
            nameQuery = "physics",
            origins = listOf("   ", "")
        )
        assertEquals(listOf(1L), matched.map { it.id })
    }

    @Test
    fun smartRule_doesNotMatchOriginNameWhenOnlyNameRuleSet() {
        val matched = VideoLibraryRepository.evaluateSmartRule(
            videos = sampleVideos,
            nameQuery = "camera",
            origins = emptyList()
        )
        assertEquals(emptyList<Long>(), matched.map { it.id })
    }

    @Test
    fun formatters_formatDurationAndSpeedAccurately() {
        assertEquals("2:05", formatDuration(125_000L))
        assertEquals("1:01:05", formatDuration(3_665_000L))
        assertEquals("1.0x", formatSpeed(1.0f))
        assertEquals("1.15x", formatSpeed(1.15f))
        assertEquals("1.75x", formatSpeed(1.75f))
        assertEquals("2.3x", formatSpeed(2.30f))
        assertEquals("2.55x", formatSpeed(2.55f))
        assertEquals("4.0x", formatSpeed(4.0f))
    }

    @Test
    fun fiveSkipPlan_splitsLongVideoIntoFiveTwoSecondSkips() {
        val plan = buildFiveSkipPlan(durationMs = 102_000L)
        assertEquals(2000L, plan.segmentDurationMs)
        assertEquals(listOf(0L, 25_000L, 50_000L, 75_000L, 100_000L), plan.startPositionsMs)
    }

    @Test
    fun fiveSkipPlan_handlesShortVideoGracefully() {
        val plan = buildFiveSkipPlan(durationMs = 5_000L)
        assertEquals(5, plan.startPositionsMs.size)
        assertEquals(1000L, plan.segmentDurationMs)
        assertEquals(listOf(0L, 1000L, 2000L, 3000L, 4000L), plan.startPositionsMs)
    }

    @Test
    fun percentSkipPositions_computesEveryTwentiethPercent() {
        val positions = com.example.ui.library.buildPercentSkipPositions(durationMs = 100_000L)
        assertEquals(listOf(0L, 20_000L, 40_000L, 60_000L, 80_000L), positions)
    }

    @Test
    fun percentSkipPositions_handlesZeroShortAndOutOfRangePercentages() {
        assertEquals(
            listOf(0L, 0L, 0L, 0L, 0L),
            com.example.ui.library.buildPercentSkipPositions(durationMs = 0L)
        )
        assertEquals(
            listOf(0L, 1_000L, 2_000L, 3_000L, 4_000L),
            com.example.ui.library.buildPercentSkipPositions(durationMs = 5_000L)
        )
        assertEquals(
            listOf(0L, 50_000L, 99_000L),
            com.example.ui.library.buildPercentSkipPositions(
                durationMs = 100_000L,
                percentages = listOf(-10, 50, 120)
            )
        )
    }

    @Test
    fun formatFileSize_formatsBytesAcrossUnits() {
        assertEquals("—", com.example.util.formatFileSize(0L))
        assertEquals("—", com.example.util.formatFileSize(-512L))
        assertEquals("500 KB", com.example.util.formatFileSize(500L * 1024L))
        assertEquals("2.5 MB", com.example.util.formatFileSize((2.5 * 1024.0 * 1024.0).toLong()))
        assertEquals("1.5 GB", com.example.util.formatFileSize((1.5 * 1024.0 * 1024.0 * 1024.0).toLong()))
    }

    @Test
    fun formatSignedDelta_formatsPositiveZeroAndNegativeOffsets() {
        assertEquals("+0:00", com.example.util.formatSignedDelta(0L))
        assertEquals("+0:15", com.example.util.formatSignedDelta(15_000L))
        assertEquals("-1:05", com.example.util.formatSignedDelta(-65_000L))
    }

    @Test
    fun sortVideos_durationAscPutsShortestFirstAndUnknownLast() {
        val withUnknown = sampleVideos + VideoEntity(
            id = 4L,
            uriString = "content://media/4",
            displayName = "Unknown_Duration.mp4",
            titleWithoutExt = "Unknown_Duration",
            sourceOrigin = "Downloads",
            sourcePath = "Download",
            durationMs = 0L,
            width = 1280,
            height = 720,
            sizeBytes = 1_000_000L
        )
        val sorted = com.example.ui.library.LibraryViewModel.sortVideos(
            videos = withUnknown,
            sortOrder = com.example.data.preferences.VideoSortOrder.DURATION_ASC
        )
        assertEquals(listOf(2L, 3L, 1L, 4L), sorted.map { it.id })
    }

    @Test
    fun sortVideos_durationDescPutsLongestFirst() {
        val sorted = com.example.ui.library.LibraryViewModel.sortVideos(
            videos = sampleVideos,
            sortOrder = com.example.data.preferences.VideoSortOrder.DURATION_DESC
        )
        assertEquals(listOf(1L, 3L, 2L), sorted.map { it.id })
    }
}
