package com.example.somnlauncher

import android.app.Application
import android.database.ContentObserver
import android.hardware.display.DisplayManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.util.Log
import android.view.Display

private const val THOR_DISPLAY_MODE_SETTING = "dual_screen_display_mode"

data class DisplayDeviceIdentity(
    val manufacturer: String,
    val model: String,
    val device: String
)

fun isRecognizedAynThor(identity: DisplayDeviceIdentity): Boolean =
    identity.manufacturer.equals("AYN", ignoreCase = true) &&
        identity.model.equals("AYN Thor", ignoreCase = true) &&
        identity.device.equals("kalama", ignoreCase = true)

/** Applies the read-only Thor mode only after generic Android display classification. */
fun applySecondaryPanelPolicy(
    publicPowerState: SecondaryDisplayPowerState,
    recognizedAynThor: Boolean,
    oemMode: Int?
): SecondaryDisplayPowerState {
    if (publicPowerState != SecondaryDisplayPowerState.ON || !recognizedAynThor) return publicPowerState
    return when (oemMode) {
        1 -> SecondaryDisplayPowerState.OFF
        0, 2 -> SecondaryDisplayPowerState.ON
        else -> publicPowerState
    }
}

/** Process-scoped observer/adapter. It observes OEM state and never writes settings or panel power. */
class SecondaryDisplayCoordinator(
    private val application: Application,
    private val displayManager: DisplayManager,
    private val state: LauncherState,
    private val onPowerTransition: (SecondaryDisplayPowerState, SecondaryDisplayPowerState) -> Unit
) {
    private val identity = DisplayDeviceIdentity(Build.MANUFACTURER, Build.MODEL, Build.DEVICE)
    private val recognizedAynThor = isRecognizedAynThor(identity)
    private var lastLogSignature: String? = null

    private val observer = object : ContentObserver(Handler(Looper.getMainLooper())) {
        override fun onChange(selfChange: Boolean) {
            refreshObservedMode()
        }
    }

    init {
        if (recognizedAynThor) {
            application.contentResolver.registerContentObserver(
                Settings.System.getUriFor(THOR_DISPLAY_MODE_SETTING),
                false,
                observer
            )
        }
        Log.i(
            "SomnLauncher",
            "event=secondary_policy_initialized recognizedAynThor=$recognizedAynThor " +
                "manufacturer=${identity.manufacturer} model=${identity.model} device=${identity.device} observerRegistered=$recognizedAynThor"
        )
    }

    fun resolve(display: Display?): SecondaryDisplayPowerState {
        val publicState = classifySecondaryDisplayPower(display?.isValid == true, display?.state)
        if (!recognizedAynThor) return publicState

        val rawMode = Settings.System.getString(application.contentResolver, THOR_DISPLAY_MODE_SETTING)
        val parsedMode = rawMode?.toIntOrNull()
        val derived = applySecondaryPanelPolicy(publicState, recognizedAynThor = true, parsedMode)
        logDecision(rawMode, parsedMode, publicState, derived)
        return derived
    }

    private fun refreshObservedMode() {
        val previous = state.secondaryDisplayPowerState
        val displayId = state.secondaryDisplayId
        val display = displayId?.let(displayManager::getDisplay)
        val current = resolve(display)
        state.updateDisplays(if (display?.isValid == true) displayId else null, current)
        Log.i(
            "SomnLauncher",
            "event=secondary_oem_mode_changed displayId=${displayId ?: "none"} previous=$previous current=$current"
        )
        if (previous != current) onPowerTransition(previous, current)
    }

    private fun logDecision(
        rawMode: String?,
        parsedMode: Int?,
        publicState: SecondaryDisplayPowerState,
        derived: SecondaryDisplayPowerState
    ) {
        val known = parsedMode in setOf(0, 1, 2)
        val signature = "$rawMode|$publicState|$derived"
        if (signature == lastLogSignature) return
        lastLogSignature = signature
        val message = "event=secondary_oem_mode raw=${rawMode ?: "missing"} parsed=${parsedMode ?: "unknown"} " +
            "publicState=$publicState derivedState=$derived known=$known"
        if (known) Log.i("SomnLauncher", message) else Log.w("SomnLauncher", "$message fallback=public_display_state")
    }
}
