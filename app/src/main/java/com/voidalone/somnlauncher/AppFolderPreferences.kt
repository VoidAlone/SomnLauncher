package com.voidalone.somnlauncher

import android.content.Context
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import org.json.JSONArray
import org.json.JSONObject

internal class AppFolderPreferences(context: Context) {
    private val store = context.applicationContext.somnPreferences
    val folders = store.data.map { decode(it[FOLDERS]) }.distinctUntilChanged()

    suspend fun add(name: String, key: String, create: Boolean): String? = update { folders ->
        if (create) {
            val error = appFolderNameError(name, folders)
            if (error == null) folders.add(AppFolder(name, setOf(key)))
            error
        } else {
            val index = folders.indexOfFirst { it.name == name }
            if (index < 0) "Folder is no longer available"
            else {
                val folder = folders[index]
                folders[index] = folder.copy(memberKeys = folder.memberKeys + key)
                null
            }
        }
    }

    suspend fun remove(name: String, key: String) = update { folders ->
        val index = folders.indexOfFirst { it.name == name }
        if (index >= 0) {
            val folder = folders[index]
            folders[index] = folder.copy(memberKeys = folder.memberKeys - key)
        }
        null
    }

    private suspend fun update(change: (MutableList<AppFolder>) -> String?): String? {
        var error: String? = null
        store.edit { preferences ->
            val folders = decode(preferences[FOLDERS]).toMutableList()
            error = change(folders)
            if (error == null) {
                preferences[FOLDERS] = JSONArray().apply {
                    folders.forEach { folder ->
                        put(JSONObject().put("name", folder.name).put("members", JSONArray(folder.memberKeys)))
                    }
                }.toString()
            }
        }
        return error
    }

    private companion object {
        val FOLDERS = stringPreferencesKey("app_folders_v1")

        fun decode(value: String?): List<AppFolder> {
            val entries = JSONArray(value ?: return emptyList())
            return buildList {
                for (index in 0 until entries.length()) {
                    val entry = entries.optJSONObject(index) ?: continue
                    val name = (entry.opt("name") as? String)?.trim() ?: continue
                    if (appFolderNameError(name, this) != null) continue
                    val members = entry.optJSONArray("members") ?: continue
                    add(AppFolder(name, buildSet {
                        for (member in 0 until members.length()) {
                            val key = members.opt(member) as? String ?: continue
                            if (key.isNotBlank()) add(key)
                        }
                    }))
                }
            }
        }
    }
}
