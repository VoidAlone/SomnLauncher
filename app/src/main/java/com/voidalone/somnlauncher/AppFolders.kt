package com.voidalone.somnlauncher

internal data class AppFolder(val name: String, val memberKeys: Set<String>)

internal sealed interface AppFolderChoice {
    data object AllApps : AppFolderChoice
    data class Folder(val name: String) : AppFolderChoice
    data object NewFolder : AppFolderChoice
    data object Manage : AppFolderChoice
    data object Rename : AppFolderChoice
    data object Delete : AppFolderChoice
    data object ConfirmDelete : AppFolderChoice
    data object Save : AppFolderChoice
    data object Cancel : AppFolderChoice
}

internal enum class AppFolderPage { PICK, MANAGE, ACTIONS, RENAME, DELETE }

internal data class AppFolderPicker(
    val surface: LauncherSurface,
    val app: LauncherApp? = null,
    val highlighted: Int = 0,
    val draft: String? = null,
    val error: String? = null,
    val saving: Boolean = false,
    val page: AppFolderPage = AppFolderPage.PICK,
    val folderName: String? = null,
    val directActions: Boolean = false,
    val pageToken: Any = Any()
) {
    fun choices(folders: List<AppFolder>): List<AppFolderChoice> = when (page) {
        AppFolderPage.PICK -> buildList {
            if (app == null) add(AppFolderChoice.AllApps)
            folders.forEach { add(AppFolderChoice.Folder(it.name)) }
            add(if (app == null) AppFolderChoice.Manage else AppFolderChoice.NewFolder)
        }
        AppFolderPage.MANAGE -> folders.map { AppFolderChoice.Folder(it.name) } + AppFolderChoice.Cancel
        AppFolderPage.ACTIONS -> listOf(AppFolderChoice.Rename, AppFolderChoice.Delete, AppFolderChoice.Cancel)
        AppFolderPage.RENAME -> listOf(AppFolderChoice.Save, AppFolderChoice.Cancel)
        AppFolderPage.DELETE -> listOf(AppFolderChoice.Cancel, AppFolderChoice.ConfirmDelete)
    }

    fun goTo(
        page: AppFolderPage,
        folderName: String? = null,
        draft: String? = null,
        highlighted: Int = 0
    ) = copy(
        page = page, folderName = folderName, draft = draft, highlighted = highlighted,
        error = null, saving = false, pageToken = Any()
    )

    fun manageList(folders: List<AppFolder>, name: String? = null) = goTo(
        AppFolderPage.MANAGE, highlighted = folders.indexOfFirst { it.name == name }.coerceAtLeast(0)
    )

    fun back(folders: List<AppFolder>): AppFolderPicker? = when (page) {
        AppFolderPage.PICK -> if (draft != null) goTo(page, highlighted = highlighted) else null
        AppFolderPage.MANAGE -> goTo(AppFolderPage.PICK, highlighted = folders.size + 1)
        AppFolderPage.ACTIONS -> if (directActions) null else manageList(folders, folderName)
        AppFolderPage.RENAME, AppFolderPage.DELETE -> goTo(
            AppFolderPage.ACTIONS, folderName, highlighted = if (page == AppFolderPage.DELETE) 1 else 0
        )
    }

    fun reconcileFolders(previous: List<AppFolder>, folders: List<AppFolder>): AppFolderPicker? {
        if (saving) return this
        if (folderName != null && folders.none { it.name == folderName }) {
            return if (directActions) null else manageList(folders).copy(error = FOLDER_UNAVAILABLE)
        }
        val selected = choices(previous).getOrNull(highlighted)
        val available = choices(folders)
        val next = selected?.let(available::indexOf) ?: -1
        return copy(highlighted = if (next >= 0) next else highlighted.coerceIn(available.indices))
    }
}

internal const val MAX_APP_FOLDER_NAME_LENGTH = 40
internal const val FOLDER_UNAVAILABLE = "Folder is no longer available"

internal fun appFolderNameError(
    name: String,
    folders: List<AppFolder>,
    excluding: String? = null
): String? = when {
    name.isBlank() -> "Enter a folder name"
    name.length > MAX_APP_FOLDER_NAME_LENGTH || name.any(Char::isISOControl) -> "Use up to 40 characters on one line"
    name.equals("All Apps", ignoreCase = true) -> "All Apps is reserved"
    folders.any { it.name != excluding && it.name.equals(name, ignoreCase = true) } ->
        "That folder already exists"
    else -> null
}

internal data class AppFolderRename(val from: String, val to: String) {
    val name: String get() = to.trim()

    fun applyTo(folders: MutableList<AppFolder>): String? {
        val index = folders.indexOfFirst { it.name == from }
        if (index < 0) return FOLDER_UNAVAILABLE
        val error = appFolderNameError(name, folders, excluding = from)
        if (error == null && name != from) folders[index] = folders[index].copy(name = name)
        return error
    }
}

internal fun deleteAppFolder(folders: MutableList<AppFolder>, name: String): String? {
    val index = folders.indexOfFirst { it.name == name }
    if (index < 0) return FOLDER_UNAVAILABLE
    folders.removeAt(index)
    return null
}

internal fun <T : ApplicationProjectionItem> appFolderCatalog(
    catalog: List<T>,
    folders: List<AppFolder>,
    name: String?
): List<T> {
    val folder = folders.firstOrNull { it.name == name } ?: return catalog
    return catalog.filter { it.componentKey in folder.memberKeys }
}
