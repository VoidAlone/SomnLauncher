package com.example.somnlauncher

import android.content.Intent
import android.os.Bundle
import android.util.Log
import android.view.Display
import android.view.KeyEvent
import android.view.MotionEvent
import androidx.activity.ComponentActivity
import androidx.activity.OnBackPressedCallback
import androidx.activity.compose.setContent
import com.example.somnlauncher.ui.theme.SomnLauncherTheme

const val ACTION_EXPLICIT_SECONDARY_WORKSPACE = "com.example.somnlauncher.action.EXPLICIT_SECONDARY_WORKSPACE"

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
                    onSelect = { state.activate(LauncherSurface.SECONDARY); state.select(LauncherSurface.SECONDARY, it) },
                    onActivate = { session.activateSelection(this, LauncherSurface.SECONDARY) },
                    onPageChange = { state.activate(LauncherSurface.SECONDARY); state.setPage(LauncherSurface.SECONDARY, it) },
                    onToggleFocus = { handleCommand(LauncherCommand.TOGGLE_LOGICAL_FOCUS) },
                    onToggleSecondary = { handleCommand(LauncherCommand.TOGGLE_SECONDARY) },
                    onDiagnostics = { handleCommand(LauncherCommand.OPEN_DIAGNOSTICS) },
                    onReactivateSecondary = {
                        state.requestSecondaryActive()
                        state.activate(LauncherSurface.SECONDARY)
                    }
                )
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        if (!validateHostIdentity()) return
        refreshHostPowerState()
        logPresence("secondary_activity_new_intent")
    }

    override fun onDestroy() {
        if (registered) session.unregisterSecondaryHost(this, secondaryRole)
        Log.i("SomnLauncher", "event=secondary_activity_destroyed role=$secondaryRole displayId=${display?.displayId ?: -1}")
        super.onDestroy()
    }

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
        // Preserve Android's joystick-hat to D-pad synthesis.
        return super.dispatchGenericMotionEvent(event)
    }

    private fun validateAndRegisterSecondaryActivity(): Boolean {
        if (!validateHostDisplay()) return false
        val displayId = display?.displayId ?: Display.DEFAULT_DISPLAY
        val powerState = session.secondaryDisplayCoordinator.resolve(display)
        state.updateDisplays(displayId, powerState)
        registered = session.registerSecondaryHost(this, secondaryRole)
        if (!registered) {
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
        if (isInitialSecondaryHostEligible(displayId, state.primaryDisplayId, valid, powerState)) return true
        Log.w(
            "SomnLauncher",
            "event=secondary_activity_rejected role=$secondaryRole displayId=${displayId ?: "unknown"} " +
                "primaryDisplayId=${state.primaryDisplayId} displayValid=$valid powerState=$powerState action=${intent.action} categories=${intent.categories}"
        )
        if (registered) {
            session.unregisterSecondaryHost(this, secondaryRole)
            registered = false
        }
        finish()
        return false
    }

    private fun validateHostIdentity(): Boolean {
        val displayId = display?.displayId
        val valid = displayId?.let(session.displayManager::getDisplay)?.isValid == true
        if (isEligibleSecondaryHostDisplay(displayId, state.primaryDisplayId, valid)) return true
        Log.w("SomnLauncher", "event=secondary_activity_rejected role=$secondaryRole displayId=${displayId ?: "unknown"} reason=invalid_identity")
        finish()
        return false
    }

    private fun refreshHostPowerState() {
        val displayId = display?.displayId ?: return
        val target = session.displayManager.getDisplay(displayId)
        state.updateDisplays(displayId, session.secondaryDisplayCoordinator.resolve(target))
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
