package com.voidalone.somnlauncher

import android.content.Context
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map

internal enum class LauncherTheme(val stableId: String, val title: String) {
    TERMINAL("terminal", "Terminal"),
    SOFT("soft", "Soft");

    fun next(): LauncherTheme = if (this == TERMINAL) SOFT else TERMINAL

    companion object {
        fun fromStableId(id: String?): LauncherTheme =
            entries.firstOrNull { it.stableId == id } ?: TERMINAL
    }
}

internal data class LauncherThemes(
    val primary: LauncherTheme = LauncherTheme.TERMINAL,
    val secondary: LauncherTheme = LauncherTheme.TERMINAL
) {
    operator fun get(surface: LauncherSurface): LauncherTheme = when (surface) {
        LauncherSurface.PRIMARY -> primary
        LauncherSurface.SECONDARY -> secondary
    }
}

internal data class LauncherImmersiveModes(
    val primary: Boolean = false,
    val secondary: Boolean = false
) {
    operator fun get(surface: LauncherSurface): Boolean = when (surface) {
        LauncherSurface.PRIMARY -> primary
        LauncherSurface.SECONDARY -> secondary
    }
}

internal class AppearancePreferences(context: Context) {
    private val store = context.applicationContext.somnPreferences
    val themes = store.data.map {
        LauncherThemes(
            primary = LauncherTheme.fromStableId(it[PRIMARY]),
            secondary = LauncherTheme.fromStableId(it[SECONDARY])
        )
    }.distinctUntilChanged()
    val immersiveModes = store.data.map {
        LauncherImmersiveModes(
            primary = it[IMMERSIVE_PRIMARY] ?: false,
            secondary = it[IMMERSIVE_SECONDARY] ?: false
        )
    }.distinctUntilChanged()

    suspend fun toggleImmersive(surface: LauncherSurface) {
        val key = when (surface) {
            LauncherSurface.PRIMARY -> IMMERSIVE_PRIMARY
            LauncherSurface.SECONDARY -> IMMERSIVE_SECONDARY
        }
        store.edit { it[key] = !(it[key] ?: false) }
    }

    suspend fun cycleTheme(surface: LauncherSurface) {
        val key = when (surface) {
            LauncherSurface.PRIMARY -> PRIMARY
            LauncherSurface.SECONDARY -> SECONDARY
        }
        store.edit { it[key] = LauncherTheme.fromStableId(it[key]).next().stableId }
    }

    private companion object {
        val PRIMARY = stringPreferencesKey("launcher_theme_primary")
        val SECONDARY = stringPreferencesKey("launcher_theme_secondary")
        val IMMERSIVE_PRIMARY = booleanPreferencesKey("launcher_immersive_primary")
        val IMMERSIVE_SECONDARY = booleanPreferencesKey("launcher_immersive_secondary")
    }
}
