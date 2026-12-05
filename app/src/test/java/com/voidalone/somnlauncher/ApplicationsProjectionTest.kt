package com.voidalone.somnlauncher

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ApplicationsProjectionTest {
    @Test
    fun projectionMatchesLabelAndPackageIgnoringCaseAndPreservesCatalogOrder() {
        val catalog = listOf(
            item("maps", "City Maps", "com.example.maps"),
            item("music", "Music", "org.audio.player"),
            item("notes", "Field Notes", "com.example.notes")
        )

        assertEquals(listOf("maps"), projectApplications(catalog, "CITY").keys())
        assertEquals(listOf("music"), projectApplications(catalog, "AUDIO").keys())
        assertEquals(listOf("maps", "notes"), projectApplications(catalog, "example").keys())
        assertEquals(catalog, projectApplications(catalog, ""))
        assertEquals(listOf("maps", "notes"), projectApplications(catalog, " ").keys())
    }

    @Test
    fun projectionUsesUnicodeAwareCaseComparisonWithoutNormalizationRules() {
        val catalog = listOf(item("angstrom", "Ångström", "se.example.measure"))

        assertEquals(listOf("angstrom"), projectApplications(catalog, "ång").keys())
    }

    @Test
    fun queryRetainsVisibleIdentityOtherwiseFallsBackToFirstOrNull() {
        val catalog = listOf(
            item("alpha", "Alpha", "pkg.alpha"),
            item("beta", "Beta", "pkg.beta"),
            item("betamax", "Betamax", "pkg.betamax")
        )
        val selectedBeta = ApplicationsState(selectedComponentKey = "beta")

        assertEquals("beta", selectedBeta.withQuery("beta", catalog).selectedComponentKey)
        assertEquals("alpha", selectedBeta.withQuery("alpha", catalog).selectedComponentKey)
        assertNull(selectedBeta.withQuery("missing", catalog).selectedComponentKey)
    }

    @Test
    fun clearingQueryRetainsFilteredSelectionAndCatalogRefreshUsesIdentity() {
        val initial = listOf(
            item("alpha", "Alpha", "pkg.alpha"),
            item("beta", "Beta", "pkg.beta")
        )
        val filtered = ApplicationsState(selectedComponentKey = "beta")
            .withQuery("beta", initial)

        assertEquals("beta", filtered.withQuery("", initial).selectedComponentKey)
        assertEquals(
            "beta",
            filtered.reconcile(listOf(initial[1], initial[0])).selectedComponentKey
        )
        assertEquals(
            "betamax",
            filtered.reconcile(listOf(item("betamax", "Betamax", "pkg.betamax")))
                .selectedComponentKey
        )
        assertNull(filtered.reconcile(listOf(initial[0])).selectedComponentKey)
        assertNull(filtered.reconcile(emptyList()).selectedComponentKey)
    }

    @Test
    fun imeRequestIsRevisionedConsumableAndLandingClearsPendingState() {
        val catalog = listOf(item("alpha", "Alpha", "pkg.alpha"))
        val first = ApplicationsState().requestIme()
        val second = first.consumeImeRequest(first.imeRequestRevision).requestIme()

        assertEquals(2L, second.pendingImeRequestRevision)
        assertEquals(
            ApplicationsState(
                selectedComponentKey = "alpha",
                imeRequestRevision = 2
            ),
            second.copy(query = "a").normalizeLanding(catalog)
        )
    }
}

private data class ProjectionItem(
    override val componentKey: String,
    override val label: String,
    override val packageName: String
) : ApplicationProjectionItem

private fun item(key: String, label: String, packageName: String) =
    ProjectionItem(key, label, packageName)

private fun List<ProjectionItem>.keys() = map(ProjectionItem::componentKey)
