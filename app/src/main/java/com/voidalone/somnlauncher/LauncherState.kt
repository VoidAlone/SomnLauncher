package com.voidalone.somnlauncher

import android.content.ComponentName
import android.content.Intent
import android.os.UserHandle
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

data class LauncherApp(
    val label: String,
    val component: ComponentName,
    val user: UserHandle,
    val componentKey: String = component.flattenToString()
)

enum class LauncherSurface { PRIMARY, SECONDARY }

/** The current POC policy is deliberately separate from page state so more policies can follow. */
enum class SecondaryBehaviorPolicy { ACTIVE_IDLE }

enum class SecondaryBehavior { ACTIVE, IDLE }

enum class SecondaryDisplayPowerState { UNAVAILABLE, OFF, ON }

/** Only Android's fully ON state is interactive; every other reported state is conservative OFF. */
fun classifySecondaryDisplayPower(displayPresent: Boolean, androidDisplayState: Int?): SecondaryDisplayPowerState =
    when {
        !displayPresent -> SecondaryDisplayPowerState.UNAVAILABLE
        androidDisplayState == android.view.Display.STATE_ON -> SecondaryDisplayPowerState.ON
        else -> SecondaryDisplayPowerState.OFF
    }

enum class SecondaryActivityRole { NATIVE_SECONDARY_HOME, EXPLICIT_WORKSPACE }

enum class LauncherHostRole {
    PRIMARY_HOME,
    PRIMARY_APP_FALLBACK,
    NATIVE_SECONDARY_HOME,
    EXPLICIT_SECONDARY_WORKSPACE,
    PRESENTATION_FALLBACK
}

enum class BackOutcome { NAVIGATED_TO_HOME, CONSUMED_AT_ROOT, EXIT_HOST }

enum class BackOrigin { SEMANTIC_INPUT, ANDROID_SYSTEM }

fun isHomeIntentForSurface(
    action: String?,
    categories: Set<String>?,
    surface: LauncherSurface
): Boolean = action == Intent.ACTION_MAIN && when (surface) {
    LauncherSurface.PRIMARY -> Intent.CATEGORY_HOME in categories.orEmpty()
    LauncherSurface.SECONDARY -> Intent.CATEGORY_SECONDARY_HOME in categories.orEmpty()
}

data class BackResult(
    val targetSurface: LauncherSurface,
    val outcome: BackOutcome,
    val finishReceiver: Boolean
)

enum class PageId(val title: String) {
    HOME("HOME"), APPLICATIONS("APPLICATIONS"), SETTINGS("SETTINGS")
}

data class SurfaceState(
    val page: PageId,
    val homeSelection: Int = 0,
    val applicationSelection: Int = 0,
    val settingsSelection: Int = 0
)

enum class LauncherCommand {
    UP, DOWN, LEFT, RIGHT, CONFIRM, BACK,
    PREVIOUS_PAGE, NEXT_PAGE,
    TOGGLE_LOGICAL_FOCUS, TOGGLE_SECONDARY, CONTEXT_COMMANDS, OPEN_DIAGNOSTICS
}

class LauncherState {
    var apps by mutableStateOf<List<LauncherApp>>(emptyList())
        private set
    var loading by mutableStateOf(true)
        private set
    var error by mutableStateOf<String?>(null)
        private set
    var status by mutableStateOf("Discovering launchable applications…")
        private set
    var logicalFocus by mutableStateOf(LauncherSurface.PRIMARY)
        private set
    var primarySurface by mutableStateOf(SurfaceState(PageId.HOME))
        private set
    var secondarySurface by mutableStateOf(SurfaceState(PageId.APPLICATIONS))
        private set
    var primaryDisplayId by mutableStateOf(0)
        private set
    var secondaryTopology by mutableStateOf(SecondaryTopologySummary())
        private set
    val secondaryPolicy = SecondaryBehaviorPolicy.ACTIVE_IDLE
    var requestedSecondaryBehavior by mutableStateOf(SecondaryBehavior.ACTIVE)
        private set

    val secondaryDisplayId: Int? get() = secondaryTopology.candidateDisplayId
    val secondaryDisplayPowerState: SecondaryDisplayPowerState get() = secondaryTopology.candidatePowerState
    val secondaryActivityPresent: Boolean get() = secondaryTopology.activityPresent
    val secondaryActivityRole: SecondaryActivityRole? get() = secondaryTopology.preferredActivityRole
    val fallbackPresentationPresent: Boolean get() = secondaryTopology.presentationPresent

    val secondarySurfacePresent: Boolean
        get() = secondaryTopology.surfacePresent

    val secondaryDisplayUsable: Boolean
        get() = secondaryDisplayId != null && secondaryDisplayPowerState == SecondaryDisplayPowerState.ON

    val effectiveSecondaryBehavior: SecondaryBehavior
        get() = if (secondaryDisplayUsable) requestedSecondaryBehavior else SecondaryBehavior.IDLE

    val secondaryInteractive: Boolean
        get() = effectiveSecondaryBehavior == SecondaryBehavior.ACTIVE

    val secondaryLaunchEligible: Boolean
        get() = secondaryDisplayUsable && effectiveSecondaryBehavior == SecondaryBehavior.ACTIVE
    val canRetryDiscovery: Boolean
        get() = apps.isEmpty() && error != null && !loading

    fun showApps(result: List<LauncherApp>) {
        val primaryComponent = apps.getOrNull(primarySurface.applicationSelection)?.componentKey
        val secondaryComponent = apps.getOrNull(secondarySurface.applicationSelection)?.componentKey
        apps = result
        loading = false
        error = null
        primarySurface = primarySurface.copy(
            applicationSelection = result.indexOfFirst { it.componentKey == primaryComponent }
                .takeIf { it >= 0 } ?: primarySurface.applicationSelection.coerceInApps()
        )
        secondarySurface = secondarySurface.copy(
            applicationSelection = result.indexOfFirst { it.componentKey == secondaryComponent }
                .takeIf { it >= 0 } ?: secondarySurface.applicationSelection.coerceInApps()
        )
        status = if (result.isEmpty()) "No launchable applications are visible to this user" else "${result.size} applications ready"
    }

    fun beginDiscovery() {
        loading = true
        error = null
        status = if (apps.isEmpty()) {
            "Discovering launchable applications…"
        } else {
            "Refreshing ${apps.size} launchable applications…"
        }
    }

    fun showError(message: String) {
        loading = false
        if (apps.isEmpty()) {
            error = message
            status = "Application discovery failed • press A or touch to retry"
        } else {
            error = null
            status = "Application refresh failed • keeping ${apps.size} known applications"
        }
    }

    fun consumeSecondarySummary(summary: SecondaryTopologySummary) {
        secondaryTopology = summary
        if (!secondaryDisplayUsable && logicalFocus == LauncherSurface.SECONDARY) logicalFocus = LauncherSurface.PRIMARY
        enforceSecondaryFocusInvariant()
    }

    fun updatePrimaryDisplay(displayId: Int) {
        primaryDisplayId = displayId
    }

    fun updateSecondaryBehavior(behavior: SecondaryBehavior) {
        requestedSecondaryBehavior = behavior
        if (behavior == SecondaryBehavior.IDLE && logicalFocus == LauncherSurface.SECONDARY) {
            logicalFocus = LauncherSurface.PRIMARY
        }
        status = "Secondary requested behavior: ${behavior.name}"
    }

    fun requestSecondaryActive() {
        when (secondaryDisplayPowerState) {
            SecondaryDisplayPowerState.UNAVAILABLE -> status = "No secondary display is available"
            SecondaryDisplayPowerState.OFF -> status = "Secondary display is off"
            SecondaryDisplayPowerState.ON -> updateSecondaryBehavior(SecondaryBehavior.ACTIVE)
        }
    }

    fun toggleSecondaryBehavior() {
        if (secondaryDisplayPowerState == SecondaryDisplayPowerState.UNAVAILABLE) {
            status = "No secondary display is available"
            return
        }
        if (secondaryDisplayPowerState == SecondaryDisplayPowerState.OFF) {
            status = "Secondary display is off"
            return
        }
        updateSecondaryBehavior(
            if (requestedSecondaryBehavior == SecondaryBehavior.ACTIVE) SecondaryBehavior.IDLE else SecondaryBehavior.ACTIVE
        )
    }

    fun updateStatus(message: String) {
        status = message
    }

    fun activate(surface: LauncherSurface) {
        if (surface == LauncherSurface.SECONDARY) {
            if (secondaryDisplayPowerState == SecondaryDisplayPowerState.UNAVAILABLE) {
                status = "No secondary display is available"
                return
            }
            if (secondaryDisplayPowerState == SecondaryDisplayPowerState.OFF) {
                status = "Secondary display is off"
                return
            }
            if (effectiveSecondaryBehavior == SecondaryBehavior.IDLE) {
                status = "Secondary workspace is idle"
                return
            }
            if (!secondarySurfacePresent) {
                status = "Secondary workspace is not present"
                return
            }
        }
        logicalFocus = surface
    }

    /** Selects from touch and reports whether the surface is eligible for an immediate action. */
    fun touchSelect(surface: LauncherSurface, index: Int): Boolean {
        if (!activateForTouch(surface)) return false
        select(surface, index)
        return true
    }

    fun touchPage(surface: LauncherSurface, page: PageId): Boolean {
        if (!activateForTouch(surface)) return false
        setPage(surface, page)
        return true
    }

    /** Returns whether this touch is allowed to act on the requested logical surface. */
    fun touchActivate(surface: LauncherSurface): Boolean {
        return activateForTouch(surface)
    }

    fun touchReactivateSecondary() {
        requestSecondaryActive()
        activate(LauncherSurface.SECONDARY)
    }

    fun toggleLogicalFocus() {
        if (logicalFocus == LauncherSurface.PRIMARY) {
            if (secondaryDisplayPowerState == SecondaryDisplayPowerState.UNAVAILABLE) status = "No secondary display is available"
            else if (secondaryDisplayPowerState == SecondaryDisplayPowerState.OFF) status = "Secondary display is off"
            else if (effectiveSecondaryBehavior == SecondaryBehavior.IDLE) status = "Secondary workspace is idle"
            else if (!secondarySurfacePresent) status = "Secondary workspace is not present"
            else logicalFocus = LauncherSurface.SECONDARY
        } else {
            logicalFocus = LauncherSurface.PRIMARY
        }
    }

    fun surfaceState(surface: LauncherSurface): SurfaceState =
        if (surface == LauncherSurface.PRIMARY) primarySurface else secondarySurface

    fun page(surface: LauncherSurface): PageId = surfaceState(surface).page

    fun selection(surface: LauncherSurface): Int {
        val surfaceState = surfaceState(surface)
        return when (surfaceState.page) {
            PageId.HOME -> surfaceState.homeSelection
            PageId.APPLICATIONS -> surfaceState.applicationSelection
            PageId.SETTINGS -> surfaceState.settingsSelection
        }
    }

    fun selectedApp(surface: LauncherSurface): LauncherApp? = apps.getOrNull(selection(surface))

    fun select(surface: LauncherSurface, index: Int) {
        val current = surfaceState(surface)
        val maximum = when (current.page) {
            PageId.HOME -> 1
            PageId.APPLICATIONS -> apps.lastIndex
            PageId.SETTINGS -> 2
        }
        if (maximum < 0) return
        val safe = index.coerceIn(0, maximum)
        updateSurface(surface, when (current.page) {
            PageId.HOME -> current.copy(homeSelection = safe)
            PageId.APPLICATIONS -> current.copy(applicationSelection = safe)
            PageId.SETTINGS -> current.copy(settingsSelection = safe)
        })
    }

    fun setPage(surface: LauncherSurface, page: PageId) {
        updateSurface(surface, surfaceState(surface).copy(page = page))
    }

    fun changePage(surface: LauncherSurface = logicalFocus, delta: Int) {
        val pages = PageId.entries
        val next = (pages.indexOf(page(surface)) + delta).coerceIn(pages.indices)
        setPage(surface, pages[next])
    }

    fun navigate(command: LauncherCommand, surface: LauncherSurface = logicalFocus) {
        if (command == LauncherCommand.PREVIOUS_PAGE || command == LauncherCommand.NEXT_PAGE) {
            changePage(surface, if (command == LauncherCommand.PREVIOUS_PAGE) -1 else 1)
            return
        }
        val delta = when (command) {
            LauncherCommand.UP -> -1
            LauncherCommand.DOWN -> 1
            LauncherCommand.LEFT -> if (page(surface) == PageId.APPLICATIONS) -8 else return
            LauncherCommand.RIGHT -> if (page(surface) == PageId.APPLICATIONS) 8 else return
            else -> return
        }
        select(surface, selection(surface) + delta)
    }

    /** Semantic Back follows logical focus; Android dispatcher Back follows its actual host. */
    fun handleBack(
        origin: BackOrigin,
        receiverSurface: LauncherSurface,
        hostRole: LauncherHostRole
    ): BackResult {
        if (origin == BackOrigin.ANDROID_SYSTEM) activate(receiverSurface)
        val targetSurface = when (origin) {
            BackOrigin.SEMANTIC_INPUT -> logicalFocus
            BackOrigin.ANDROID_SYSTEM -> receiverSurface
        }
        if (page(targetSurface) != PageId.HOME) {
            setPage(targetSurface, PageId.HOME)
            status = "${targetSurface.name.lowercase().replaceFirstChar { it.uppercase() }} returned Home"
            return BackResult(targetSurface, BackOutcome.NAVIGATED_TO_HOME, finishReceiver = false)
        }
        val mayExitReceiver = targetSurface == receiverSurface &&
            hostRole == LauncherHostRole.PRIMARY_APP_FALLBACK
        val outcome = if (mayExitReceiver) {
            status = "Leaving Somn app mode"
            BackOutcome.EXIT_HOST
        } else {
            status = "${targetSurface.name.lowercase().replaceFirstChar { it.uppercase() }} launcher root"
            BackOutcome.CONSUMED_AT_ROOT
        }
        return BackResult(targetSurface, outcome, finishReceiver = outcome == BackOutcome.EXIT_HOST)
    }

    private fun updateSurface(surface: LauncherSurface, value: SurfaceState) {
        if (surface == LauncherSurface.PRIMARY) primarySurface = value else secondarySurface = value
    }

    private fun activateForTouch(surface: LauncherSurface): Boolean {
        activate(surface)
        return logicalFocus == surface
    }

    private fun enforceSecondaryFocusInvariant() {
        if ((!secondarySurfacePresent || !secondaryInteractive) && logicalFocus == LauncherSurface.SECONDARY) {
            logicalFocus = LauncherSurface.PRIMARY
        }
    }

    private fun Int.coerceInApps(): Int = if (apps.isEmpty()) 0 else coerceIn(apps.indices)
}
