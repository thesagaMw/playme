package com.example.data.local

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "playlists")
data class PlaylistEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val name: String,
    val description: String = "",
    val isSmart: Boolean = false,
    val nameFilterQuery: String = "",
    val originsJson: String = "[]",
    val accentColorIndex: Int = 0,
    val createdAtMs: Long = System.currentTimeMillis()
)
