package com.voidalone.somnlauncher

import android.content.Intent
import android.os.Bundle
import android.util.Log
import android.view.Display
import android.view.KeyEvent
import android.view.MotionEvent
import androidx.activity.ComponentActivity
import androidx.activity.OnBackPressedCallback
import androidx.activity.compose.setContent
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
abstract class SecondarySurfaceActivity : ComponentActivity() {
    protected abstract val secondaryRole: SecondaryActivityRole
    protected abstract val hostRole: LauncherHostRole
    private val session by lazy { (application as SomnApplication).launcherSession }
    private val state get() = session.state
    private val inputMapper = SemanticInputMapper()
    private val hostToken = Any()
    private var registered = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (!validateAndRegisterSecondaryActivity()) return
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
        setContent {
            SomnLauncherTheme(dynamicColor = false, darkTheme = true) {
                LauncherScreen(
                    state = state,
                    surface = LauncherSurface.SECONDARY,
                    onSelect = { state.touchSelect(LauncherSurface.SECONDARY, it) },
                    onSelectAndActivate = {
                        session.selectAndActivateTouchedSelection(this, LauncherSurface.SECONDARY, it)
                    },
                    onActivate = { session.activateTouchedSelection(this, LauncherSurface.SECONDARY) },
                    onPageChange = { state.touchPage(LauncherSurface.SECONDARY, it) },
                    onRetryDiscovery = { session.retryTouchedDiscovery(LauncherSurface.SECONDARY) },
                    onToggleFocus = { handleCommand(LauncherCommand.TOGGLE_LOGICAL_FOCUS) },
                    onToggleSecondary = { handleCommand(LauncherCommand.TOGGLE_SECONDARY) },
                    onDiagnostics = { handleCommand(LauncherCommand.OPEN_DIAGNOSTICS) },
                    onReactivateSecondary = {
                        state.touchReactivateSecondary()
                    }
                )
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        if (!validateHostIdentity()) return
        if (isHomeIntentForSurface(intent.action, intent.categories, LauncherSurface.SECONDARY)) {
            state.activate(LauncherSurface.SECONDARY)
        }
        session.secondaryDisplayCoordinator.refreshTopology("secondary_new_intent")
        logPresence("secondary_activity_new_intent")
    }

    override fun onStart() {
        super.onStart()
        if (registered) session.secondaryDisplayCoordinator.updateHostLifecycle(hostToken, SecondaryHostLifecycle.STARTED)
    }

    override fun onResume() {
        super.onResume()
        if (registered) session.secondaryDisplayCoordinator.updateHostLifecycle(hostToken, SecondaryHostLifecycle.RESUMED)
    }

    override fun onStop() {
        if (registered) session.secondaryDisplayCoordinator.updateHostLifecycle(hostToken, SecondaryHostLifecycle.STOPPED)
        super.onStop()
    }

    override fun onDestroy() {
        if (registered) session.secondaryDisplayCoordinator.unregisterHost(hostToken)
        Log.i("SomnLauncher", "event=secondary_activity_destroyed role=$secondaryRole displayId=${display?.displayId ?: -1}")
        super.onDestroy()
    }

    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        val input = inputMapper.process(event)
        if (session.dispatchInput(this, input, LauncherSurface.SECONDARY, hostRole)) return true
        if (input.consume) return true
        return super.dispatchKeyEvent(event)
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

    private fun validateHostIdentity(): Boolean {
        val displayId = display?.displayId
        val valid = displayId?.let(session.displayManager::getDisplay)?.isValid == true
        if (isEligibleSecondaryHostDisplay(displayId, state.primaryDisplayId, valid) &&
            displayId != null && session.secondaryDisplayCoordinator.isCandidateDisplay(displayId)
        ) return true
        Log.w("SomnLauncher", "event=secondary_activity_rejected role=$secondaryRole displayId=${displayId ?: "unknown"} reason=invalid_identity")
        finish()
        return false
    }

    private fun logPresence(event: String) {
        Log.i(
            "SomnLauncher",
            "event=$event role=$secondaryRole displayId=${display?.displayId ?: -1} " +
                "action=${intent.action} categories=${intent.categories} flags=0x${intent.flags.toString(16)} " +
                "powerState=${state.secondaryDisplayPowerState} requested=${state.requestedSecondaryBehavior} effective=${state.effectiveSecondaryBehavior}"
        )
    }

    private fun handleCommand(command: LauncherCommand) {
        session.handleCommand(this, command, LauncherSurface.SECONDARY, hostRole)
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
