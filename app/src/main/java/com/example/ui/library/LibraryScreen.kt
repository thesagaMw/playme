package com.example.ui.library

import android.app.Activity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.PlaylistAdd
import androidx.compose.material.icons.automirrored.rounded.Sort
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.FavoriteBorder
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.GridView
import androidx.compose.material.icons.rounded.HourglassTop
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.PhotoLibrary
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.SortByAlpha
import androidx.compose.material.icons.rounded.SwapVert
import androidx.compose.material.icons.rounded.Timelapse
import androidx.compose.material.icons.rounded.VideoLibrary
import androidx.compose.material.icons.rounded.ViewList
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil.compose.AsyncImage
import com.example.R
import com.example.data.local.VideoEntity
import com.example.data.preferences.VideoSortOrder
import com.example.ui.components.CompactSearchField
import com.example.ui.components.StyledDropdownDivider
import com.example.ui.components.StyledDropdownMenu
import com.example.ui.components.StyledDropdownMenuItem
import com.example.ui.playlists.AddToPlaylistSheet
import com.example.ui.playlists.CreateEditPlaylistSheet
import com.example.util.formatDuration
import com.example.util.formatFileSize

@Composable
fun LibraryScreen(
    viewModel: LibraryViewModel,
    snackbarHostState: SnackbarHostState,
    onPlayQueue: (videos: List<VideoEntity>, startIndex: Int, title: String) -> Unit,
    modifier: Modifier = Modifier
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()

    val permissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission(),
        onResult = { granted ->
            viewModel.onPermissionResult(granted)
        }
    )

    val galleryPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickMultipleVisualMedia(),
        onResult = { uris ->
            if (uris.isNotEmpty()) {
                viewModel.importVideos(uris)
            }
        }
    )

    val documentPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenMultipleDocuments(),
        onResult = { uris ->
            if (uris.isNotEmpty()) {
                viewModel.importVideos(uris)
            }
        }
    )

    val deleteApprovalLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartIntentSenderForResult(),
        onResult = { result ->
            viewModel.onSystemDeleteResult(result.resultCode == Activity.RESULT_OK)
        }
    )

    LaunchedEffect(state.pendingDeleteApproval) {
        val approval = state.pendingDeleteApproval ?: return@LaunchedEffect
        runCatching {
            deleteApprovalLauncher.launch(IntentSenderRequest.Builder(approval.intentSender).build())
        }.onFailure {
            viewModel.onSystemDeleteResult(false)
        }
    }

    // Auto-request permission on first launch to automatically scan local videos
    LaunchedEffect(state.hasScanPermission, state.hasRequestedPermissionOnce) {
        if (!state.hasScanPermission && !state.hasRequestedPermissionOnce) {
            viewModel.markPermissionRequested()
            permissionLauncher.launch(viewModel.requiredVideoPermission())
        }
    }

    val previewController = rememberThumbnailPreviewController()

    // Re-sync local device videos whenever returning to the app; stop inline preview when leaving
    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                viewModel.syncOnResume()
            } else if (event == Lifecycle.Event.ON_PAUSE) {
                previewController.stop()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    var showSortMenu by remember { mutableStateOf(false) }
    var showImportMenu by remember { mutableStateOf(false) }
    var playlistTargetIds by remember { mutableStateOf<List<Long>?>(null) }
    var showCreatePlaylistSheet by remember { mutableStateOf(false) }
    var createSmartFromFilter by remember { mutableStateOf(false) }
    var createWithVideoIds by remember { mutableStateOf<Set<Long>>(emptySet()) }
    var editingVideo by remember { mutableStateOf<VideoEntity?>(null) }

    LaunchedEffect(state.statusMessage) {
        val msg = state.statusMessage ?: return@LaunchedEffect
        snackbarHostState.showSnackbar(msg)
        viewModel.clearStatusMessage()
    }

    val isMultiSelect = state.selectedVideoIds.isNotEmpty()
    val hasActiveFilter = state.searchQuery.isNotBlank() || state.selectedOrigin != null

    Column(
        modifier = modifier
            .fillMaxSize()
            .padding(horizontal = 16.dp)
    ) {
        Spacer(modifier = Modifier.height(10.dp))

        // Header Row
        if (isMultiSelect) {
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.7f),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        IconButton(onClick = viewModel::clearSelection) {
                            Icon(Icons.Rounded.Close, contentDescription = "Clear selection")
                        }
                        Text(
                            text = "${state.selectedVideoIds.size} selected",
                            style = MaterialTheme.typography.titleMedium
                        )
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        IconButton(
                            onClick = { playlistTargetIds = state.selectedVideoIds.toList() },
                            modifier = Modifier.testTag("batch_add_playlist_button")
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Rounded.PlaylistAdd,
                                contentDescription = "Add selected to playlist"
                            )
                        }
                        IconButton(
                            onClick = viewModel::requestDeleteSelectedVideos,
                            modifier = Modifier.testTag("batch_delete_button")
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.DeleteOutline,
                                contentDescription = "Delete selected videos from device",
                                tint = MaterialTheme.colorScheme.error
                            )
                        }
                    }
                }
            }
        } else {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column {
                    Text(
                        text = stringResource(R.string.app_name),
                        style = MaterialTheme.typography.headlineMedium,
                        color = MaterialTheme.colorScheme.onBackground
                    )
                    Text(
                        text = if (!state.isCacheLoaded || (state.isScanning && state.allVideos.isEmpty())) {
                            "Loading local library..."
                        } else {
                            "${state.allVideos.size} local video${if (state.allVideos.size == 1) "" else "s"} • ${state.originSummaries.size} origin${if (state.originSummaries.size == 1) "" else "s"}"
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }

                // Show top-bar import/rescan actions only when videos exist (avoids duplicating empty-state CTAs)
                if (state.allVideos.isNotEmpty()) {
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        if (state.hasScanPermission) {
                            IconButton(
                                onClick = { viewModel.scanLocalVideos(showUpToDateMessage = true) },
                                modifier = Modifier.testTag("rescan_videos_button")
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Refresh,
                                    contentDescription = "Rescan local videos",
                                    tint = MaterialTheme.colorScheme.secondary
                                )
                            }
                        }

                        Box {
                            FilledTonalIconButton(
                                onClick = { showImportMenu = true },
                                modifier = Modifier.testTag("import_menu_button")
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Add,
                                    contentDescription = "Add videos"
                                )
                            }
                            StyledDropdownMenu(
                                expanded = showImportMenu,
                                onDismissRequest = { showImportMenu = false },
                                header = "Add videos"
                            ) {
                                if (!state.hasScanPermission) {
                                    StyledDropdownMenuItem(
                                        text = "Scan Device Videos",
                                        leadingIcon = Icons.Rounded.VideoLibrary,
                                        onClick = {
                                            showImportMenu = false
                                            permissionLauncher.launch(viewModel.requiredVideoPermission())
                                        }
                                    )
                                }
                                StyledDropdownMenuItem(
                                    text = "Pick from Gallery",
                                    leadingIcon = Icons.Rounded.PhotoLibrary,
                                    onClick = {
                                        showImportMenu = false
                                        galleryPickerLauncher.launch(
                                            PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.VideoOnly)
                                        )
                                    }
                                )
                                StyledDropdownMenuItem(
                                    text = "Browse Files & Folders",
                                    leadingIcon = Icons.Rounded.FolderOpen,
                                    onClick = {
                                        showImportMenu = false
                                        documentPickerLauncher.launch(arrayOf("video/*"))
                                    }
                                )
                            }
                        }
                    }
                }
            }
        }

        if (state.isImporting || state.isScanning) {
            Spacer(modifier = Modifier.height(8.dp))
            LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
        }

        Spacer(modifier = Modifier.height(12.dp))

        if (!state.isCacheLoaded && state.allVideos.isEmpty()) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(bottom = 24.dp),
                contentAlignment = Alignment.Center
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    CircularProgressIndicator(modifier = Modifier.size(36.dp))
                    Spacer(modifier = Modifier.height(12.dp))
                    Text(
                        text = "Loading video library...",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        } else if (state.allVideos.isEmpty()) {
            // Empty Library State
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(bottom = 24.dp),
                contentAlignment = Alignment.Center
            ) {
                Surface(
                    shape = RoundedCornerShape(24.dp),
                    color = MaterialTheme.colorScheme.surface,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(22.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Image(
                            painter = painterResource(id = R.drawable.img_empty_cinema_1796950925395),
                            contentDescription = "Cinema vault illustration",
                            contentScale = ContentScale.Crop,
                            modifier = Modifier
                                .fillMaxWidth()
                                .aspectRatio(16f / 9f)
                                .clip(RoundedCornerShape(16.dp))
                        )
                        Spacer(modifier = Modifier.height(18.dp))
                        Text(
                            text = stringResource(R.string.empty_library_title),
                            style = MaterialTheme.typography.headlineSmall,
                            textAlign = TextAlign.Center
                        )
                        Spacer(modifier = Modifier.height(8.dp))
                        Text(
                            text = stringResource(R.string.empty_library_subtitle),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            textAlign = TextAlign.Center
                        )
                        Spacer(modifier = Modifier.height(20.dp))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Button(
                                onClick = {
                                    if (state.hasScanPermission) {
                                        viewModel.scanLocalVideos(showUpToDateMessage = true)
                                    } else {
                                        permissionLauncher.launch(viewModel.requiredVideoPermission())
                                    }
                                },
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("empty_scan_cta")
                            ) {
                                Icon(Icons.Rounded.Refresh, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(if (state.hasScanPermission) "Scan Device" else "Scan Videos")
                            }
                            OutlinedButton(
                                onClick = {
                                    galleryPickerLauncher.launch(
                                        PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.VideoOnly)
                                    )
                                },
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("empty_gallery_cta")
                            ) {
                                Icon(Icons.Rounded.PhotoLibrary, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("Gallery")
                            }
                        }
                        Spacer(modifier = Modifier.height(6.dp))
                        TextButton(
                            onClick = { documentPickerLauncher.launch(arrayOf("video/*")) },
                            modifier = Modifier.testTag("empty_files_cta")
                        ) {
                            Icon(Icons.Rounded.FolderOpen, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Or browse local folders")
                        }
                    }
                }
            }
        } else {
            // Search by actual name / origin + View/Sort controls
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                CompactSearchField(
                    value = state.searchQuery,
                    onValueChange = viewModel::onSearchQueryChange,
                    placeholder = "Filter by video name or origin...",
                    modifier = Modifier
                        .weight(1f)
                        .testTag("library_search_input")
                )

                Box {
                    IconButton(
                        onClick = { showSortMenu = true },
                        modifier = Modifier.testTag("library_sort_button")
                    ) {
                        Icon(Icons.AutoMirrored.Rounded.Sort, contentDescription = "Sort videos")
                    }
                    StyledDropdownMenu(
                        expanded = showSortMenu,
                        onDismissRequest = { showSortMenu = false },
                        header = "Sort library"
                    ) {
                        VideoSortOrder.entries.forEach { order ->
                            StyledDropdownMenuItem(
                                text = order.label,
                                leadingIcon = sortOrderIcon(order),
                                selected = state.sortOrder == order,
                                onClick = {
                                    viewModel.setSortOrder(order)
                                    showSortMenu = false
                                },
                                modifier = Modifier.testTag("library_sort_${order.name.lowercase()}")
                            )
                        }
                    }
                }

                IconButton(
                    onClick = viewModel::toggleGridMode,
                    modifier = Modifier.testTag("library_layout_toggle")
                ) {
                    Icon(
                        imageVector = if (state.isGridMode) Icons.Rounded.ViewList else Icons.Rounded.GridView,
                        contentDescription = "Toggle Grid or List view"
                    )
                }
            }

            Spacer(modifier = Modifier.height(10.dp))

            // Origin / Source Filter Chips ("where they came from")
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                FilterChip(
                    selected = state.selectedOrigin == null && !state.favoritesOnly,
                    onClick = {
                        viewModel.onOriginSelect(null)
                        if (state.favoritesOnly) viewModel.toggleFavoritesOnly()
                    },
                    label = { Text("All (${state.allVideos.size})") }
                )

                FilterChip(
                    selected = state.favoritesOnly,
                    onClick = viewModel::toggleFavoritesOnly,
                    leadingIcon = {
                        Icon(
                            imageVector = Icons.Rounded.Favorite,
                            contentDescription = null,
                            modifier = Modifier.size(15.dp)
                        )
                    },
                    label = { Text("Favorites") }
                )

                state.originSummaries.forEach { summary ->
                    FilterChip(
                        selected = state.selectedOrigin == summary.origin,
                        onClick = { viewModel.onOriginSelect(summary.origin) },
                        label = { Text("${summary.origin} (${summary.count})") },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = MaterialTheme.colorScheme.secondaryContainer,
                            selectedLabelColor = MaterialTheme.colorScheme.onSecondaryContainer
                        ),
                        modifier = Modifier.testTag("origin_chip_${summary.origin}")
                    )
                }
            }

            // One-tap Save Filter as Smart Playlist Banner
            AnimatedVisibility(visible = hasActiveFilter) {
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.55f),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.secondary.copy(alpha = 0.4f)),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 8.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .clickable {
                            createSmartFromFilter = true
                            createWithVideoIds = emptySet()
                            showCreatePlaylistSheet = true
                        }
                        .testTag("save_filter_smart_playlist_banner")
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.AutoAwesome,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.secondary,
                                modifier = Modifier.size(18.dp)
                            )
                            Text(
                                text = "Save this filter (${state.filteredVideos.size} videos) as a Smart Playlist",
                                style = MaterialTheme.typography.labelLarge,
                                color = MaterialTheme.colorScheme.onSecondaryContainer,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        Text(
                            text = "Save",
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.secondary
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(10.dp))

            // Video List or Grid
            if (state.filteredVideos.isEmpty()) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f),
                    contentAlignment = Alignment.Center
                ) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(
                            text = "No videos match this filter",
                            style = MaterialTheme.typography.titleMedium
                        )
                        Spacer(modifier = Modifier.height(6.dp))
                        TextButton(onClick = {
                            viewModel.onSearchQueryChange("")
                            viewModel.onOriginSelect(null)
                            if (state.favoritesOnly) viewModel.toggleFavoritesOnly()
                        }) {
                            Text("Reset Filters")
                        }
                    }
                }
            } else if (state.isGridMode) {
                LazyVerticalGrid(
                    columns = GridCells.Adaptive(minSize = 160.dp),
                    contentPadding = PaddingValues(bottom = 24.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    itemsIndexed(
                        items = state.filteredVideos,
                        key = { _, v -> v.id }
                    ) { _, video ->
                        VideoGridCard(
                            video = video,
                            isSelected = video.id in state.selectedVideoIds,
                            previewController = previewController,
                            onClick = {
                                if (isMultiSelect) {
                                    viewModel.toggleSelection(video.id)
                                } else {
                                    previewController.stop()
                                    val currentList = state.filteredVideos
                                    val resolvedIdx = currentList.indexOfFirst { it.id == video.id }
                                    val queue = if (resolvedIdx >= 0) currentList else listOf(video)
                                    val title = state.selectedOrigin ?: "Library"
                                    onPlayQueue(queue, resolvedIdx.coerceAtLeast(0), title)
                                }
                            },
                            onLongClick = { viewModel.toggleSelection(video.id) }
                        )
                    }
                }
            } else {
                LazyColumn(
                    contentPadding = PaddingValues(bottom = 24.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    val lastPlayed = state.lastPlayedVideo
                    if (!hasActiveFilter && !state.favoritesOnly && lastPlayed != null) {
                        item(key = "continue_watching") {
                            ContinueWatchingCard(
                                video = lastPlayed,
                                onResume = {
                                    previewController.stop()
                                    val currentList = state.filteredVideos
                                    val idx = currentList.indexOfFirst { it.id == lastPlayed.id }
                                    val queue = if (idx >= 0) currentList else listOf(lastPlayed)
                                    onPlayQueue(queue, idx.coerceAtLeast(0), "Library")
                                }
                            )
                        }
                    }

                    itemsIndexed(
                        items = state.filteredVideos,
                        key = { _, v -> v.id }
                    ) { _, video ->
                        VideoListCard(
                            video = video,
                            isSelected = video.id in state.selectedVideoIds,
                            previewController = previewController,
                            onClick = {
                                if (isMultiSelect) {
                                    viewModel.toggleSelection(video.id)
                                } else {
                                    previewController.stop()
                                    val currentList = state.filteredVideos
                                    val resolvedIdx = currentList.indexOfFirst { it.id == video.id }
                                    val queue = if (resolvedIdx >= 0) currentList else listOf(video)
                                    val title = state.selectedOrigin ?: "Library"
                                    onPlayQueue(queue, resolvedIdx.coerceAtLeast(0), title)
                                }
                            },
                            onLongClick = { viewModel.toggleSelection(video.id) },
                            onToggleFavorite = { viewModel.toggleFavorite(video) },
                            onAddToPlaylist = { playlistTargetIds = listOf(video.id) },
                            onEditMeta = { editingVideo = video },
                            onDelete = { viewModel.requestDeleteVideos(listOf(video)) }
                        )
                    }
                }
            }
        }
    }

    // Add to Playlist Sheet
    playlistTargetIds?.let { targetIds ->
        AddToPlaylistSheet(
            manualPlaylists = state.playlists.filter { !it.playlist.isSmart },
            onSelectPlaylist = { playlistId ->
                viewModel.addVideosToPlaylist(playlistId, targetIds)
            },
            onCreateNewPlaylist = {
                createSmartFromFilter = false
                createWithVideoIds = targetIds.toSet()
                showCreatePlaylistSheet = true
            },
            onDismiss = { playlistTargetIds = null }
        )
    }

    // Create Playlist Sheet (either Smart from Filter or Manual with selected videos)
    if (showCreatePlaylistSheet) {
        CreateEditPlaylistSheet(
            allVideos = state.allVideos,
            originSummaries = state.originSummaries,
            initialOrigins = if (createSmartFromFilter) listOfNotNull(state.selectedOrigin) else emptyList(),
            initialNameQuery = if (createSmartFromFilter) state.searchQuery else "",
            initialIsSmart = createSmartFromFilter,
            preselectedVideoIds = createWithVideoIds,
            onDismiss = { showCreatePlaylistSheet = false },
            onConfirmManual = { name, desc, accent, ids ->
                viewModel.createPlaylistWithVideos(name, desc, accent, ids)
            },
            onConfirmSmart = { name, desc, query, origins, accent ->
                viewModel.createSmartPlaylist(
                    name = name,
                    description = desc,
                    nameFilterQuery = query,
                    selectedOrigins = origins,
                    accentIndex = accent
                )
            }
        )
    }

    // Edit Video Name & Origin Dialog
    editingVideo?.let { video ->
        var nameInput by remember(video.id) { mutableStateOf(video.displayName) }
        var originInput by remember(video.id) { mutableStateOf(video.sourceOrigin) }
        AlertDialog(
            onDismissRequest = { editingVideo = null },
            title = { Text("Edit Video Name & Origin") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    OutlinedTextField(
                        value = nameInput,
                        onValueChange = { nameInput = it },
                        label = { Text("Video Name") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = originInput,
                        onValueChange = { originInput = it },
                        label = { Text("Where it came from (Origin)") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            },
            confirmButton = {
                Button(
                    enabled = nameInput.isNotBlank(),
                    onClick = {
                        viewModel.updateVideoNameAndOrigin(video.id, nameInput, originInput)
                        editingVideo = null
                    }
                ) {
                    Text("Save")
                }
            },
            dismissButton = {
                TextButton(onClick = { editingVideo = null }) {
                    Text("Cancel")
                }
            }
        )
    }

    state.confirmDeleteVideos?.let { targets ->
        AlertDialog(
            onDismissRequest = viewModel::dismissInAppDeleteConfirmation,
            title = {
                Text(
                    if (targets.size == 1) "Delete video from device?"
                    else "Delete ${targets.size} videos from device?"
                )
            },
            text = {
                Text(
                    if (targets.size == 1) {
                        "This permanently deletes \"${targets.first().titleWithoutExt}\" from your device, not just from PlayMe."
                    } else {
                        "This permanently deletes these ${targets.size} video files from your device, not just from PlayMe."
                    }
                )
            },
            confirmButton = {
                TextButton(
                    onClick = viewModel::confirmPendingInAppDelete,
                    modifier = Modifier.testTag("confirm_device_delete_button")
                ) {
                    Text("Delete", color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = {
                TextButton(onClick = viewModel::dismissInAppDeleteConfirmation) {
                    Text("Cancel")
                }
            }
        )
    }

    MiniReplayOverlayHost(
        previewController = previewController,
        onOpenFullPlayer = { video ->
            val idx = state.filteredVideos.indexOfFirst { it.id == video.id }
            val queue = if (idx >= 0) state.filteredVideos else listOf(video)
            val startIdx = idx.coerceAtLeast(0)
            val title = state.selectedOrigin ?: "Library"
            onPlayQueue(queue, startIdx, title)
        },
        onRemoveMissingVideo = { video ->
            viewModel.removeMissingVideo(video.id)
        }
    )
}

@Composable
private fun ContinueWatchingCard(
    video: VideoEntity,
    onResume: () -> Unit
) {
    val progress = if (video.durationMs > 0L) {
        (video.lastPositionMs.toFloat() / video.durationMs.toFloat()).coerceIn(0f, 1f)
    } else 0f

    Surface(
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surface,
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .clickable(onClick = onResume)
            .testTag("continue_watching_card")
    ) {
        Row(
            modifier = Modifier.padding(12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .width(116.dp)
                    .aspectRatio(16f / 9f)
                    .clip(RoundedCornerShape(12.dp))
                    .background(Color.Black)
            ) {
                AsyncImage(
                    model = video.thumbnailPath ?: video.uriString,
                    contentDescription = video.titleWithoutExt,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize()
                )
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(
                            Brush.verticalGradient(listOf(Color.Transparent, Color.Black.copy(alpha = 0.65f)))
                        )
                )
                Surface(
                    shape = CircleShape,
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier
                        .align(Alignment.Center)
                        .size(34.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.PlayArrow,
                        contentDescription = "Resume",
                        tint = MaterialTheme.colorScheme.onPrimary,
                        modifier = Modifier.padding(6.dp)
                    )
                }
                if (progress > 0f) {
                    LinearProgressIndicator(
                        progress = { progress },
                        modifier = Modifier
                            .align(Alignment.BottomCenter)
                            .fillMaxWidth()
                            .height(3.dp),
                        color = MaterialTheme.colorScheme.primary,
                        trackColor = Color.White.copy(alpha = 0.25f)
                    )
                }
            }
            Spacer(modifier = Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "CONTINUE WATCHING",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.primary
                )
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = video.titleWithoutExt,
                    style = MaterialTheme.typography.titleMedium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = "${video.sourceOrigin} • ${formatDuration(video.lastPositionMs)} / ${formatDuration(video.durationMs)}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1
                )
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun VideoListCard(
    video: VideoEntity,
    isSelected: Boolean,
    previewController: ThumbnailPreviewController,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    onToggleFavorite: () -> Unit,
    onAddToPlaylist: () -> Unit,
    onEditMeta: () -> Unit,
    onDelete: () -> Unit
) {
    var showMenu by remember { mutableStateOf(false) }
    val progress = if (video.durationMs > 0L && video.lastPositionMs > 1500L) {
        (video.lastPositionMs.toFloat() / video.durationMs.toFloat()).coerceIn(0f, 1f)
    } else 0f

    Surface(
        shape = RoundedCornerShape(16.dp),
        color = if (isSelected) {
            MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f)
        } else {
            MaterialTheme.colorScheme.surface
        },
        border = if (isSelected) {
            BorderStroke(1.5.dp, MaterialTheme.colorScheme.primary)
        } else null,
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .combinedClickable(
                onClick = onClick,
                onLongClick = onLongClick
            )
            .testTag("video_card_${video.id}")
    ) {
        Row(
            modifier = Modifier.padding(10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            VideoThumbnailWithPreview(
                video = video,
                previewController = previewController,
                modifier = Modifier
                    .width(124.dp)
                    .aspectRatio(16f / 9f)
                    .clip(RoundedCornerShape(11.dp))
            ) {
                Surface(
                    shape = RoundedCornerShape(6.dp),
                    color = Color.Black.copy(alpha = 0.78f),
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .padding(5.dp)
                ) {
                    Text(
                        text = formatDuration(video.durationMs),
                        style = MaterialTheme.typography.labelSmall,
                        color = Color.White,
                        modifier = Modifier.padding(horizontal = 5.dp, vertical = 2.dp)
                    )
                }
                if (isSelected) {
                    Icon(
                        imageVector = Icons.Rounded.CheckCircle,
                        contentDescription = "Selected",
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier
                            .align(Alignment.TopStart)
                            .padding(5.dp)
                            .size(22.dp)
                    )
                }
                if (progress > 0f) {
                    LinearProgressIndicator(
                        progress = { progress },
                        modifier = Modifier
                            .align(Alignment.BottomCenter)
                            .fillMaxWidth()
                            .height(3.dp),
                        color = MaterialTheme.colorScheme.primary,
                        trackColor = Color.White.copy(alpha = 0.25f)
                    )
                }
            }

            Spacer(modifier = Modifier.width(12.dp))

            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = video.displayName,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(modifier = Modifier.height(6.dp))
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Surface(
                        shape = RoundedCornerShape(6.dp),
                        color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.75f)
                    ) {
                        Text(
                            text = video.sourceOrigin,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSecondaryContainer,
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                        )
                    }
                    if (video.width > 0 && video.height > 0) {
                        Text(
                            text = "${video.height}p",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Text(
                        text = formatFileSize(video.sizeBytes),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            Box {
                IconButton(onClick = { showMenu = true }) {
                    Icon(
                        imageVector = Icons.Rounded.MoreVert,
                        contentDescription = "Video options",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                StyledDropdownMenu(
                    expanded = showMenu,
                    onDismissRequest = { showMenu = false }
                ) {
                    StyledDropdownMenuItem(
                        text = "Add to Playlist",
                        leadingIcon = Icons.AutoMirrored.Rounded.PlaylistAdd,
                        onClick = {
                            showMenu = false
                            onAddToPlaylist()
                        }
                    )
                    StyledDropdownMenuItem(
                        text = if (video.isFavorite) "Remove Favorite" else "Mark Favorite",
                        leadingIcon = if (video.isFavorite) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder,
                        onClick = {
                            showMenu = false
                            onToggleFavorite()
                        }
                    )
                    StyledDropdownMenuItem(
                        text = "Edit Name / Origin",
                        leadingIcon = Icons.Rounded.Edit,
                        onClick = {
                            showMenu = false
                            onEditMeta()
                        }
                    )
                    StyledDropdownDivider()
                    StyledDropdownMenuItem(
                        text = "Delete Video",
                        leadingIcon = Icons.Rounded.DeleteOutline,
                        destructive = true,
                        onClick = {
                            showMenu = false
                            onDelete()
                        }
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun VideoGridCard(
    video: VideoEntity,
    isSelected: Boolean,
    previewController: ThumbnailPreviewController,
    onClick: () -> Unit,
    onLongClick: () -> Unit
) {
    val progress = if (video.durationMs > 0L && video.lastPositionMs > 1500L) {
        (video.lastPositionMs.toFloat() / video.durationMs.toFloat()).coerceIn(0f, 1f)
    } else 0f

    Surface(
        shape = RoundedCornerShape(16.dp),
        color = if (isSelected) {
            MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f)
        } else {
            MaterialTheme.colorScheme.surface
        },
        border = if (isSelected) {
            BorderStroke(1.5.dp, MaterialTheme.colorScheme.primary)
        } else null,
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .combinedClickable(
                onClick = onClick,
                onLongClick = onLongClick
            )
            .testTag("video_grid_card_${video.id}")
    ) {
        Column {
            VideoThumbnailWithPreview(
                video = video,
                previewController = previewController,
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(16f / 9f)
            ) {
                Surface(
                    shape = RoundedCornerShape(6.dp),
                    color = Color.Black.copy(alpha = 0.78f),
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .padding(6.dp)
                ) {
                    Text(
                        text = formatDuration(video.durationMs),
                        style = MaterialTheme.typography.labelSmall,
                        color = Color.White,
                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                    )
                }
                if (isSelected) {
                    Icon(
                        imageVector = Icons.Rounded.CheckCircle,
                        contentDescription = "Selected",
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier
                            .align(Alignment.TopStart)
                            .padding(6.dp)
                            .size(22.dp)
                    )
                } else if (video.isFavorite) {
                    Icon(
                        imageVector = Icons.Rounded.Favorite,
                        contentDescription = "Favorite",
                        tint = MaterialTheme.colorScheme.error,
                        modifier = Modifier
                            .align(Alignment.TopEnd)
                            .padding(6.dp)
                            .size(18.dp)
                    )
                }
                if (progress > 0f) {
                    LinearProgressIndicator(
                        progress = { progress },
                        modifier = Modifier
                            .align(Alignment.BottomCenter)
                            .fillMaxWidth()
                            .height(3.dp),
                        color = MaterialTheme.colorScheme.primary,
                        trackColor = Color.White.copy(alpha = 0.25f)
                    )
                }
            }
            Column(modifier = Modifier.padding(10.dp)) {
                Text(
                    text = video.titleWithoutExt,
                    style = MaterialTheme.typography.titleSmall,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = video.sourceOrigin,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.secondary,
                    maxLines = 1
                )
            }
        }
    }
}

private fun sortOrderIcon(order: VideoSortOrder): ImageVector = when (order) {
    VideoSortOrder.DATE_NEWEST -> Icons.Rounded.Schedule
    VideoSortOrder.NAME_ASC -> Icons.Rounded.SortByAlpha
    VideoSortOrder.NAME_DESC -> Icons.Rounded.SwapVert
    VideoSortOrder.DURATION_ASC -> Icons.Rounded.HourglassTop
    VideoSortOrder.DURATION_DESC -> Icons.Rounded.Timelapse
    VideoSortOrder.ORIGIN -> Icons.Rounded.FolderOpen
}
