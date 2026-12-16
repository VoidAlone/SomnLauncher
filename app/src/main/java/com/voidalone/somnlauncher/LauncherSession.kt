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
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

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
    private val appearanceUpdateMutex = Mutex()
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
        when (command) {
            LauncherCommand.UP, LauncherCommand.DOWN, LauncherCommand.LEFT, LauncherCommand.RIGHT,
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
            LauncherCommand.CONTEXT_COMMANDS -> state.updateStatus("Context / Commands is reserved; panel UI is pending")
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
        if (input.suppressesRepeatIn(state.space(state.logicalFocus))) return true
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
                    ApplicationsConfirmResult.IME_REQUESTED -> {
                        if (commandSourceSurface != surface) {
                            state.updateStatus(
                                "Keyboard requested • touch SEARCH here if it stays hidden"
                            )
                        }
                    }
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

    private fun activateSettingsAction(host: ComponentActivity, surface: LauncherSurface) {
        when (state.settingsActions(surface).getOrNull(state.selection(surface))) {
            SomnSettingsAction.OPEN_APPLICATIONS -> state.setSpace(surface, SpaceId.APPLICATIONS)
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
            null -> state.updateStatus("Nothing is selected")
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

    fun selectAndActivateTouchedSetting(host: ComponentActivity, surface: LauncherSurface, index: Int) {
        if (state.touchSelectSetting(surface, index)) activateSelection(host, surface)
    }

    fun launchSelected(surface: LauncherSurface) {
        val app = state.selectedApp(surface)
        if (app == null) {
            state.updateStatus("Nothing is selected")
            return
        }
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
            launcherApps.startMainActivity(app.component, app.user, null, options.toBundle())
            state.updateStatus("Launch requested: ${app.label} → display $targetDisplayId")
            Log.i(LAUNCHER_TAG, "event=app_launch component=${app.component.flattenToShortString()} displayId=$targetDisplayId surface=$surface")
        } catch (error: Exception) {
            state.updateStatus("Launch failed: ${error.javaClass.simpleName}: ${error.message ?: "unknown error"}")
            Log.e(LAUNCHER_TAG, "Launch failed for ${app.component}", error)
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
    val viewport = if (command.isApplicationsViewportJump(state.space(targetSurface))) {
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
