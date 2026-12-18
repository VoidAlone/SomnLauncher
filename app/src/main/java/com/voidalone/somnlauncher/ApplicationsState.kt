package com.voidalone.somnlauncher

/** Minimal catalog shape used by the pure Applications projection. */
interface ApplicationProjectionItem {
    val label: String
    val packageName: String
    val componentKey: String
}

enum class ApplicationsInteractionTarget { SEARCH, LIST }

/** Identity of a single controller request for the results viewport. */
sealed interface ApplicationsNavigationRequest {
    class CenterSelection internal constructor() : ApplicationsNavigationRequest
    class RevealGridSelection internal constructor(
        val verticalDirection: LauncherCommand?
    ) : ApplicationsNavigationRequest
    class ResetToTop internal constructor(
        val projection: ApplicationsProjectionIdentity
    ) : ApplicationsNavigationRequest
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
    val navigationRequest: ApplicationsNavigationRequest? = null,
    val searchEditingRequested: Boolean = false,
    val folderName: String? = null,
    val folderSearch: ApplicationsFolderSearch? = null
) {
    fun beginFolderSearch(): ApplicationsState =
        if (folderName == null || folderSearch != null) this
        else copy(folderSearch = ApplicationsFolderSearch(selectedComponentKey))

    fun leaveFolderSearch(): ApplicationsState {
        val search = folderSearch ?: return this
        return targetResults().copy(
            query = "",
            selectedComponentKey = search.returnSelection,
            folderSearch = null
        )
    }

    fun reconcile(catalog: List<ApplicationProjectionItem>): ApplicationsState {
        val projection = projectApplications(catalog, query)
        val selected = selectedComponentKey?.takeIf { key ->
            projection.any { it.componentKey == key }
        } ?: projection.firstOrNull()?.componentKey
        return copy(
            selectedComponentKey = selected,
            navigationRequest = navigationRequest.takeIf {
                selected == selectedComponentKey &&
                    (it !is ApplicationsNavigationRequest.ResetToTop ||
                        it.projection == ApplicationsProjectionIdentity.of(
                            projection.map(ApplicationProjectionItem::componentKey)
                        ))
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
            targetResults().copy(selectedComponentKey = componentKey)
        } else {
            this
        }

    fun targetSearch(): ApplicationsState =
        copy(
            interactionTarget = ApplicationsInteractionTarget.SEARCH,
            pendingImeRequestRevision = null,
            navigationRequest = null,
            searchEditingRequested = false
        )

    fun targetResults(): ApplicationsState =
        copy(
            interactionTarget = ApplicationsInteractionTarget.LIST,
            pendingImeRequestRevision = null,
            navigationRequest = null,
            searchEditingRequested = false
        )

    fun requestIme(): ApplicationsState {
        val revision = imeRequestRevision + 1
        return copy(
            interactionTarget = ApplicationsInteractionTarget.SEARCH,
            imeRequestRevision = revision,
            pendingImeRequestRevision = revision,
            navigationRequest = null,
            searchEditingRequested = true
        )
    }

    fun resetListToTop(catalog: List<ApplicationProjectionItem>): ApplicationsState {
        val projection = projectApplications(catalog, query)
        val first = projection.firstOrNull()?.componentKey
        return targetResults().copy(
            selectedComponentKey = first,
            navigationRequest = first?.let {
                ApplicationsNavigationRequest.ResetToTop(
                    ApplicationsProjectionIdentity.of(
                        projection.map(ApplicationProjectionItem::componentKey)
                    )
                )
            }
        )
    }

    fun consumeImeRequest(revision: Long): ApplicationsState =
        if (pendingImeRequestRevision == revision) copy(pendingImeRequestRevision = null) else this

    fun normalizeLanding(catalog: List<ApplicationProjectionItem>): ApplicationsState =
        targetResults().copy(query = "").reconcile(catalog)
}

data class ApplicationsFolderSearch(val returnSelection: String?)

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
