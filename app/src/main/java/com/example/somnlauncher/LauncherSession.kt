package com.example.somnlauncher

import android.app.ActivityOptions
import android.app.Application
import android.content.Intent
import android.content.pm.LauncherApps
import android.content.pm.PackageManager
import android.hardware.display.DisplayManager
import android.os.Handler
import android.os.Looper
import android.os.Process
import android.util.Log
import androidx.activity.ComponentActivity
import java.lang.ref.WeakReference

private const val LAUNCHER_TAG = "SomnLauncher"

/** Process-scoped owner for launcher data and operations shared by both Home activities. */
class LauncherSession(private val application: Application) {
    val state = LauncherState()
    val displayManager: DisplayManager = application.getSystemService(DisplayManager::class.java)
    private val launcherApps: LauncherApps = application.getSystemService(LauncherApps::class.java)
    private val mainHandler = Handler(Looper.getMainLooper())
    @Volatile private var discoveryStarted = false
    private var explicitWorkspaceHost: WeakReference<ComponentActivity>? = null

    var onSecondaryPowerTransition: ((SecondaryDisplayPowerState, SecondaryDisplayPowerState) -> Unit)? = null
    val secondaryDisplayCoordinator = SecondaryDisplayCoordinator(application, displayManager, state) { previous, current ->
        onSecondaryPowerTransition?.invoke(previous, current)
    }

    /** Installed by MainActivity only while the Presentation fallback exists. */
    var beforeSecondaryLaunch: (() -> Unit)? = null

    fun discoverAppsOnce() {
        synchronized(this) {
            if (discoveryStarted) return
            discoveryStarted = true
        }
        state.updateStatus("Discovering launchable applications…")
        Thread {
            runCatching {
                val user = Process.myUserHandle()
                launcherApps.getActivityList(null, user)
                    .asSequence()
                    .filter { it.componentName.packageName != application.packageName }
                    .map { LauncherApp(it.label.toString(), it.componentName, it.user) }
                    .distinctBy { it.component }
                    .sortedWith(compareBy(String.CASE_INSENSITIVE_ORDER) { it.label })
                    .toList()
            }.onSuccess { result ->
                Log.i(LAUNCHER_TAG, "event=apps_discovered count=${result.size}")
                mainHandler.post { state.showApps(result) }
            }.onFailure { error ->
                Log.e(LAUNCHER_TAG, "Application discovery failed", error)
                mainHandler.post { state.showError("${error.javaClass.simpleName}: ${error.message ?: "unknown error"}") }
            }
        }.apply { name = "Somn-app-discovery" }.start()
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
            LauncherCommand.PREVIOUS_PAGE, LauncherCommand.NEXT_PAGE -> state.navigate(command)
            LauncherCommand.CONFIRM -> activateSelection(host, state.logicalFocus)
            LauncherCommand.BACK -> handleBack(
                host,
                BackOrigin.SEMANTIC_INPUT,
                sourceSurface,
                hostRole
            )
            LauncherCommand.TOGGLE_LOGICAL_FOCUS -> state.toggleLogicalFocus()
            LauncherCommand.TOGGLE_SECONDARY -> state.toggleSecondaryBehavior()
            LauncherCommand.CONTEXT_COMMANDS -> state.updateStatus("Context / Commands is reserved; panel UI is pending")
            LauncherCommand.OPEN_DIAGNOSTICS -> openDiagnostics()
        }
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
        val target = displayManager.getDisplay(displayId)
        val powerState = secondaryDisplayCoordinator.resolve(target)
        if (target?.isValid != true || displayId == android.view.Display.DEFAULT_DISPLAY || powerState != SecondaryDisplayPowerState.ON) {
            if (target?.isValid == true && displayId != android.view.Display.DEFAULT_DISPLAY) {
                state.updateDisplays(displayId, powerState)
            }
            state.updateStatus(
                if (powerState == SecondaryDisplayPowerState.OFF) "Secondary workspace not started: display is off"
                else "Secondary workspace not started: invalid target display"
            )
            Log.w(LAUNCHER_TAG, "event=secondary_workspace_rejected reason=$reason displayId=$displayId powerState=$powerState")
            return
        }
        if (state.hasSecondaryActivity(SecondaryActivityRole.NATIVE_SECONDARY_HOME)) {
            state.updateStatus("Native secondary Home is active")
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

    fun registerSecondaryHost(host: ComponentActivity, role: SecondaryActivityRole): Boolean {
        if (role == SecondaryActivityRole.EXPLICIT_WORKSPACE &&
            state.hasSecondaryActivity(SecondaryActivityRole.NATIVE_SECONDARY_HOME)
        ) {
            Log.i(LAUNCHER_TAG, "event=secondary_host_rejected role=$role reason=native_home_present displayId=${host.display?.displayId}")
            return false
        }

        state.registerSecondaryActivity(role)
        if (role == SecondaryActivityRole.EXPLICIT_WORKSPACE) {
            explicitWorkspaceHost = WeakReference(host)
        } else {
            val explicit = explicitWorkspaceHost?.get()
            explicitWorkspaceHost = null
            if (explicit != null && explicit !== host && !explicit.isFinishing) {
                Log.i(LAUNCHER_TAG, "event=explicit_workspace_retired reason=native_home_started displayId=${explicit.display?.displayId}")
                explicit.finish()
            }
        }
        return true
    }

    fun unregisterSecondaryHost(host: ComponentActivity, role: SecondaryActivityRole) {
        if (role == SecondaryActivityRole.EXPLICIT_WORKSPACE && explicitWorkspaceHost?.get() === host) {
            explicitWorkspaceHost = null
        }
        state.unregisterSecondaryActivity(role)
    }

    fun activateSelection(host: ComponentActivity, surface: LauncherSurface) {
        when (state.page(surface)) {
            PageId.HOME -> state.setPage(surface, if (state.selection(surface) == 0) PageId.APPLICATIONS else PageId.SETTINGS)
            PageId.APPLICATIONS -> launchSelected(surface)
            PageId.SETTINGS -> when (state.selection(surface)) {
                0 -> state.setPage(surface, PageId.APPLICATIONS)
                1 -> state.toggleSecondaryBehavior()
                else -> openDiagnostics()
            }
        }
    }

    fun launchSelected(surface: LauncherSurface) {
        val app = state.selectedApp(surface)
        if (app == null) {
            state.updateStatus("Nothing is selected")
            return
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
            state.updateDisplays(targetDisplayId, powerState)
            if (!state.secondaryLaunchEligible) {
                state.updateStatus(
                    if (!state.secondaryDisplayUsable) "Secondary display is off"
                    else "Secondary workspace is idle"
                )
                Log.i(LAUNCHER_TAG, "event=app_launch_rejected surface=$surface displayId=$targetDisplayId powerState=$powerState requested=${state.requestedSecondaryBehavior}")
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

    fun openDiagnostics() {
        val options = ActivityOptions.makeBasic().apply { setLaunchDisplayId(android.view.Display.DEFAULT_DISPLAY) }
        val intent = Intent(application, DiagnosticsActivity::class.java)
            .addFlags(diagnosticsLaunchFlags())
        application.startActivity(intent, options.toBundle())
        Log.i(LAUNCHER_TAG, "event=diagnostics_requested displayId=${android.view.Display.DEFAULT_DISPLAY} flags=0x${diagnosticsLaunchFlags().toString(16)}")
    }
}

fun diagnosticsLaunchFlags(): Int =
    Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP
