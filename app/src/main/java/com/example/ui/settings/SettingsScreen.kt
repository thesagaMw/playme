package com.example.ui.settings

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.BrightnessAuto
import androidx.compose.material.icons.rounded.DarkMode
import androidx.compose.material.icons.rounded.DeleteSweep
import androidx.compose.material.icons.rounded.FastForward
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.HourglassTop
import androidx.compose.material.icons.rounded.LightMode
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.PlayCircleOutline
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SortByAlpha
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material.icons.rounded.SwapVert
import androidx.compose.material.icons.rounded.Swipe
import androidx.compose.material.icons.rounded.Timelapse
import androidx.compose.material.icons.rounded.TouchApp
import androidx.compose.material.icons.rounded.UnfoldMore
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.data.preferences.AppThemeMode
import com.example.data.preferences.PlayerPreferences
import com.example.data.preferences.PlayerPreferencesRepository
import com.example.data.preferences.VideoSortOrder
import com.example.ui.components.StyledDropdownMenu
import com.example.ui.components.StyledDropdownMenuItem
import com.example.util.formatSpeed
import kotlinx.coroutines.launch
import kotlin.math.abs

@Composable
fun SettingsScreen(
    preferencesRepository: PlayerPreferencesRepository,
    modifier: Modifier = Modifier
) {
    val prefs by preferencesRepository.preferences.collectAsStateWithLifecycle(
        initialValue = PlayerPreferences()
    )
    val scope = rememberCoroutineScope()
    var showSortMenu by remember { mutableStateOf(false) }

    Box(
        modifier = modifier.fillMaxSize(),
        contentAlignment = Alignment.TopCenter
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 720.dp)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(20.dp)
        ) {
            // Header
            Column(
                modifier = Modifier.padding(horizontal = 4.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Text(
                    text = "Settings",
                    style = MaterialTheme.typography.headlineMedium,
                    fontWeight = FontWeight.SemiBold
                )
                Text(
                    text = "Tailor playback behavior, library order, and look & feel",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            // Appearance & Library Section
            SettingsSection(title = "Appearance & Library") {
                // Theme Segmented Control
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 14.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        SettingIconBadge(icon = Icons.Rounded.Palette)
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Theme",
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.SemiBold
                            )
                            Text(
                                text = "True black dark mode, crisp light, or follow system",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }

                    SegmentedOptionTrack(
                        items = AppThemeMode.entries,
                        selectedItem = prefs.themeMode,
                        onSelect = { mode ->
                            scope.launch { preferencesRepository.setThemeMode(mode) }
                        },
                        label = { it.label },
                        icon = { themeModeIcon(it) },
                        testTagFor = { "theme_mode_${it.name.lowercase()}" }
                    )
                }

                SettingsInsetDivider()

                // Library Sort Order Selector Row + Styled Dropdown
                Box(modifier = Modifier.fillMaxWidth()) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable(onClick = { showSortMenu = true })
                            .heightIn(min = 64.dp)
                            .padding(horizontal = 16.dp, vertical = 12.dp)
                            .testTag("setting_sort_order_row"),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        SettingIconBadge(icon = sortOrderIcon(prefs.librarySortOrder))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Library Sort Order",
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.SemiBold
                            )
                            Text(
                                text = "Saved across restarts and synced with Library",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = MaterialTheme.colorScheme.surfaceContainerHigh
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Text(
                                    text = prefs.librarySortOrder.label,
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = FontWeight.SemiBold,
                                    color = MaterialTheme.colorScheme.primary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Icon(
                                    imageVector = Icons.Rounded.UnfoldMore,
                                    contentDescription = "Choose sort order",
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(16.dp)
                                )
                            }
                        }
                    }

                    Box(
                        modifier = Modifier
                            .align(Alignment.BottomEnd)
                            .padding(end = 16.dp)
                    ) {
                        StyledDropdownMenu(
                            expanded = showSortMenu,
                            onDismissRequest = { showSortMenu = false },
                            header = "Sort library"
                        ) {
                            VideoSortOrder.entries.forEach { order ->
                                StyledDropdownMenuItem(
                                    text = order.label,
                                    leadingIcon = sortOrderIcon(order),
                                    selected = prefs.librarySortOrder == order,
                                    onClick = {
                                        showSortMenu = false
                                        scope.launch { preferencesRepository.setLibrarySortOrder(order) }
                                    },
                                    modifier = Modifier.testTag("setting_sort_${order.name.lowercase()}")
                                )
                            }
                        }
                    }
                }
            }

            // Playback Section
            SettingsSection(title = "Playback") {
                // Default Normal Speed
                val speedOptions = remember { listOf(0.75f, 1.0f, 1.25f, 1.5f) }
                val selectedSpeed = speedOptions.minByOrNull { abs(prefs.defaultBaseSpeed - it) } ?: 1.0f
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 14.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        SettingIconBadge(icon = Icons.Rounded.Speed)
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Default Normal Speed",
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.SemiBold
                            )
                            Text(
                                text = "Restored when releasing hold-to-speed gestures",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        ValuePill(text = formatSpeed(selectedSpeed))
                    }

                    SegmentedOptionTrack(
                        items = speedOptions,
                        selectedItem = selectedSpeed,
                        onSelect = { speed ->
                            scope.launch { preferencesRepository.setDefaultBaseSpeed(speed) }
                        },
                        label = { formatSpeed(it) },
                        testTagFor = { "setting_speed_${formatSpeed(it)}" }
                    )
                }

                SettingsInsetDivider()

                // Double-Tap Skip Interval
                val skipOptions = remember { listOf(5, 10, 15, 30) }
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 14.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        SettingIconBadge(icon = Icons.Rounded.FastForward)
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Double-Tap Skip Interval",
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.SemiBold
                            )
                            Text(
                                text = "Jump forward or back on left / right side taps",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        ValuePill(text = "${prefs.skipIntervalSeconds}s")
                    }

                    SegmentedOptionTrack(
                        items = skipOptions,
                        selectedItem = prefs.skipIntervalSeconds,
                        onSelect = { seconds ->
                            scope.launch { preferencesRepository.setSkipIntervalSeconds(seconds) }
                        },
                        label = { "${it}s" },
                        testTagFor = { "setting_skip_${it}s" }
                    )
                }

                SettingsInsetDivider()

                // Toggles
                SettingToggleRow(
                    icon = Icons.Rounded.SkipNext,
                    title = "Auto-Play Next Video",
                    subtitle = "Automatically advance through the playlist or queue",
                    checked = prefs.autoPlayNext,
                    onCheckedChange = { scope.launch { preferencesRepository.setAutoPlayNext(it) } }
                )

                SettingsInsetDivider()

                SettingToggleRow(
                    icon = Icons.Rounded.History,
                    title = "Resume Last Position",
                    subtitle = "Pick up local videos right where you left off",
                    checked = prefs.rememberPosition,
                    onCheckedChange = { scope.launch { preferencesRepository.setRememberPosition(it) } }
                )

                SettingsInsetDivider()

                SettingToggleRow(
                    icon = Icons.Rounded.DeleteSweep,
                    title = "Delete Video After Play",
                    subtitle = "Remove the video file from your device once playback finishes",
                    checked = prefs.deleteAfterPlay,
                    destructive = true,
                    onCheckedChange = { scope.launch { preferencesRepository.setDeleteAfterPlay(it) } },
                    switchModifier = Modifier.testTag("setting_delete_after_play")
                )
            }

            // Gesture Guide Section
            SettingsSection(title = "Player Gestures") {
                GestureGuideRow(
                    icon = Icons.Rounded.Swipe,
                    title = "Quick Horizontal Swipe",
                    description = "Seek smoothly with frame-by-frame preview"
                )
                SettingsInsetDivider()
                GestureGuideRow(
                    icon = Icons.Rounded.Speed,
                    title = "Press, Hold & Slide",
                    description = "Hold over 500ms, then slide to adjust speed (0.25x–4.0x)"
                )
                SettingsInsetDivider()
                GestureGuideRow(
                    icon = Icons.Rounded.PlayCircleOutline,
                    title = "Tap Center",
                    description = "Pause or resume playback even when controls are hidden"
                )
                SettingsInsetDivider()
                GestureGuideRow(
                    icon = Icons.Rounded.TouchApp,
                    title = "Tap / Double-Tap Sides",
                    description = "Single tap toggles controls; double tap skips"
                )
            }

            Spacer(modifier = Modifier.height(16.dp))
        }
    }
}

@Composable
private fun SettingsSection(
    title: String,
    content: @Composable ColumnScope.() -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(
            text = title.uppercase(),
            style = MaterialTheme.typography.labelMedium,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.primary,
            modifier = Modifier.padding(horizontal = 8.dp)
        )
        Surface(
            shape = RoundedCornerShape(20.dp),
            color = MaterialTheme.colorScheme.surface,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.75f))
        ) {
            Column(
                modifier = Modifier.fillMaxWidth(),
                content = content
            )
        }
    }
}

@Composable
private fun SettingsInsetDivider() {
    HorizontalDivider(
        color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f),
        modifier = Modifier.padding(horizontal = 16.dp)
    )
}

@Composable
private fun SettingIconBadge(
    icon: ImageVector,
    highlighted: Boolean = false,
    destructive: Boolean = false
) {
    val containerColor = when {
        destructive && highlighted -> MaterialTheme.colorScheme.error.copy(alpha = 0.16f)
        highlighted -> MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.75f)
        else -> MaterialTheme.colorScheme.surfaceContainerHigh
    }
    val tint = when {
        destructive && highlighted -> MaterialTheme.colorScheme.error
        highlighted -> MaterialTheme.colorScheme.primary
        else -> MaterialTheme.colorScheme.onSurfaceVariant
    }

    Box(
        modifier = Modifier
            .size(38.dp)
            .clip(RoundedCornerShape(11.dp))
            .background(containerColor),
        contentAlignment = Alignment.Center
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = tint,
            modifier = Modifier.size(20.dp)
        )
    }
}

@Composable
private fun ValuePill(text: String) {
    Surface(
        shape = RoundedCornerShape(9.dp),
        color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.7f)
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelMedium,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.onPrimaryContainer,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
        )
    }
}

@Composable
private fun <T> SegmentedOptionTrack(
    items: List<T>,
    selectedItem: T,
    onSelect: (T) -> Unit,
    label: (T) -> String,
    icon: ((T) -> ImageVector)? = null,
    testTagFor: (T) -> String
) {
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(4.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            items.forEach { item ->
                val isSelected = item == selectedItem
                val bgColor by animateColorAsState(
                    targetValue = if (isSelected) {
                        MaterialTheme.colorScheme.primaryContainer
                    } else {
                        Color.Transparent
                    },
                    animationSpec = tween(durationMillis = 160),
                    label = "segment_bg"
                )
                val fgColor by animateColorAsState(
                    targetValue = if (isSelected) {
                        MaterialTheme.colorScheme.onPrimaryContainer
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    },
                    animationSpec = tween(durationMillis = 160),
                    label = "segment_fg"
                )

                Row(
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 48.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(bgColor)
                        .clickable { onSelect(item) }
                        .padding(horizontal = 8.dp, vertical = 8.dp)
                        .testTag(testTagFor(item)),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.Center
                ) {
                    if (icon != null) {
                        Icon(
                            imageVector = icon(item),
                            contentDescription = null,
                            tint = fgColor,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                    }
                    Text(
                        text = label(item),
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Medium,
                        color = fgColor,
                        maxLines = 1,
                        softWrap = false,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
    }
}

@Composable
private fun SettingToggleRow(
    icon: ImageVector,
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    destructive: Boolean = false,
    switchModifier: Modifier = Modifier
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .toggleable(
                value = checked,
                role = Role.Switch,
                onValueChange = onCheckedChange
            )
            .heightIn(min = 64.dp)
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        SettingIconBadge(
            icon = icon,
            highlighted = checked,
            destructive = destructive
        )
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
                color = if (destructive && checked) {
                    MaterialTheme.colorScheme.error
                } else {
                    MaterialTheme.colorScheme.onSurface
                }
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        Switch(
            checked = checked,
            onCheckedChange = null,
            colors = if (destructive) {
                SwitchDefaults.colors(
                    checkedThumbColor = MaterialTheme.colorScheme.onError,
                    checkedTrackColor = MaterialTheme.colorScheme.error
                )
            } else {
                SwitchDefaults.colors()
            },
            modifier = switchModifier
        )
    }
}

@Composable
private fun GestureGuideRow(
    icon: ImageVector,
    title: String,
    description: String
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        SettingIconBadge(icon = icon)
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.Medium
            )
            Text(
                text = description,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

private fun themeModeIcon(mode: AppThemeMode): ImageVector = when (mode) {
    AppThemeMode.DARK -> Icons.Rounded.DarkMode
    AppThemeMode.LIGHT -> Icons.Rounded.LightMode
    AppThemeMode.SYSTEM -> Icons.Rounded.BrightnessAuto
}

private fun sortOrderIcon(order: VideoSortOrder): ImageVector = when (order) {
    VideoSortOrder.DATE_NEWEST -> Icons.Rounded.Schedule
    VideoSortOrder.NAME_ASC -> Icons.Rounded.SortByAlpha
    VideoSortOrder.NAME_DESC -> Icons.Rounded.SwapVert
    VideoSortOrder.DURATION_ASC -> Icons.Rounded.HourglassTop
    VideoSortOrder.DURATION_DESC -> Icons.Rounded.Timelapse
    VideoSortOrder.ORIGIN -> Icons.Rounded.FolderOpen
}
