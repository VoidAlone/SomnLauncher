package com.voidalone.somnlauncher

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map
import java.io.IOException

internal val Context.somnPreferences: DataStore<Preferences> by preferencesDataStore(name = "somn_preferences")

data class BackdropSettings(
    val uri: String? = null,
    val focalX: Float = DEFAULT_FOCAL_POINT,
    val focalY: Float = DEFAULT_FOCAL_POINT
)

const val DEFAULT_FOCAL_POINT = 0.5f

internal fun normalizeFocalPoint(value: Float?): Float =
    value?.takeIf(Float::isFinite)?.coerceIn(0f, 1f) ?: DEFAULT_FOCAL_POINT

internal fun mapBackdropPreferences(
    uri: String?,
    focalX: Float?,
    focalY: Float?
): BackdropSettings = BackdropSettings(
    uri = uri?.trim()?.takeIf(String::isNotEmpty),
    focalX = normalizeFocalPoint(focalX),
    focalY = normalizeFocalPoint(focalY)
)

internal fun grantToReleaseAfterSuccessfulPersistence(previousUri: String?, newUri: String?): String? =
    previousUri?.takeIf { it != newUri }

internal fun grantToReleaseAfterFailedPersistence(
    previousUri: String?,
    newUri: String?,
    newDurableGrant: Boolean
): String? = newUri?.takeIf { newDurableGrant && it != previousUri }

class BackdropPreferencesRepository(context: Context) {
    private val dataStore = context.applicationContext.somnPreferences

    val settings: Flow<BackdropSettings> = dataStore.data
        .catch { error ->
            if (error is IOException) emit(androidx.datastore.preferences.core.emptyPreferences())
            else throw error
        }
        .map { preferences ->
            mapBackdropPreferences(
                uri = preferences[BACKDROP_URI],
                focalX = preferences[FOCAL_X],
                focalY = preferences[FOCAL_Y]
            )
        }

    suspend fun setBackdropUri(uri: String?) {
        dataStore.edit { preferences ->
            val normalized = uri?.trim()?.takeIf(String::isNotEmpty)
            if (normalized == null) preferences.remove(BACKDROP_URI)
            else preferences[BACKDROP_URI] = normalized
        }
    }

    suspend fun setFocalPoint(x: Float, y: Float) {
        dataStore.edit { preferences ->
            preferences[FOCAL_X] = normalizeFocalPoint(x)
            preferences[FOCAL_Y] = normalizeFocalPoint(y)
        }
    }

    private companion object {
        val BACKDROP_URI = stringPreferencesKey("backdrop_uri")
        val FOCAL_X = floatPreferencesKey("backdrop_focal_x")
        val FOCAL_Y = floatPreferencesKey("backdrop_focal_y")
    }
}
