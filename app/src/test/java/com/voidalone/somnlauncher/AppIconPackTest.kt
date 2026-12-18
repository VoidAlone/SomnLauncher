package com.voidalone.somnlauncher

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Test

class AppIconPackTest {
    @Test
    fun normalizesShortComponentsWithoutGuessingAnActivityFromItsPackage() {
        assertEquals(
            "com.example/com.example.Main",
            iconPackComponentKey(" ComponentInfo{com.example/.Main} ")
        )
        assertEquals(
            "com.example/com.example.Alternate",
            iconPackComponentKey("com.example/com.example.Alternate")
        )
        assertNull(iconPackComponentKey("ComponentInfo{com.example}"))
        assertNull(iconPackComponentKey("ComponentInfo{com.example/.Main"))
        assertNull(iconPackComponentKey("com.example/.Main/Other"))
        assertNull(iconPackComponentKey("com.example/"))
        assertNull(iconPackComponentKey(null))
    }

    @Test
    fun cyclesAcrossInstalledPacksAndReturnsToSystemIcons() {
        val packs = listOf(AppIconPackInfo("crayon", "Crayon", 1), AppIconPackInfo("other", "Other", 2))
        assertEquals("crayon", nextAppIconPackPackage(null, packs))
        assertEquals("other", nextAppIconPackPackage("crayon", packs))
        assertNull(nextAppIconPackPackage("other", packs))
        assertEquals("crayon", nextAppIconPackPackage("removed", packs))
        assertNull(nextAppIconPackPackage(null, emptyList()))
    }

    @Test
    fun packSwitchAndRefreshCannotReuseAnOlderIconKey() {
        val system = applicationIconCacheKey(
            "com.example/com.example.Main", ApplicationIconPackageIdentity("com.example", 0),
            targetSizePx = 64, densityDpi = 320, packageEpoch = 0
        )
        val packed = system.copy(iconPackEpoch = 1)
        assertNotEquals(system, packed)
        assertNotEquals(packed, packed.copy(iconPackEpoch = 2))
    }
}
