package com.voidalone.somnlauncher

import android.content.ComponentName
import android.content.Intent
import android.os.Parcel
import android.os.UserHandle
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

data class LauncherApp(
    override val label: String,
    val component: ComponentName,
    val user: UserHandle,
    override val componentKey: String = component.flattenToString(),
    override val packageName: String = component.packageName
) : ApplicationProjectionItem

/** Public Parcelable data provides the exact user identifier without relying on hidden APIs. */
internal fun exactUserIdentifier(user: UserHandle): Int {
    val parcel = Parcel.obtain()
    return try {
        user.writeToParcel(parcel, 0)
        parcel.setDataPosition(0)
        parcel.readInt()
    } finally {
        parcel.recycle()
    }
}

enum class LauncherSurface { PRIMARY, SECONDARY }

enum class SecondaryDisplayPowerState { UNAVAILABLE, OFF, ON }

/** Only Android's fully ON state is interactive; every other reported state is conservative OFF. */
fun classifySecondaryDisplayPower(displayPresent: Boolean, androidDisplayState: Int?): SecondaryDisplayPowerState =
    when {
        !displayPresent -> SecondaryDisplayPowerState.UNAVAILABLE
        androidDisplayState == android.view.Display.STATE_ON -> SecondaryDisplayPowerState.ON
        else -> SecondaryDisplayPowerState.OFF
    }

enum class SecondaryActivityRole { NATIVE_SECONDARY_HOME, EXPLICIT_WORKSPACE }

enum class LauncherHostRole {
    PRIMARY_HOME,
    PRIMARY_APP_FALLBACK,
    NATIVE_SECONDARY_HOME,
    EXPLICIT_SECONDARY_WORKSPACE,
    PRESENTATION_FALLBACK
}

enum class BackOutcome { LOCAL_UNWIND, CONSUMED_AT_ROOT, EXIT_HOST }

enum class BackOrigin { SEMANTIC_INPUT, ANDROID_SYSTEM }

fun isHomeIntentForSurface(
    action: String?,
    categories: Set<String>?,
    surface: LauncherSurface
): Boolean = action == Intent.ACTION_MAIN && when (surface) {
    LauncherSurface.PRIMARY -> Intent.CATEGORY_HOME in categories.orEmpty()
    LauncherSurface.SECONDARY -> Intent.CATEGORY_SECONDARY_HOME in categories.orEmpty()
}

data class BackResult(
    val targetSurface: LauncherSurface,
    val outcome: BackOutcome,
    val finishReceiver: Boolean
)

enum class SpaceId(val stableId: String, val title: String) {
    AMBIENT("ambient", "AMBIENT"),
    APPLICATIONS("applications", "APPLICATIONS"),
    SETTINGS("settings", "SETTINGS");

    companion object {
        fun fromStableId(stableId: String): SpaceId? = entries.firstOrNull { it.stableId == stableId }
    }
}

data class SpaceConfigurationInput(
    val orderedSpaceIds: List<String>,
    val anchorSpaceId: String?
)

data class SpaceConfiguration(
    val order: List<SpaceId>,
    val anchor: SpaceId
)

private val builtInSpaceOrder = listOf(SpaceId.AMBIENT, SpaceId.APPLICATIONS, SpaceId.SETTINGS)

val DEFAULT_PRIMARY_SPACE_CONFIGURATION = SpaceConfigurationInput(
    orderedSpaceIds = listOf(
        SpaceId.AMBIENT.stableId,
        SpaceId.APPLICATIONS.stableId,
        SpaceId.SETTINGS.stableId
    ),
    anchorSpaceId = SpaceId.AMBIENT.stableId
)

val DEFAULT_SECONDARY_SPACE_CONFIGURATION = SpaceConfigurationInput(
    orderedSpaceIds = listOf(
        SpaceId.APPLICATIONS.stableId,
        SpaceId.AMBIENT.stableId,
        SpaceId.SETTINGS.stableId
    ),
    anchorSpaceId = SpaceId.APPLICATIONS.stableId
)

/** Pure repair seam for future persisted-like stable IDs; this pass does not persist configuration. */
fun normalizeSpaceConfiguration(input: SpaceConfigurationInput): SpaceConfiguration {
    val order = input.orderedSpaceIds
        .mapNotNull(SpaceId::fromStableId)
        .distinct()
        .ifEmpty { builtInSpaceOrder }
    val requestedAnchor = input.anchorSpaceId?.let(SpaceId::fromStableId)
    return SpaceConfiguration(order, requestedAnchor?.takeIf(order::contains) ?: order.first())
}

enum class SettingsCategory(val title: String) {
    APPEARANCE("Appearance"),
    DRAWER("Drawer"),
    DISPLAY("Display"),
    CONTROLS("Controls")
}

enum class SomnSettingsAction {
    OPEN_APPEARANCE,
    OPEN_DRAWER,
    OPEN_DISPLAY,
    OPEN_CONTROLS,
    BACK_TO_SETTINGS,
    CYCLE_APPEARANCE,
    CYCLE_CORNER_STYLE,
    ADJUST_OUTER_GAP,
    CYCLE_APP_ICON_PACK,
    TOGGLE_IMMERSIVE,
    CYCLE_APPS_DRAWER_LAYOUT,
    CYCLE_APPS_SELECTION_PANEL,
    CYCLE_APPS_FOLDER_PICKER_POSITION,
    CYCLE_APPS_ITEM_FILL,
    CYCLE_FOLDER_STRIP_STYLE,
    CHOOSE_BACKDROP,
    CLEAR_BACKDROP,
    FOCAL_LEFT,
    FOCAL_RIGHT,
    FOCAL_UP,
    FOCAL_DOWN,
    RESET_FOCAL,
    OPEN_DIAGNOSTICS
}

internal fun orderedSettingsActions(
    diagnosticsAvailable: Boolean,
    applicationsEnabled: Boolean = true,
    category: SettingsCategory? = null
): List<SomnSettingsAction> =
    when (category) {
        null -> buildList {
            add(SomnSettingsAction.OPEN_APPEARANCE)
            if (applicationsEnabled) add(SomnSettingsAction.OPEN_DRAWER)
            add(SomnSettingsAction.OPEN_DISPLAY)
            add(SomnSettingsAction.OPEN_CONTROLS)
            if (diagnosticsAvailable) add(SomnSettingsAction.OPEN_DIAGNOSTICS)
        }
        SettingsCategory.APPEARANCE -> listOf(
            SomnSettingsAction.BACK_TO_SETTINGS,
            SomnSettingsAction.CYCLE_APPEARANCE,
            SomnSettingsAction.CYCLE_CORNER_STYLE,
            SomnSettingsAction.ADJUST_OUTER_GAP,
            SomnSettingsAction.CYCLE_APP_ICON_PACK,
            SomnSettingsAction.CHOOSE_BACKDROP,
            SomnSettingsAction.CLEAR_BACKDROP,
            SomnSettingsAction.FOCAL_LEFT,
            SomnSettingsAction.FOCAL_RIGHT,
            SomnSettingsAction.FOCAL_UP,
            SomnSettingsAction.FOCAL_DOWN,
            SomnSettingsAction.RESET_FOCAL
        )
        SettingsCategory.DRAWER -> listOf(
            SomnSettingsAction.BACK_TO_SETTINGS,
            SomnSettingsAction.CYCLE_APPS_DRAWER_LAYOUT,
            SomnSettingsAction.CYCLE_APPS_SELECTION_PANEL,
            SomnSettingsAction.CYCLE_APPS_FOLDER_PICKER_POSITION,
            SomnSettingsAction.CYCLE_APPS_ITEM_FILL,
            SomnSettingsAction.CYCLE_FOLDER_STRIP_STYLE
        )
        SettingsCategory.DISPLAY -> listOf(
            SomnSettingsAction.BACK_TO_SETTINGS,
            SomnSettingsAction.TOGGLE_IMMERSIVE
        )
        SettingsCategory.CONTROLS -> listOf(SomnSettingsAction.BACK_TO_SETTINGS)
    }

data class SurfaceState(
    val currentSpace: SpaceId,
    val applications: ApplicationsState = ApplicationsState(),
    val settingsSelection: Int = 0,
    val settingsCategory: SettingsCategory? = null,
    val settingsCategorySelection: Int = 1
)

enum class ApplicationsConfirmResult { LAUNCH_SELECTED, IME_REQUESTED, NOTHING_SELECTED }

enum class AppContextAction(val title: String, val destination: LauncherSurface? = null) {
    OPEN_TOP("Open on top", LauncherSurface.PRIMARY),
    OPEN_BOTTOM("Open on bottom", LauncherSurface.SECONDARY),
    APP_INFO("App info"),
    ADD_TO_FOLDER("Add to folder…"),
    REMOVE_FROM_FOLDER("Remove from this folder")
}

internal data class AppContextMenu(
    val source: LauncherSurface,
    val app: LauncherApp,
    val highlighted: AppContextAction = AppContextAction.OPEN_TOP
)

internal data class AppContextRequest(
    val app: LauncherApp,
    val action: AppContextAction,
    val target: LauncherSurface
)

enum class LauncherCommand {
    UP, DOWN, LEFT, RIGHT, CONFIRM, BACK,
    PREVIOUS_SPACE, NEXT_SPACE,
    PREVIOUS_APP_COLLECTION, NEXT_APP_COLLECTION,
    TOGGLE_LOGICAL_FOCUS, TOGGLE_APPLICATIONS_SEARCH, CONTEXT_COMMANDS, BROWSE_APP_FOLDERS
}

class LauncherState(
    val diagnosticsAvailable: Boolean = false,
    primaryConfigurationInput: SpaceConfigurationInput = DEFAULT_PRIMARY_SPACE_CONFIGURATION,
    secondaryConfigurationInput: SpaceConfigurationInput = DEFAULT_SECONDARY_SPACE_CONFIGURATION
) {
    private val primaryConfiguration = normalizeSpaceConfiguration(primaryConfigurationInput)
    private val secondaryConfiguration = normalizeSpaceConfiguration(secondaryConfigurationInput)
    var apps by mutableStateOf<List<LauncherApp>>(emptyList())
        private set
    var loading by mutableStateOf(true)
        private set
    var error by mutableStateOf<String?>(null)
        private set
    var status by mutableStateOf("Discovering launchable applications…")
        private set
    var statusRevision by mutableStateOf(0)
        private set
    var statusExpiresAtNanos by mutableStateOf(nextStatusExpiryNanos())
        private set
    var logicalFocus by mutableStateOf(LauncherSurface.PRIMARY)
        private set
    var primarySurface by mutableStateOf(SurfaceState(primaryConfiguration.anchor))
        private set
    var secondarySurface by mutableStateOf(SurfaceState(secondaryConfiguration.anchor))
        private set
    var primaryDisplayId by mutableStateOf(0)
        private set
    var secondaryTopology by mutableStateOf(SecondaryTopologySummary())
        private set
    var secondaryTopologyRevision by mutableStateOf(0L)
        private set
    var backdropSettings by mutableStateOf(BackdropSettings())
        private set
    internal var appsDrawerLayouts by mutableStateOf(AppsDrawerLayouts())
        private set
    internal var appsSelectionPanels by mutableStateOf(AppsSelectionPanels())
        private set
    internal var appsFolderPickerPositions by mutableStateOf(AppsFolderPickerPositions())
        private set
    internal var appsItemFills by mutableStateOf(AppsItemFills())
        private set
    internal var folderStripStyles by mutableStateOf(FolderStripStyles())
        private set
    internal var launcherThemes by mutableStateOf(LauncherThemes())
        private set
    internal var launcherCornerStyles by mutableStateOf(LauncherCornerStyles())
        private set
    internal var launcherOuterGaps by mutableStateOf(LauncherOuterGaps())
        private set
    internal var appIconPackSettings by mutableStateOf(AppIconPackSettings())
        private set
    internal var immersiveModes by mutableStateOf(LauncherImmersiveModes())
        private set
    internal var appContextMenu by mutableStateOf<AppContextMenu?>(null)
        private set
    internal var appFolders by mutableStateOf<List<AppFolder>>(emptyList())
        private set
    internal var appFolderPicker by mutableStateOf<AppFolderPicker?>(null)
        private set

    val secondaryDisplayId: Int? get() = secondaryTopology.candidateDisplayId
    val secondaryDisplayPowerState: SecondaryDisplayPowerState get() = secondaryTopology.candidatePowerState
    val secondaryActivityPresent: Boolean get() = secondaryTopology.activityPresent
    val secondaryActivityRole: SecondaryActivityRole? get() = secondaryTopology.preferredActivityRole
    val fallbackPresentationPresent: Boolean get() = secondaryTopology.presentationPresent

    val secondarySurfacePresent: Boolean
        get() = secondaryTopology.surfacePresent

    val secondaryDisplayUsable: Boolean
        get() = secondaryDisplayId != null && secondaryDisplayPowerState == SecondaryDisplayPowerState.ON

    val secondaryInteractive: Boolean
        get() = secondaryDisplayUsable && secondarySurfacePresent

    val secondaryLaunchEligible: Boolean
        get() = secondaryInteractive
    val canRetryDiscovery: Boolean
        get() = apps.isEmpty() && error != null && !loading

    fun showApps(result: List<LauncherApp>) {
        appContextMenu?.let { menu ->
            if (result.none {
                it.componentKey == menu.app.componentKey &&
                    (it.user === menu.app.user || it.user == menu.app.user)
            }) appContextMenu = null
        }
        appFolderPicker?.app?.let { app ->
            if (result.none { it.componentKey == app.componentKey }) appFolderPicker = null
        }
        apps = result
        loading = false
        error = null
        reconcileApplications()
        publishStatus(
            if (result.isEmpty()) {
                "No launchable applications are visible to this user"
            } else {
                "${result.size} applications ready"
            }
        )
    }

    fun beginDiscovery() {
        loading = true
        error = null
        publishStatus(
            if (apps.isEmpty()) {
                "Discovering launchable applications…"
            } else {
                "Refreshing ${apps.size} launchable applications…"
            }
        )
    }

    fun showError(message: String) {
        loading = false
        if (apps.isEmpty()) {
            error = message
            publishStatus("Application discovery failed • press A or touch to retry")
        } else {
            error = null
            publishStatus("Application refresh failed • keeping ${apps.size} known applications")
        }
    }

    fun consumeSecondarySummary(summary: SecondaryTopologySummary) {
        if (secondaryTopology.candidateDisplayId != summary.candidateDisplayId ||
            secondaryTopology.candidatePowerState != summary.candidatePowerState
        ) {
            secondaryTopologyRevision += 1
        }
        secondaryTopology = summary
        if (!secondaryInteractive && logicalFocus == LauncherSurface.SECONDARY) {
            changeLogicalFocus(LauncherSurface.PRIMARY)
        } else if (!secondaryLaunchEligible && appContextMenu?.highlighted == AppContextAction.OPEN_BOTTOM) {
            moveAppContextSelection(1)
        }
    }

    fun updatePrimaryDisplay(displayId: Int) {
        primaryDisplayId = displayId
    }

    fun updateStatus(message: String) {
        publishStatus(message)
    }

    fun updateBackdropSettings(settings: BackdropSettings) {
        backdropSettings = mapBackdropPreferences(settings.uri, settings.focalX, settings.focalY)
    }

    internal fun updateAppsDrawerLayouts(layouts: AppsDrawerLayouts) {
        appsDrawerLayouts = layouts
    }

    internal fun updateAppsSelectionPanels(panels: AppsSelectionPanels) {
        appsSelectionPanels = panels
    }

    internal fun updateAppsFolderPickerPositions(positions: AppsFolderPickerPositions) {
        appsFolderPickerPositions = positions
    }

    internal fun updateAppsItemFills(fills: AppsItemFills) {
        appsItemFills = fills
    }

    internal fun updateFolderStripStyles(styles: FolderStripStyles) {
        folderStripStyles = styles
    }

    internal fun updateLauncherThemes(themes: LauncherThemes) {
        launcherThemes = themes
    }

    internal fun updateLauncherCornerStyles(styles: LauncherCornerStyles) {
        launcherCornerStyles = styles
    }

    internal fun updateLauncherOuterGaps(gaps: LauncherOuterGaps) {
        launcherOuterGaps = gaps
    }

    internal fun effectiveShellInset(surface: LauncherSurface) =
        launcherThemes[surface].effectiveShellInset(launcherOuterGaps[surface])

    internal fun updateAppIconPackSettings(settings: AppIconPackSettings) {
        appIconPackSettings = settings
    }

    internal fun updateImmersiveModes(modes: LauncherImmersiveModes) {
        immersiveModes = modes
    }

    internal fun updateAppFolders(folders: List<AppFolder>, rename: AppFolderRename? = null) {
        val previous = appFolders
        if (previous == folders && (rename == null || rename.from == rename.name)) return
        appFolders = folders
        appFolderPicker = appFolderPicker?.reconcileFolders(previous, folders)
        reconcileApplications(rename)
        if (appContextMenu?.highlighted == AppContextAction.REMOVE_FROM_FOLDER &&
            !appContextActionEnabled(AppContextAction.REMOVE_FROM_FOLDER)
        ) moveAppContextSelection(-1)
    }

    private fun reconcileApplications(rename: AppFolderRename? = null) {
        LauncherSurface.entries.forEach { surface ->
            val current = surfaceState(surface)
            val applications = current.applications
            val name = applications.folderName
            val repaired = when {
                name == null -> applications
                rename != null && name == rename.from -> applications.copy(folderName = rename.name)
                appFolders.none { it.name == name } ->
                    applications.copy(folderName = null, folderSearch = null)
                else -> applications
            }
            updateSurface(surface, current.copy(
                applications = repaired.reconcile(applicationsCatalog(repaired))
            ))
        }
    }

    fun activate(surface: LauncherSurface): Boolean {
        if (surface == LauncherSurface.SECONDARY) {
            if (secondaryDisplayPowerState == SecondaryDisplayPowerState.UNAVAILABLE) {
                publishStatus("No secondary display is available")
                return false
            }
            if (secondaryDisplayPowerState == SecondaryDisplayPowerState.OFF) {
                publishStatus("Secondary display is off")
                return false
            }
            if (!secondarySurfacePresent) {
                publishStatus("Secondary workspace is not present")
                return false
            }
        }
        changeLogicalFocus(surface)
        return true
    }

    /** Stable-identity touch selection; catalog indexes are not stored as selection identity. */
    fun touchSelect(surface: LauncherSurface, componentKey: String): Boolean {
        if (!activateForTouch(surface)) return false
        val current = surfaceState(surface)
        if (current.currentSpace != SpaceId.APPLICATIONS) return false
        if (projectedApps(surface).none { it.componentKey == componentKey }) return false
        selectApplicationResult(surface, componentKey)
        return true
    }

    /** Revalidate the rendered app before changing focus or invoking an action. */
    internal fun selectPointedApp(surface: LauncherSurface, app: LauncherApp): LauncherApp? {
        if (space(surface) != SpaceId.APPLICATIONS ||
            appContextMenu?.source == surface || appFolderPicker?.surface == surface
        ) return null
        val currentApp = projectedApps(surface).firstOrNull {
            it.componentKey == app.componentKey && (it.user === app.user || it.user == app.user)
        } ?: return null
        if (!activateForTouch(surface)) return null
        selectApplicationResult(surface, currentApp.componentKey)
        return currentApp
    }

    private fun selectApplicationResult(surface: LauncherSurface, componentKey: String) {
        val current = surfaceState(surface)
        val next = current.applications.select(componentKey, applicationsCatalog(current.applications))
        updateSurface(surface, current.copy(applications = next))
    }

    fun touchSelectSetting(surface: LauncherSurface, index: Int): Boolean {
        if (!activateForTouch(surface)) return false
        if (space(surface) != SpaceId.SETTINGS || index !in settingsActions(surface).indices) return false
        select(surface, index)
        return true
    }

    internal fun openSettingsCategory(surface: LauncherSurface, category: SettingsCategory) {
        val current = surfaceState(surface)
        if (current.currentSpace != SpaceId.SETTINGS || current.settingsCategory != null) return
        if (category == SettingsCategory.DRAWER &&
            SpaceId.APPLICATIONS !in spaceConfiguration(surface).order
        ) return
        updateSurface(surface, current.copy(settingsCategory = category, settingsCategorySelection = 1))
    }

    internal fun closeSettingsCategory(surface: LauncherSurface): Boolean {
        val current = surfaceState(surface)
        if (current.settingsCategory == null) return false
        updateSurface(surface, current.copy(settingsCategory = null, settingsCategorySelection = 1))
        return true
    }

    fun touchSearch(surface: LauncherSurface): Boolean {
        if (!activateForTouch(surface)) return false
        val current = surfaceState(surface)
        if (current.currentSpace != SpaceId.APPLICATIONS) return false
        val next = current.applications.beginFolderSearch().requestIme()
        updateSurface(surface, current.copy(applications = next.reconcile(applicationsCatalog(next))))
        return true
    }

    fun touchSpace(surface: LauncherSurface, space: SpaceId): Boolean {
        if (!activateForTouch(surface)) return false
        return setSpace(surface, space)
    }

    /** Returns whether this touch is allowed to act on the requested logical surface. */
    fun touchActivate(surface: LauncherSurface): Boolean {
        return activateForTouch(surface)
    }

    fun toggleLogicalFocus() {
        if (logicalFocus == LauncherSurface.PRIMARY) {
            if (secondaryDisplayPowerState == SecondaryDisplayPowerState.UNAVAILABLE) {
                publishStatus("No secondary display is available")
            } else if (secondaryDisplayPowerState == SecondaryDisplayPowerState.OFF) {
                publishStatus("Secondary display is off")
            } else if (!secondarySurfacePresent) {
                publishStatus("Secondary workspace is not present")
            } else {
                changeLogicalFocus(LauncherSurface.SECONDARY)
            }
        } else {
            changeLogicalFocus(LauncherSurface.PRIMARY)
        }
    }

    fun surfaceState(surface: LauncherSurface): SurfaceState =
        if (surface == LauncherSurface.PRIMARY) primarySurface else secondarySurface

    fun spaceConfiguration(surface: LauncherSurface): SpaceConfiguration =
        if (surface == LauncherSurface.PRIMARY) primaryConfiguration else secondaryConfiguration

    fun space(surface: LauncherSurface): SpaceId = surfaceState(surface).currentSpace

    fun settingsActions(surface: LauncherSurface): List<SomnSettingsAction> =
        orderedSettingsActions(
            diagnosticsAvailable = diagnosticsAvailable,
            applicationsEnabled = SpaceId.APPLICATIONS in spaceConfiguration(surface).order,
            category = surfaceState(surface).settingsCategory
        )

    internal fun selectedSettingsAction(surface: LauncherSurface): SomnSettingsAction? =
        settingsActions(surface).getOrNull(selection(surface))

    internal fun selectedOuterGapStep(surface: LauncherSurface, command: LauncherCommand): OuterGapAdjustment? {
        if (space(surface) != SpaceId.SETTINGS ||
            selectedSettingsAction(surface) != SomnSettingsAction.ADJUST_OUTER_GAP
        ) return null
        return when (command) {
            LauncherCommand.LEFT -> OuterGapAdjustment.DECREASE
            LauncherCommand.RIGHT -> OuterGapAdjustment.INCREASE
            else -> null
        }
    }

    fun selection(surface: LauncherSurface): Int {
        val surfaceState = surfaceState(surface)
        return when (surfaceState.currentSpace) {
            SpaceId.AMBIENT -> 0
            SpaceId.APPLICATIONS -> projectedApps(surface).indexOfFirst {
                it.componentKey == surfaceState.applications.selectedComponentKey
            }.coerceAtLeast(0)
            SpaceId.SETTINGS -> if (surfaceState.settingsCategory == null) {
                surfaceState.settingsSelection
            } else surfaceState.settingsCategorySelection
        }
    }

    fun selectedApp(surface: LauncherSurface): LauncherApp? =
        surfaceState(surface).applications.selectedComponentKey?.let { selected ->
            projectedApps(surface).firstOrNull { it.componentKey == selected }
        }

    internal fun toggleAppContextMenu(surface: LauncherSurface = logicalFocus) {
        if (dismissAppContextMenu(surface)) return
        if (space(surface) != SpaceId.APPLICATIONS) return
        val app = selectedApp(surface) ?: return
        if (!activate(surface)) return
        showAppContextMenu(surface, app)
    }

    internal fun showAppContextMenu(surface: LauncherSurface, app: LauncherApp) {
        val current = surfaceState(surface)
        if (current.applications.interactionTarget == ApplicationsInteractionTarget.SEARCH) {
            // Hide the native editor while the overlay is open, but leave Search and its query
            // in place so Back still unwinds them in the usual order after the menu closes.
            updateSurface(surface, current.copy(applications = current.applications.targetSearch()))
        }
        appContextMenu = AppContextMenu(surface, app)
    }

    internal fun dismissAppContextMenu(surface: LauncherSurface): Boolean {
        if (appContextMenu?.source != surface) return false
        appContextMenu = null
        return true
    }

    internal fun appContextActionEnabled(action: AppContextAction): Boolean =
        when (action) {
            AppContextAction.OPEN_BOTTOM -> secondaryLaunchEligible
            AppContextAction.REMOVE_FROM_FOLDER -> appContextMenu?.let {
                viewedFolder(it.source)?.memberKeys?.contains(it.app.componentKey)
            } == true
            else -> true
        }

    internal fun appContextActions(): List<AppContextAction> = AppContextAction.entries.filter {
        it != AppContextAction.REMOVE_FROM_FOLDER || appContextActionEnabled(it)
    }

    internal fun moveAppContextSelection(delta: Int) {
        val menu = appContextMenu ?: return
        val actions = AppContextAction.entries
        var next = menu.highlighted.ordinal + delta
        while (next in actions.indices) {
            val action = actions[next]
            if (appContextActionEnabled(action)) {
                appContextMenu = menu.copy(highlighted = action)
                return
            }
            next += delta
        }
    }

    internal fun takeAppContextAction(source: LauncherSurface, action: AppContextAction): AppContextRequest? {
        val menu = appContextMenu?.takeIf { it.source == source } ?: return null
        if (!appContextActionEnabled(action)) return null
        appContextMenu = null
        return AppContextRequest(menu.app, action, action.destination ?: menu.source)
    }

    internal fun browseAppFolders(surface: LauncherSurface = logicalFocus) {
        if (appFolderPicker?.saving == true || space(surface) != SpaceId.APPLICATIONS || !activate(surface)) return
        if (dismissAppFolderPicker(surface)) return
        val current = surfaceState(surface)
        if (current.applications.interactionTarget == ApplicationsInteractionTarget.SEARCH) {
            updateSurface(surface, current.copy(applications = current.applications.targetSearch()))
        }
        appFolderPicker = AppFolderPicker(
            surface,
            highlighted = appFolders.indexOfFirst { it.name == current.applications.folderName } + 1
        )
    }

    internal fun openAddToFolder(request: AppContextRequest) {
        appFolderPicker = AppFolderPicker(request.target, request.app)
    }

    internal fun dismissAppFolderPicker(surface: LauncherSurface): Boolean {
        if (appFolderPicker?.surface != surface) return false
        appFolderPicker = null
        return true
    }

    internal fun updateAppFolderPicker(picker: AppFolderPicker) {
        if (appFolderPicker?.surface == picker.surface) appFolderPicker = picker
    }

    internal fun backAppFolderPicker(picker: AppFolderPicker) {
        if (appFolderPicker !== picker || picker.saving) return
        appFolderPicker = picker.back(appFolders)
    }

    internal fun touchOpenAppFolderActions(surface: LauncherSurface, name: String) {
        if (appFolderPicker?.saving == true || !canPointAtAppCollection(surface, name) ||
            !activateForTouch(surface)
        ) return
        appFolderPicker = AppFolderPicker(
            surface, page = AppFolderPage.ACTIONS, folderName = name, directActions = true
        )
    }

    internal fun touchChooseAppCollection(surface: LauncherSurface, name: String?) {
        if (canPointAtAppCollection(surface, name) && activateForTouch(surface)) {
            chooseAppCollection(surface, name)
        }
    }

    private fun canPointAtAppCollection(surface: LauncherSurface, name: String?): Boolean =
        space(surface) == SpaceId.APPLICATIONS && appContextMenu?.source != surface &&
            appFolderPicker?.surface != surface && (name == null || appFolders.any { it.name == name })

    internal fun cycleAppCollection(delta: Int) {
        val surface = logicalFocus
        if (space(surface) != SpaceId.APPLICATIONS || appFolders.isEmpty() ||
            appContextMenu != null || appFolderPicker != null
        ) return
        val applications = applicationsState(surface)
        if (applications.searchEditingRequested) return

        // Match the rail: temporary global results count as All Apps (index zero).
        val activeFolder = applications.folderName.takeIf { applications.folderSearch == null }
        val current = appFolders.indexOfFirst { it.name == activeFolder } + 1
        val next = (current + delta).mod(appFolders.size + 1)
        chooseAppCollection(surface, appFolders.getOrNull(next - 1)?.name)
    }

    internal fun chooseAppCollection(surface: LauncherSurface, name: String?) {
        if (name != null && appFolders.none { it.name == name }) return
        dismissAppFolderPicker(surface)
        val current = surfaceState(surface)
        val applications = current.applications
        val next = when {
            applications.folderName == name && applications.folderSearch != null ->
                applications.leaveFolderSearch().let { it.reconcile(applicationsCatalog(it)) }
            applications.folderName == name && applications.query.isEmpty() ->
                applications.targetResults()
            else -> applications.leaveFolderSearch().copy(folderName = name, query = "").let {
                it.resetListToTop(applicationsCatalog(it))
            }
        }
        updateSurface(surface, current.copy(applications = next))
    }

    internal fun viewedFolder(surface: LauncherSurface): AppFolder? {
        val applications = applicationsState(surface)
        return appFolders.firstOrNull { it.name == applications.folderName && applications.folderSearch == null }
    }

    fun applicationsState(surface: LauncherSurface): ApplicationsState =
        surfaceState(surface).applications

    private fun applicationsCatalog(applications: ApplicationsState): List<LauncherApp> =
        appFolderCatalog(apps, appFolders, applications.folderName.takeIf { applications.folderSearch == null })

    fun projectedApps(surface: LauncherSurface): List<LauncherApp> =
        applicationsState(surface).let { projectApplications(applicationsCatalog(it), it.query) }

    fun updateApplicationsQuery(surface: LauncherSurface, query: String) {
        val current = surfaceState(surface)
        val applications = current.applications.beginFolderSearch()
        updateSurface(
            surface,
            current.copy(applications = applications.withQuery(query, applicationsCatalog(applications)))
        )
    }

    internal fun touchClearApplicationsQuery(surface: LauncherSurface): Boolean {
        val current = surfaceState(surface)
        if (current.currentSpace != SpaceId.APPLICATIONS || current.applications.query.isEmpty() ||
            appContextMenu?.source == surface || appFolderPicker?.surface == surface ||
            !activateForTouch(surface)
        ) return false
        updateSurface(surface, current.copy(applications = clearApplicationsQuery(current.applications)))
        return true
    }

    private fun clearApplicationsQuery(applications: ApplicationsState): ApplicationsState =
        if (applications.folderSearch != null) {
            val folder = applications.leaveFolderSearch()
            folder.reconcile(applicationsCatalog(folder))
        } else {
            applications.withQuery("", applicationsCatalog(applications))
        }

    fun consumeApplicationsImeRequest(surface: LauncherSurface, revision: Long) {
        val current = surfaceState(surface)
        updateSurface(
            surface,
            current.copy(applications = current.applications.consumeImeRequest(revision))
        )
    }

    fun confirmApplications(surface: LauncherSurface = logicalFocus): ApplicationsConfirmResult {
        val current = surfaceState(surface)
        if (current.currentSpace != SpaceId.APPLICATIONS) {
            return ApplicationsConfirmResult.NOTHING_SELECTED
        }
        if (current.applications.interactionTarget == ApplicationsInteractionTarget.SEARCH) {
            val next = current.applications.beginFolderSearch().requestIme()
            updateSurface(surface, current.copy(applications = next.reconcile(applicationsCatalog(next))))
            return ApplicationsConfirmResult.IME_REQUESTED
        }
        return if (selectedApp(surface) != null) {
            ApplicationsConfirmResult.LAUNCH_SELECTED
        } else {
            ApplicationsConfirmResult.NOTHING_SELECTED
        }
    }

    val applicationsSearchShortcutEnabled: Boolean
        get() = space(logicalFocus) == SpaceId.APPLICATIONS

    /** Follows semantic focus, even when Android delivers the shortcut to the other host. */
    fun toggleApplicationsSearch(): Boolean {
        if (!applicationsSearchShortcutEnabled) return false
        val surface = logicalFocus
        val current = surfaceState(surface)
        val applications = current.applications
        val requestingIme = !applications.searchEditingRequested
        val next = if (requestingIme) applications.beginFolderSearch().requestIme()
        else if (applications.folderSearch != null) applications.leaveFolderSearch()
        else applications.targetResults()
        updateSurface(surface, current.copy(applications = next.reconcile(applicationsCatalog(next))))
        return requestingIme
    }

    fun select(surface: LauncherSurface, index: Int) {
        val current = surfaceState(surface)
        if (current.currentSpace == SpaceId.AMBIENT) return
        val maximum = when (current.currentSpace) {
            SpaceId.AMBIENT -> return
            SpaceId.APPLICATIONS -> projectedApps(surface).lastIndex
            SpaceId.SETTINGS -> if (current.settingsCategory == SettingsCategory.CONTROLS) {
                ControlsShortcut.entries.size // Index zero is Back; the rest are read-only rows.
            } else settingsActions(surface).lastIndex
        }
        if (maximum < 0) return
        val safe = index.coerceIn(0, maximum)
        updateSurface(surface, when (current.currentSpace) {
            SpaceId.AMBIENT -> current
            SpaceId.APPLICATIONS -> current.copy(
                applications = current.applications.select(
                    projectedApps(surface)[safe].componentKey,
                    applicationsCatalog(current.applications)
                )
            )
            SpaceId.SETTINGS -> if (current.settingsCategory == null) {
                current.copy(settingsSelection = safe)
            } else current.copy(settingsCategorySelection = safe)
        })
    }

    fun setSpace(surface: LauncherSurface, space: SpaceId): Boolean {
        if (space !in spaceConfiguration(surface).order) return false
        val current = surfaceState(surface)
        val applications = if (
            current.currentSpace == SpaceId.APPLICATIONS &&
            space != SpaceId.APPLICATIONS
        ) {
            val previous = current.applications
            // A detour through Settings to change the drawer layout keeps the same results.
            previous.copy(
                pendingImeRequestRevision = null,
                searchEditingRequested = false,
                navigationRequest = previous.navigationRequest
                    .takeUnless { it is ApplicationsNavigationRequest.ResetToTop }
            )
        } else {
            current.applications
        }
        updateSurface(
            surface,
            current.copy(
                currentSpace = space,
                applications = applications,
                settingsCategory = current.settingsCategory.takeIf { space == SpaceId.SETTINGS },
                settingsCategorySelection = if (space == SpaceId.SETTINGS) current.settingsCategorySelection else 1
            )
        )
        return true
    }

    fun changeSpace(surface: LauncherSurface = logicalFocus, delta: Int) {
        val order = spaceConfiguration(surface).order
        val next = (order.indexOf(space(surface)) + delta).coerceIn(order.indices)
        setSpace(surface, order[next])
    }

    fun handleHome(surface: LauncherSurface) {
        if (!activate(surface)) return
        dismissAppContextMenu(surface)
        dismissAppFolderPicker(surface)
        closeSettingsCategory(surface)
        val anchor = spaceConfiguration(surface).anchor
        val moved = space(surface) != anchor
        if (moved) {
            setSpace(surface, anchor)
        }
        normalizeSpaceLanding(surface, anchor)
        publishStatus(
            if (moved) "${surface.label()} returned to ${anchor.title}"
            else "${surface.label()} ${anchor.title} landing"
        )
    }

    fun navigate(
        command: LauncherCommand,
        surface: LauncherSurface = logicalFocus,
        applicationsViewport: ApplicationsViewportObservation? = null,
        applicationsGridColumns: Int? = null
    ) {
        if (command == LauncherCommand.PREVIOUS_SPACE || command == LauncherCommand.NEXT_SPACE) {
            changeSpace(surface, if (command == LauncherCommand.PREVIOUS_SPACE) -1 else 1)
            return
        }
        if (space(surface) == SpaceId.APPLICATIONS) {
            if (appsDrawerLayouts[surface] == AppsDrawerLayout.RAIL_GRID) {
                navigateApplicationsGrid(command, surface, applicationsGridColumns)
            } else {
                navigateApplications(command, surface, applicationsViewport)
            }
            return
        }
        val delta = when (command) {
            LauncherCommand.UP -> -1
            LauncherCommand.DOWN -> 1
            LauncherCommand.LEFT, LauncherCommand.RIGHT -> return
            else -> return
        }
        select(surface, selection(surface) + delta)
    }

    /** Semantic Back follows logical focus; Android dispatcher Back follows its actual host. */
    fun handleBack(
        origin: BackOrigin,
        receiverSurface: LauncherSurface,
        hostRole: LauncherHostRole
    ): BackResult {
        val targetSurface = when (origin) {
            BackOrigin.SEMANTIC_INPUT -> logicalFocus
            BackOrigin.ANDROID_SYSTEM -> receiverSurface
        }
        if (dismissAppContextMenu(targetSurface)) {
            return BackResult(targetSurface, BackOutcome.LOCAL_UNWIND, finishReceiver = false)
        }
        val picker = appFolderPicker?.takeIf { it.surface == targetSurface }
        if (picker != null) {
            backAppFolderPicker(picker)
            return BackResult(targetSurface, BackOutcome.LOCAL_UNWIND, finishReceiver = false)
        }
        if (closeSettingsCategory(targetSurface)) {
            return BackResult(targetSurface, BackOutcome.LOCAL_UNWIND, finishReceiver = false)
        }
        if (origin == BackOrigin.ANDROID_SYSTEM) activate(receiverSurface)
        val mayExitReceiver = targetSurface == receiverSurface &&
            hostRole == LauncherHostRole.PRIMARY_APP_FALLBACK
        if (space(targetSurface) == SpaceId.APPLICATIONS) {
            val outcome = unwindApplications(targetSurface)
            publishStatus(
                "${targetSurface.label()} APPLICATIONS" +
                    if (outcome == BackOutcome.CONSUMED_AT_ROOT) " root" else ""
            )
            return BackResult(targetSurface, outcome, finishReceiver = false)
        }
        val outcome = if (mayExitReceiver) {
            publishStatus("Leaving Somn app mode")
            BackOutcome.EXIT_HOST
        } else {
            publishStatus("${targetSurface.label()} ${space(targetSurface).title} root")
            BackOutcome.CONSUMED_AT_ROOT
        }
        return BackResult(targetSurface, outcome, finishReceiver = outcome == BackOutcome.EXIT_HOST)
    }

    private fun updateSurface(surface: LauncherSurface, value: SurfaceState) {
        if (value.currentSpace != SpaceId.APPLICATIONS) {
            dismissAppContextMenu(surface)
            dismissAppFolderPicker(surface)
        }
        if (surface == LauncherSurface.PRIMARY) primarySurface = value else secondarySurface = value
    }

    private fun activateForTouch(surface: LauncherSurface): Boolean {
        return activate(surface)
    }

    private fun changeLogicalFocus(surface: LauncherSurface) {
        if (logicalFocus != surface) {
            appContextMenu = null
            appFolderPicker = null
        }
        logicalFocus = surface
    }

    private fun publishStatus(message: String) {
        status = message
        statusRevision += 1
        statusExpiresAtNanos = nextStatusExpiryNanos()
    }

    private fun navigateApplications(
        command: LauncherCommand,
        surface: LauncherSurface,
        viewport: ApplicationsViewportObservation?
    ) {
        val current = surfaceState(surface)
        val applications = current.applications
        val catalog = applicationsCatalog(applications)
        val projection = projectedApps(surface)
        val index = projection.indexOfFirst {
            it.componentKey == applications.selectedComponentKey
        }
        val next = when (command) {
            LauncherCommand.UP -> {
                if (applications.interactionTarget == ApplicationsInteractionTarget.SEARCH) return
                if (index <= 0) applications.targetSearch()
                else applications.select(projection[index - 1].componentKey, catalog)
            }
            LauncherCommand.DOWN -> {
                if (applications.interactionTarget == ApplicationsInteractionTarget.SEARCH) {
                    applications.targetResults()
                } else if (index >= 0 && index < projection.lastIndex) {
                    applications.select(projection[index + 1].componentKey, catalog)
                } else {
                    return
                }
            }
            LauncherCommand.LEFT, LauncherCommand.RIGHT -> {
                if (applications.interactionTarget != ApplicationsInteractionTarget.LIST ||
                    viewport == null
                ) return
                val identity = ApplicationsProjectionIdentity.of(
                    projection.map(LauncherApp::componentKey)
                )
                val landing = applicationsViewportLanding(
                    expectedProjection = identity,
                    observation = viewport,
                    selectedComponentKey = applications.selectedComponentKey,
                    direction = if (command == LauncherCommand.LEFT) {
                        ApplicationsViewportDirection.LEFT
                    } else {
                        ApplicationsViewportDirection.RIGHT
                    }
                ) ?: return
                applications.select(landing.selectedComponentKey, catalog).copy(
                    navigationRequest = ApplicationsNavigationRequest.LandViewport(
                        landing, viewport.generation
                    )
                )
            }
            else -> return
        }
        val verticalMove = (command == LauncherCommand.UP || command == LauncherCommand.DOWN) &&
            next.interactionTarget == ApplicationsInteractionTarget.LIST &&
            next.selectedComponentKey != null
        updateSurface(surface, current.copy(
            applications = if (verticalMove) {
                next.copy(navigationRequest = ApplicationsNavigationRequest.CenterSelection())
            } else {
                next
            }
        ))
    }

    private fun navigateApplicationsGrid(
        command: LauncherCommand,
        surface: LauncherSurface,
        columns: Int?
    ) {
        val current = surfaceState(surface)
        val applications = current.applications
        val next = if (applications.interactionTarget == ApplicationsInteractionTarget.SEARCH) {
            if (command != LauncherCommand.DOWN) return
            applications.targetResults()
        } else {
            if (columns == null) return
            val projection = projectedApps(surface)
            val index = projection.indexOfFirst { it.componentKey == applications.selectedComponentKey }
            val destination = applicationsGridDestination(index, projection.size, columns, command)
                ?: return
            applications.select(projection[destination].componentKey, applicationsCatalog(applications))
        }
        updateSurface(surface, current.copy(applications = next.copy(
            navigationRequest = ApplicationsNavigationRequest.RevealGridSelection(
                command.takeIf { applications.interactionTarget == ApplicationsInteractionTarget.LIST }
            )
        )))
    }

    private fun unwindApplications(surface: LauncherSurface): BackOutcome {
        val current = surfaceState(surface)
        val applications = current.applications
        val next = when {
            applications.folderSearch != null -> clearApplicationsQuery(applications)
            applications.interactionTarget == ApplicationsInteractionTarget.SEARCH ->
                applications.targetResults()
            applications.query.isNotEmpty() -> clearApplicationsQuery(applications)
            else -> applications.resetListToTop(applicationsCatalog(applications))
        }
        updateSurface(surface, current.copy(applications = next))
        return if (next == applications) BackOutcome.CONSUMED_AT_ROOT else BackOutcome.LOCAL_UNWIND
    }

    private fun normalizeSpaceLanding(surface: LauncherSurface, space: SpaceId) {
        val current = surfaceState(surface)
        if (space != SpaceId.APPLICATIONS && current.applications.folderSearch == null) return
        val applications = current.applications.leaveFolderSearch()
        val catalog = applicationsCatalog(applications)
        val next = if (space == SpaceId.APPLICATIONS) applications.normalizeLanding(catalog)
            else applications.reconcile(catalog)
        updateSurface(surface, current.copy(applications = next))
    }

    private fun LauncherSurface.label(): String =
        name.lowercase().replaceFirstChar { it.uppercase() }

}

internal const val TRANSIENT_STATUS_DURATION_MILLIS = 3_500L

internal fun nextStatusExpiryNanos(nowNanos: Long = System.nanoTime()): Long =
    nowNanos + TRANSIENT_STATUS_DURATION_MILLIS * 1_000_000L

internal fun remainingStatusMillis(expiresAtNanos: Long, nowNanos: Long = System.nanoTime()): Long =
    ((expiresAtNanos - nowNanos) / 1_000_000L).coerceAtLeast(0L)
