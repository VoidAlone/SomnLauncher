package com.voidalone.somnlauncher

/** Minimal catalog shape used by the pure Applications projection. */
interface ApplicationProjectionItem {
    val label: String
    val packageName: String
    val componentKey: String
}

enum class ApplicationsInteractionTarget { SEARCH, LIST }

/** Identity of a single controller move into or within the list. */
sealed interface ApplicationsNavigationRequest {
    class CenterSelection internal constructor() : ApplicationsNavigationRequest
    class LandViewport internal constructor(
        val landing: ApplicationsViewportLanding,
        val generation: ApplicationsViewportGeneration
    ) : ApplicationsNavigationRequest
}

/**
 * Per-surface Applications state. Catalog data remains shared and canonical; only query,
 * selection identity, interaction target, and one-shot UI requests live here.
 */
data class ApplicationsState(
    val query: String = "",
    val selectedComponentKey: String? = null,
    val interactionTarget: ApplicationsInteractionTarget = ApplicationsInteractionTarget.LIST,
    val imeRequestRevision: Long = 0,
    val pendingImeRequestRevision: Long? = null,
    val navigationRequest: ApplicationsNavigationRequest? = null
) {
    fun reconcile(catalog: List<ApplicationProjectionItem>): ApplicationsState {
        val projection = projectApplications(catalog, query)
        val selected = selectedComponentKey?.takeIf { key ->
            projection.any { it.componentKey == key }
        } ?: projection.firstOrNull()?.componentKey
        return copy(
            selectedComponentKey = selected,
            navigationRequest = navigationRequest.takeIf {
                selected == selectedComponentKey
            }
        )
    }

    fun withQuery(query: String, catalog: List<ApplicationProjectionItem>): ApplicationsState =
        copy(
            query = query,
            navigationRequest = navigationRequest.takeIf { query == this.query }
        ).reconcile(catalog)

    fun select(componentKey: String, catalog: List<ApplicationProjectionItem>): ApplicationsState =
        if (projectApplications(catalog, query).any { it.componentKey == componentKey }) {
            copy(
                selectedComponentKey = componentKey,
                interactionTarget = ApplicationsInteractionTarget.LIST,
                pendingImeRequestRevision = null,
                navigationRequest = null
            )
        } else {
            this
        }

    fun targetSearch(): ApplicationsState =
        copy(
            interactionTarget = ApplicationsInteractionTarget.SEARCH,
            pendingImeRequestRevision = null,
            navigationRequest = null
        )

    fun requestIme(): ApplicationsState {
        val revision = imeRequestRevision + 1
        return copy(
            interactionTarget = ApplicationsInteractionTarget.SEARCH,
            imeRequestRevision = revision,
            pendingImeRequestRevision = revision
        )
    }

    fun consumeImeRequest(revision: Long): ApplicationsState =
        if (pendingImeRequestRevision == revision) copy(pendingImeRequestRevision = null) else this

    fun normalizeLanding(catalog: List<ApplicationProjectionItem>): ApplicationsState =
        copy(
            query = "",
            interactionTarget = ApplicationsInteractionTarget.LIST,
            pendingImeRequestRevision = null,
            navigationRequest = null
        ).reconcile(catalog)
}

fun <T : ApplicationProjectionItem> projectApplications(
    catalog: List<T>,
    query: String
): List<T> {
    if (query.isEmpty()) return catalog
    return catalog.filter {
        it.label.contains(query, ignoreCase = true) ||
            it.packageName.contains(query, ignoreCase = true)
    }
}
