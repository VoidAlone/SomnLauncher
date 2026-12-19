package com.voidalone.somnlauncher

import android.app.ActivityOptions
import android.app.Application
import android.content.Intent
import android.net.Uri
import android.content.pm.ApplicationInfo
import android.content.pm.LauncherApps
import android.content.pm.PackageManager
import android.hardware.display.DisplayManager
import android.os.Handler
import android.os.Looper
import android.os.Process
import android.os.UserHandle
import android.util.Log
import androidx.activity.ComponentActivity
import java.io.IOException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONException

private const val LAUNCHER_TAG = "SomnLauncher"

/** Process-scoped owner for launcher data and operations shared by both Home activities. */
class LauncherSession(private val application: Application) {
    val state = LauncherState(
        diagnosticsAvailable = isDiagnosticsAvailable(application.applicationInfo.flags)
    )
    val displayManager: DisplayManager = application.getSystemService(DisplayManager::class.java)
    private val launcherApps: LauncherApps = application.getSystemService(LauncherApps::class.java)
    val applicationIconLoader = ApplicationIconLoader(launcherApps)
    val applicationsViewportRegistry = ApplicationsViewportRegistry()
    private val mainHandler = Handler(Looper.getMainLooper())
    private val catalogAuthority = CatalogRefreshAuthority()
    private val processScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val backdropPreferences = BackdropPreferencesRepository(application)
    private val folderPreferences = AppFolderPreferences(application)
    private val folderUpdateMutex = Mutex()
    private val appsDrawerLayoutPreferences = AppsDrawerLayoutPreferences(application)
    private val appearancePreferences = AppearancePreferences(application)
    private val appearanceUpdateMutex = Mutex()
    private val iconPackCatalog = AppIconPackCatalog(application.packageManager)
    private val iconPackRefresh = MutableStateFlow(0L)
    private val catalogRefreshReasons = linkedSetOf<String>()
    private var automaticRetryAvailable = true
    private val catalogRefreshRunnable = Runnable {
        val reason = synchronized(catalogRefreshReasons) {
            catalogRefreshReasons.joinToString("+").also { catalogRefreshReasons.clear() }
        }
        requestCatalogLoad(reason.ifEmpty { "package_callback" }, invalidateActive = true)
    }
    private val automaticRetryRunnable = Runnable {
        requestCatalogLoad("automatic_retry", invalidateActive = true)
    }
    val secondaryDisplayCoordinator = SecondaryDisplayCoordinator(
        application,
        displayManager,
        state
    ) {
        applicationsViewportRegistry.invalidateSurface(LauncherSurface.SECONDARY)
    }

    private val packageCallback = object : LauncherApps.Callback() {
        override fun onPackageAdded(packageName: String, user: UserHandle) =
            handlePackageCallback(listOf(packageName), user, "package_added:$packageName")

        override fun onPackageRemoved(packageName: String, user: UserHandle) =
            handlePackageCallback(listOf(packageName), user, "package_removed:$packageName")

        override fun onPackageChanged(packageName: String, user: UserHandle) =
            handlePackageCallback(listOf(packageName), user, "package_changed:$packageName")

        override fun onPackagesAvailable(packageNames: Array<out String>, user: UserHandle, replacing: Boolean) =
            handlePackageCallback(
                packageNames.asList(),
                user,
                "packages_available:${packageNames.size}:replacing=$replacing"
            )

        override fun onPackagesUnavailable(packageNames: Array<out String>, user: UserHandle, replacing: Boolean) =
            handlePackageCallback(
                packageNames.asList(),
                user,
                "packages_unavailable:${packageNames.size}:replacing=$replacing"
            )

        override fun onPackagesSuspended(packageNames: Array<out String>, user: UserHandle) =
            handlePackageCallback(
                packageNames.asList(),
                user,
                "packages_suspended:${packageNames.size}"
            )

        override fun onPackagesUnsuspended(packageNames: Array<out String>, user: UserHandle) =
            handlePackageCallback(
                packageNames.asList(),
                user,
                "packages_unsuspended:${packageNames.size}"
            )
    }

    init {
        launcherApps.registerCallback(packageCallback, mainHandler)
        processScope.launch {
            backdropPreferences.settings.collectLatest(state::updateBackdropSettings)
        }
        processScope.launch {
            folderPreferences.folderChanges.onEach {
                // An emission can be queued while a local edit is committing. Under the same
                // lock, read the latest snapshot instead of replaying that stale emission.
                folderUpdateMutex.withLock { state.updateAppFolders(folderPreferences.currentFolders()) }
            }.catch { error ->
                if (error !is IOException && error !is JSONException) throw error
                Log.e(LAUNCHER_TAG, "event=folders_read_failed", error)
                state.updateStatus("Couldn't load app folders")
            }.collect()
        }
        processScope.launch {
            appsDrawerLayoutPreferences.layouts.catch { error ->
                if (error !is IOException) throw error
                Log.e(LAUNCHER_TAG, "event=apps_drawer_layout_read_failed", error)
                state.updateStatus("Couldn't load Apps drawer layouts")
            }.collectLatest { layouts ->
                for (surface in LauncherSurface.entries) {
                    if (layouts[surface] != state.appsDrawerLayouts[surface]) {
                        applicationsViewportRegistry.invalidateSurface(surface)
                    }
                }
                state.updateAppsDrawerLayouts(layouts)
            }
        }
        processScope.launch {
            appsDrawerLayoutPreferences.selectionPanels.catch { error ->
                if (error !is IOException) throw error
                Log.e(LAUNCHER_TAG, "event=apps_selection_panel_read_failed", error)
                state.updateStatus("Couldn't load Apps selection panels")
            }.collectLatest { panels ->
                for (surface in LauncherSurface.entries) {
                    if (panels[surface] != state.appsSelectionPanels[surface]) {
                        applicationsViewportRegistry.invalidateSurface(surface)
                    }
                }
                state.updateAppsSelectionPanels(panels)
            }
        }
        processScope.launch {
            appsDrawerLayoutPreferences.folderPickerPositions.catch { error ->
                if (error !is IOException) throw error
                Log.e(LAUNCHER_TAG, "event=apps_folder_picker_position_read_failed", error)
                state.updateStatus("Couldn't load folder picker positions")
            }.collectLatest { positions ->
                for (surface in LauncherSurface.entries) {
                    if (positions[surface] != state.appsFolderPickerPositions[surface]) {
                        applicationsViewportRegistry.invalidateSurface(surface)
                    }
                }
                state.updateAppsFolderPickerPositions(positions)
            }
        }
        processScope.launch {
            appsDrawerLayoutPreferences.itemFills.catch { error ->
                if (error !is IOException) throw error
                Log.e(LAUNCHER_TAG, "event=apps_item_fill_read_failed", error)
                state.updateStatus("Couldn't load app item fill")
            }.collectLatest(state::updateAppsItemFills)
        }
        processScope.launch {
            appsDrawerLayoutPreferences.folderStripStyles.catch { error ->
                if (error !is IOException) throw error
                Log.e(LAUNCHER_TAG, "event=folder_strip_style_read_failed", error)
                state.updateStatus("Couldn't load folder strip style")
            }.collectLatest { styles ->
                for (surface in LauncherSurface.entries) {
                    if (state.appsFolderPickerPositions[surface] == AppsFolderPickerPosition.BOTTOM_STRIP &&
                        (styles[surface] == FolderStripStyle.ADAPTIVE_DOTS) !=
                        (state.folderStripStyles[surface] == FolderStripStyle.ADAPTIVE_DOTS)
                    ) applicationsViewportRegistry.invalidateSurface(surface)
                }
                state.updateFolderStripStyles(styles)
            }
        }
        processScope.launch {
            var loaded: LoadedAppIconPack? = null
            val requestedPack = appearancePreferences.iconPackPackage.catch { error ->
                if (error !is IOException) throw error
                Log.e(LAUNCHER_TAG, "event=app_icon_pack_read_failed", error)
                emit(null)
            }
            combine(requestedPack, iconPackRefresh) { requested, _ -> requested }.collectLatest { requested ->
                val previous = loaded
                val (installed, next) = withContext(Dispatchers.IO) {
                    try {
                        val installed = iconPackCatalog.installed()
                        val selected = installed.firstOrNull { it.packageName == requested }
                        val next = if (selected == previous?.info) previous
                            else selected?.let { iconPackCatalog.load(it) }
                        installed to next
                    } catch (error: SecurityException) {
                        Log.w(LAUNCHER_TAG, "event=app_icon_pack_unavailable", error)
                        emptyList<AppIconPackInfo>() to null
                    }
                }
                loaded = next
                applicationIconLoader.setIconPack(next)
                state.updateAppIconPackSettings(AppIconPackSettings(installed, requested, next?.info))
            }
        }
        processScope.launch {
            appearancePreferences.themes.catch { error ->
                if (error !is IOException) throw error
                Log.e(LAUNCHER_TAG, "event=appearance_read_failed", error)
                state.updateStatus("Couldn't load display appearance")
            }.collectLatest { themes ->
                for (surface in LauncherSurface.entries) {
                    val inset = themes[surface].effectiveShellInset(state.launcherOuterGaps[surface])
                    if (inset != state.effectiveShellInset(surface)) {
                        applicationsViewportRegistry.invalidateSurface(surface)
                    }
                }
                state.updateLauncherThemes(themes)
            }
        }
        processScope.launch {
            appearancePreferences.outerGaps.catch { error ->
                if (error !is IOException) throw error
                Log.e(LAUNCHER_TAG, "event=outer_gap_read_failed", error)
                state.updateStatus("Couldn't load outer gap")
            }.collectLatest { gaps ->
                for (surface in LauncherSurface.entries) {
                    val inset = state.launcherThemes[surface].effectiveShellInset(gaps[surface])
                    if (inset != state.effectiveShellInset(surface)) {
                        applicationsViewportRegistry.invalidateSurface(surface)
                    }
                }
                state.updateLauncherOuterGaps(gaps)
            }
        }
        processScope.launch {
            appearancePreferences.cornerStyles.catch { error ->
                if (error !is IOException) throw error
                Log.e(LAUNCHER_TAG, "event=corner_style_read_failed", error)
                state.updateStatus("Couldn't load corner style")
            }.collectLatest(state::updateLauncherCornerStyles)
        }
        processScope.launch {
            appearancePreferences.immersiveModes.catch { error ->
                if (error !is IOException) throw error
                Log.e(LAUNCHER_TAG, "event=immersive_read_failed", error)
                state.updateStatus("Couldn't load Immersive mode")
            }.collectLatest(state::updateImmersiveModes)
        }
        Log.i(LAUNCHER_TAG, "event=catalog_observer_registered user=${Process.myUserHandle()}")
    }

    /** Installed by MainActivity only while the Presentation fallback exists. */
    var beforeSecondaryLaunch: (() -> Unit)? = null

    fun discoverAppsOnce() {
        requestCatalogLoad("host_discovery")
    }

    /** Direct retry seam for a future error action and focused tests. */
    fun retryAppDiscovery() {
        mainHandler.removeCallbacks(automaticRetryRunnable)
        automaticRetryAvailable = true
        requestCatalogLoad("direct_retry", invalidateActive = true)
    }

    fun retryTouchedDiscovery(surface: LauncherSurface) {
        if (state.touchActivate(surface)) retryAppDiscovery()
    }

    private fun requestCatalogLoad(reason: String, invalidateActive: Boolean = false) {
        val ticket = catalogAuthority.request(reason, invalidateActive) ?: return
        state.beginDiscovery()
        startCatalogLoad(ticket)
    }

    private fun startCatalogLoad(ticket: CatalogLoadTicket) {
        Log.i(LAUNCHER_TAG, "event=catalog_refresh_started reason=${ticket.reason} generation=${ticket.generation}")
        Thread {
            val result = runCatching {
                val user = Process.myUserHandle()
                launcherApps.getActivityList(null, user)
                    .asSequence()
                    .filter { it.componentName.packageName != application.packageName }
                    .map { LauncherApp(it.label.toString(), it.componentName, it.user) }
                    .distinctBy { it.component }
                    .sortedWith(compareBy(String.CASE_INSENSITIVE_ORDER) { it.label })
                    .toList()
            }
            mainHandler.post { finishCatalogLoad(ticket, result) }
        }.apply { name = "Somn-app-discovery" }.start()
    }

    private fun finishCatalogLoad(ticket: CatalogLoadTicket, result: Result<List<LauncherApp>>) {
        val completion = catalogAuthority.complete(ticket, result.isSuccess)
        completion.next?.let {
            Log.i(LAUNCHER_TAG, "event=catalog_refresh_superseded generation=${ticket.generation} nextGeneration=${it.generation}")
            startCatalogLoad(it)
            return
        }
        if (!completion.publish) return

        // Release package-local icon loads after any terminal refresh attempt. A failed
        // discovery must not strand placeholders or suppress later callbacks forever.
        applicationIconLoader.acknowledgeCatalogRefresh()
        result.onSuccess { apps ->
            mainHandler.removeCallbacks(automaticRetryRunnable)
            automaticRetryAvailable = true
            applicationIconLoader.pruneToCatalog(apps)
            state.showApps(apps)
            Log.i(
                LAUNCHER_TAG,
                "event=catalog_refresh_complete reason=${ticket.reason} generation=${ticket.generation} count=${apps.size}"
            )
        }.onFailure { error ->
            state.showError("${error.javaClass.simpleName}: ${error.message ?: "unknown error"}")
            Log.e(
                LAUNCHER_TAG,
                "event=catalog_refresh_failed reason=${ticket.reason} generation=${ticket.generation}",
                error
            )
            if (automaticRetryAvailable) {
                automaticRetryAvailable = false
                mainHandler.postDelayed(automaticRetryRunnable, 1_500L)
            }
        }
    }

    private fun scheduleCatalogRefresh(reason: String, user: UserHandle) {
        if (user != Process.myUserHandle()) {
            Log.i(LAUNCHER_TAG, "event=catalog_refresh_ignored reason=$reason user=$user")
            return
        }
        val queuedReasons = synchronized(catalogRefreshReasons) {
            catalogRefreshReasons += reason
            catalogRefreshReasons.joinToString("+")
        }
        if (catalogAuthority.queueRefreshDuringLoad(queuedReasons)) {
            synchronized(catalogRefreshReasons) { catalogRefreshReasons.clear() }
            mainHandler.removeCallbacks(catalogRefreshRunnable)
            Log.i(LAUNCHER_TAG, "event=catalog_refresh_queued reason=$queuedReasons")
            return
        }
        mainHandler.removeCallbacks(catalogRefreshRunnable)
        mainHandler.postDelayed(catalogRefreshRunnable, 250L)
    }

    private fun handlePackageCallback(
        packageNames: Collection<String>,
        user: UserHandle,
        reason: String
    ) {
        if (user != Process.myUserHandle()) {
            Log.i(LAUNCHER_TAG, "event=catalog_refresh_ignored reason=$reason user=$user")
            return
        }
        applicationIconLoader.invalidatePackages(packageNames, user)
        iconPackRefresh.value += 1
        scheduleCatalogRefresh(reason, user)
    }

    fun isSomnDefaultHome(): Boolean {
        val homeIntent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME)
        val resolved = application.packageManager.resolveActivity(homeIntent, PackageManager.MATCH_DEFAULT_ONLY)
        return resolved?.activityInfo?.packageName == application.packageName
    }

    fun handleCommand(
        host: ComponentActivity,
        command: LauncherCommand,
        sourceSurface: LauncherSurface,
        hostRole: LauncherHostRole
    ) {
        val menu = state.appContextMenu
        if (menu != null && command != LauncherCommand.BACK) {
            when (command) {
                LauncherCommand.UP -> state.moveAppContextSelection(-1)
                LauncherCommand.DOWN -> state.moveAppContextSelection(1)
                LauncherCommand.CONFIRM -> activateAppContextAction(menu.source, menu.highlighted)
                LauncherCommand.CONTEXT_COMMANDS -> state.dismissAppContextMenu(menu.source)
                else -> Unit
            }
            return
        }
        val picker = state.appFolderPicker
        if (picker != null && command != LauncherCommand.BACK) {
            if (picker.saving) return
            val choices = picker.choices(state.appFolders)
            when (command) {
                LauncherCommand.UP, LauncherCommand.DOWN -> if (picker.draft == null) {
                    val delta = if (command == LauncherCommand.UP) -1 else 1
                    state.updateAppFolderPicker(picker.copy(
                        highlighted = (picker.highlighted + delta).coerceIn(choices.indices)
                    ))
                }
                LauncherCommand.CONFIRM -> {
                    val choice = if (picker.draft != null) AppFolderChoice.Save
                    else choices.getOrNull(picker.highlighted)
                    if (choice != null) activateAppFolderChoice(picker.surface, choice)
                }
                LauncherCommand.BROWSE_APP_FOLDERS, LauncherCommand.CONTEXT_COMMANDS ->
                    state.dismissAppFolderPicker(picker.surface)
                else -> Unit
            }
            return
        }
        when (command) {
            LauncherCommand.LEFT, LauncherCommand.RIGHT -> {
                val surface = state.logicalFocus
                val step = state.selectedOuterGapStep(surface, command)
                if (step != null) adjustOuterGap(surface, step)
                else navigateFromLogicalFocus(state, command, applicationsViewportRegistry)
            }
            LauncherCommand.UP, LauncherCommand.DOWN,
            LauncherCommand.PREVIOUS_SPACE, LauncherCommand.NEXT_SPACE ->
                navigateFromLogicalFocus(state, command, applicationsViewportRegistry)
            LauncherCommand.CONFIRM -> activateSelection(
                host = host,
                surface = state.logicalFocus,
                commandSourceSurface = sourceSurface
            )
            LauncherCommand.BACK -> handleBack(
                host,
                BackOrigin.SEMANTIC_INPUT,
                sourceSurface,
                hostRole
            )
            LauncherCommand.TOGGLE_LOGICAL_FOCUS -> state.toggleLogicalFocus()
            LauncherCommand.TOGGLE_APPLICATIONS_SEARCH -> {
                val target = state.logicalFocus
                if (state.toggleApplicationsSearch()) showRemoteImeHint(sourceSurface, target)
            }
            LauncherCommand.CONTEXT_COMMANDS -> state.toggleAppContextMenu()
            LauncherCommand.BROWSE_APP_FOLDERS -> state.browseAppFolders()
            LauncherCommand.PREVIOUS_APP_COLLECTION -> state.cycleAppCollection(-1)
            LauncherCommand.NEXT_APP_COLLECTION -> state.cycleAppCollection(1)
        }
    }

    /** Central route for normalized host input, preserving Android Back versus semantic Back. */
    fun dispatchInput(
        host: ComponentActivity,
        input: SemanticInputResult,
        receiverSurface: LauncherSurface,
        hostRole: LauncherHostRole
    ): Boolean {
        val decision = semanticInputDispatchDecision(input) ?: return false
        val target = state.logicalFocus
        if (input.suppressesRepeatIn(state.space(target), state.appsDrawerLayouts[target])) return true
        if (decision.command == LauncherCommand.BACK) {
            handleBack(
                host,
                decision.backOrigin ?: BackOrigin.SEMANTIC_INPUT,
                receiverSurface,
                hostRole
            )
        } else {
            handleCommand(host, decision.command, receiverSurface, hostRole)
        }
        return true
    }

    fun handleBack(
        host: ComponentActivity,
        origin: BackOrigin,
        receiverSurface: LauncherSurface,
        hostRole: LauncherHostRole
    ): BackResult {
        val result = state.handleBack(origin, receiverSurface, hostRole)
        Log.i(
            LAUNCHER_TAG,
            "event=back_handled origin=$origin receiverSurface=$receiverSurface " +
                "targetSurface=${result.targetSurface} hostRole=$hostRole outcome=${result.outcome} " +
                "finishReceiver=${result.finishReceiver}"
        )
        if (result.finishReceiver) host.finish()
        return result
    }

    fun launchExplicitSecondaryWorkspace(displayId: Int, reason: String) {
        secondaryDisplayCoordinator.refreshTopology("workspace_request")
        val target = displayManager.getDisplay(displayId)
        val powerState = secondaryDisplayCoordinator.resolve(target)
        if (target?.isValid != true || displayId == android.view.Display.DEFAULT_DISPLAY ||
            !secondaryDisplayCoordinator.isCandidateDisplay(displayId) || powerState != SecondaryDisplayPowerState.ON
        ) {
            state.updateStatus(
                if (powerState == SecondaryDisplayPowerState.OFF) "Secondary workspace not started: display is off"
                else "Secondary workspace not started: invalid target display"
            )
            Log.w(LAUNCHER_TAG, "event=secondary_workspace_rejected reason=$reason displayId=$displayId powerState=$powerState")
            return
        }
        if (secondaryDisplayCoordinator.hasActivity(SecondaryActivityRole.NATIVE_SECONDARY_HOME, displayId)) {
            state.updateStatus("Native secondary Home is present")
            Log.i(LAUNCHER_TAG, "event=secondary_workspace_skipped reason=native_home_present source=$reason displayId=$displayId")
            return
        }
        val intent = Intent(application, SecondaryWorkspaceActivity::class.java)
            .setAction(ACTION_EXPLICIT_SECONDARY_WORKSPACE)
            .addFlags(
                Intent.FLAG_ACTIVITY_NEW_TASK or
                    Intent.FLAG_ACTIVITY_CLEAR_TOP or
                    Intent.FLAG_ACTIVITY_SINGLE_TOP
            )
        val options = ActivityOptions.makeBasic().apply { setLaunchDisplayId(displayId) }
        application.startActivity(intent, options.toBundle())
        state.updateStatus("Secondary workspace requested on display $displayId")
        Log.i(LAUNCHER_TAG, "event=secondary_workspace_requested reason=$reason displayId=$displayId")
    }

    fun activateSelection(
        host: ComponentActivity,
        surface: LauncherSurface,
        commandSourceSurface: LauncherSurface = surface
    ) {
        when (state.space(surface)) {
            SpaceId.AMBIENT -> Unit
            SpaceId.APPLICATIONS -> {
                when (state.confirmApplications(surface)) {
                    ApplicationsConfirmResult.LAUNCH_SELECTED -> launchSelected(surface)
                    ApplicationsConfirmResult.IME_REQUESTED -> showRemoteImeHint(commandSourceSurface, surface)
                    ApplicationsConfirmResult.NOTHING_SELECTED -> {
                        if (state.canRetryDiscovery) {
                            retryAppDiscovery()
                        } else {
                            state.updateStatus("Nothing is selected")
                        }
                    }
                }
            }
            SpaceId.SETTINGS -> activateSettingsAction(host, surface)
        }
    }

    private fun showRemoteImeHint(source: LauncherSurface, target: LauncherSurface) {
        if (source != target) {
            state.updateStatus("Keyboard requested • touch SEARCH here if it stays hidden")
        }
    }

    private fun activateSettingsAction(host: ComponentActivity, surface: LauncherSurface) {
        when (state.selectedSettingsAction(surface)) {
            SomnSettingsAction.OPEN_APPEARANCE -> state.openSettingsCategory(surface, SettingsCategory.APPEARANCE)
            SomnSettingsAction.OPEN_DRAWER -> state.openSettingsCategory(surface, SettingsCategory.DRAWER)
            SomnSettingsAction.OPEN_DISPLAY -> state.openSettingsCategory(surface, SettingsCategory.DISPLAY)
            SomnSettingsAction.OPEN_CONTROLS -> state.openSettingsCategory(surface, SettingsCategory.CONTROLS)
            SomnSettingsAction.BACK_TO_SETTINGS -> state.closeSettingsCategory(surface)
            SomnSettingsAction.CYCLE_APPEARANCE -> processScope.launch {
                try {
                    appearancePreferences.cycleTheme(surface)
                } catch (error: IOException) {
                    Log.e(LAUNCHER_TAG, "event=appearance_save_failed surface=$surface", error)
                    state.updateStatus("Couldn't save display appearance")
                }
            }
            SomnSettingsAction.CYCLE_CORNER_STYLE -> processScope.launch {
                try {
                    appearancePreferences.cycleCornerStyle(surface)
                } catch (error: IOException) {
                    Log.e(LAUNCHER_TAG, "event=corner_style_save_failed surface=$surface", error)
                    state.updateStatus("Couldn't save corner style")
                }
            }
            SomnSettingsAction.ADJUST_OUTER_GAP -> adjustOuterGap(surface, OuterGapAdjustment.RESET)
            SomnSettingsAction.CYCLE_APP_ICON_PACK -> processScope.launch {
                val installed = state.appIconPackSettings.installed
                if (installed.isEmpty()) {
                    state.updateStatus("No compatible icon packs found")
                    return@launch
                }
                try {
                    appearancePreferences.cycleAppIconPack(installed)
                } catch (error: IOException) {
                    Log.e(LAUNCHER_TAG, "event=app_icon_pack_save_failed", error)
                    state.updateStatus("Couldn't save app icons")
                }
            }
            SomnSettingsAction.TOGGLE_IMMERSIVE -> processScope.launch {
                try {
                    appearancePreferences.toggleImmersive(surface)
                } catch (error: IOException) {
                    Log.e(LAUNCHER_TAG, "event=immersive_save_failed surface=$surface", error)
                    state.updateStatus("Couldn't save Immersive mode")
                }
            }
            SomnSettingsAction.CYCLE_APPS_DRAWER_LAYOUT -> processScope.launch {
                try {
                    appsDrawerLayoutPreferences.cycle(surface)
                } catch (error: IOException) {
                    Log.e(LAUNCHER_TAG, "event=apps_drawer_layout_save_failed surface=$surface", error)
                    state.updateStatus("Couldn't save Apps drawer layout")
                }
            }
            SomnSettingsAction.CYCLE_APPS_SELECTION_PANEL -> processScope.launch {
                try {
                    appsDrawerLayoutPreferences.cycleSelectionPanel(surface)
                } catch (error: IOException) {
                    Log.e(LAUNCHER_TAG, "event=apps_selection_panel_save_failed surface=$surface", error)
                    state.updateStatus("Couldn't save Apps selection panel")
                }
            }
            SomnSettingsAction.CYCLE_APPS_FOLDER_PICKER_POSITION -> processScope.launch {
                try {
                    appsDrawerLayoutPreferences.cycleFolderPickerPosition(surface)
                } catch (error: IOException) {
                    Log.e(LAUNCHER_TAG, "event=apps_folder_picker_position_save_failed surface=$surface", error)
                    state.updateStatus("Couldn't save folder picker position")
                }
            }
            SomnSettingsAction.CYCLE_APPS_ITEM_FILL -> processScope.launch {
                try {
                    appsDrawerLayoutPreferences.cycleItemFill(surface)
                } catch (error: IOException) {
                    Log.e(LAUNCHER_TAG, "event=apps_item_fill_save_failed surface=$surface", error)
                    state.updateStatus("Couldn't save app item fill")
                }
            }
            SomnSettingsAction.CYCLE_FOLDER_STRIP_STYLE -> processScope.launch {
                try {
                    appsDrawerLayoutPreferences.cycleFolderStripStyle(surface)
                } catch (error: IOException) {
                    Log.e(LAUNCHER_TAG, "event=folder_strip_style_save_failed surface=$surface", error)
                    state.updateStatus("Couldn't save folder strip style")
                }
            }
            SomnSettingsAction.CHOOSE_BACKDROP -> {
                val picker = host as? BackdropPickerOwner
                if (picker == null) {
                    state.updateStatus("Backdrop picker is unavailable from this host")
                } else {
                    picker.chooseBackdrop()
                }
            }
            SomnSettingsAction.CLEAR_BACKDROP -> {
                if (state.backdropSettings.uri == null) {
                    state.updateStatus("Backdrop is already clear")
                } else {
                    clearBackdrop()
                }
            }
            SomnSettingsAction.FOCAL_LEFT -> adjustFocalPoint(dx = -0.1f)
            SomnSettingsAction.FOCAL_RIGHT -> adjustFocalPoint(dx = 0.1f)
            SomnSettingsAction.FOCAL_UP -> adjustFocalPoint(dy = -0.1f)
            SomnSettingsAction.FOCAL_DOWN -> adjustFocalPoint(dy = 0.1f)
            SomnSettingsAction.RESET_FOCAL -> setFocalPoint(DEFAULT_FOCAL_POINT, DEFAULT_FOCAL_POINT)
            SomnSettingsAction.OPEN_DIAGNOSTICS -> openDiagnostics()
            null -> Unit // Controls reference rows are read-only.
        }
    }

    fun acceptBackdropUri(uri: String, durableGrant: Boolean) {
        processScope.launch {
            updateBackdropUri(uri, durableGrant)
        }
    }

    fun clearBackdrop() {
        processScope.launch {
            updateBackdropUri(newUri = null, newDurableGrant = false)
        }
    }

    private suspend fun updateBackdropUri(newUri: String?, newDurableGrant: Boolean) {
        appearanceUpdateMutex.withLock {
            val previousUri = state.backdropSettings.uri
            try {
                backdropPreferences.setBackdropUri(newUri)
            } catch (error: Exception) {
                val cleanupUri = grantToReleaseAfterFailedPersistence(
                    previousUri,
                    newUri,
                    newDurableGrant
                )
                val cleanupFailed = cleanupUri != null && !releasePersistableReadGrant(cleanupUri)
                state.updateStatus(
                    if (cleanupFailed) {
                        "Backdrop not changed • save failed and new read grant could not be released"
                    } else {
                        "Backdrop not changed • settings could not be saved"
                    }
                )
                Log.e(LAUNCHER_TAG, "event=backdrop_persist_failed uri=${newUri ?: "none"}", error)
                return
            }

            state.updateBackdropSettings(state.backdropSettings.copy(uri = newUri))
            val previousGrant = grantToReleaseAfterSuccessfulPersistence(previousUri, newUri)
            val releaseFailed = previousGrant != null && !releasePersistableReadGrant(previousGrant)
            state.updateStatus(
                when {
                    newUri == null && releaseFailed ->
                        "Backdrop cleared • previous read grant could not be released"
                    newUri == null -> "Backdrop cleared"
                    releaseFailed ->
                        "Backdrop selected • previous read grant could not be released"
                    newDurableGrant ->
                        "Backdrop selected • durable read access retained"
                    else ->
                        "Backdrop selected • provider did not grant durable access"
                }
            )
        }
    }

    private fun releasePersistableReadGrant(uri: String): Boolean =
        try {
            application.contentResolver.releasePersistableUriPermission(
                Uri.parse(uri),
                Intent.FLAG_GRANT_READ_URI_PERMISSION
            )
            Log.i(LAUNCHER_TAG, "event=backdrop_permission_released uri=$uri")
            true
        } catch (error: Exception) {
            Log.w(LAUNCHER_TAG, "event=backdrop_permission_release_failed uri=$uri", error)
            false
        }

    private fun adjustFocalPoint(dx: Float = 0f, dy: Float = 0f) {
        processScope.launch {
            appearanceUpdateMutex.withLock {
                val current = state.backdropSettings
                persistFocalPoint(current.focalX + dx, current.focalY + dy)
            }
        }
    }

    private fun setFocalPoint(x: Float, y: Float) {
        processScope.launch {
            appearanceUpdateMutex.withLock {
                persistFocalPoint(x, y)
            }
        }
    }

    private suspend fun persistFocalPoint(x: Float, y: Float) {
        val normalizedX = normalizeFocalPoint(x)
        val normalizedY = normalizeFocalPoint(y)
        try {
            backdropPreferences.setFocalPoint(normalizedX, normalizedY)
        } catch (error: Exception) {
            state.updateStatus("Focal point not changed • settings could not be saved")
            Log.e(LAUNCHER_TAG, "event=backdrop_focal_persist_failed", error)
            return
        }
        state.updateBackdropSettings(state.backdropSettings.copy(focalX = normalizedX, focalY = normalizedY))
        state.updateStatus("Backdrop focal point • X %.2f  Y %.2f".format(normalizedX, normalizedY))
    }

    fun activateTouchedSelection(host: ComponentActivity, surface: LauncherSurface) {
        if (!state.touchActivate(surface)) return
        if (state.space(surface) == SpaceId.APPLICATIONS) {
            launchSelected(surface)
        } else {
            activateSelection(host, surface)
        }
    }

    internal fun selectAndActivateTouchedSetting(
        host: ComponentActivity,
        surface: LauncherSurface,
        index: Int,
        outerGapAdjustment: OuterGapAdjustment?
    ) {
        if (outerGapAdjustment != null &&
            state.settingsActions(surface).getOrNull(index) != SomnSettingsAction.ADJUST_OUTER_GAP
        ) return
        if (!state.touchSelectSetting(surface, index)) return
        if (outerGapAdjustment == null) activateSelection(host, surface)
        else adjustOuterGap(surface, outerGapAdjustment)
    }

    private fun adjustOuterGap(surface: LauncherSurface, adjustment: OuterGapAdjustment) {
        processScope.launch {
            try {
                appearancePreferences.adjustOuterGap(surface, adjustment)
            } catch (error: IOException) {
                Log.e(LAUNCHER_TAG, "event=outer_gap_save_failed surface=$surface", error)
                state.updateStatus("Couldn't save outer gap")
            }
        }
    }

    internal fun activateAppItem(surface: LauncherSurface, app: LauncherApp, action: AppItemAction) {
        val target = state.selectPointedApp(surface, app) ?: return
        when (action) {
            AppItemAction.OPEN -> openApp(target, surface)
            AppItemAction.OPTIONS -> state.showAppContextMenu(surface, target)
        }
    }

    fun launchSelected(surface: LauncherSurface) {
        val app = state.selectedApp(surface)
        if (app == null) {
            state.updateStatus("Nothing is selected")
            return
        }
        openApp(app, surface)
    }

    fun activateAppContextAction(surface: LauncherSurface, action: AppContextAction) {
        val request = state.takeAppContextAction(surface, action) ?: return
        when (action) {
            AppContextAction.ADD_TO_FOLDER -> state.openAddToFolder(request)
            AppContextAction.REMOVE_FROM_FOLDER -> {
                val folder = state.viewedFolder(surface) ?: return
                processScope.launch {
                    val error = saveFolderChange { folderPreferences.remove(folder.name, request.app.componentKey) }
                    state.updateStatus(error ?: "Removed from ${folder.name}")
                }
            }
            else -> openApp(request.app, request.target, appInfo = action == AppContextAction.APP_INFO)
        }
    }

    internal fun activateAppFolderChoice(surface: LauncherSurface, choice: AppFolderChoice) {
        val picker = state.appFolderPicker?.takeIf { it.surface == surface && !it.saving } ?: return
        val folders = state.appFolders
        if (picker.draft != null) {
            if (choice != AppFolderChoice.Save && choice != AppFolderChoice.Cancel) return
        } else if (choice !in picker.choices(folders)) return
        val app = picker.app
        when (choice) {
            AppFolderChoice.AllApps -> state.chooseAppCollection(surface, null)
            is AppFolderChoice.Folder -> when {
                picker.page == AppFolderPage.MANAGE ->
                    state.updateAppFolderPicker(picker.goTo(AppFolderPage.ACTIONS, choice.name))
                app == null -> state.chooseAppCollection(surface, choice.name)
                else -> addAppToFolder(picker, app.componentKey, choice.name, create = false)
            }
            AppFolderChoice.NewFolder -> {
                state.updateAppFolderPicker(picker.goTo(picker.page, draft = "", highlighted = picker.highlighted))
            }
            AppFolderChoice.Manage -> {
                state.updateAppFolderPicker(picker.manageList(folders, state.applicationsState(surface).folderName))
            }
            AppFolderChoice.Rename -> {
                val name = picker.folderName ?: return
                state.updateAppFolderPicker(picker.goTo(AppFolderPage.RENAME, name, draft = name))
            }
            AppFolderChoice.Delete ->
                state.updateAppFolderPicker(picker.goTo(AppFolderPage.DELETE, picker.folderName))
            AppFolderChoice.ConfirmDelete -> {
                val name = picker.folderName ?: return
                editManagedFolder(picker, "Deleted $name") { folderPreferences.delete(name) }
            }
            AppFolderChoice.Cancel -> state.backAppFolderPicker(picker)
            AppFolderChoice.Save -> {
                val name = picker.draft?.trim() ?: return
                val error = appFolderNameError(name, folders, excluding = picker.folderName)
                if (error != null) {
                    state.updateAppFolderPicker(picker.copy(error = error))
                } else if (picker.page == AppFolderPage.RENAME) {
                    val oldName = picker.folderName ?: return
                    val rename = AppFolderRename(oldName, name)
                    val success = if (oldName == name) "Folder name unchanged" else "Renamed to $name"
                    editManagedFolder(picker, success, rename) {
                        folderPreferences.rename(rename)
                    }
                } else if (app != null) {
                    addAppToFolder(picker, app.componentKey, name, create = true)
                }
            }
        }
    }

    private fun editManagedFolder(
        picker: AppFolderPicker,
        success: String,
        rename: AppFolderRename? = null,
        edit: suspend () -> AppFolderEditResult
    ) {
        val saving = picker.copy(saving = true, error = null)
        state.updateAppFolderPicker(saving)
        processScope.launch {
            val error = saveFolderChange(rename, edit)
            if (state.appFolderPicker === saving) {
                val folders = state.appFolders
                val next = if (error == null) {
                    if (picker.directActions) null else picker.manageList(folders, rename?.name)
                } else {
                    picker.reconcileFolders(folders, folders)?.copy(error = error)
                }
                if (next == null) state.dismissAppFolderPicker(picker.surface)
                else state.updateAppFolderPicker(next)
            }
            state.updateStatus(error ?: success)
        }
    }

    private fun addAppToFolder(picker: AppFolderPicker, key: String, name: String, create: Boolean) {
        val saving = picker.copy(saving = true, error = null)
        state.updateAppFolderPicker(saving)
        processScope.launch {
            val error = saveFolderChange { folderPreferences.add(name, key, create) }
            if (state.appFolderPicker === saving) {
                if (error == null) state.dismissAppFolderPicker(picker.surface)
                else state.updateAppFolderPicker(picker.copy(error = error))
            }
            state.updateStatus(error ?: "Added to $name")
        }
    }

    private suspend fun saveFolderChange(
        rename: AppFolderRename? = null,
        change: suspend () -> AppFolderEditResult
    ): String? = try {
        folderUpdateMutex.withLock {
            val result = change()
            // Apply the rename and the committed folder list together, before an observer
            // can treat the old name as a deletion and clear either display's collection.
            state.updateAppFolders(result.folders, rename.takeIf { result.error == null })
            result.error
        }
    } catch (error: IOException) {
        Log.e(LAUNCHER_TAG, "event=folders_write_failed", error)
        "Couldn't save app folders"
    } catch (error: JSONException) {
        Log.e(LAUNCHER_TAG, "event=folders_invalid", error)
        "Couldn't read saved app folders"
    }

    private fun openApp(app: LauncherApp, surface: LauncherSurface, appInfo: Boolean = false) {
        if (surface == LauncherSurface.SECONDARY) {
            secondaryDisplayCoordinator.refreshTopology("secondary_app_launch")
        }
        val targetDisplayId = when (surface) {
            LauncherSurface.PRIMARY -> state.primaryDisplayId
            LauncherSurface.SECONDARY -> state.secondaryDisplayId
        }
        val targetDisplay = targetDisplayId?.let(displayManager::getDisplay)
        if (targetDisplayId == null || targetDisplay?.isValid != true) {
            state.updateStatus("Target display is no longer available")
            return
        }
        if (surface == LauncherSurface.SECONDARY) {
            val powerState = secondaryDisplayCoordinator.resolve(targetDisplay)
            if (targetDisplayId != state.secondaryDisplayId || powerState != SecondaryDisplayPowerState.ON || !state.secondaryLaunchEligible) {
                state.updateStatus(
                    if (!state.secondaryDisplayUsable) "Secondary display is off"
                    else "Secondary workspace is not present"
                )
                Log.i(LAUNCHER_TAG, "event=app_launch_rejected surface=$surface displayId=$targetDisplayId powerState=$powerState surfacePresent=${state.secondarySurfacePresent}")
                return
            }
        }
        try {
            if (surface == LauncherSurface.SECONDARY) beforeSecondaryLaunch?.invoke()
            val options = ActivityOptions.makeBasic().apply { launchDisplayId = targetDisplayId }
            if (appInfo) {
                launcherApps.startAppDetailsActivity(app.component, app.user, null, options.toBundle())
                state.updateStatus("App info requested: ${app.label}")
            } else {
                launcherApps.startMainActivity(app.component, app.user, null, options.toBundle())
                state.updateStatus("Launch requested: ${app.label} → display $targetDisplayId")
            }
            Log.i(LAUNCHER_TAG, "event=${if (appInfo) "app_info" else "app_launch"} component=${app.component.flattenToShortString()} displayId=$targetDisplayId surface=$surface")
        } catch (error: Exception) {
            val operation = if (appInfo) "App info" else "Launch"
            state.updateStatus("$operation failed: ${error.javaClass.simpleName}: ${error.message ?: "unknown error"}")
            Log.e(LAUNCHER_TAG, "$operation failed for ${app.component}", error)
        }
    }

    fun openDiagnostics(): Boolean {
        if (!state.diagnosticsAvailable) {
            state.updateStatus("Diagnostics are unavailable in this build")
            Log.w(LAUNCHER_TAG, "event=diagnostics_rejected reason=not_debuggable")
            return false
        }
        val options = ActivityOptions.makeBasic().apply { setLaunchDisplayId(android.view.Display.DEFAULT_DISPLAY) }
        val intent = Intent(application, DiagnosticsActivity::class.java)
            .addFlags(diagnosticsLaunchFlags())
        application.startActivity(intent, options.toBundle())
        Log.i(LAUNCHER_TAG, "event=diagnostics_requested displayId=${android.view.Display.DEFAULT_DISPLAY} flags=0x${diagnosticsLaunchFlags().toString(16)}")
        return true
    }
}

internal fun navigateFromLogicalFocus(
    state: LauncherState,
    command: LauncherCommand,
    viewports: ApplicationsViewportRegistry
) {
    val targetSurface = state.logicalFocus
    val space = state.space(targetSurface)
    if (space == SpaceId.APPLICATIONS &&
        state.appsDrawerLayouts[targetSurface] == AppsDrawerLayout.RAIL_GRID &&
        command != LauncherCommand.PREVIOUS_SPACE && command != LauncherCommand.NEXT_SPACE
    ) {
        val projection = ApplicationsProjectionIdentity.of(
            state.projectedApps(targetSurface).map(LauncherApp::componentKey)
        )
        val columns = viewports.currentGridColumns(
            targetSurface,
            projection,
            state.applicationsViewportMeasurementIdentity(targetSurface)
        )
        state.navigate(command, targetSurface, applicationsGridColumns = columns)
        return
    }
    val viewport = if (command.isApplicationsViewportJump(space)) {
        val identity = ApplicationsProjectionIdentity.of(
            state.projectedApps(targetSurface).map(LauncherApp::componentKey)
        )
        viewports.current(targetSurface, identity)
    } else {
        null
    }
    val before = state.applicationsState(targetSurface).navigationRequest
    state.navigate(command, targetSurface, viewport)
    if (viewport != null && state.applicationsState(targetSurface).navigationRequest !== before) {
        viewports.consume(targetSurface, viewport)
    }
}

fun isDiagnosticsAvailable(applicationFlags: Int): Boolean =
    applicationFlags and ApplicationInfo.FLAG_DEBUGGABLE != 0

fun diagnosticsLaunchFlags(): Int =
    Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP
