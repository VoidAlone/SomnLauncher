package com.voidalone.somnlauncher

import android.content.ComponentName
import android.content.Intent
import android.os.Parcel
import android.os.UserHandle
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

data class LauncherApp(
    override val label: String,
    val component: ComponentName,
    val user: UserHandle,
    override val componentKey: String = component.flattenToString(),
    override val packageName: String = component.packageName
) : ApplicationProjectionItem

/** Public Parcelable data provides the exact user identifier without relying on hidden APIs. */
internal fun exactUserIdentifier(user: UserHandle): Int {
    val parcel = Parcel.obtain()
    return try {
        user.writeToParcel(parcel, 0)
        parcel.setDataPosition(0)
        parcel.readInt()
    } finally {
        parcel.recycle()
    }
}

enum class LauncherSurface { PRIMARY, SECONDARY }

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

enum class BackOutcome { LOCAL_UNWIND, CONSUMED_AT_ROOT, EXIT_HOST }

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

enum class SpaceId(val stableId: String, val title: String) {
    AMBIENT("ambient", "AMBIENT"),
    APPLICATIONS("applications", "APPLICATIONS"),
    SETTINGS("settings", "SETTINGS");

    companion object {
        fun fromStableId(stableId: String): SpaceId? = entries.firstOrNull { it.stableId == stableId }
    }
}

data class SpaceConfigurationInput(
    val orderedSpaceIds: List<String>,
    val anchorSpaceId: String?
)

data class SpaceConfiguration(
    val order: List<SpaceId>,
    val anchor: SpaceId
)

private val builtInSpaceOrder = listOf(SpaceId.AMBIENT, SpaceId.APPLICATIONS, SpaceId.SETTINGS)

val DEFAULT_PRIMARY_SPACE_CONFIGURATION = SpaceConfigurationInput(
    orderedSpaceIds = listOf(
        SpaceId.AMBIENT.stableId,
        SpaceId.APPLICATIONS.stableId,
        SpaceId.SETTINGS.stableId
    ),
    anchorSpaceId = SpaceId.AMBIENT.stableId
)

val DEFAULT_SECONDARY_SPACE_CONFIGURATION = SpaceConfigurationInput(
    orderedSpaceIds = listOf(
        SpaceId.APPLICATIONS.stableId,
        SpaceId.AMBIENT.stableId,
        SpaceId.SETTINGS.stableId
    ),
    anchorSpaceId = SpaceId.APPLICATIONS.stableId
)

/** Pure repair seam for future persisted-like stable IDs; this pass does not persist configuration. */
fun normalizeSpaceConfiguration(input: SpaceConfigurationInput): SpaceConfiguration {
    val order = input.orderedSpaceIds
        .mapNotNull(SpaceId::fromStableId)
        .distinct()
        .ifEmpty { builtInSpaceOrder }
    val requestedAnchor = input.anchorSpaceId?.let(SpaceId::fromStableId)
    return SpaceConfiguration(order, requestedAnchor?.takeIf(order::contains) ?: order.first())
}

enum class SomnSettingsAction {
    OPEN_APPLICATIONS,
    CHOOSE_BACKDROP,
    CLEAR_BACKDROP,
    FOCAL_LEFT,
    FOCAL_RIGHT,
    FOCAL_UP,
    FOCAL_DOWN,
    RESET_FOCAL,
    OPEN_DIAGNOSTICS
}

internal fun orderedSettingsActions(
    diagnosticsAvailable: Boolean,
    applicationsEnabled: Boolean = true
): List<SomnSettingsAction> =
    buildList {
        if (applicationsEnabled) add(SomnSettingsAction.OPEN_APPLICATIONS)
        add(SomnSettingsAction.CHOOSE_BACKDROP)
        add(SomnSettingsAction.CLEAR_BACKDROP)
        add(SomnSettingsAction.FOCAL_LEFT)
        add(SomnSettingsAction.FOCAL_RIGHT)
        add(SomnSettingsAction.FOCAL_UP)
        add(SomnSettingsAction.FOCAL_DOWN)
        add(SomnSettingsAction.RESET_FOCAL)
        if (diagnosticsAvailable) add(SomnSettingsAction.OPEN_DIAGNOSTICS)
    }

internal fun resolveSettingsAction(
    index: Int,
    diagnosticsAvailable: Boolean,
    applicationsEnabled: Boolean = true
): SomnSettingsAction? =
    orderedSettingsActions(diagnosticsAvailable, applicationsEnabled).getOrNull(index)

data class SurfaceState(
    val currentSpace: SpaceId,
    val applications: ApplicationsState = ApplicationsState(),
    val settingsSelection: Int = 0
)

enum class ApplicationsConfirmResult { LAUNCH_SELECTED, IME_REQUESTED, NOTHING_SELECTED }

enum class LauncherCommand {
    UP, DOWN, LEFT, RIGHT, CONFIRM, BACK,
    PREVIOUS_SPACE, NEXT_SPACE,
    TOGGLE_LOGICAL_FOCUS, CONTEXT_COMMANDS
}

class LauncherState(
    val diagnosticsAvailable: Boolean = false,
    primaryConfigurationInput: SpaceConfigurationInput = DEFAULT_PRIMARY_SPACE_CONFIGURATION,
    secondaryConfigurationInput: SpaceConfigurationInput = DEFAULT_SECONDARY_SPACE_CONFIGURATION
) {
    private val primaryConfiguration = normalizeSpaceConfiguration(primaryConfigurationInput)
    private val secondaryConfiguration = normalizeSpaceConfiguration(secondaryConfigurationInput)
    var apps by mutableStateOf<List<LauncherApp>>(emptyList())
        private set
    var loading by mutableStateOf(true)
        private set
    var error by mutableStateOf<String?>(null)
        private set
    var status by mutableStateOf("Discovering launchable applications…")
        private set
    var statusRevision by mutableStateOf(0)
        private set
    var statusExpiresAtNanos by mutableStateOf(nextStatusExpiryNanos())
        private set
    var logicalFocus by mutableStateOf(LauncherSurface.PRIMARY)
        private set
    var primarySurface by mutableStateOf(SurfaceState(primaryConfiguration.anchor))
        private set
    var secondarySurface by mutableStateOf(SurfaceState(secondaryConfiguration.anchor))
        private set
    var primaryDisplayId by mutableStateOf(0)
        private set
    var secondaryTopology by mutableStateOf(SecondaryTopologySummary())
        private set
    var secondaryTopologyRevision by mutableStateOf(0L)
        private set
    var backdropSettings by mutableStateOf(BackdropSettings())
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

    val secondaryInteractive: Boolean
        get() = secondaryDisplayUsable && secondarySurfacePresent

    val secondaryLaunchEligible: Boolean
        get() = secondaryInteractive
    val canRetryDiscovery: Boolean
        get() = apps.isEmpty() && error != null && !loading

    fun showApps(result: List<LauncherApp>) {
        apps = result
        loading = false
        error = null
        primarySurface = primarySurface.copy(
            applications = primarySurface.applications.reconcile(result)
        )
        secondarySurface = secondarySurface.copy(
            applications = secondarySurface.applications.reconcile(result)
        )
        publishStatus(
            if (result.isEmpty()) {
                "No launchable applications are visible to this user"
            } else {
                "${result.size} applications ready"
            }
        )
    }

    fun beginDiscovery() {
        loading = true
        error = null
        publishStatus(
            if (apps.isEmpty()) {
                "Discovering launchable applications…"
            } else {
                "Refreshing ${apps.size} launchable applications…"
            }
        )
    }

    fun showError(message: String) {
        loading = false
        if (apps.isEmpty()) {
            error = message
            publishStatus("Application discovery failed • press A or touch to retry")
        } else {
            error = null
            publishStatus("Application refresh failed • keeping ${apps.size} known applications")
        }
    }

    fun consumeSecondarySummary(summary: SecondaryTopologySummary) {
        if (secondaryTopology.candidateDisplayId != summary.candidateDisplayId ||
            secondaryTopology.candidatePowerState != summary.candidatePowerState
        ) {
            secondaryTopologyRevision += 1
        }
        secondaryTopology = summary
        if (!secondaryDisplayUsable && logicalFocus == LauncherSurface.SECONDARY) logicalFocus = LauncherSurface.PRIMARY
        enforceSecondaryFocusInvariant()
    }

    fun updatePrimaryDisplay(displayId: Int) {
        primaryDisplayId = displayId
    }

    fun updateStatus(message: String) {
        publishStatus(message)
    }

    fun updateBackdropSettings(settings: BackdropSettings) {
        backdropSettings = mapBackdropPreferences(settings.uri, settings.focalX, settings.focalY)
    }

    fun activate(surface: LauncherSurface): Boolean {
        if (surface == LauncherSurface.SECONDARY) {
            if (secondaryDisplayPowerState == SecondaryDisplayPowerState.UNAVAILABLE) {
                publishStatus("No secondary display is available")
                return false
            }
            if (secondaryDisplayPowerState == SecondaryDisplayPowerState.OFF) {
                publishStatus("Secondary display is off")
                return false
            }
            if (!secondarySurfacePresent) {
                publishStatus("Secondary workspace is not present")
                return false
            }
        }
        logicalFocus = surface
        return true
    }

    /** Stable-identity touch selection; catalog indexes are not stored as selection identity. */
    fun touchSelect(surface: LauncherSurface, componentKey: String): Boolean {
        if (!activateForTouch(surface)) return false
        val current = surfaceState(surface)
        if (current.currentSpace != SpaceId.APPLICATIONS) return false
        if (projectedApps(surface).none { it.componentKey == componentKey }) return false
        val next = current.applications.select(componentKey, apps)
        updateSurface(surface, current.copy(applications = next))
        return true
    }

    fun touchSelectSetting(surface: LauncherSurface, index: Int): Boolean {
        if (!activateForTouch(surface)) return false
        if (space(surface) != SpaceId.SETTINGS) return false
        select(surface, index)
        return true
    }

    fun touchSearch(surface: LauncherSurface): Boolean {
        if (!activateForTouch(surface)) return false
        val current = surfaceState(surface)
        if (current.currentSpace != SpaceId.APPLICATIONS) return false
        updateSurface(surface, current.copy(applications = current.applications.requestIme()))
        return true
    }

    fun touchSpace(surface: LauncherSurface, space: SpaceId): Boolean {
        if (!activateForTouch(surface)) return false
        return setSpace(surface, space)
    }

    /** Returns whether this touch is allowed to act on the requested logical surface. */
    fun touchActivate(surface: LauncherSurface): Boolean {
        return activateForTouch(surface)
    }

    fun toggleLogicalFocus() {
        if (logicalFocus == LauncherSurface.PRIMARY) {
            if (secondaryDisplayPowerState == SecondaryDisplayPowerState.UNAVAILABLE) {
                publishStatus("No secondary display is available")
            } else if (secondaryDisplayPowerState == SecondaryDisplayPowerState.OFF) {
                publishStatus("Secondary display is off")
            } else if (!secondarySurfacePresent) {
                publishStatus("Secondary workspace is not present")
            } else {
                logicalFocus = LauncherSurface.SECONDARY
            }
        } else {
            logicalFocus = LauncherSurface.PRIMARY
        }
    }

    fun surfaceState(surface: LauncherSurface): SurfaceState =
        if (surface == LauncherSurface.PRIMARY) primarySurface else secondarySurface

    fun spaceConfiguration(surface: LauncherSurface): SpaceConfiguration =
        if (surface == LauncherSurface.PRIMARY) primaryConfiguration else secondaryConfiguration

    fun space(surface: LauncherSurface): SpaceId = surfaceState(surface).currentSpace

    fun settingsActions(surface: LauncherSurface): List<SomnSettingsAction> =
        orderedSettingsActions(
            diagnosticsAvailable = diagnosticsAvailable,
            applicationsEnabled = SpaceId.APPLICATIONS in spaceConfiguration(surface).order
        )

    fun selection(surface: LauncherSurface): Int {
        val surfaceState = surfaceState(surface)
        return when (surfaceState.currentSpace) {
            SpaceId.AMBIENT -> 0
            SpaceId.APPLICATIONS -> projectedApps(surface).indexOfFirst {
                it.componentKey == surfaceState.applications.selectedComponentKey
            }.coerceAtLeast(0)
            SpaceId.SETTINGS -> surfaceState.settingsSelection
        }
    }

    fun selectedApp(surface: LauncherSurface): LauncherApp? =
        surfaceState(surface).applications.selectedComponentKey?.let { selected ->
            projectedApps(surface).firstOrNull { it.componentKey == selected }
        }

    fun applicationsState(surface: LauncherSurface): ApplicationsState =
        surfaceState(surface).applications

    fun projectedApps(surface: LauncherSurface): List<LauncherApp> =
        projectApplications(apps, applicationsState(surface).query)

    fun updateApplicationsQuery(surface: LauncherSurface, query: String) {
        val current = surfaceState(surface)
        updateSurface(
            surface,
            current.copy(applications = current.applications.withQuery(query, apps))
        )
    }

    fun consumeApplicationsImeRequest(surface: LauncherSurface, revision: Long) {
        val current = surfaceState(surface)
        updateSurface(
            surface,
            current.copy(applications = current.applications.consumeImeRequest(revision))
        )
    }

    fun confirmApplications(surface: LauncherSurface = logicalFocus): ApplicationsConfirmResult {
        val current = surfaceState(surface)
        if (current.currentSpace != SpaceId.APPLICATIONS) {
            return ApplicationsConfirmResult.NOTHING_SELECTED
        }
        if (current.applications.interactionTarget == ApplicationsInteractionTarget.SEARCH) {
            updateSurface(surface, current.copy(applications = current.applications.requestIme()))
            return ApplicationsConfirmResult.IME_REQUESTED
        }
        return if (selectedApp(surface) != null) {
            ApplicationsConfirmResult.LAUNCH_SELECTED
        } else {
            ApplicationsConfirmResult.NOTHING_SELECTED
        }
    }

    fun select(surface: LauncherSurface, index: Int) {
        val current = surfaceState(surface)
        if (current.currentSpace == SpaceId.AMBIENT) return
        val maximum = when (current.currentSpace) {
            SpaceId.AMBIENT -> return
            SpaceId.APPLICATIONS -> projectedApps(surface).lastIndex
            SpaceId.SETTINGS -> settingsActions(surface).lastIndex
        }
        if (maximum < 0) return
        val safe = index.coerceIn(0, maximum)
        updateSurface(surface, when (current.currentSpace) {
            SpaceId.AMBIENT -> current
            SpaceId.APPLICATIONS -> current.copy(
                applications = current.applications.select(
                    projectedApps(surface)[safe].componentKey,
                    apps
                )
            )
            SpaceId.SETTINGS -> current.copy(settingsSelection = safe)
        })
    }

    fun setSpace(surface: LauncherSurface, space: SpaceId): Boolean {
        if (space !in spaceConfiguration(surface).order) return false
        val current = surfaceState(surface)
        val applications = if (
            current.currentSpace == SpaceId.APPLICATIONS &&
            space != SpaceId.APPLICATIONS
        ) {
            current.applications.copy(pendingImeRequestRevision = null)
        } else {
            current.applications
        }
        updateSurface(
            surface,
            current.copy(currentSpace = space, applications = applications)
        )
        return true
    }

    fun changeSpace(surface: LauncherSurface = logicalFocus, delta: Int) {
        val order = spaceConfiguration(surface).order
        val next = (order.indexOf(space(surface)) + delta).coerceIn(order.indices)
        setSpace(surface, order[next])
    }

    fun handleHome(surface: LauncherSurface) {
        if (!activate(surface)) return
        val anchor = spaceConfiguration(surface).anchor
        val moved = space(surface) != anchor
        if (moved) {
            setSpace(surface, anchor)
        }
        normalizeSpaceLanding(surface, anchor)
        publishStatus(
            if (moved) "${surface.label()} returned to ${anchor.title}"
            else "${surface.label()} ${anchor.title} landing"
        )
    }

    fun navigate(
        command: LauncherCommand,
        surface: LauncherSurface = logicalFocus,
        applicationsViewport: ApplicationsViewportObservation? = null
    ) {
        if (command == LauncherCommand.PREVIOUS_SPACE || command == LauncherCommand.NEXT_SPACE) {
            changeSpace(surface, if (command == LauncherCommand.PREVIOUS_SPACE) -1 else 1)
            return
        }
        if (space(surface) == SpaceId.APPLICATIONS) {
            navigateApplications(command, surface, applicationsViewport)
            return
        }
        val delta = when (command) {
            LauncherCommand.UP -> -1
            LauncherCommand.DOWN -> 1
            LauncherCommand.LEFT, LauncherCommand.RIGHT -> return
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
        val mayExitReceiver = targetSurface == receiverSurface &&
            hostRole == LauncherHostRole.PRIMARY_APP_FALLBACK
        if (space(targetSurface) == SpaceId.APPLICATIONS && unwindApplications(targetSurface)) {
            publishStatus("${targetSurface.label()} APPLICATIONS")
            return BackResult(targetSurface, BackOutcome.LOCAL_UNWIND, finishReceiver = false)
        }
        val outcome = if (mayExitReceiver) {
            publishStatus("Leaving Somn app mode")
            BackOutcome.EXIT_HOST
        } else {
            publishStatus("${targetSurface.label()} ${space(targetSurface).title} root")
            BackOutcome.CONSUMED_AT_ROOT
        }
        return BackResult(targetSurface, outcome, finishReceiver = outcome == BackOutcome.EXIT_HOST)
    }

    private fun updateSurface(surface: LauncherSurface, value: SurfaceState) {
        if (surface == LauncherSurface.PRIMARY) primarySurface = value else secondarySurface = value
    }

    private fun activateForTouch(surface: LauncherSurface): Boolean {
        return activate(surface)
    }

    private fun enforceSecondaryFocusInvariant() {
        if (!secondaryInteractive && logicalFocus == LauncherSurface.SECONDARY) {
            logicalFocus = LauncherSurface.PRIMARY
        }
    }

    private fun publishStatus(message: String) {
        status = message
        statusRevision += 1
        statusExpiresAtNanos = nextStatusExpiryNanos()
    }

    private fun navigateApplications(
        command: LauncherCommand,
        surface: LauncherSurface,
        viewport: ApplicationsViewportObservation?
    ) {
        val current = surfaceState(surface)
        val applications = current.applications
        val projection = projectedApps(surface)
        val index = projection.indexOfFirst {
            it.componentKey == applications.selectedComponentKey
        }
        val next = when (command) {
            LauncherCommand.UP -> {
                if (applications.interactionTarget == ApplicationsInteractionTarget.SEARCH) return
                if (index <= 0) applications.targetSearch()
                else applications.select(projection[index - 1].componentKey, apps)
            }
            LauncherCommand.DOWN -> {
                if (applications.interactionTarget == ApplicationsInteractionTarget.SEARCH) {
                    applications.copy(
                        interactionTarget = ApplicationsInteractionTarget.LIST,
                        pendingImeRequestRevision = null
                    )
                } else if (index >= 0 && index < projection.lastIndex) {
                    applications.select(projection[index + 1].componentKey, apps)
                } else {
                    return
                }
            }
            LauncherCommand.LEFT, LauncherCommand.RIGHT -> {
                if (applications.interactionTarget != ApplicationsInteractionTarget.LIST ||
                    viewport == null
                ) return
                val identity = ApplicationsProjectionIdentity.of(
                    projection.map(LauncherApp::componentKey)
                )
                val landing = applicationsViewportLanding(
                    expectedProjection = identity,
                    observation = viewport,
                    selectedComponentKey = applications.selectedComponentKey,
                    direction = if (command == LauncherCommand.LEFT) {
                        ApplicationsViewportDirection.LEFT
                    } else {
                        ApplicationsViewportDirection.RIGHT
                    }
                ) ?: return
                applications.select(landing.selectedComponentKey, apps).copy(
                    navigationRequest = ApplicationsNavigationRequest.LandViewport(
                        landing, viewport.generation
                    )
                )
            }
            else -> return
        }
        val verticalMove = (command == LauncherCommand.UP || command == LauncherCommand.DOWN) &&
            next.interactionTarget == ApplicationsInteractionTarget.LIST &&
            next.selectedComponentKey != null
        updateSurface(surface, current.copy(
            applications = if (verticalMove) {
                next.copy(navigationRequest = ApplicationsNavigationRequest.CenterSelection())
            } else {
                next
            }
        ))
    }

    private fun unwindApplications(surface: LauncherSurface): Boolean {
        val current = surfaceState(surface)
        val applications = current.applications
        val next = when {
            applications.interactionTarget == ApplicationsInteractionTarget.SEARCH ->
                applications.copy(
                    interactionTarget = ApplicationsInteractionTarget.LIST,
                    pendingImeRequestRevision = null
                )
            applications.query.isNotEmpty() -> applications.withQuery("", apps)
            else -> return false
        }
        updateSurface(surface, current.copy(applications = next))
        return true
    }

    private fun normalizeSpaceLanding(surface: LauncherSurface, space: SpaceId) {
        if (space != SpaceId.APPLICATIONS) return
        val current = surfaceState(surface)
        updateSurface(
            surface,
            current.copy(applications = current.applications.normalizeLanding(apps))
        )
    }

    private fun LauncherSurface.label(): String =
        name.lowercase().replaceFirstChar { it.uppercase() }

}

internal const val TRANSIENT_STATUS_DURATION_MILLIS = 3_500L

internal fun nextStatusExpiryNanos(nowNanos: Long = System.nanoTime()): Long =
    nowNanos + TRANSIENT_STATUS_DURATION_MILLIS * 1_000_000L

internal fun remainingStatusMillis(expiresAtNanos: Long, nowNanos: Long = System.nanoTime()): Long =
    ((expiresAtNanos - nowNanos) / 1_000_000L).coerceAtLeast(0L)
