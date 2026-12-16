package com.voidalone.somnlauncher

internal data class AppFolder(val name: String, val memberKeys: Set<String>)

internal sealed interface AppFolderChoice {
    data object AllApps : AppFolderChoice
    data class Folder(val name: String) : AppFolderChoice
    data object NewFolder : AppFolderChoice
    data object Save : AppFolderChoice
    data object Cancel : AppFolderChoice
}

internal data class AppFolderPicker(
    val surface: LauncherSurface,
    val app: LauncherApp? = null,
    val highlighted: Int = 0,
    val draft: String? = null,
    val error: String? = null,
    val saving: Boolean = false
) {
    fun choices(folders: List<AppFolder>): List<AppFolderChoice> = buildList {
        if (app == null) add(AppFolderChoice.AllApps)
        folders.forEach { add(AppFolderChoice.Folder(it.name)) }
        if (app != null) add(AppFolderChoice.NewFolder)
    }
}

internal const val MAX_APP_FOLDER_NAME_LENGTH = 40

internal fun appFolderNameError(name: String, folders: List<AppFolder>): String? = when {
    name.isBlank() -> "Enter a folder name"
    name.length > MAX_APP_FOLDER_NAME_LENGTH || name.any(Char::isISOControl) -> "Use up to 40 characters on one line"
    name.equals("All Apps", ignoreCase = true) -> "All Apps is reserved"
    folders.any { it.name.equals(name, ignoreCase = true) } -> "That folder already exists"
    else -> null
}

internal fun <T : ApplicationProjectionItem> appFolderCatalog(
    catalog: List<T>,
    folders: List<AppFolder>,
    name: String?
): List<T> {
    val folder = folders.firstOrNull { it.name == name } ?: return catalog
    return catalog.filter { it.componentKey in folder.memberKeys }
}
