package com.example.ui.playlists

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.FolderSpecial
import androidx.compose.material.icons.rounded.PlaylistAdd
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.local.PlaylistEntity
import com.example.data.local.VideoEntity
import com.example.data.repository.OriginSummary
import com.example.data.repository.VideoLibraryRepository
import com.example.ui.theme.PlaylistAccents
import com.example.util.formatDuration

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun CreateEditPlaylistSheet(
    allVideos: List<VideoEntity>,
    originSummaries: List<OriginSummary>,
    editingPlaylist: PlaylistEntity? = null,
    initialOrigins: List<String> = emptyList(),
    initialNameQuery: String = "",
    initialIsSmart: Boolean = false,
    preselectedVideoIds: Set<Long> = emptySet(),
    onDismiss: () -> Unit,
    onConfirmManual: (name: String, description: String, accentIndex: Int, videoIds: List<Long>) -> Unit,
    onConfirmSmart: (name: String, description: String, nameQuery: String, origins: List<String>, accentIndex: Int) -> Unit
) {
    var isSmart by remember(editingPlaylist?.id, initialIsSmart) {
        mutableStateOf(editingPlaylist?.isSmart ?: initialIsSmart)
    }
    var name by remember(editingPlaylist?.id) {
        mutableStateOf(editingPlaylist?.name ?: "")
    }
    var description by remember(editingPlaylist?.id) {
        mutableStateOf(editingPlaylist?.description ?: "")
    }
    var nameQuery by remember(editingPlaylist?.id, initialNameQuery) {
        mutableStateOf(editingPlaylist?.nameFilterQuery ?: initialNameQuery)
    }
    var selectedOrigins by remember(editingPlaylist?.id, initialOrigins) {
        mutableStateOf(initialOrigins.toSet())
    }
    var customOriginInput by remember(editingPlaylist?.id) { mutableStateOf("") }
    var accentIndex by remember(editingPlaylist?.id) {
        mutableIntStateOf(editingPlaylist?.accentColorIndex ?: 0)
    }
    var selectedVideoIds by remember(editingPlaylist?.id, preselectedVideoIds) {
        mutableStateOf(preselectedVideoIds)
    }
    var pickerFilter by remember(editingPlaylist?.id) { mutableStateOf("") }

    val effectiveOrigins = remember(selectedOrigins, customOriginInput) {
        val pending = customOriginInput.trim()
        if (pending.isNotBlank()) (selectedOrigins + pending).toList() else selectedOrigins.toList()
    }

    val availableOrigins = remember(originSummaries, selectedOrigins) {
        (originSummaries.map { it.origin } + selectedOrigins).distinct()
    }

    val liveSmartMatches = remember(allVideos, nameQuery, effectiveOrigins) {
        VideoLibraryRepository.evaluateSmartRule(
            videos = allVideos,
            nameQuery = nameQuery,
            origins = effectiveOrigins
        )
    }

    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Text(
                text = if (editingPlaylist == null) "Create Playlist" else "Edit Playlist",
                style = MaterialTheme.typography.headlineSmall
            )

            if (editingPlaylist == null) {
                SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                    SegmentedButton(
                        selected = !isSmart,
                        onClick = { isSmart = false },
                        shape = SegmentedButtonDefaults.itemShape(index = 0, count = 2),
                        modifier = Modifier.testTag("playlist_mode_manual")
                    ) {
                        Text("Custom Picks")
                    }
                    SegmentedButton(
                        selected = isSmart,
                        onClick = { isSmart = true },
                        shape = SegmentedButtonDefaults.itemShape(index = 1, count = 2),
                        modifier = Modifier.testTag("playlist_mode_smart")
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.AutoAwesome,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp)
                            )
                            Text("Smart Rule")
                        }
                    }
                }
            }

            OutlinedTextField(
                value = name,
                onValueChange = { name = it },
                label = { Text("Playlist Name") },
                placeholder = {
                    Text(if (isSmart) "e.g. Camera Clips or Downloads" else "e.g. Weekend Watchlist")
                },
                singleLine = true,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("playlist_name_input")
            )

            OutlinedTextField(
                value = description,
                onValueChange = { description = it },
                label = { Text("Note (Optional)") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )

            // Accent Color Swatch Row
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                    text = "Accent Color",
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    PlaylistAccents.forEachIndexed { idx, color ->
                        val isSelected = accentIndex == idx
                        Box(
                            modifier = Modifier
                                .size(34.dp)
                                .clip(CircleShape)
                                .background(color)
                                .border(
                                    width = if (isSelected) 3.dp else 0.dp,
                                    color = if (isSelected) MaterialTheme.colorScheme.onSurface else Color.Transparent,
                                    shape = CircleShape
                                )
                                .clickable { accentIndex = idx },
                            contentAlignment = Alignment.Center
                        ) {
                            if (isSelected) {
                                Icon(
                                    imageVector = Icons.Rounded.Check,
                                    contentDescription = "Selected color",
                                    tint = Color.Black,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        }
                    }
                }
            }

            if (isSmart) {
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.AutoAwesome,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.secondary,
                                modifier = Modifier.size(18.dp)
                            )
                            Text(
                                text = "Auto-Match Rules (Name & Origin)",
                                style = MaterialTheme.typography.titleSmall,
                                color = MaterialTheme.colorScheme.secondary
                            )
                        }

                        OutlinedTextField(
                            value = nameQuery,
                            onValueChange = { nameQuery = it },
                            label = { Text("Actual video name contains") },
                            placeholder = { Text("e.g. IMG_, Lecture, Vlog") },
                            leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null) },
                            trailingIcon = {
                                if (nameQuery.isNotEmpty()) {
                                    IconButton(onClick = { nameQuery = "" }) {
                                        Icon(Icons.Rounded.Close, contentDescription = "Clear")
                                    }
                                }
                            },
                            singleLine = true,
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("smart_name_rule_input")
                        )

                        Text(
                            text = "Came from (Origins / Folders)",
                            style = MaterialTheme.typography.labelLarge
                        )

                        if (availableOrigins.isNotEmpty()) {
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                availableOrigins.forEach { origin ->
                                    val selected = origin in selectedOrigins
                                    FilterChip(
                                        selected = selected,
                                        onClick = {
                                            selectedOrigins = if (selected) {
                                                selectedOrigins - origin
                                            } else {
                                                selectedOrigins + origin
                                            }
                                        },
                                        label = { Text(origin) }
                                    )
                                }
                            }
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            OutlinedTextField(
                                value = customOriginInput,
                                onValueChange = { customOriginInput = it },
                                label = { Text("Add origin keyword") },
                                placeholder = { Text("e.g. WhatsApp, Movies") },
                                singleLine = true,
                                modifier = Modifier.weight(1f)
                            )
                            TextButton(
                                enabled = customOriginInput.isNotBlank(),
                                onClick = {
                                    selectedOrigins = selectedOrigins + customOriginInput.trim()
                                    customOriginInput = ""
                                }
                            ) {
                                Text("Add")
                            }
                        }

                        // Live Rule Match Preview
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.45f)
                        ) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(12.dp),
                                verticalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Text(
                                    text = "Live Match: ${liveSmartMatches.size} video${if (liveSmartMatches.size == 1) "" else "s"}",
                                    style = MaterialTheme.typography.labelLarge,
                                    color = MaterialTheme.colorScheme.secondary
                                )
                                val activeRuleParts = buildList {
                                    if (nameQuery.isNotBlank()) add("Name contains \"${nameQuery.trim()}\"")
                                    if (effectiveOrigins.isNotEmpty()) add("From ${effectiveOrigins.joinToString(", ")}")
                                }
                                if (activeRuleParts.isNotEmpty()) {
                                    Text(
                                        text = activeRuleParts.joinToString(" • "),
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.secondary.copy(alpha = 0.85f)
                                    )
                                }
                                if (liveSmartMatches.isNotEmpty()) {
                                    Text(
                                        text = liveSmartMatches.take(3).joinToString(" • ") { it.displayName },
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                        }
                    }
                }
            } else if (editingPlaylist == null && allVideos.isNotEmpty()) {
                // Quick video picker for new Custom Playlist
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = "Select Videos (${selectedVideoIds.size} selected)",
                        style = MaterialTheme.typography.labelLarge
                    )
                    OutlinedTextField(
                        value = pickerFilter,
                        onValueChange = { pickerFilter = it },
                        placeholder = { Text("Filter videos by name or origin...") },
                        leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null) },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    val matching = remember(allVideos, pickerFilter) {
                        if (pickerFilter.isBlank()) allVideos
                        else allVideos.filter {
                            it.displayName.contains(pickerFilter, ignoreCase = true) ||
                                it.sourceOrigin.contains(pickerFilter, ignoreCase = true)
                        }
                    }
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(max = 220.dp)
                            .verticalScroll(rememberScrollState()),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        matching.forEach { video ->
                            val checked = video.id in selectedVideoIds
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(10.dp))
                                    .clickable {
                                        selectedVideoIds = if (checked) {
                                            selectedVideoIds - video.id
                                        } else {
                                            selectedVideoIds + video.id
                                        }
                                    }
                                    .padding(horizontal = 6.dp, vertical = 4.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Checkbox(checked = checked, onCheckedChange = null)
                                Spacer(modifier = Modifier.width(6.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = video.displayName,
                                        style = MaterialTheme.typography.bodyMedium,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        text = "${video.sourceOrigin} • ${formatDuration(video.durationMs)}",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                        }
                    }
                }
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 4.dp, bottom = 18.dp),
                horizontalArrangement = Arrangement.End
            ) {
                TextButton(onClick = onDismiss) {
                    Text("Cancel")
                }
                Spacer(modifier = Modifier.width(8.dp))
                Button(
                    enabled = name.isNotBlank() && (!isSmart || nameQuery.isNotBlank() || effectiveOrigins.isNotEmpty()),
                    onClick = {
                        if (isSmart) {
                            onConfirmSmart(
                                name.trim(),
                                description.trim(),
                                nameQuery.trim(),
                                effectiveOrigins,
                                accentIndex
                            )
                        } else {
                            onConfirmManual(
                                name.trim(),
                                description.trim(),
                                accentIndex,
                                selectedVideoIds.toList()
                            )
                        }
                        onDismiss()
                    },
                    modifier = Modifier.testTag("playlist_save_button")
                ) {
                    Text(if (editingPlaylist == null) "Create" else "Save")
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AddToPlaylistSheet(
    manualPlaylists: List<com.example.data.repository.PlaylistWithVideos>,
    onSelectPlaylist: (Long) -> Unit,
    onCreateNewPlaylist: () -> Unit,
    onDismiss: () -> Unit
) {
    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("Add to Playlist", style = MaterialTheme.typography.titleLarge)
                TextButton(onClick = {
                    onDismiss()
                    onCreateNewPlaylist()
                }) {
                    Icon(Icons.Rounded.PlaylistAdd, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("New Playlist")
                }
            }

            if (manualPlaylists.isEmpty()) {
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(20.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Text(
                            text = "No custom playlists yet",
                            style = MaterialTheme.typography.titleSmall
                        )
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = "Tap \"New Playlist\" to create one with your selected videos.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            } else {
                LazyColumn(
                    modifier = Modifier.heightIn(max = 320.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    items(manualPlaylists, key = { it.playlist.id }) { item ->
                        val accent = PlaylistAccents[item.playlist.accentColorIndex.coerceIn(0, PlaylistAccents.lastIndex)]
                        Surface(
                            shape = RoundedCornerShape(14.dp),
                            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f),
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(14.dp))
                                .clickable {
                                    onSelectPlaylist(item.playlist.id)
                                    onDismiss()
                                }
                        ) {
                            Row(
                                modifier = Modifier.padding(14.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(38.dp)
                                        .clip(RoundedCornerShape(10.dp))
                                        .background(accent.copy(alpha = 0.18f)),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.FolderSpecial,
                                        contentDescription = null,
                                        tint = accent
                                    )
                                }
                                Spacer(modifier = Modifier.width(12.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = item.playlist.name,
                                        style = MaterialTheme.typography.titleMedium,
                                        fontWeight = FontWeight.SemiBold
                                    )
                                    Text(
                                        text = "${item.videos.size} videos",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                        }
                    }
                }
            }
            Spacer(modifier = Modifier.height(20.dp))
        }
    }
}
