package com.voidalone.somnlauncher

import android.content.Context
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map

internal enum class AppsDrawerLayout(val stableId: String, val title: String) {
    CURRENT("current", "Current"),
    RAIL_LIST("rail_list", "Rail + List"),
    RAIL_GRID("rail_grid", "Rail + Grid");

    fun next(): AppsDrawerLayout = entries[(ordinal + 1) % entries.size]

    companion object {
        fun fromStableId(id: String?): AppsDrawerLayout =
            entries.firstOrNull { it.stableId == id } ?: CURRENT
    }
}

internal data class AppsDrawerLayouts(
    val primary: AppsDrawerLayout = AppsDrawerLayout.CURRENT,
    val secondary: AppsDrawerLayout = AppsDrawerLayout.CURRENT
) {
    operator fun get(surface: LauncherSurface): AppsDrawerLayout =
        when (surface) {
            LauncherSurface.PRIMARY -> primary
            LauncherSurface.SECONDARY -> secondary
        }
}

internal class AppsDrawerLayoutPreferences(context: Context) {
    private val store = context.applicationContext.somnPreferences
    val layouts = store.data.map {
        AppsDrawerLayouts(
            primary = AppsDrawerLayout.fromStableId(it[PRIMARY]),
            secondary = AppsDrawerLayout.fromStableId(it[SECONDARY])
        )
    }.distinctUntilChanged()

    suspend fun cycle(surface: LauncherSurface) {
        val key = when (surface) {
            LauncherSurface.PRIMARY -> PRIMARY
            LauncherSurface.SECONDARY -> SECONDARY
        }
        store.edit { it[key] = AppsDrawerLayout.fromStableId(it[key]).next().stableId }
    }

    private companion object {
        val PRIMARY = stringPreferencesKey("apps_drawer_layout_primary")
        val SECONDARY = stringPreferencesKey("apps_drawer_layout_secondary")
    }
}
