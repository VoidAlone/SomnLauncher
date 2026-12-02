package com.voidalone.somnlauncher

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
import com.voidalone.somnlauncher.ui.theme.SomnLauncherTheme

private const val MAIN_TAG = "SomnLauncher"
private const val NATIVE_SECONDARY_HOME_GRACE_MS = 900L

fun decidePrimaryHostRole(latestIntentIsHome: Boolean, somnIsDefaultHome: Boolean): LauncherHostRole =
    if (latestIntentIsHome || somnIsDefaultHome) LauncherHostRole.PRIMARY_HOME
    else LauncherHostRole.PRIMARY_APP_FALLBACK

class MainActivity : ComponentActivity() {
    private val session by lazy { (application as SomnApplication).launcherSession }
    private val state get() = session.state
    private val inputMapper = SemanticInputMapper()
    private val displayManager get() = session.displayManager
    private val mainHandler = Handler(Looper.getMainLooper())
    private var secondaryPresentation: LauncherPresentation? = null
    private var workspaceCheckGeneration = 0
    private var checkWorkspaceOnNextResume = false
    private var primaryHostRole = LauncherHostRole.PRIMARY_APP_FALLBACK

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        refreshPrimaryHostRole("create")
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
        session.secondaryDisplayCoordinator.refreshTopology("primary_create")
        applySecondaryPolicy(showIfAvailable = true)
        session.discoverAppsOnce()
        setContent {
            SomnLauncherTheme(dynamicColor = false, darkTheme = true) {
                LauncherScreen(
                    state = state,
                    surface = LauncherSurface.PRIMARY,
                    onSelect = { state.touchSelect(LauncherSurface.PRIMARY, it) },
                    onSelectAndActivate = {
                        session.selectAndActivateTouchedSelection(this, LauncherSurface.PRIMARY, it)
                    },
                    onActivate = { session.activateTouchedSelection(this, LauncherSurface.PRIMARY) },
                    onPageChange = { state.touchPage(LauncherSurface.PRIMARY, it) },
                    onRetryDiscovery = { session.retryTouchedDiscovery(LauncherSurface.PRIMARY) },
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
        session.secondaryDisplayCoordinator.addTransitionListener(this, ::handleTopologyTransition)
        session.beforeSecondaryLaunch = { dismissSecondary("Fallback surface removed for secondary launch") }
        session.secondaryDisplayCoordinator.refreshTopology("primary_start")
        applySecondaryPolicy(showIfAvailable = hasWindowFocus())
    }

    override fun onResume() {
        super.onResume()
        refreshPrimaryHostRole("resume")
        if (checkWorkspaceOnNextResume) {
            checkWorkspaceOnNextResume = false
            scheduleSecondaryWorkspaceCheck("primary_resume")
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        if (isHomeIntentForSurface(intent.action, intent.categories, LauncherSurface.PRIMARY)) {
            state.activate(LauncherSurface.PRIMARY)
        }
        refreshPrimaryHostRole("new_intent")
        scheduleSecondaryWorkspaceCheck("primary_new_intent")
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus && lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)) {
            applySecondaryPolicy(showIfAvailable = state.requestedSecondaryBehavior == SecondaryBehavior.ACTIVE)
            if (session.isSomnDefaultHome() && !state.secondaryActivityPresent) {
                scheduleSecondaryWorkspaceCheck("primary_window_focus")
            }
        }
    }

    override fun onStop() {
        checkWorkspaceOnNextResume = true
        session.secondaryDisplayCoordinator.removeTransitionListener(this)
        session.beforeSecondaryLaunch = null
        dismissSecondary("Fallback surface paused")
        super.onStop()
    }

    override fun onDestroy() {
        workspaceCheckGeneration++
        dismissSecondary("Fallback surface destroyed", updateStatus = false)
        super.onDestroy()
    }

    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        val input = inputMapper.process(event)
        if (session.dispatchInput(this, input, LauncherSurface.PRIMARY, currentHostRole())) return true
        if (input.consume) return true
        return super.dispatchKeyEvent(event)
    }

    override fun dispatchGenericMotionEvent(event: MotionEvent): Boolean {
        // Android synthesizes D-pad keys after this handoff; consuming hat motion breaks D-pad.
        return super.dispatchGenericMotionEvent(event)
    }

    private fun applySecondaryPolicy(showIfAvailable: Boolean) {
        state.updatePrimaryDisplay(display?.displayId ?: Display.DEFAULT_DISPLAY)
        val candidateId = state.secondaryDisplayId
        val candidate = candidateId?.let(displayManager::getDisplay)
        val powerState = state.secondaryDisplayPowerState
        val somnOwnsPrimaryHome = session.isSomnDefaultHome()
        if (somnOwnsPrimaryHome) {
            // On Thor the OEM pins Launcher3 as display-4 Home. Somn uses an Activity workspace,
            // never a Presentation, while it owns primary Home.
            dismissSecondary("Somn Home uses an activity-based secondary surface")
        } else {
            if (!state.secondaryDisplayUsable || secondaryPresentation?.display?.isValid != true || secondaryPresentation?.display?.displayId != candidateId) {
                dismissSecondary("Secondary display changed")
            }
            if (showIfAvailable && candidate != null && state.secondaryDisplayUsable && secondaryPresentation == null) showSecondary(candidate)
        }
        Log.i(MAIN_TAG, "event=secondary_mode somnPrimaryHome=$somnOwnsPrimaryHome powerState=$powerState requested=${state.requestedSecondaryBehavior} effective=${state.effectiveSecondaryBehavior} activityRole=${state.secondaryActivityRole} fallbackPresent=${secondaryPresentation != null}")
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
            if (!hasWindowFocus()) {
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

    private fun handleTopologyTransition(transition: SecondaryTopologyTransition) {
        val safeRestore = shouldRestoreSecondaryOnPowerTransition(
            previous = transition.previous.candidatePowerState,
            current = transition.current.candidatePowerState,
            requestedBehavior = state.requestedSecondaryBehavior,
            mainStarted = lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED),
            mainFocused = hasWindowFocus(),
            surfacePresent = transition.current.surfacePresent
        )
        applySecondaryPolicy(showIfAvailable = safeRestore)
        if (safeRestore && session.isSomnDefaultHome()) {
            scheduleSecondaryWorkspaceCheck("secondary_${transition.reason}")
        } else if (transition.previous.candidatePowerState != SecondaryDisplayPowerState.ON &&
            transition.current.candidatePowerState == SecondaryDisplayPowerState.ON && !safeRestore
        ) {
            Log.i(MAIN_TAG, "event=secondary_restore_deferred reason=unsafe_or_not_requested source=${transition.reason}")
        }
    }

    private fun showSecondary(target: Display) {
        var attempted: LauncherPresentation? = null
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
                inputSink = {
                    session.dispatchInput(
                        this,
                        it,
                        LauncherSurface.SECONDARY,
                        LauncherHostRole.PRESENTATION_FALLBACK
                    )
                },
                select = { index -> state.touchSelect(LauncherSurface.SECONDARY, index) },
                selectAndActivate = { index ->
                    session.selectAndActivateTouchedSelection(this, LauncherSurface.SECONDARY, index)
                },
                activate = { session.activateTouchedSelection(this, LauncherSurface.SECONDARY) },
                pageChange = { page -> state.touchPage(LauncherSurface.SECONDARY, page) },
                retryDiscovery = { session.retryTouchedDiscovery(LauncherSurface.SECONDARY) },
                dismissed = { dismissed ->
                    session.secondaryDisplayCoordinator.unregisterPresentationHost(dismissed)
                    if (shouldClearPresentation(secondaryPresentation, dismissed)) {
                        secondaryPresentation = null
                    }
                }
            )
            attempted = presentation
            secondaryPresentation = presentation
            session.secondaryDisplayCoordinator.registerPresentationHost(presentation, target.displayId)
            presentation.show()
            state.updateStatus("Secondary fallback active on display ${target.displayId}")
            Log.i(MAIN_TAG, "event=secondary_fallback_shown displayId=${target.displayId}")
        } catch (error: Exception) {
            attempted?.let(session.secondaryDisplayCoordinator::unregisterPresentationHost)
            if (shouldClearPresentation(secondaryPresentation, attempted)) secondaryPresentation = null
            state.updateStatus("Secondary fallback failed: ${error.javaClass.simpleName}")
            Log.e(MAIN_TAG, "Secondary Presentation failed", error)
        }
    }

    private fun dismissSecondary(message: String, updateStatus: Boolean = true) {
        val existing = secondaryPresentation ?: return
        secondaryPresentation = null
        session.secondaryDisplayCoordinator.unregisterPresentationHost(existing)
        existing.dismiss()
        if (updateStatus) state.updateStatus(message)
    }

    private fun refreshPrimaryHostRole(reason: String) {
        val previous = primaryHostRole
        primaryHostRole = decidePrimaryHostRole(intent.hasCategory(Intent.CATEGORY_HOME), session.isSomnDefaultHome())
        if (previous != primaryHostRole) {
            Log.i(MAIN_TAG, "event=primary_host_role reason=$reason previous=$previous current=$primaryHostRole")
        }
    }

    private fun currentHostRole(): LauncherHostRole {
        refreshPrimaryHostRole("command")
        return primaryHostRole
    }

    private fun handleCommand(command: LauncherCommand) {
        session.handleCommand(this, command, LauncherSurface.PRIMARY, currentHostRole())
    }
}

private class LauncherPresentation(
    private val host: ComponentActivity,
    private val targetDisplay: Display,
    private val state: LauncherState,
    private val commandSink: (LauncherCommand) -> Unit,
    private val inputSink: (SemanticInputResult) -> Boolean,
    private val select: (Int) -> Unit,
    private val selectAndActivate: (Int) -> Unit,
    private val activate: () -> Unit,
    private val pageChange: (PageId) -> Unit,
    private val retryDiscovery: () -> Unit,
    private val dismissed: (LauncherPresentation) -> Unit
) : Presentation(host, targetDisplay) {
    private val inputMapper = SemanticInputMapper()
    private var composeView: ComposeView? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // Presentation Back is contained like every secondary root; it is never Dialog-cancelled.
        setCancelable(false)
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
                        onSelectAndActivate = selectAndActivate,
                        onActivate = activate,
                        onPageChange = pageChange,
                        onRetryDiscovery = retryDiscovery,
                        onToggleFocus = { commandSink(LauncherCommand.TOGGLE_LOGICAL_FOCUS) },
                        onToggleSecondary = { commandSink(LauncherCommand.TOGGLE_SECONDARY) },
                        onDiagnostics = { commandSink(LauncherCommand.OPEN_DIAGNOSTICS) },
                        onReactivateSecondary = {
                            state.touchReactivateSecondary()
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
            dismissed(this@LauncherPresentation)
        }
    }

    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        val input = inputMapper.process(event)
        if (inputSink(input)) return true
        if (input.consume) return true
        return super.dispatchKeyEvent(event)
    }

    override fun dispatchGenericMotionEvent(event: MotionEvent): Boolean = super.dispatchGenericMotionEvent(event)
}
