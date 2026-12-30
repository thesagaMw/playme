package com.example.data.preferences

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

private val Context.dataStore: DataStore<Preferences> by preferencesDataStore(name = "veloplay_prefs")

enum class AppThemeMode(val label: String) {
    DARK("Dark"),
    LIGHT("Light"),
    SYSTEM("System")
}

enum class VideoSortOrder(val label: String) {
    DATE_NEWEST("Newest Added"),
    NAME_ASC("Name (A–Z)"),
    NAME_DESC("Name (Z–A)"),
    DURATION_ASC("Shortest First"),
    DURATION_DESC("Longest First"),
    ORIGIN("Source Origin")
}

data class PlayerPreferences(
    val defaultBaseSpeed: Float = 1.0f,
    val holdStartSpeed: Float = 1.75f,
    val skipIntervalSeconds: Int = 10,
    val autoPlayNext: Boolean = true,
    val rememberPosition: Boolean = true,
    val deleteAfterPlay: Boolean = false,
    val themeMode: AppThemeMode = AppThemeMode.DARK,
    val librarySortOrder: VideoSortOrder = VideoSortOrder.DATE_NEWEST
)

class PlayerPreferencesRepository(private val context: Context) {

    private object Keys {
        val DEFAULT_BASE_SPEED = floatPreferencesKey("default_base_speed")
        val HOLD_START_SPEED = floatPreferencesKey("hold_start_speed")
        val SKIP_INTERVAL_SECONDS = intPreferencesKey("skip_interval_seconds")
        val AUTO_PLAY_NEXT = booleanPreferencesKey("auto_play_next")
        val REMEMBER_POSITION = booleanPreferencesKey("remember_position")
        val DELETE_AFTER_PLAY = booleanPreferencesKey("delete_after_play")
        val CINEMA_DARK_ONLY = booleanPreferencesKey("cinema_dark_only")
        val THEME_MODE = stringPreferencesKey("theme_mode")
        val LIBRARY_SORT_ORDER = stringPreferencesKey("library_sort_order")
        val LAST_SYNCED_MEDIA_VERSION = stringPreferencesKey("last_synced_media_version")
    }

    val preferences: Flow<PlayerPreferences> = context.dataStore.data.map { prefs ->
        val resolvedTheme = prefs[Keys.THEME_MODE]?.let { raw ->
            runCatching { AppThemeMode.valueOf(raw) }.getOrNull()
        } ?: if (prefs[Keys.CINEMA_DARK_ONLY] == false) {
            AppThemeMode.SYSTEM
        } else {
            AppThemeMode.DARK
        }

        val resolvedSortOrder = prefs[Keys.LIBRARY_SORT_ORDER]?.let { raw ->
            runCatching { VideoSortOrder.valueOf(raw) }.getOrNull()
        } ?: VideoSortOrder.DATE_NEWEST

        PlayerPreferences(
            defaultBaseSpeed = prefs[Keys.DEFAULT_BASE_SPEED] ?: 1.0f,
            holdStartSpeed = prefs[Keys.HOLD_START_SPEED] ?: 1.75f,
            skipIntervalSeconds = prefs[Keys.SKIP_INTERVAL_SECONDS] ?: 10,
            autoPlayNext = prefs[Keys.AUTO_PLAY_NEXT] ?: true,
            rememberPosition = prefs[Keys.REMEMBER_POSITION] ?: true,
            deleteAfterPlay = prefs[Keys.DELETE_AFTER_PLAY] ?: false,
            themeMode = resolvedTheme,
            librarySortOrder = resolvedSortOrder
        )
    }.distinctUntilChanged()

    suspend fun setDefaultBaseSpeed(speed: Float) {
        context.dataStore.edit { it[Keys.DEFAULT_BASE_SPEED] = speed.coerceIn(0.25f, 2.0f) }
    }

    suspend fun setHoldStartSpeed(speed: Float) {
        context.dataStore.edit { it[Keys.HOLD_START_SPEED] = speed.coerceIn(1.25f, 2.5f) }
    }

    suspend fun setSkipIntervalSeconds(seconds: Int) {
        context.dataStore.edit { it[Keys.SKIP_INTERVAL_SECONDS] = seconds.coerceIn(5, 30) }
    }

    suspend fun setAutoPlayNext(enabled: Boolean) {
        context.dataStore.edit { it[Keys.AUTO_PLAY_NEXT] = enabled }
    }

    suspend fun setRememberPosition(enabled: Boolean) {
        context.dataStore.edit { it[Keys.REMEMBER_POSITION] = enabled }
    }

    suspend fun setDeleteAfterPlay(enabled: Boolean) {
        context.dataStore.edit { it[Keys.DELETE_AFTER_PLAY] = enabled }
    }

    suspend fun setThemeMode(mode: AppThemeMode) {
        context.dataStore.edit {
            it[Keys.THEME_MODE] = mode.name
            it[Keys.CINEMA_DARK_ONLY] = (mode == AppThemeMode.DARK)
        }
    }

    suspend fun setLibrarySortOrder(order: VideoSortOrder) {
        context.dataStore.edit { it[Keys.LIBRARY_SORT_ORDER] = order.name }
    }

    suspend fun getLastSyncedMediaVersion(): String? {
        return runCatching { context.dataStore.data.first()[Keys.LAST_SYNCED_MEDIA_VERSION] }.getOrNull()
    }

    suspend fun setLastSyncedMediaVersion(version: String?) {
        context.dataStore.edit { prefs ->
            if (version == null) {
                prefs.remove(Keys.LAST_SYNCED_MEDIA_VERSION)
            } else {
                prefs[Keys.LAST_SYNCED_MEDIA_VERSION] = version
            }
        }
    }
}
