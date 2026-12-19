package com.voidalone.somnlauncher

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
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

internal enum class LauncherCornerStyle(val stableId: String, val title: String) {
    PRESET("preset", "Preset"),
    SQUARE("square", "Square"),
    ROUNDED("rounded", "Rounded");

    fun next(): LauncherCornerStyle = entries[(ordinal + 1) % entries.size]

    companion object {
        fun fromStableId(id: String?): LauncherCornerStyle =
            entries.firstOrNull { it.stableId == id } ?: PRESET
    }
}

internal data class LauncherCornerStyles(
    val primary: LauncherCornerStyle = LauncherCornerStyle.PRESET,
    val secondary: LauncherCornerStyle = LauncherCornerStyle.PRESET
) {
    operator fun get(surface: LauncherSurface): LauncherCornerStyle = when (surface) {
        LauncherSurface.PRIMARY -> primary
        LauncherSurface.SECONDARY -> secondary
    }
}

internal const val MIN_OUTER_GAP_DP = 0
internal const val MAX_OUTER_GAP_DP = 16
private const val OUTER_GAP_STEP_DP = 2

internal enum class OuterGapAdjustment(private val direction: Int) {
    DECREASE(-1), INCREASE(1), RESET(0);

    fun apply(overrideDp: Int?, presetDp: Int): Int? = when (this) {
        RESET -> null
        else -> ((overrideDp ?: presetDp) + direction * OUTER_GAP_STEP_DP)
            .coerceIn(MIN_OUTER_GAP_DP, MAX_OUTER_GAP_DP)
    }
}

private fun Int?.validOuterGapDp(): Int? =
    this?.takeIf { it in MIN_OUTER_GAP_DP..MAX_OUTER_GAP_DP && it % OUTER_GAP_STEP_DP == 0 }

internal data class LauncherOuterGaps(val primary: Int? = null, val secondary: Int? = null) {
    operator fun get(surface: LauncherSurface): Int? = when (surface) {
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

internal class AppearancePreferences(private val store: DataStore<Preferences>) {
    constructor(context: Context) : this(context.applicationContext.somnPreferences)

    val themes = store.data.map {
        LauncherThemes(
            primary = LauncherTheme.fromStableId(it[PRIMARY]),
            secondary = LauncherTheme.fromStableId(it[SECONDARY])
        )
    }.distinctUntilChanged()
    val cornerStyles = store.data.map {
        LauncherCornerStyles(
            primary = LauncherCornerStyle.fromStableId(it[CORNER_STYLE_PRIMARY]),
            secondary = LauncherCornerStyle.fromStableId(it[CORNER_STYLE_SECONDARY])
        )
    }.distinctUntilChanged()
    val outerGaps = store.data.map {
        LauncherOuterGaps(
            primary = it[OUTER_GAP_PRIMARY].validOuterGapDp(),
            secondary = it[OUTER_GAP_SECONDARY].validOuterGapDp()
        )
    }.distinctUntilChanged()
    val immersiveModes = store.data.map {
        LauncherImmersiveModes(
            primary = it[IMMERSIVE_PRIMARY] ?: false,
            secondary = it[IMMERSIVE_SECONDARY] ?: false
        )
    }.distinctUntilChanged()
    val iconPackPackage = store.data.map { it[ICON_PACK_PACKAGE] }.distinctUntilChanged()

    suspend fun cycleAppIconPack(installed: List<AppIconPackInfo>) {
        store.edit { values ->
            val next = nextAppIconPackPackage(values[ICON_PACK_PACKAGE], installed)
            if (next == null) values.remove(ICON_PACK_PACKAGE) else values[ICON_PACK_PACKAGE] = next
        }
    }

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

    suspend fun cycleCornerStyle(surface: LauncherSurface) {
        val key = when (surface) {
            LauncherSurface.PRIMARY -> CORNER_STYLE_PRIMARY
            LauncherSurface.SECONDARY -> CORNER_STYLE_SECONDARY
        }
        store.edit { it[key] = LauncherCornerStyle.fromStableId(it[key]).next().stableId }
    }

    suspend fun adjustOuterGap(surface: LauncherSurface, adjustment: OuterGapAdjustment) {
        val (key, themeKey) = when (surface) {
            LauncherSurface.PRIMARY -> OUTER_GAP_PRIMARY to PRIMARY
            LauncherSurface.SECONDARY -> OUTER_GAP_SECONDARY to SECONDARY
        }
        store.edit { values ->
            val presetDp = LauncherTheme.fromStableId(values[themeKey]).appearance().shellInset.value.toInt()
            val next = adjustment.apply(values[key].validOuterGapDp(), presetDp)
            if (next == null) values.remove(key) else values[key] = next
        }
    }

    private companion object {
        val PRIMARY = stringPreferencesKey("launcher_theme_primary")
        val SECONDARY = stringPreferencesKey("launcher_theme_secondary")
        val CORNER_STYLE_PRIMARY = stringPreferencesKey("launcher_corner_style_primary")
        val CORNER_STYLE_SECONDARY = stringPreferencesKey("launcher_corner_style_secondary")
        val OUTER_GAP_PRIMARY = intPreferencesKey("launcher_outer_gap_primary")
        val OUTER_GAP_SECONDARY = intPreferencesKey("launcher_outer_gap_secondary")
        val IMMERSIVE_PRIMARY = booleanPreferencesKey("launcher_immersive_primary")
        val IMMERSIVE_SECONDARY = booleanPreferencesKey("launcher_immersive_secondary")
        val ICON_PACK_PACKAGE = stringPreferencesKey("launcher_app_icon_pack")
    }
}
