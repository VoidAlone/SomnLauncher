package com.voidalone.somnlauncher

import android.content.Intent
import android.graphics.PixelFormat
import android.os.Bundle
import android.util.Log
import android.view.Display
import android.view.KeyEvent
import android.view.MotionEvent
import androidx.activity.ComponentActivity
import androidx.activity.OnBackPressedCallback
import androidx.activity.compose.setContent
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.voidalone.somnlauncher.ui.theme.SomnLauncherTheme

const val ACTION_EXPLICIT_SECONDARY_WORKSPACE = "com.voidalone.somnlauncher.action.EXPLICIT_SECONDARY_WORKSPACE"

/** Standards-compliant SECONDARY_HOME host. Manifest launch mode is singleTop, never singleTask. */
class SecondaryHomeActivity : SecondarySurfaceActivity() {
    override val secondaryRole = SecondaryActivityRole.NATIVE_SECONDARY_HOME
    override val hostRole = LauncherHostRole.NATIVE_SECONDARY_HOME
}

/** Single task only for Thor's ordinary explicit workspace, never for SECONDARY_HOME. */
class SecondaryWorkspaceActivity : SecondarySurfaceActivity() {
    override val secondaryRole = SecondaryActivityRole.EXPLICIT_WORKSPACE
    override val hostRole = LauncherHostRole.EXPLICIT_SECONDARY_WORKSPACE
}

/** One shared secondary UI/input implementation for both platform and explicit hosts. */
abstract class SecondarySurfaceActivity : ComponentActivity(), BackdropPickerOwner {
    protected abstract val secondaryRole: SecondaryActivityRole
    protected abstract val hostRole: LauncherHostRole
    private val session by lazy { (application as SomnApplication).launcherSession }
    private val backdropPicker = BackdropPickerDelegate(this) { session }
    private val state get() = session.state
    private val inputMapper = SemanticInputMapper()
    private val hostToken = Any()
    private var applicationsViewportOwner: ApplicationsViewportOwner? = null
    private var registered = false
    private var textInputActive = false
    private var applicationsViewportHostActive by mutableStateOf(false)
    private var applicationsViewportHostEpoch by mutableStateOf(0L)
    private var applicationsViewportTouchActive by mutableStateOf(false)
    private var applicationsViewportTouchEpoch by mutableStateOf(0L)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (!validateAndRegisterSecondaryActivity()) return
        val nativeHome = secondaryRole == SecondaryActivityRole.NATIVE_SECONDARY_HOME
        // As on Primary, never switch the surface format when a page or backdrop changes.
        if (nativeHome) window.setFormat(PixelFormat.TRANSLUCENT)
        val wallpaperSupported = nativeHome && supportsSystemWallpaper()
        val viewportOwner = session.applicationsViewportRegistry.registerOwner(
            LauncherSurface.SECONDARY
        ).also {
            applicationsViewportOwner = it
        }
        // SECONDARY_HOME creation is also Android's automatic boot/panel-restoration path.
        // Only singleTop re-entry is unambiguously a targeted Home command; creation must
        // preserve the process-held space and logical focus.
        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                session.handleBack(
                    this@SecondarySurfaceActivity,
                    BackOrigin.ANDROID_SYSTEM,
                    LauncherSurface.SECONDARY,
                    hostRole
                )
            }
        })
        session.discoverAppsOnce()
        bindLauncherSystemBars(state, LauncherSurface.SECONDARY)
        setContent {
            SomnLauncherTheme(dynamicColor = false, darkTheme = true) {
                LauncherScreen(
                    state = state,
                    applicationIconLoader = session.applicationIconLoader,
                    applicationsViewportRegistry = session.applicationsViewportRegistry,
                    applicationsViewportOwner = viewportOwner,
                    applicationsViewportHostActive = applicationsViewportHostActive,
                    applicationsViewportHostEpoch = applicationsViewportHostEpoch,
                    applicationsViewportTouchActive = applicationsViewportTouchActive,
                    applicationsViewportTouchEpoch = applicationsViewportTouchEpoch,
                    surface = LauncherSurface.SECONDARY,
                    onAppItemAction = { app, action ->
                        session.activateAppItem(LauncherSurface.SECONDARY, app, action)
                    },
                    onSelectAndActivateSetting = { index, adjustment ->
                        session.selectAndActivateTouchedSetting(this, LauncherSurface.SECONDARY, index, adjustment)
                    },
                    onActivate = { session.activateTouchedSelection(this, LauncherSurface.SECONDARY) },
                    onSpaceChange = { state.touchSpace(LauncherSurface.SECONDARY, it) },
                    onRetryDiscovery = { session.retryTouchedDiscovery(LauncherSurface.SECONDARY) },
                    onToggleFocus = { handleCommand(LauncherCommand.TOGGLE_LOGICAL_FOCUS) },
                    onApplicationsQueryChange = {
                        state.updateApplicationsQuery(LauncherSurface.SECONDARY, it)
                    },
                    onSearchTouch = { state.touchSearch(LauncherSurface.SECONDARY) },
                    onConsumeImeRequest = {
                        state.consumeApplicationsImeRequest(LauncherSurface.SECONDARY, it)
                    },
                    onTextInputActiveChanged = { textInputActive = it },
                    onAppContextAction = {
                        session.activateAppContextAction(LauncherSurface.SECONDARY, it)
                    },
                    onAppFolderChoice = { session.activateAppFolderChoice(LauncherSurface.SECONDARY, it) },
                    allowSystemWallpaper = wallpaperSupported
                )
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        session.secondaryDisplayCoordinator.refreshTopology("secondary_new_intent")
        if (!validateHostDisplay()) return
        if (isHomeIntentForSurface(intent.action, intent.categories, LauncherSurface.SECONDARY)) {
            state.handleHome(LauncherSurface.SECONDARY)
        }
        logPresence("secondary_activity_new_intent")
    }

    override fun onStart() {
        super.onStart()
        applicationsViewportHostEpoch += 1
        applicationsViewportHostActive = true
        if (registered) session.secondaryDisplayCoordinator.updateHostLifecycle(hostToken, SecondaryHostLifecycle.STARTED)
    }

    override fun onResume() {
        super.onResume()
        if (registered) session.secondaryDisplayCoordinator.updateHostLifecycle(hostToken, SecondaryHostLifecycle.RESUMED)
    }

    override fun onStop() {
        applicationsViewportHostActive = false
        applicationsViewportOwner?.let {
            session.applicationsViewportRegistry.deactivate(LauncherSurface.SECONDARY, it)
        }
        if (registered) session.secondaryDisplayCoordinator.updateHostLifecycle(hostToken, SecondaryHostLifecycle.STOPPED)
        super.onStop()
    }

    override fun onDestroy() {
        applicationsViewportOwner?.let {
            session.applicationsViewportRegistry.unregisterOwner(LauncherSurface.SECONDARY, it)
        }
        if (registered) session.secondaryDisplayCoordinator.unregisterHost(hostToken)
        Log.i("SomnLauncher", "event=secondary_activity_destroyed role=$secondaryRole displayId=${display?.displayId ?: -1}")
        super.onDestroy()
    }

    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        val input = inputMapper.process(
            event, textInputActive, state.applicationsSearchShortcutEnabled
        )
        if (session.dispatchInput(this, input, LauncherSurface.SECONDARY, hostRole)) return true
        if (input.consume) return true
        return super.dispatchKeyEvent(event)
    }

    override fun dispatchTouchEvent(event: MotionEvent): Boolean {
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                applicationsViewportTouchActive = true
                applicationsViewportTouchEpoch += 1
                applicationsViewportOwner?.let {
                    session.applicationsViewportRegistry.invalidate(
                        LauncherSurface.SECONDARY,
                        it
                    )
                }
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                applicationsViewportTouchActive = false
                applicationsViewportTouchEpoch += 1
            }
        }
        return super.dispatchTouchEvent(event)
    }

    override fun dispatchGenericMotionEvent(event: MotionEvent): Boolean {
        // Preserve Android's joystick-hat to D-pad synthesis.
        return super.dispatchGenericMotionEvent(event)
    }

    private fun validateAndRegisterSecondaryActivity(): Boolean {
        session.secondaryDisplayCoordinator.refreshTopology("secondary_create")
        if (!validateHostDisplay()) return false
        val displayId = display?.displayId ?: Display.DEFAULT_DISPLAY
        registered = session.secondaryDisplayCoordinator.registerActivityHost(hostToken, this, secondaryRole, displayId)
        if (!registered) {
            if (secondaryRole == SecondaryActivityRole.NATIVE_SECONDARY_HOME) {
                session.secondaryDisplayCoordinator.markNativeRestorationPending(displayId)
            }
            finish()
            return false
        }
        logPresence("secondary_activity_present")
        return true
    }

    private fun validateHostDisplay(): Boolean {
        val displayId = display?.displayId
        val target = displayId?.let(session.displayManager::getDisplay)
        val valid = target?.isValid == true
        val powerState = session.secondaryDisplayCoordinator.resolve(target)
        val candidate = displayId != null && session.secondaryDisplayCoordinator.isCandidateDisplay(displayId)
        if (isInitialSecondaryHostEligible(displayId, state.primaryDisplayId, valid, powerState) && candidate) return true
        Log.w(
            "SomnLauncher",
            "event=secondary_activity_rejected role=$secondaryRole displayId=${displayId ?: "unknown"} " +
                "primaryDisplayId=${state.primaryDisplayId} displayValid=$valid candidate=$candidate powerState=$powerState action=${intent.action} categories=${intent.categories}"
        )
        if (secondaryRole == SecondaryActivityRole.NATIVE_SECONDARY_HOME && displayId != null) {
            session.secondaryDisplayCoordinator.markNativeRestorationPending(displayId)
        }
        if (registered) {
            session.secondaryDisplayCoordinator.unregisterHost(hostToken)
            registered = false
        }
        finish()
        return false
    }

    private fun logPresence(event: String) {
        Log.i(
            "SomnLauncher",
            "event=$event role=$secondaryRole displayId=${display?.displayId ?: -1} " +
                "action=${intent.action} categories=${intent.categories} flags=0x${intent.flags.toString(16)} " +
                "powerState=${state.secondaryDisplayPowerState} surfacePresent=${state.secondarySurfacePresent}"
        )
    }

    private fun handleCommand(command: LauncherCommand) {
        session.handleCommand(this, command, LauncherSurface.SECONDARY, hostRole)
    }

    override fun chooseBackdrop() {
        backdropPicker.chooseBackdrop()
    }
}

fun isEligibleSecondaryHostDisplay(displayId: Int?, primaryDisplayId: Int, displayIsValid: Boolean): Boolean =
    displayId != null && displayIsValid && displayId != Display.DEFAULT_DISPLAY && displayId != primaryDisplayId

fun isInitialSecondaryHostEligible(
    displayId: Int?,
    primaryDisplayId: Int,
    displayIsValid: Boolean,
    powerState: SecondaryDisplayPowerState
): Boolean = isEligibleSecondaryHostDisplay(displayId, primaryDisplayId, displayIsValid) &&
    powerState == SecondaryDisplayPowerState.ON
