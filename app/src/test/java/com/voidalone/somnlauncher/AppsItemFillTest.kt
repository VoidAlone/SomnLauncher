package com.voidalone.somnlauncher

import androidx.compose.ui.graphics.Color
import org.junit.Assert.assertEquals
import org.junit.Test

class AppsItemFillTest {
    @Test
    fun cyclesAndDecodesPersistedChoices() {
        val default = AppsItemFill.THEME_DEFAULT
        assertEquals(AppsItemFill.SUBTLE, default.next())
        assertEquals(AppsItemFill.NONE, default.next().next())
        assertEquals(default, default.next().next().next())
        for (fill in AppsItemFill.entries) {
            assertEquals(fill, AppsItemFill.fromStableId(fill.stableId))
        }
        assertEquals(default, AppsItemFill.fromStableId(null))
        assertEquals(default, AppsItemFill.fromStableId("unknown"))
    }

    @Test
    fun appliesIdleFillWithoutChangingSelection() {
        val raised = Color(0xFF252E3D)
        val selection = Color(0xFF34506A)
        for (grid in listOf(true, false)) {
            assertEquals(
                if (grid) raised else Color.Transparent,
                AppsItemFill.THEME_DEFAULT.itemColor(raised, selection, grid, selected = false)
            )
            assertEquals(
                raised.copy(alpha = 0.24f),
                AppsItemFill.SUBTLE.itemColor(raised, selection, grid, selected = false)
            )
            assertEquals(
                Color.Transparent,
                AppsItemFill.NONE.itemColor(raised, selection, grid, selected = false)
            )
            for (fill in AppsItemFill.entries) {
                assertEquals(selection, fill.itemColor(raised, selection, grid, selected = true))
            }
        }
    }
}
