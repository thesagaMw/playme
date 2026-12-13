package com.example.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

@Dao
interface VideoDao {
    @Query("SELECT * FROM videos ORDER BY dateAddedMs DESC")
    fun observeAllVideos(): Flow<List<VideoEntity>>

    @Query("SELECT * FROM videos WHERE lastPlayedMs > 0 ORDER BY lastPlayedMs DESC LIMIT 1")
    fun observeLastPlayedVideo(): Flow<VideoEntity?>

    @Query("SELECT * FROM videos")
    suspend fun getAllVideosOnce(): List<VideoEntity>

    @Query("SELECT COUNT(*) FROM videos")
    suspend fun getVideoCount(): Int

    @Query("SELECT COUNT(*) FROM videos WHERE durationMs <= 0 AND uriString LIKE 'content://media/%'")
    suspend fun getZeroDurationMediaStoreVideoCount(): Int

    @Query("SELECT * FROM videos WHERE id = :id")
    suspend fun getVideoById(id: Long): VideoEntity?

    @Query("SELECT * FROM videos WHERE uriString = :uriString LIMIT 1")
    suspend fun getVideoByUri(uriString: String): VideoEntity?

    @Query(
        "UPDATE videos SET " +
            "durationMs = CASE WHEN durationMs <= 0 THEN :durationMs ELSE durationMs END, " +
            "width = CASE WHEN width <= 0 THEN :width ELSE width END, " +
            "height = CASE WHEN height <= 0 THEN :height ELSE height END " +
            "WHERE id = :videoId"
    )
    suspend fun updateDiscoveredMetadata(
        videoId: Long,
        durationMs: Long,
        width: Int,
        height: Int
    )

    @Query(
        "UPDATE videos SET uriString = :uriString, sourcePath = :sourcePath, " +
            "durationMs = CASE WHEN durationMs <= 0 THEN :durationMs ELSE durationMs END, " +
            "width = CASE WHEN width <= 0 THEN :width ELSE width END, " +
            "height = CASE WHEN height <= 0 THEN :height ELSE height END, " +
            "sizeBytes = CASE WHEN sizeBytes <= 0 THEN :sizeBytes ELSE sizeBytes END " +
            "WHERE id = :videoId"
    )
    suspend fun updateResolvedSource(
        videoId: Long,
        uriString: String,
        sourcePath: String,
        durationMs: Long,
        width: Int,
        height: Int,
        sizeBytes: Long
    )

    @Query(
        "UPDATE videos SET sourcePath = :sourcePath, " +
            "durationMs = CASE WHEN :durationMs > 0 THEN :durationMs ELSE durationMs END, " +
            "width = CASE WHEN :width > 0 THEN :width ELSE width END, " +
            "height = CASE WHEN :height > 0 THEN :height ELSE height END, " +
            "sizeBytes = CASE WHEN :sizeBytes > 0 THEN :sizeBytes ELSE sizeBytes END " +
            "WHERE id = :videoId"
    )
    suspend fun updateMediaStoreFields(
        videoId: Long,
        sourcePath: String,
        durationMs: Long,
        width: Int,
        height: Int,
        sizeBytes: Long
    )

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertVideo(video: VideoEntity): Long

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertVideos(videos: List<VideoEntity>): List<Long>

    @Update
    suspend fun updateVideo(video: VideoEntity)

    @Query("UPDATE videos SET lastPositionMs = :positionMs, lastPlayedMs = :playedAtMs WHERE id = :videoId")
    suspend fun updatePlaybackProgress(videoId: Long, positionMs: Long, playedAtMs: Long)

    @Query("UPDATE videos SET isFavorite = :isFavorite WHERE id = :videoId")
    suspend fun updateFavorite(videoId: Long, isFavorite: Boolean)

    @Query("UPDATE videos SET displayName = :displayName, titleWithoutExt = :titleWithoutExt, sourceOrigin = :sourceOrigin WHERE id = :videoId")
    suspend fun updateNameAndOrigin(
        videoId: Long,
        displayName: String,
        titleWithoutExt: String,
        sourceOrigin: String
    )

    @Query("DELETE FROM videos WHERE id = :videoId")
    suspend fun deleteVideoById(videoId: Long)

    @Query("DELETE FROM videos WHERE id IN (:videoIds)")
    suspend fun deleteVideosByIds(videoIds: List<Long>)
}
