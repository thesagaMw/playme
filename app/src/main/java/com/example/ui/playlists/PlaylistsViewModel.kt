package com.example.ui.playlists

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.example.data.local.PlaylistEntity
import com.example.data.local.VideoEntity
import com.example.data.repository.OriginSummary
import com.example.data.repository.PlaylistWithVideos
import com.example.data.repository.VideoLibraryRepository
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

data class PlaylistsUiState(
    val smartPlaylists: List<PlaylistWithVideos> = emptyList(),
    val manualPlaylists: List<PlaylistWithVideos> = emptyList(),
    val totalPlaylistCount: Int = 0,
    val allVideos: List<VideoEntity> = emptyList(),
    val originSummaries: List<OriginSummary> = emptyList(),
    val searchQuery: String = ""
)

class PlaylistsViewModel(
    private val repository: VideoLibraryRepository
) : ViewModel() {

    private val searchQuery = MutableStateFlow("")

    val uiState: StateFlow<PlaylistsUiState> = combine(
        repository.allPlaylistsWithVideos,
        repository.allVideos,
        repository.distinctOrigins,
        searchQuery
    ) { playlists, videos, origins, query ->
        val filteredPlaylists = if (query.isBlank()) {
            playlists
        } else {
            playlists.filter { item ->
                item.playlist.name.contains(query, ignoreCase = true) ||
                    item.playlist.nameFilterQuery.contains(query, ignoreCase = true) ||
                    item.origins.any { it.contains(query, ignoreCase = true) }
            }
        }

        PlaylistsUiState(
            smartPlaylists = filteredPlaylists.filter { it.playlist.isSmart },
            manualPlaylists = filteredPlaylists.filter { !it.playlist.isSmart },
            totalPlaylistCount = playlists.size,
            allVideos = videos,
            originSummaries = origins,
            searchQuery = query
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = PlaylistsUiState()
    )

    fun onSearchQueryChange(query: String) {
        searchQuery.value = query
    }

    fun observePlaylist(playlistId: Long): Flow<PlaylistWithVideos?> {
        return repository.observePlaylistWithVideos(playlistId)
    }

    fun createManualPlaylist(
        name: String,
        description: String,
        accentColorIndex: Int,
        videoIds: List<Long>
    ) {
        if (name.isBlank()) return
        viewModelScope.launch {
            repository.createManualPlaylist(name, description, accentColorIndex, videoIds)
        }
    }

    fun createSmartPlaylist(
        name: String,
        description: String,
        nameFilterQuery: String,
        selectedOrigins: List<String>,
        accentColorIndex: Int
    ) {
        if (name.isBlank()) return
        viewModelScope.launch {
            repository.createSmartPlaylist(
                name = name,
                description = description,
                nameFilterQuery = nameFilterQuery,
                selectedOrigins = selectedOrigins,
                accentColorIndex = accentColorIndex
            )
        }
    }

    fun updatePlaylist(
        playlist: PlaylistEntity,
        name: String,
        description: String,
        nameFilterQuery: String,
        selectedOrigins: List<String>,
        accentColorIndex: Int
    ) {
        if (name.isBlank()) return
        viewModelScope.launch {
            repository.updatePlaylist(
                playlist = playlist,
                name = name,
                description = description,
                nameFilterQuery = nameFilterQuery,
                selectedOrigins = selectedOrigins,
                accentColorIndex = accentColorIndex
            )
        }
    }

    fun deletePlaylist(playlistId: Long) {
        viewModelScope.launch {
            repository.deletePlaylist(playlistId)
        }
    }

    fun addVideosToPlaylist(playlistId: Long, videoIds: List<Long>) {
        viewModelScope.launch {
            repository.addVideosToPlaylist(playlistId, videoIds)
        }
    }

    fun removeVideoFromPlaylist(playlistId: Long, videoId: Long) {
        viewModelScope.launch {
            repository.removeVideoFromPlaylist(playlistId, videoId)
        }
    }

    fun moveVideo(playlistId: Long, videos: List<VideoEntity>, fromIndex: Int, toIndex: Int) {
        viewModelScope.launch {
            repository.moveVideoInPlaylist(playlistId, videos, fromIndex, toIndex)
        }
    }

    fun removeVideoFromLibrary(videoId: Long) {
        viewModelScope.launch {
            repository.deleteVideos(listOf(videoId))
        }
    }

    companion object {
        fun provideFactory(repository: VideoLibraryRepository): ViewModelProvider.Factory =
            viewModelFactory {
                initializer { PlaylistsViewModel(repository) }
            }
    }
}
