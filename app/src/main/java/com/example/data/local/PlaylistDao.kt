package com.example.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

@Dao
interface PlaylistDao {
    @Query("SELECT * FROM playlists ORDER BY isSmart DESC, createdAtMs DESC")
    fun observeAllPlaylists(): Flow<List<PlaylistEntity>>

    @Query("SELECT * FROM playlists WHERE id = :playlistId")
    fun observePlaylistById(playlistId: Long): Flow<PlaylistEntity?>

    @Query("SELECT * FROM playlists WHERE id = :playlistId")
    suspend fun getPlaylistById(playlistId: Long): PlaylistEntity?

    @Query(
        """
        SELECT v.* FROM videos v
        INNER JOIN playlist_videos pv ON v.id = pv.videoId
        WHERE pv.playlistId = :playlistId
        ORDER BY pv.sortOrder ASC, pv.addedAtMs ASC
        """
    )
    fun observeVideosForManualPlaylist(playlistId: Long): Flow<List<VideoEntity>>

    @Query("SELECT * FROM playlist_videos ORDER BY sortOrder ASC, addedAtMs ASC")
    fun observeAllCrossRefs(): Flow<List<PlaylistVideoCrossRef>>

    @Query("SELECT COALESCE(MAX(sortOrder), -1) FROM playlist_videos WHERE playlistId = :playlistId")
    suspend fun getMaxSortOrder(playlistId: Long): Int

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertPlaylist(playlist: PlaylistEntity): Long

    @Update
    suspend fun updatePlaylist(playlist: PlaylistEntity)

    @Query("DELETE FROM playlists WHERE id = :playlistId")
    suspend fun deletePlaylistById(playlistId: Long)

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertCrossRefs(refs: List<PlaylistVideoCrossRef>)

    @Query("DELETE FROM playlist_videos WHERE playlistId = :playlistId AND videoId = :videoId")
    suspend fun removeVideoFromPlaylist(playlistId: Long, videoId: Long)

    @Query("UPDATE playlist_videos SET sortOrder = :sortOrder WHERE playlistId = :playlistId AND videoId = :videoId")
    suspend fun updateSortOrder(playlistId: Long, videoId: Long, sortOrder: Int)

    @Transaction
    suspend fun reorderPlaylistVideos(playlistId: Long, orderedVideoIds: List<Long>) {
        orderedVideoIds.forEachIndexed { idx, videoId ->
            updateSortOrder(playlistId, videoId, idx)
        }
    }
}
