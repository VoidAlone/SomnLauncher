package com.example.somnlauncher

import android.content.ComponentName
import android.os.UserHandle
import android.view.KeyEvent
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

data class LauncherApp(
    val label: String,
    val component: ComponentName,
    val user: UserHandle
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
    private val secondaryActivityCounts = mutableMapOf<SecondaryActivityRole, Int>()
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
    var secondaryDisplayId by mutableStateOf<Int?>(null)
        private set
    var secondaryDisplayPowerState by mutableStateOf(SecondaryDisplayPowerState.UNAVAILABLE)
        private set
    val secondaryPolicy = SecondaryBehaviorPolicy.ACTIVE_IDLE
    var requestedSecondaryBehavior by mutableStateOf(SecondaryBehavior.ACTIVE)
        private set
    var secondaryActivityPresent by mutableStateOf(false)
        private set
    var secondaryActivityRole by mutableStateOf<SecondaryActivityRole?>(null)
        private set
    var fallbackPresentationPresent by mutableStateOf(false)
        private set

    val secondarySurfacePresent: Boolean
        get() = secondaryActivityPresent || fallbackPresentationPresent

    val secondaryDisplayUsable: Boolean
        get() = secondaryDisplayId != null && secondaryDisplayPowerState == SecondaryDisplayPowerState.ON

    val effectiveSecondaryBehavior: SecondaryBehavior
        get() = if (secondaryDisplayUsable) requestedSecondaryBehavior else SecondaryBehavior.IDLE

    val secondaryInteractive: Boolean
        get() = effectiveSecondaryBehavior == SecondaryBehavior.ACTIVE

    val secondaryLaunchEligible: Boolean
        get() = secondaryDisplayUsable && effectiveSecondaryBehavior == SecondaryBehavior.ACTIVE

    fun showApps(result: List<LauncherApp>) {
        apps = result
        loading = false
        error = null
        primarySurface = primarySurface.copy(applicationSelection = primarySurface.applicationSelection.coerceInApps())
        secondarySurface = secondarySurface.copy(applicationSelection = secondarySurface.applicationSelection.coerceInApps())
        status = if (result.isEmpty()) "No launchable applications are visible to this user" else "${result.size} applications ready"
    }

    fun showError(message: String) {
        loading = false
        error = message
        status = "Application discovery failed"
    }

    fun updateDisplays(
        secondaryId: Int?,
        powerState: SecondaryDisplayPowerState =
            if (secondaryId == null) SecondaryDisplayPowerState.UNAVAILABLE else SecondaryDisplayPowerState.ON
    ) {
        secondaryDisplayId = secondaryId
        secondaryDisplayPowerState = if (secondaryId == null) SecondaryDisplayPowerState.UNAVAILABLE else powerState
        if (!secondaryDisplayUsable && logicalFocus == LauncherSurface.SECONDARY) logicalFocus = LauncherSurface.PRIMARY
    }

    fun updatePrimaryDisplay(displayId: Int) {
        primaryDisplayId = displayId
    }

    fun updateSecondaryActivity(present: Boolean, role: SecondaryActivityRole? = null) {
        secondaryActivityCounts.clear()
        if (present && role != null) secondaryActivityCounts[role] = 1
        secondaryActivityPresent = present
        secondaryActivityRole = if (present) role ?: secondaryActivityRole else null
        enforceSecondaryFocusInvariant()
    }

    fun registerSecondaryActivity(role: SecondaryActivityRole) {
        secondaryActivityCounts[role] = (secondaryActivityCounts[role] ?: 0) + 1
        secondaryActivityPresent = true
        secondaryActivityRole = preferredSecondaryActivityRole()
        enforceSecondaryFocusInvariant()
    }

    fun hasSecondaryActivity(role: SecondaryActivityRole): Boolean =
        (secondaryActivityCounts[role] ?: 0) > 0

    fun unregisterSecondaryActivity(role: SecondaryActivityRole) {
        val remaining = (secondaryActivityCounts[role] ?: 0) - 1
        if (remaining > 0) secondaryActivityCounts[role] = remaining else secondaryActivityCounts.remove(role)
        secondaryActivityPresent = secondaryActivityCounts.isNotEmpty()
        secondaryActivityRole = preferredSecondaryActivityRole()
        enforceSecondaryFocusInvariant()
    }

    fun updateFallbackPresentationPresent(present: Boolean) {
        fallbackPresentationPresent = present
        enforceSecondaryFocusInvariant()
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

    private fun enforceSecondaryFocusInvariant() {
        if ((!secondarySurfacePresent || !secondaryInteractive) && logicalFocus == LauncherSurface.SECONDARY) {
            logicalFocus = LauncherSurface.PRIMARY
        }
    }

    private fun preferredSecondaryActivityRole(): SecondaryActivityRole? = when {
        secondaryActivityCounts.containsKey(SecondaryActivityRole.NATIVE_SECONDARY_HOME) -> SecondaryActivityRole.NATIVE_SECONDARY_HOME
        secondaryActivityCounts.containsKey(SecondaryActivityRole.EXPLICIT_WORKSPACE) -> SecondaryActivityRole.EXPLICIT_WORKSPACE
        else -> null
    }

    private fun Int.coerceInApps(): Int = if (apps.isEmpty()) 0 else coerceIn(apps.indices)
}

/** Converts raw controller/keyboard keys to commands and suppresses Thor's A/center and B/back pairs. */
class SemanticInputMapper {
    private var lastCommand: LauncherCommand? = null
    private var lastKeyCode = KeyEvent.KEYCODE_UNKNOWN
    private var lastEventTime = Long.MIN_VALUE

    fun isSemanticKey(keyCode: Int): Boolean = rawCommand(keyCode) != null

    fun map(event: KeyEvent): LauncherCommand? {
        if (event.action != KeyEvent.ACTION_DOWN) return null
        val command = rawCommand(event.keyCode) ?: return null
        val repeatable = command in setOf(
            LauncherCommand.UP, LauncherCommand.DOWN, LauncherCommand.LEFT, LauncherCommand.RIGHT
        )
        if (!repeatable && event.repeatCount > 0) return null

        val isDuplicatePair = command in setOf(LauncherCommand.CONFIRM, LauncherCommand.BACK) &&
            command == lastCommand && event.keyCode != lastKeyCode && event.eventTime - lastEventTime in 0..180
        if (isDuplicatePair) return null

        lastCommand = command
        lastKeyCode = event.keyCode
        lastEventTime = event.eventTime
        return command
    }

    private fun rawCommand(keyCode: Int): LauncherCommand? = when (keyCode) {
        KeyEvent.KEYCODE_DPAD_UP, KeyEvent.KEYCODE_W -> LauncherCommand.UP
        KeyEvent.KEYCODE_DPAD_DOWN, KeyEvent.KEYCODE_S -> LauncherCommand.DOWN
        KeyEvent.KEYCODE_DPAD_LEFT, KeyEvent.KEYCODE_A -> LauncherCommand.LEFT
        KeyEvent.KEYCODE_DPAD_RIGHT, KeyEvent.KEYCODE_D -> LauncherCommand.RIGHT
        KeyEvent.KEYCODE_BUTTON_L1, KeyEvent.KEYCODE_LEFT_BRACKET -> LauncherCommand.PREVIOUS_PAGE
        KeyEvent.KEYCODE_BUTTON_R1, KeyEvent.KEYCODE_RIGHT_BRACKET -> LauncherCommand.NEXT_PAGE
        KeyEvent.KEYCODE_BUTTON_A, KeyEvent.KEYCODE_DPAD_CENTER,
        KeyEvent.KEYCODE_ENTER, KeyEvent.KEYCODE_SPACE -> LauncherCommand.CONFIRM
        KeyEvent.KEYCODE_BUTTON_B, KeyEvent.KEYCODE_BACK, KeyEvent.KEYCODE_ESCAPE -> LauncherCommand.BACK
        KeyEvent.KEYCODE_BUTTON_Y, KeyEvent.KEYCODE_F -> LauncherCommand.TOGGLE_LOGICAL_FOCUS
        KeyEvent.KEYCODE_BUTTON_X, KeyEvent.KEYCODE_P -> LauncherCommand.TOGGLE_SECONDARY
        KeyEvent.KEYCODE_BUTTON_SELECT -> LauncherCommand.CONTEXT_COMMANDS
        KeyEvent.KEYCODE_BUTTON_START, KeyEvent.KEYCODE_T -> LauncherCommand.OPEN_DIAGNOSTICS
        else -> null
    }
}
