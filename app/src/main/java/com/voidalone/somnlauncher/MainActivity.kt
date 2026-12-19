package com.voidalone.somnlauncher

import android.app.Presentation
import android.content.Intent
import android.graphics.PixelFormat
import android.graphics.drawable.ColorDrawable
import android.os.Bundle
import android.util.Log
import android.view.Display
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.OnBackPressedCallback
import androidx.activity.compose.setContent
import androidx.activity.viewModels
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.lifecycle.ViewModel
import androidx.lifecycle.setViewTreeLifecycleOwner
import androidx.lifecycle.setViewTreeViewModelStoreOwner
import androidx.lifecycle.Lifecycle
import androidx.savedstate.setViewTreeSavedStateRegistryOwner
import com.voidalone.somnlauncher.ui.theme.SomnLauncherTheme

private const val MAIN_TAG = "SomnLauncher"

internal class PrimaryHostLifecycleState : ViewModel() {
    var hasCompletedCreate = false
}

fun decidePrimaryHostRole(latestIntentIsHome: Boolean, somnIsDefaultHome: Boolean): LauncherHostRole =
    if (latestIntentIsHome || somnIsDefaultHome) LauncherHostRole.PRIMARY_HOME
    else LauncherHostRole.PRIMARY_APP_FALLBACK

class MainActivity : ComponentActivity(), BackdropPickerOwner {
    private val session by lazy { (application as SomnApplication).launcherSession }
    private val backdropPicker = BackdropPickerDelegate(this) { session }
    private val state get() = session.state
    private val inputMapper = SemanticInputMapper()
    private val hostLifecycleState by viewModels<PrimaryHostLifecycleState>()
    private val displayManager get() = session.displayManager
    private var secondaryPresentation: LauncherPresentation? = null
    private var primaryHostRole = LauncherHostRole.PRIMARY_APP_FALLBACK
    private var primaryTextInputActive = false
    private lateinit var primaryApplicationsViewportOwner: ApplicationsViewportOwner
    private var primaryApplicationsViewportHostActive by mutableStateOf(false)
    private var primaryApplicationsViewportHostEpoch by mutableStateOf(0L)
    private var primaryApplicationsViewportTouchActive by mutableStateOf(false)
    private var primaryApplicationsViewportTouchEpoch by mutableStateOf(0L)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // Keep one alpha-capable surface from startup; page changes only redraw Compose.
        window.setFormat(PixelFormat.TRANSLUCENT)
        val wallpaperSupported = supportsSystemWallpaper()
        primaryApplicationsViewportOwner =
            session.applicationsViewportRegistry.registerOwner(LauncherSurface.PRIMARY)
        refreshPrimaryHostRole("create")
        val isFreshHostCreation = !hostLifecycleState.hasCompletedCreate
        hostLifecycleState.hasCompletedCreate = true
        if (
            isFreshHostCreation &&
            isHomeIntentForSurface(intent.action, intent.categories, LauncherSurface.PRIMARY)
        ) {
            state.handleHome(LauncherSurface.PRIMARY)
        }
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
        bindLauncherSystemBars(state, LauncherSurface.PRIMARY)
        setContent {
            SomnLauncherTheme(dynamicColor = false, darkTheme = true) {
                LauncherScreen(
                    state = state,
                    applicationIconLoader = session.applicationIconLoader,
                    applicationsViewportRegistry = session.applicationsViewportRegistry,
                    applicationsViewportOwner = primaryApplicationsViewportOwner,
                    applicationsViewportHostActive = primaryApplicationsViewportHostActive,
                    applicationsViewportHostEpoch = primaryApplicationsViewportHostEpoch,
                    applicationsViewportTouchActive = primaryApplicationsViewportTouchActive,
                    applicationsViewportTouchEpoch = primaryApplicationsViewportTouchEpoch,
                    surface = LauncherSurface.PRIMARY,
                    onAppItemAction = { app, action ->
                        session.activateAppItem(LauncherSurface.PRIMARY, app, action)
                    },
                    onSelectAndActivateSetting = { index, adjustment ->
                        session.selectAndActivateTouchedSetting(this, LauncherSurface.PRIMARY, index, adjustment)
                    },
                    onActivate = { session.activateTouchedSelection(this, LauncherSurface.PRIMARY) },
                    onSpaceChange = { state.touchSpace(LauncherSurface.PRIMARY, it) },
                    onRetryDiscovery = { session.retryTouchedDiscovery(LauncherSurface.PRIMARY) },
                    onToggleFocus = { handleCommand(LauncherCommand.TOGGLE_LOGICAL_FOCUS) },
                    onApplicationsQueryChange = {
                        state.updateApplicationsQuery(LauncherSurface.PRIMARY, it)
                    },
                    onSearchTouch = { state.touchSearch(LauncherSurface.PRIMARY) },
                    onConsumeImeRequest = {
                        state.consumeApplicationsImeRequest(LauncherSurface.PRIMARY, it)
                    },
                    onTextInputActiveChanged = { primaryTextInputActive = it },
                    onAppContextAction = {
                        session.activateAppContextAction(LauncherSurface.PRIMARY, it)
                    },
                    onAppFolderChoice = { session.activateAppFolderChoice(LauncherSurface.PRIMARY, it) },
                    allowSystemWallpaper = wallpaperSupported
                )
            }
        }
    }

    override fun onStart() {
        super.onStart()
        primaryApplicationsViewportHostEpoch += 1
        primaryApplicationsViewportHostActive = true
        session.secondaryDisplayCoordinator.addTransitionListener(this, ::handleTopologyTransition)
        session.beforeSecondaryLaunch = { dismissSecondary("Fallback surface removed for secondary launch") }
        session.secondaryDisplayCoordinator.refreshTopology("primary_start")
        applySecondaryPolicy(showIfAvailable = hasWindowFocus())
    }

    override fun onResume() {
        super.onResume()
        refreshPrimaryHostRole("resume")
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        if (isHomeIntentForSurface(intent.action, intent.categories, LauncherSurface.PRIMARY)) {
            state.handleHome(LauncherSurface.PRIMARY)
        }
        refreshPrimaryHostRole("new_intent")
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus && lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)) {
            applySecondaryPolicy(showIfAvailable = true)
        }
    }

    override fun onStop() {
        primaryApplicationsViewportHostActive = false
        session.applicationsViewportRegistry.deactivate(
            LauncherSurface.PRIMARY,
            primaryApplicationsViewportOwner
        )
        session.secondaryDisplayCoordinator.removeTransitionListener(this)
        session.beforeSecondaryLaunch = null
        dismissSecondary("Fallback surface paused")
        super.onStop()
    }

    override fun onDestroy() {
        session.applicationsViewportRegistry.unregisterOwner(
            LauncherSurface.PRIMARY,
            primaryApplicationsViewportOwner
        )
        dismissSecondary("Fallback surface destroyed", updateStatus = false)
        super.onDestroy()
    }

    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        val input = inputMapper.process(
            event, primaryTextInputActive, state.applicationsSearchShortcutEnabled
        )
        if (session.dispatchInput(this, input, LauncherSurface.PRIMARY, currentHostRole())) return true
        if (input.consume) return true
        return super.dispatchKeyEvent(event)
    }

    override fun dispatchTouchEvent(event: MotionEvent): Boolean {
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                primaryApplicationsViewportTouchActive = true
                primaryApplicationsViewportTouchEpoch += 1
                session.applicationsViewportRegistry.invalidate(
                    LauncherSurface.PRIMARY,
                    primaryApplicationsViewportOwner
                )
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                primaryApplicationsViewportTouchActive = false
                primaryApplicationsViewportTouchEpoch += 1
            }
        }
        return super.dispatchTouchEvent(event)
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
            // Android owns native SECONDARY_HOME creation while Somn owns primary Home.
            dismissSecondary("Somn Home uses native secondary Home")
        } else {
            if (!state.secondaryDisplayUsable || secondaryPresentation?.display?.isValid != true || secondaryPresentation?.display?.displayId != candidateId) {
                dismissSecondary("Secondary display changed")
            }
            if (showIfAvailable && candidate != null && state.secondaryDisplayUsable && secondaryPresentation == null) showSecondary(candidate)
        }
        Log.i(MAIN_TAG, "event=secondary_mode somnPrimaryHome=$somnOwnsPrimaryHome powerState=$powerState activityRole=${state.secondaryActivityRole} fallbackPresent=${secondaryPresentation != null}")
    }

    private fun handleTopologyTransition(transition: SecondaryTopologyTransition) {
        val safeRestore = shouldRestoreSecondaryOnPowerTransition(
            previous = transition.previous.candidatePowerState,
            current = transition.current.candidatePowerState,
            mainStarted = lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED),
            mainFocused = hasWindowFocus(),
            surfacePresent = transition.current.surfacePresent
        )
        applySecondaryPolicy(showIfAvailable = safeRestore)
        if (transition.previous.candidatePowerState != SecondaryDisplayPowerState.ON &&
            transition.current.candidatePowerState == SecondaryDisplayPowerState.ON && !safeRestore
        ) {
            Log.i(MAIN_TAG, "event=secondary_restore_deferred reason=unsafe source=${transition.reason}")
        }
    }

    private fun showSecondary(target: Display) {
        var attempted: LauncherPresentation? = null
        try {
            val presentation = LauncherPresentation(
                host = this,
                targetDisplay = target,
                state = state,
                applicationIconLoader = session.applicationIconLoader,
                applicationsViewportRegistry = session.applicationsViewportRegistry,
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
                appItemAction = { app, action ->
                    session.activateAppItem(LauncherSurface.SECONDARY, app, action)
                },
                selectAndActivateSetting = { index, adjustment ->
                    session.selectAndActivateTouchedSetting(this, LauncherSurface.SECONDARY, index, adjustment)
                },
                activate = { session.activateTouchedSelection(this, LauncherSurface.SECONDARY) },
                spaceChange = { space -> state.touchSpace(LauncherSurface.SECONDARY, space) },
                retryDiscovery = { session.retryTouchedDiscovery(LauncherSurface.SECONDARY) },
                queryChange = {
                    state.updateApplicationsQuery(LauncherSurface.SECONDARY, it)
                },
                searchTouch = { state.touchSearch(LauncherSurface.SECONDARY) },
                consumeImeRequest = {
                    state.consumeApplicationsImeRequest(LauncherSurface.SECONDARY, it)
                },
                activateAppContextAction = {
                    session.activateAppContextAction(LauncherSurface.SECONDARY, it)
                },
                activateAppFolderChoice = { session.activateAppFolderChoice(LauncherSurface.SECONDARY, it) },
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
            state.updateStatus("Secondary fallback shown on display ${target.displayId}")
            Log.i(MAIN_TAG, "event=secondary_fallback_shown displayId=${target.displayId}")
        } catch (error: Exception) {
            attempted?.releaseApplicationsViewportOwner()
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

    override fun chooseBackdrop() {
        backdropPicker.chooseBackdrop()
    }
}

private class LauncherPresentation(
    private val host: ComponentActivity,
    private val targetDisplay: Display,
    private val state: LauncherState,
    private val applicationIconLoader: ApplicationIconLoader,
    private val applicationsViewportRegistry: ApplicationsViewportRegistry,
    private val commandSink: (LauncherCommand) -> Unit,
    private val inputSink: (SemanticInputResult) -> Boolean,
    private val appItemAction: (LauncherApp, AppItemAction) -> Unit,
    private val selectAndActivateSetting: (Int, OuterGapAdjustment?) -> Unit,
    private val activate: () -> Unit,
    private val spaceChange: (SpaceId) -> Unit,
    private val retryDiscovery: () -> Unit,
    private val queryChange: (String) -> Unit,
    private val searchTouch: () -> Unit,
    private val consumeImeRequest: (Long) -> Unit,
    private val activateAppContextAction: (AppContextAction) -> Unit,
    private val activateAppFolderChoice: (AppFolderChoice) -> Unit,
    private val dismissed: (LauncherPresentation) -> Unit
) : Presentation(host, targetDisplay) {
    private val inputMapper = SemanticInputMapper()
    private var composeView: ComposeView? = null
    private var textInputActive = false
    private lateinit var applicationsViewportOwner: ApplicationsViewportOwner
    private var applicationsViewportTouchActive by mutableStateOf(false)
    private var applicationsViewportTouchEpoch by mutableStateOf(0L)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        applicationsViewportOwner =
            applicationsViewportRegistry.registerOwner(LauncherSurface.SECONDARY)
        // Presentation Back is contained like every secondary root; it is never Dialog-cancelled.
        setCancelable(false)
        // This overlay doesn't own the display's Home task or guarantee a wallpaper surface.
        window?.setBackgroundDrawable(ColorDrawable(0xFF091113.toInt()))
        window?.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE)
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
                        applicationIconLoader = applicationIconLoader,
                        applicationsViewportRegistry = applicationsViewportRegistry,
                        applicationsViewportOwner = applicationsViewportOwner,
                        applicationsViewportHostActive = true,
                        applicationsViewportHostEpoch = 1L,
                        applicationsViewportTouchActive = applicationsViewportTouchActive,
                        applicationsViewportTouchEpoch = applicationsViewportTouchEpoch,
                        surface = LauncherSurface.SECONDARY,
                        onAppItemAction = appItemAction,
                        onSelectAndActivateSetting = selectAndActivateSetting,
                        onActivate = activate,
                        onSpaceChange = spaceChange,
                        onRetryDiscovery = retryDiscovery,
                        onToggleFocus = { commandSink(LauncherCommand.TOGGLE_LOGICAL_FOCUS) },
                        onApplicationsQueryChange = queryChange,
                        onSearchTouch = searchTouch,
                        onConsumeImeRequest = consumeImeRequest,
                        onTextInputActiveChanged = { textInputActive = it },
                        onAppContextAction = activateAppContextAction,
                        onAppFolderChoice = activateAppFolderChoice,
                        activityWindow = false
                    )
                }
            }
        }
        composeView = view
        setContentView(view)
        setOnDismissListener {
            releaseApplicationsViewportOwner()
            composeView?.disposeComposition()
            composeView = null
            dismissed(this@LauncherPresentation)
        }
    }

    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        val input = inputMapper.process(
            event, textInputActive, state.applicationsSearchShortcutEnabled
        )
        if (inputSink(input)) return true
        if (input.consume) return true
        return super.dispatchKeyEvent(event)
    }

    override fun dispatchTouchEvent(event: MotionEvent): Boolean {
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                applicationsViewportTouchActive = true
                applicationsViewportTouchEpoch += 1
                applicationsViewportRegistry.invalidate(
                    LauncherSurface.SECONDARY,
                    applicationsViewportOwner
                )
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                applicationsViewportTouchActive = false
                applicationsViewportTouchEpoch += 1
            }
        }
        return super.dispatchTouchEvent(event)
    }

    override fun dispatchGenericMotionEvent(event: MotionEvent): Boolean = super.dispatchGenericMotionEvent(event)

    fun releaseApplicationsViewportOwner() {
        if (!::applicationsViewportOwner.isInitialized) return
        applicationsViewportRegistry.unregisterOwner(
            LauncherSurface.SECONDARY,
            applicationsViewportOwner
        )
    }
}
