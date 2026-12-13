package com.example.ui.playlists

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.ArrowDownward
import androidx.compose.material.icons.rounded.ArrowUpward
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedIconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil.compose.AsyncImage
import com.example.data.local.VideoEntity
import com.example.ui.components.CompactSearchField
import com.example.ui.library.MiniReplayOverlayHost
import com.example.ui.library.VideoThumbnailWithPreview
import com.example.ui.library.rememberThumbnailPreviewController
import com.example.ui.theme.PlaylistAccents
import com.example.util.formatDuration

@OptIn(ExperimentalLayoutApi::class, ExperimentalMaterial3Api::class)
@Composable
fun PlaylistDetailScreen(
    playlistId: Long,
    viewModel: PlaylistsViewModel,
    onBack: () -> Unit,
    onPlayQueue: (videos: List<VideoEntity>, startIndex: Int, title: String) -> Unit,
    modifier: Modifier = Modifier
) {
    val playlistFlow = remember(playlistId) { viewModel.observePlaylist(playlistId) }
    val item by playlistFlow.collectAsStateWithLifecycle(initialValue = null)
    val allState by viewModel.uiState.collectAsStateWithLifecycle()

    var localFilter by remember { mutableStateOf("") }
    var showEditSheet by remember { mutableStateOf(false) }
    var showAddVideosSheet by remember { mutableStateOf(false) }
    val previewController = rememberThumbnailPreviewController()
    val lifecycleOwner = androidx.lifecycle.compose.LocalLifecycleOwner.current
    androidx.compose.runtime.DisposableEffect(lifecycleOwner) {
        val observer = androidx.lifecycle.LifecycleEventObserver { _, event ->
            if (event == androidx.lifecycle.Lifecycle.Event.ON_PAUSE) {
                previewController.stop()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    val detail = item
    if (detail == null) {
        Box(modifier = modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text("Playlist not found", style = MaterialTheme.typography.titleMedium)
                Spacer(modifier = Modifier.height(8.dp))
                TextButton(onClick = onBack) { Text("Go Back") }
            }
        }
        return
    }

    val accent = PlaylistAccents[detail.playlist.accentColorIndex.coerceIn(0, PlaylistAccents.lastIndex)]
    val displayedVideos = remember(detail.videos, localFilter) {
        if (localFilter.isBlank()) detail.videos
        else detail.videos.filter {
            it.displayName.contains(localFilter, ignoreCase = true) ||
                it.sourceOrigin.contains(localFilter, ignoreCase = true)
        }
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .padding(horizontal = 16.dp)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            IconButton(
                onClick = onBack,
                modifier = Modifier.testTag("playlist_detail_back")
            ) {
                Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back")
            }

            Row {
                if (!detail.playlist.isSmart) {
                    FilledTonalIconButton(
                        onClick = { showAddVideosSheet = true },
                        modifier = Modifier.testTag("playlist_add_videos_button")
                    ) {
                        Icon(Icons.Rounded.Add, contentDescription = "Add videos to playlist")
                    }
                    Spacer(modifier = Modifier.width(4.dp))
                }
                IconButton(
                    onClick = { showEditSheet = true },
                    modifier = Modifier.testTag("playlist_edit_button")
                ) {
                    Icon(Icons.Rounded.Edit, contentDescription = "Edit playlist")
                }
            }
        }

        // Hero Header Card
        Surface(
            shape = RoundedCornerShape(20.dp),
            color = MaterialTheme.colorScheme.surface,
            border = BorderStroke(1.dp, accent.copy(alpha = 0.45f)),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    if (detail.playlist.isSmart) {
                        Surface(
                            shape = RoundedCornerShape(8.dp),
                            color = MaterialTheme.colorScheme.secondaryContainer
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Icon(
                                    Icons.Rounded.AutoAwesome,
                                    contentDescription = null,
                                    modifier = Modifier.size(14.dp),
                                    tint = MaterialTheme.colorScheme.secondary
                                )
                                Text(
                                    text = "SMART RULE",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSecondaryContainer
                                )
                            }
                        }
                    }
                    Text(
                        text = "${detail.videos.size} videos • ${formatDuration(detail.totalDurationMs)}",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }

                Text(
                    text = detail.playlist.name,
                    style = MaterialTheme.typography.headlineMedium
                )

                if (detail.playlist.description.isNotBlank()) {
                    Text(
                        text = detail.playlist.description,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }

                if (detail.playlist.isSmart) {
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        if (detail.playlist.nameFilterQuery.isNotBlank()) {
                            Surface(
                                shape = RoundedCornerShape(8.dp),
                                color = accent.copy(alpha = 0.16f)
                            ) {
                                Text(
                                    text = "Name contains \"${detail.playlist.nameFilterQuery}\"",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = accent,
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                                )
                            }
                        }
                        detail.origins.forEach { origin ->
                            Surface(
                                shape = RoundedCornerShape(8.dp),
                                color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.7f)
                            ) {
                                Text(
                                    text = "From: $origin",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSecondaryContainer,
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                                )
                            }
                        }
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    FilledIconButton(
                        enabled = displayedVideos.isNotEmpty(),
                        onClick = {
                            onPlayQueue(displayedVideos, 0, detail.playlist.name)
                        },
                        modifier = Modifier.testTag("playlist_play_all_button")
                    ) {
                        Icon(Icons.Rounded.PlayArrow, contentDescription = "Play all")
                    }
                    OutlinedIconButton(
                        enabled = displayedVideos.size > 1,
                        onClick = {
                            onPlayQueue(displayedVideos.shuffled(), 0, "${detail.playlist.name} (Shuffle)")
                        },
                        modifier = Modifier.testTag("playlist_shuffle_button")
                    ) {
                        Icon(Icons.Rounded.Shuffle, contentDescription = "Shuffle playlist")
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(10.dp))

        if (detail.videos.isNotEmpty()) {
            CompactSearchField(
                value = localFilter,
                onValueChange = { localFilter = it },
                placeholder = "Filter inside playlist by name or origin...",
                modifier = Modifier.fillMaxWidth()
            )
            Spacer(modifier = Modifier.height(10.dp))
        }

        if (displayedVideos.isEmpty()) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = if (detail.playlist.isSmart) {
                        "No imported videos match this playlist's name or origin rules yet."
                    } else {
                        "This playlist is empty. Tap + above to add videos from your library."
                    },
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        } else {
            LazyColumn(
                contentPadding = PaddingValues(bottom = 24.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.weight(1f)
            ) {
                itemsIndexed(displayedVideos, key = { _, v -> v.id }) { index, video ->
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = MaterialTheme.colorScheme.surface,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(14.dp))
                            .clickable {
                                previewController.stop()
                                val currentList = displayedVideos
                                val resolvedIdx = currentList.indexOfFirst { it.id == video.id }
                                val queue = if (resolvedIdx >= 0) currentList else listOf(video)
                                onPlayQueue(queue, resolvedIdx.coerceAtLeast(0), detail.playlist.name)
                            }
                    ) {
                        Row(
                            modifier = Modifier.padding(10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            VideoThumbnailWithPreview(
                                video = video,
                                previewController = previewController,
                                modifier = Modifier
                                    .width(96.dp)
                                    .aspectRatio(16f / 9f)
                                    .clip(RoundedCornerShape(9.dp))
                            )
                            Spacer(modifier = Modifier.width(10.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = video.displayName,
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.SemiBold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = "${video.sourceOrigin} • ${formatDuration(video.durationMs)}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.secondary
                                )
                            }
                            if (!detail.playlist.isSmart && localFilter.isBlank()) {
                                if (index > 0) {
                                    IconButton(
                                        onClick = {
                                            viewModel.moveVideo(detail.playlist.id, detail.videos, index, index - 1)
                                        }
                                    ) {
                                        Icon(Icons.Rounded.ArrowUpward, contentDescription = "Move up", modifier = Modifier.size(18.dp))
                                    }
                                }
                                if (index < detail.videos.lastIndex) {
                                    IconButton(
                                        onClick = {
                                            viewModel.moveVideo(detail.playlist.id, detail.videos, index, index + 1)
                                        }
                                    ) {
                                        Icon(Icons.Rounded.ArrowDownward, contentDescription = "Move down", modifier = Modifier.size(18.dp))
                                    }
                                }
                                IconButton(
                                    onClick = {
                                        viewModel.removeVideoFromPlaylist(detail.playlist.id, video.id)
                                    }
                                ) {
                                    Icon(
                                        Icons.Rounded.Close,
                                        contentDescription = "Remove from playlist",
                                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    if (showEditSheet) {
        CreateEditPlaylistSheet(
            allVideos = allState.allVideos,
            originSummaries = allState.originSummaries,
            editingPlaylist = detail.playlist,
            initialOrigins = detail.origins,
            initialNameQuery = detail.playlist.nameFilterQuery,
            onDismiss = { showEditSheet = false },
            onConfirmManual = { name, desc, accentIdx, _ ->
                viewModel.updatePlaylist(detail.playlist, name, desc, "", emptyList(), accentIdx)
            },
            onConfirmSmart = { name, desc, query, origins, accentIdx ->
                viewModel.updatePlaylist(detail.playlist, name, desc, query, origins, accentIdx)
            }
        )
    }

    if (showAddVideosSheet) {
        val existingIds = detail.videos.map { it.id }.toSet()
        val candidates = allState.allVideos.filter { it.id !in existingIds }
        var picked by remember { mutableStateOf(emptySet<Long>()) }
        var search by remember { mutableStateOf("") }

        ModalBottomSheet(onDismissRequest = { showAddVideosSheet = false }) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text("Add Videos to ${detail.playlist.name}", style = MaterialTheme.typography.titleLarge)
                OutlinedTextField(
                    value = search,
                    onValueChange = { search = it },
                    placeholder = { Text("Filter by name or origin...") },
                    leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )

                val filtered = candidates.filter {
                    search.isBlank() ||
                        it.displayName.contains(search, ignoreCase = true) ||
                        it.sourceOrigin.contains(search, ignoreCase = true)
                }

                if (filtered.isEmpty()) {
                    Text(
                        text = "All library videos are already in this playlist (or none match).",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(vertical = 16.dp)
                    )
                } else {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(max = 280.dp)
                            .verticalScroll(rememberScrollState()),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        filtered.forEach { v ->
                            val checked = v.id in picked
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(10.dp))
                                    .clickable {
                                        picked = if (checked) picked - v.id else picked + v.id
                                    }
                                    .padding(vertical = 6.dp, horizontal = 4.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Checkbox(checked = checked, onCheckedChange = null)
                                Spacer(modifier = Modifier.width(6.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(v.displayName, style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    Text("${v.sourceOrigin} • ${formatDuration(v.durationMs)}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                            }
                        }
                    }
                }

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(bottom = 16.dp),
                    horizontalArrangement = Arrangement.End
                ) {
                    TextButton(onClick = { showAddVideosSheet = false }) { Text("Cancel") }
                    Spacer(modifier = Modifier.width(8.dp))
                    Button(
                        enabled = picked.isNotEmpty(),
                        onClick = {
                            viewModel.addVideosToPlaylist(detail.playlist.id, picked.toList())
                            showAddVideosSheet = false
                        }
                    ) {
                        Text("Add (${picked.size})")
                    }
                }
            }
        }
    }

    MiniReplayOverlayHost(
        previewController = previewController,
        onOpenFullPlayer = { video ->
            val idx = displayedVideos.indexOfFirst { it.id == video.id }
            val queue = if (idx >= 0) displayedVideos else listOf(video)
            onPlayQueue(queue, idx.coerceAtLeast(0), detail.playlist.name)
        },
        onRemoveMissingVideo = { video ->
            viewModel.removeVideoFromLibrary(video.id)
        }
    )
}
