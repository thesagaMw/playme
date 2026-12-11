package com.example.data.local

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(
    tableName = "videos",
    indices = [Index(value = ["uriString"], unique = true)]
)
data class VideoEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val uriString: String,
    val displayName: String,
    val titleWithoutExt: String,
    val sourceOrigin: String,
    val sourcePath: String,
    val durationMs: Long,
    val width: Int,
    val height: Int,
    val sizeBytes: Long,
    val thumbnailPath: String? = null,
    val lastPositionMs: Long = 0L,
    val dateAddedMs: Long = System.currentTimeMillis(),
    val lastPlayedMs: Long = 0L,
    val isFavorite: Boolean = false
)
