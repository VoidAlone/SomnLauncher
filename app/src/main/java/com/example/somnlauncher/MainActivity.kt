package com.example.somnlauncher

import android.app.Presentation
import android.content.Intent
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.util.Log
import android.view.Display
import android.view.KeyEvent
import android.view.MotionEvent
import androidx.activity.ComponentActivity
import androidx.activity.OnBackPressedCallback
import androidx.activity.compose.setContent
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.lifecycle.setViewTreeLifecycleOwner
import androidx.lifecycle.setViewTreeViewModelStoreOwner
import androidx.lifecycle.Lifecycle
import androidx.savedstate.setViewTreeSavedStateRegistryOwner
import com.example.somnlauncher.ui.theme.SomnLauncherTheme

private const val MAIN_TAG = "SomnLauncher"
private const val NATIVE_SECONDARY_HOME_GRACE_MS = 900L

class MainActivity : ComponentActivity(), android.hardware.display.DisplayManager.DisplayListener {
    private val session by lazy { (application as SomnApplication).launcherSession }
    private val state get() = session.state
    private val inputMapper = SemanticInputMapper()
    private val displayManager get() = session.displayManager
    private val mainHandler = Handler(Looper.getMainLooper())
    private var secondaryPresentation: LauncherPresentation? = null
    private var workspaceCheckGeneration = 0
    private var checkWorkspaceOnNextResume = false
    private var primaryHomeHost = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        primaryHomeHost = intent.hasCategory(Intent.CATEGORY_HOME) || session.isSomnDefaultHome()
        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                session.handleBack(
                    this@MainActivity,
                    BackOrigin.ANDROID_SYSTEM,
                    LauncherSurface.PRIMARY,
                    currentHostRole()
                )
            }
        })
        state.updatePrimaryDisplay(display?.displayId ?: Display.DEFAULT_DISPLAY)
        refreshDisplays(showIfAvailable = true)
        session.discoverAppsOnce()
        setContent {
            SomnLauncherTheme(dynamicColor = false, darkTheme = true) {
                LauncherScreen(
                    state = state,
                    surface = LauncherSurface.PRIMARY,
                    onSelect = { state.activate(LauncherSurface.PRIMARY); state.select(LauncherSurface.PRIMARY, it) },
                    onActivate = { session.activateSelection(this, LauncherSurface.PRIMARY) },
                    onPageChange = { state.activate(LauncherSurface.PRIMARY); state.setPage(LauncherSurface.PRIMARY, it) },
                    onToggleFocus = { handleCommand(LauncherCommand.TOGGLE_LOGICAL_FOCUS) },
                    onToggleSecondary = { handleCommand(LauncherCommand.TOGGLE_SECONDARY) },
                    onDiagnostics = { handleCommand(LauncherCommand.OPEN_DIAGNOSTICS) },
                    onReactivateSecondary = { state.requestSecondaryActive() }
                )
            }
        }
        scheduleSecondaryWorkspaceCheck("primary_create")
    }

    override fun onStart() {
        super.onStart()
        displayManager.registerDisplayListener(this, mainHandler)
        session.onSecondaryPowerTransition = { previous, current ->
            handleObservedPowerTransition(previous, current)
        }
        session.beforeSecondaryLaunch = { dismissSecondary("Fallback surface removed for secondary launch") }
        refreshDisplays(showIfAvailable = true)
    }

    override fun onResume() {
        super.onResume()
        if (checkWorkspaceOnNextResume) {
            checkWorkspaceOnNextResume = false
            scheduleSecondaryWorkspaceCheck("primary_resume")
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        if (intent.hasCategory(Intent.CATEGORY_HOME) || session.isSomnDefaultHome()) primaryHomeHost = true
        setIntent(intent)
        scheduleSecondaryWorkspaceCheck("primary_new_intent")
    }

    override fun onStop() {
        checkWorkspaceOnNextResume = true
        displayManager.unregisterDisplayListener(this)
        session.onSecondaryPowerTransition = null
        session.beforeSecondaryLaunch = null
        dismissSecondary("Fallback surface paused")
        super.onStop()
    }

    override fun onDestroy() {
        workspaceCheckGeneration++
        secondaryPresentation?.dismiss()
        secondaryPresentation = null
        state.updateFallbackPresentationPresent(false)
        super.onDestroy()
    }

    override fun onDisplayAdded(displayId: Int) = refreshDisplays(showIfAvailable = true)
    override fun onDisplayChanged(displayId: Int) = refreshDisplays(showIfAvailable = false)
    override fun onDisplayRemoved(displayId: Int) = refreshDisplays(showIfAvailable = false)

    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        val command = inputMapper.map(event)
        if (command != null) {
            handleCommand(command)
            return true
        }
        if (inputMapper.isSemanticKey(event.keyCode)) return true
        return super.dispatchKeyEvent(event)
    }

    override fun dispatchGenericMotionEvent(event: MotionEvent): Boolean {
        // Android synthesizes D-pad keys after this handoff; consuming hat motion breaks D-pad.
        return super.dispatchGenericMotionEvent(event)
    }

    private fun refreshDisplays(showIfAvailable: Boolean) {
        val hostDisplayId = display?.displayId ?: Display.DEFAULT_DISPLAY
        state.updatePrimaryDisplay(hostDisplayId)
        val previousId = state.secondaryDisplayId
        val previousPower = state.secondaryDisplayPowerState
        val candidate = displayManager.displays
            .filter { it.displayId != hostDisplayId && it.isValid }
            .sortedWith(compareByDescending<Display> { it.flags and Display.FLAG_PRESENTATION != 0 }.thenBy { it.displayId })
            .firstOrNull()
        val powerState = session.secondaryDisplayCoordinator.resolve(candidate)
        state.updateDisplays(candidate?.displayId, powerState)

        val somnOwnsPrimaryHome = session.isSomnDefaultHome()
        if (somnOwnsPrimaryHome) {
            // On Thor the OEM pins Launcher3 as display-4 Home. Somn uses an Activity workspace,
            // never a Presentation, while it owns primary Home.
            dismissSecondary("Somn Home uses an activity-based secondary surface")
        } else {
            if (!state.secondaryDisplayUsable || secondaryPresentation?.display?.isValid != true || secondaryPresentation?.display?.displayId != candidate?.displayId) {
                dismissSecondary("Secondary display changed")
            }
            if (showIfAvailable && candidate != null && state.secondaryDisplayUsable && secondaryPresentation == null) showSecondary(candidate)
        }
        if (previousId != candidate?.displayId) {
            Log.i(MAIN_TAG, "event=secondary_display id=${candidate?.displayId ?: "none"} powerState=$powerState")
        }
        if (previousPower != powerState) {
            Log.i(MAIN_TAG, "event=secondary_power_state previous=$previousPower current=$powerState id=${candidate?.displayId ?: "none"}")
        }
        Log.i(MAIN_TAG, "event=secondary_mode somnPrimaryHome=$somnOwnsPrimaryHome powerState=$powerState requested=${state.requestedSecondaryBehavior} effective=${state.effectiveSecondaryBehavior} activityRole=${state.secondaryActivityRole} fallbackPresent=${secondaryPresentation != null}")
        if (previousPower != SecondaryDisplayPowerState.ON && powerState == SecondaryDisplayPowerState.ON &&
            somnOwnsPrimaryHome && lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED) && hasWindowFocus()
        ) {
            scheduleSecondaryWorkspaceCheck("secondary_display_on")
        }
    }

    private fun scheduleSecondaryWorkspaceCheck(reason: String) {
        if (!session.isSomnDefaultHome()) return
        val generation = ++workspaceCheckGeneration
        Log.i(MAIN_TAG, "event=secondary_workspace_check_scheduled reason=$reason generation=$generation")
        mainHandler.postDelayed({
            if (generation != workspaceCheckGeneration || isFinishing || isDestroyed) return@postDelayed
            if (!lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)) {
                Log.i(MAIN_TAG, "event=secondary_workspace_check_deferred reason=primary_not_started")
                return@postDelayed
            }
            if (reason in setOf("primary_resume", "secondary_display_on", "secondary_oem_enabled") && !hasWindowFocus()) {
                // A display-4 app can resume while Main remains alive on display 0. Do not use a
                // generic resume as a reason to cover the currently focused external task.
                Log.i(MAIN_TAG, "event=secondary_workspace_check_deferred reason=primary_resume_without_window_focus")
                return@postDelayed
            }
            if (!session.isSomnDefaultHome()) return@postDelayed
            if (state.secondaryActivityPresent) {
                Log.i(MAIN_TAG, "event=secondary_workspace_check_skipped reason=present role=${state.secondaryActivityRole}")
                return@postDelayed
            }
            val targetDisplayId = state.secondaryDisplayId ?: run {
                Log.i(MAIN_TAG, "event=secondary_workspace_check_deferred reason=no_secondary_display")
                return@postDelayed
            }
            if (!state.secondaryDisplayUsable) {
                Log.i(MAIN_TAG, "event=secondary_workspace_check_deferred reason=secondary_display_not_on powerState=${state.secondaryDisplayPowerState}")
                return@postDelayed
            }
            if (displayManager.getDisplay(targetDisplayId)?.isValid != true) return@postDelayed

            try {
                session.launchExplicitSecondaryWorkspace(targetDisplayId, reason)
            } catch (error: Exception) {
                state.updateStatus("Secondary workspace failed: ${error.javaClass.simpleName}")
                Log.e(MAIN_TAG, "Explicit secondary workspace launch failed", error)
            }
        }, NATIVE_SECONDARY_HOME_GRACE_MS)
    }

    private fun handleObservedPowerTransition(
        previous: SecondaryDisplayPowerState,
        current: SecondaryDisplayPowerState
    ) {
        refreshDisplays(showIfAvailable = current == SecondaryDisplayPowerState.ON)
        if (previous != SecondaryDisplayPowerState.ON && current == SecondaryDisplayPowerState.ON &&
            session.isSomnDefaultHome() && lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED) && hasWindowFocus()
        ) {
            scheduleSecondaryWorkspaceCheck("secondary_oem_enabled")
        } else if (previous != SecondaryDisplayPowerState.ON && current == SecondaryDisplayPowerState.ON) {
            Log.i(MAIN_TAG, "event=secondary_workspace_check_deferred reason=oem_enabled_without_safe_primary_focus")
        }
    }

    private fun showSecondary(target: Display) {
        try {
            val presentation = LauncherPresentation(
                host = this,
                targetDisplay = target,
                state = state,
                commandSink = {
                    session.handleCommand(
                        this,
                        it,
                        LauncherSurface.SECONDARY,
                        LauncherHostRole.PRESENTATION_FALLBACK
                    )
                },
                select = { index -> state.activate(LauncherSurface.SECONDARY); state.select(LauncherSurface.SECONDARY, index) },
                activate = { session.activateSelection(this, LauncherSurface.SECONDARY) },
                pageChange = { page -> state.activate(LauncherSurface.SECONDARY); state.setPage(LauncherSurface.SECONDARY, page) },
                dismissed = {
                    secondaryPresentation = null
                    state.updateFallbackPresentationPresent(false)
                }
            )
            secondaryPresentation = presentation
            presentation.show()
            state.updateFallbackPresentationPresent(true)
            state.updateStatus("Secondary fallback active on display ${target.displayId}")
            Log.i(MAIN_TAG, "event=secondary_fallback_shown displayId=${target.displayId}")
        } catch (error: Exception) {
            secondaryPresentation = null
            state.updateFallbackPresentationPresent(false)
            state.updateStatus("Secondary fallback failed: ${error.javaClass.simpleName}")
            Log.e(MAIN_TAG, "Secondary Presentation failed", error)
        }
    }

    private fun dismissSecondary(message: String) {
        val existing = secondaryPresentation ?: return
        secondaryPresentation = null
        existing.dismiss()
        state.updateFallbackPresentationPresent(false)
        state.updateStatus(message)
    }

    private fun currentHostRole(): LauncherHostRole =
        if (primaryHomeHost || session.isSomnDefaultHome()) LauncherHostRole.PRIMARY_HOME
        else LauncherHostRole.PRIMARY_APP_FALLBACK

    private fun handleCommand(command: LauncherCommand) {
        session.handleCommand(this, command, LauncherSurface.PRIMARY, currentHostRole())
    }
}

private class LauncherPresentation(
    private val host: ComponentActivity,
    private val targetDisplay: Display,
    private val state: LauncherState,
    private val commandSink: (LauncherCommand) -> Unit,
    private val select: (Int) -> Unit,
    private val activate: () -> Unit,
    private val pageChange: (PageId) -> Unit,
    private val dismissed: () -> Unit
) : Presentation(host, targetDisplay) {
    private val inputMapper = SemanticInputMapper()
    private var composeView: ComposeView? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window?.decorView?.apply {
            setViewTreeLifecycleOwner(host)
            setViewTreeViewModelStoreOwner(host)
            setViewTreeSavedStateRegistryOwner(host)
        }
        val view = ComposeView(context).apply {
            setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnDetachedFromWindow)
            setContent {
                SomnLauncherTheme(dynamicColor = false, darkTheme = true) {
                    LauncherScreen(
                        state = state,
                        surface = LauncherSurface.SECONDARY,
                        onSelect = select,
                        onActivate = activate,
                        onPageChange = pageChange,
                        onToggleFocus = { commandSink(LauncherCommand.TOGGLE_LOGICAL_FOCUS) },
                        onToggleSecondary = { commandSink(LauncherCommand.TOGGLE_SECONDARY) },
                        onDiagnostics = { commandSink(LauncherCommand.OPEN_DIAGNOSTICS) },
                        onReactivateSecondary = {
                            state.requestSecondaryActive()
                            state.activate(LauncherSurface.SECONDARY)
                        }
                    )
                }
            }
        }
        composeView = view
        setContentView(view)
        setOnDismissListener {
            composeView?.disposeComposition()
            composeView = null
            dismissed()
        }
    }

    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        val command = inputMapper.map(event)
        if (command != null) {
            commandSink(command)
            return true
        }
        if (inputMapper.isSemanticKey(event.keyCode)) return true
        return super.dispatchKeyEvent(event)
    }

    override fun dispatchGenericMotionEvent(event: MotionEvent): Boolean = super.dispatchGenericMotionEvent(event)
}
