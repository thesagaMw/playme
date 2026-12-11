package com.example.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface BookmarkDao {
    @Query("SELECT * FROM video_bookmarks WHERE videoId = :videoId ORDER BY positionMs ASC, createdAtMs ASC")
    fun observeBookmarksForVideo(videoId: Long): Flow<List<VideoBookmarkEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertBookmark(bookmark: VideoBookmarkEntity): Long

    @Query("UPDATE video_bookmarks SET note = :note, positionMs = :positionMs WHERE id = :bookmarkId")
    suspend fun updateBookmark(bookmarkId: Long, note: String, positionMs: Long)

    @Query("DELETE FROM video_bookmarks WHERE id = :bookmarkId")
    suspend fun deleteBookmarkById(bookmarkId: Long)
}
