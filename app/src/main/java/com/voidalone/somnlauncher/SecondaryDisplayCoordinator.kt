package com.voidalone.somnlauncher

import android.app.Application
import android.database.ContentObserver
import android.hardware.display.DisplayManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.util.Log
import android.view.Display
import androidx.activity.ComponentActivity
import java.lang.ref.WeakReference
import java.util.IdentityHashMap

private const val THOR_DISPLAY_MODE_SETTING = "dual_screen_display_mode"
private const val COORDINATOR_TAG = "SomnLauncher"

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

enum class SecondaryHostLifecycle { CREATED, STARTED, RESUMED, STOPPED }

data class SecondaryTopologySummary(
    val candidateDisplayId: Int? = null,
    val candidatePowerState: SecondaryDisplayPowerState = SecondaryDisplayPowerState.UNAVAILABLE,
    val activityPresent: Boolean = false,
    val preferredActivityRole: SecondaryActivityRole? = null,
    val preferredHostDisplayId: Int? = null,
    val preferredHostLifecycle: SecondaryHostLifecycle? = null,
    val presentationPresent: Boolean = false,
    val restorationPending: Boolean = false
) {
    val surfacePresent: Boolean get() = activityPresent || presentationPresent
}

data class SecondaryTopologyTransition(
    val previous: SecondaryTopologySummary,
    val current: SecondaryTopologySummary,
    val reason: String
)

/** Pure, identity-based host registry used by the process coordinator. */
class SecondaryHostRegistry {
    private data class Record(
        val token: Any,
        val role: SecondaryActivityRole?,
        val displayId: Int,
        var lifecycle: SecondaryHostLifecycle
    )

    data class RegistrationResult(val accepted: Boolean, val tokensToRetire: List<Any> = emptyList())

    private val records = IdentityHashMap<Any, Record>()
    private val restorationPendingDisplays = mutableSetOf<Int>()
    private var candidateDisplayId: Int? = null
    private var candidatePowerState = SecondaryDisplayPowerState.UNAVAILABLE

    fun updateTopology(displayId: Int?, powerState: SecondaryDisplayPowerState): SecondaryTopologySummary {
        candidateDisplayId = displayId
        candidatePowerState = if (displayId == null) SecondaryDisplayPowerState.UNAVAILABLE else powerState
        return summary()
    }

    fun registerActivity(
        token: Any,
        role: SecondaryActivityRole,
        displayId: Int,
        lifecycle: SecondaryHostLifecycle = SecondaryHostLifecycle.CREATED
    ): RegistrationResult {
        if (role == SecondaryActivityRole.EXPLICIT_WORKSPACE && hasRoleOnDisplay(
                SecondaryActivityRole.NATIVE_SECONDARY_HOME,
                displayId
            )
        ) {
            return RegistrationResult(accepted = false)
        }

        records[token] = Record(token, role, displayId, lifecycle)
        restorationPendingDisplays.remove(displayId)
        val retire = if (role == SecondaryActivityRole.NATIVE_SECONDARY_HOME) {
            records.values
                .filter { it.token !== token && it.displayId == displayId && it.role == SecondaryActivityRole.EXPLICIT_WORKSPACE }
                .map { it.token }
        } else {
            emptyList()
        }
        return RegistrationResult(accepted = true, tokensToRetire = retire)
    }

    fun registerPresentation(token: Any, displayId: Int) {
        records[token] = Record(token, role = null, displayId, SecondaryHostLifecycle.RESUMED)
    }

    fun updateLifecycle(token: Any, lifecycle: SecondaryHostLifecycle) {
        records[token]?.lifecycle = lifecycle
    }

    /** A stale token can remove only its own record, never a replacement instance. */
    fun unregister(token: Any) {
        val removed = records.remove(token) ?: return
        if (removed.role == SecondaryActivityRole.NATIVE_SECONDARY_HOME &&
            !hasRoleOnDisplay(SecondaryActivityRole.NATIVE_SECONDARY_HOME, removed.displayId)
        ) {
            restorationPendingDisplays += removed.displayId
        }
    }

    fun markNativeRestorationPending(displayId: Int) {
        restorationPendingDisplays += displayId
    }

    fun hasRoleOnDisplay(role: SecondaryActivityRole, displayId: Int): Boolean =
        records.values.any { it.role == role && it.displayId == displayId }

    fun summary(): SecondaryTopologySummary {
        val candidate = candidateDisplayId
        val matching = if (candidate == null) emptyList() else records.values.filter { it.displayId == candidate }
        val activities = matching.filter { it.role != null }
        val preferred = activities
            .sortedWith(compareBy<Record> { if (it.role == SecondaryActivityRole.NATIVE_SECONDARY_HOME) 0 else 1 }
                .thenByDescending { lifecycleRank(it.lifecycle) })
            .firstOrNull()
        return SecondaryTopologySummary(
            candidateDisplayId = candidate,
            candidatePowerState = candidatePowerState,
            activityPresent = activities.isNotEmpty(),
            preferredActivityRole = preferred?.role,
            preferredHostDisplayId = preferred?.displayId,
            preferredHostLifecycle = preferred?.lifecycle,
            presentationPresent = matching.any { it.role == null },
            restorationPending = candidate != null && candidate in restorationPendingDisplays
        )
    }

    private fun lifecycleRank(lifecycle: SecondaryHostLifecycle): Int = when (lifecycle) {
        SecondaryHostLifecycle.RESUMED -> 3
        SecondaryHostLifecycle.STARTED -> 2
        SecondaryHostLifecycle.CREATED -> 1
        SecondaryHostLifecycle.STOPPED -> 0
    }
}

fun shouldRestoreSecondaryOnPowerTransition(
    previous: SecondaryDisplayPowerState,
    current: SecondaryDisplayPowerState,
    mainStarted: Boolean,
    mainFocused: Boolean,
    surfacePresent: Boolean
): Boolean = previous != SecondaryDisplayPowerState.ON &&
    current == SecondaryDisplayPowerState.ON &&
    mainStarted && mainFocused && !surfacePresent

fun shouldClearPresentation(current: Any?, dismissed: Any?): Boolean = current === dismissed

/** Process-scoped authority for display discovery, power policy, and secondary host identity. */
class SecondaryDisplayCoordinator(
    private val application: Application,
    private val displayManager: DisplayManager,
    private val state: LauncherState,
    private val invalidateApplicationsViewport: () -> Unit = {}
) : DisplayManager.DisplayListener {
    private val identity = DisplayDeviceIdentity(Build.MANUFACTURER, Build.MODEL, Build.DEVICE)
    private val recognizedAynThor = isRecognizedAynThor(identity)
    private val registry = SecondaryHostRegistry()
    private val mainHandler = Handler(Looper.getMainLooper())
    private val listeners = IdentityHashMap<Any, (SecondaryTopologyTransition) -> Unit>()
    private val activityReferences = IdentityHashMap<Any, WeakReference<ComponentActivity>>()
    private var lastLogSignature: String? = null
    private var summary = SecondaryTopologySummary()

    private val observer = object : ContentObserver(mainHandler) {
        override fun onChange(selfChange: Boolean) {
            refreshTopology("oem_mode_changed")
        }
    }

    init {
        displayManager.registerDisplayListener(this, mainHandler)
        if (recognizedAynThor) {
            application.contentResolver.registerContentObserver(
                Settings.System.getUriFor(THOR_DISPLAY_MODE_SETTING),
                false,
                observer
            )
        }
        Log.i(
            COORDINATOR_TAG,
            "event=secondary_policy_initialized recognizedAynThor=$recognizedAynThor " +
                "manufacturer=${identity.manufacturer} model=${identity.model} device=${identity.device} " +
                "displayListenerRegistered=true observerRegistered=$recognizedAynThor"
        )
        refreshTopology("process_init")
    }

    fun currentSummary(): SecondaryTopologySummary = summary

    fun addTransitionListener(owner: Any, listener: (SecondaryTopologyTransition) -> Unit) {
        listeners[owner] = listener
    }

    fun removeTransitionListener(owner: Any) {
        listeners.remove(owner)
    }

    fun refreshTopology(reason: String): SecondaryTopologySummary {
        val candidate = displayManager.displays
            .filter { it.displayId != Display.DEFAULT_DISPLAY && it.isValid }
            .sortedWith(compareByDescending<Display> { it.flags and Display.FLAG_PRESENTATION != 0 }.thenBy { it.displayId })
            .firstOrNull()
        val powerState = resolve(candidate)
        val previous = summary
        summary = registry.updateTopology(candidate?.displayId, powerState)
        publishSummary()
        if (previous.candidateDisplayId != summary.candidateDisplayId ||
            previous.candidatePowerState != summary.candidatePowerState
        ) {
            invalidateApplicationsViewport()
            val transition = SecondaryTopologyTransition(previous, summary, reason)
            listeners.values.toList().forEach { it(transition) }
            Log.i(
                COORDINATOR_TAG,
                "event=secondary_topology_changed reason=$reason candidate=${summary.candidateDisplayId ?: "none"} " +
                    "previousPower=${previous.candidatePowerState} currentPower=${summary.candidatePowerState}"
            )
        }
        return summary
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

    fun isCandidateDisplay(displayId: Int): Boolean = summary.candidateDisplayId == displayId

    fun hasActivity(role: SecondaryActivityRole, displayId: Int = summary.candidateDisplayId ?: -1): Boolean =
        registry.hasRoleOnDisplay(role, displayId)

    fun registerActivityHost(
        token: Any,
        host: ComponentActivity,
        role: SecondaryActivityRole,
        displayId: Int
    ): Boolean {
        if (!isCandidateDisplay(displayId)) {
            if (role == SecondaryActivityRole.NATIVE_SECONDARY_HOME) registry.markNativeRestorationPending(displayId)
            publishSummary()
            Log.w(COORDINATOR_TAG, "event=secondary_host_rejected role=$role displayId=$displayId reason=not_candidate")
            return false
        }
        val result = registry.registerActivity(token, role, displayId)
        if (!result.accepted) {
            publishSummary()
            Log.i(COORDINATOR_TAG, "event=secondary_host_rejected role=$role displayId=$displayId reason=native_home_present")
            return false
        }
        activityReferences[token] = WeakReference(host)
        publishSummary()
        result.tokensToRetire.forEach { retiredToken ->
            val retired = activityReferences[retiredToken]?.get()
            if (retired != null && retired !== host && !retired.isFinishing) {
                Log.i(COORDINATOR_TAG, "event=explicit_workspace_retired reason=native_home_started displayId=$displayId")
                retired.finish()
            }
        }
        return true
    }

    fun updateHostLifecycle(token: Any, lifecycle: SecondaryHostLifecycle) {
        registry.updateLifecycle(token, lifecycle)
        publishSummary()
    }

    fun unregisterHost(token: Any) {
        registry.unregister(token)
        activityReferences.remove(token)
        publishSummary()
    }

    fun markNativeRestorationPending(displayId: Int) {
        registry.markNativeRestorationPending(displayId)
        publishSummary()
    }

    fun registerPresentationHost(token: Any, displayId: Int) {
        registry.registerPresentation(token, displayId)
        publishSummary()
    }

    fun unregisterPresentationHost(token: Any) = unregisterHost(token)

    override fun onDisplayAdded(displayId: Int) {
        refreshTopology("display_added")
    }

    override fun onDisplayChanged(displayId: Int) {
        refreshTopology("display_changed")
    }

    override fun onDisplayRemoved(displayId: Int) {
        refreshTopology("display_removed")
    }

    private fun publishSummary() {
        summary = registry.summary()
        state.consumeSecondarySummary(summary)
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
        if (known) Log.i(COORDINATOR_TAG, message) else Log.w(COORDINATOR_TAG, "$message fallback=public_display_state")
    }
}
