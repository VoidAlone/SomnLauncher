package com.voidalone.somnlauncher

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Test

class AppFolderEditsTest {
    private val original = AppFolder("Tools", setOf("installed", "missing"))
    private val other = AppFolder("Games", setOf("installed"))

    @Test
    fun renameTrimsAllowsCaseOnlyAndTreatsUnchangedAsNoOp() {
        val folders = mutableListOf(other, original, AppFolder("Empty", emptySet()))
        assertNull(AppFolderRename("Tools", " Tools ").applyTo(folders))
        assertSame(original, folders[1])
        assertNull(AppFolderRename("Tools", "  TOOLS  ").applyTo(folders))
        assertEquals(listOf(other, original.copy(name = "TOOLS"), AppFolder("Empty", emptySet())), folders)
        assertSame(original.memberKeys, folders[1].memberKeys)
    }

    @Test
    fun invalidOrStaleEditsDoNotChangeFolders() {
        val folders = mutableListOf(original, other)
        assertEquals("That folder already exists", AppFolderRename("Tools", " games ").applyTo(folders))
        assertEquals("All Apps is reserved", AppFolderRename("Tools", " all apps ").applyTo(folders))
        assertEquals("Enter a folder name", AppFolderRename("Tools", "  ").applyTo(folders))
        assertEquals("Use up to 40 characters on one line", AppFolderRename("Tools", "A\nB").applyTo(folders))
        assertEquals("Use up to 40 characters on one line", AppFolderRename("Tools", "A".repeat(41)).applyTo(folders))
        assertEquals(FOLDER_UNAVAILABLE, AppFolderRename("tools", "Utilities").applyTo(folders))
        assertEquals(FOLDER_UNAVAILABLE, deleteAppFolder(folders, "tools"))
        assertEquals(listOf(original, other), folders)
    }
}
