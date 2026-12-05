package com.voidalone.somnlauncher

/** Minimal catalog shape used by the pure Applications projection. */
interface ApplicationProjectionItem {
    val label: String
    val packageName: String
    val componentKey: String
}

enum class ApplicationsInteractionTarget { SEARCH, LIST }

/**
 * Per-surface Applications state. Catalog data remains shared and canonical; only query,
 * selection identity, interaction target, and the one-shot IME request live here.
 */
data class ApplicationsState(
    val query: String = "",
    val selectedComponentKey: String? = null,
    val interactionTarget: ApplicationsInteractionTarget = ApplicationsInteractionTarget.LIST,
    val imeRequestRevision: Long = 0,
    val pendingImeRequestRevision: Long? = null
) {
    fun reconcile(catalog: List<ApplicationProjectionItem>): ApplicationsState {
        val projection = projectApplications(catalog, query)
        val selected = selectedComponentKey?.takeIf { key ->
            projection.any { it.componentKey == key }
        } ?: projection.firstOrNull()?.componentKey
        return copy(selectedComponentKey = selected)
    }

    fun withQuery(query: String, catalog: List<ApplicationProjectionItem>): ApplicationsState =
        copy(query = query).reconcile(catalog)

    fun select(componentKey: String, catalog: List<ApplicationProjectionItem>): ApplicationsState =
        if (projectApplications(catalog, query).any { it.componentKey == componentKey }) {
            copy(
                selectedComponentKey = componentKey,
                interactionTarget = ApplicationsInteractionTarget.LIST,
                pendingImeRequestRevision = null
            )
        } else {
            this
        }

    fun targetSearch(): ApplicationsState =
        copy(
            interactionTarget = ApplicationsInteractionTarget.SEARCH,
            pendingImeRequestRevision = null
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
            pendingImeRequestRevision = null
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
