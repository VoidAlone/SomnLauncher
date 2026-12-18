package com.voidalone.somnlauncher

import android.content.ComponentName
import android.os.UserHandle
import sun.misc.Unsafe
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

class LauncherStateTest {
    @Test
    fun appsDrawerLayoutCyclesThroughBothPersistedRailOptions() {
        assertEquals(AppsDrawerLayout.RAIL_LIST, AppsDrawerLayout.CURRENT.next())
        assertEquals(AppsDrawerLayout.RAIL_GRID, AppsDrawerLayout.RAIL_LIST.next())
        assertEquals(AppsDrawerLayout.CURRENT, AppsDrawerLayout.RAIL_GRID.next())
        assertEquals(AppsDrawerLayout.RAIL_GRID, AppsDrawerLayout.fromStableId("rail_grid"))
        assertEquals(AppsDrawerLayout.CURRENT, AppsDrawerLayout.fromStableId("unknown"))
    }

    @Test
    fun folderPickerPositionCyclesAndResolvesIndependentlyOfDrawerLayout() {
        val auto = AppsFolderPickerPosition.AUTO
        val side = AppsFolderPickerPosition.SIDE_RAIL
        val bottom = AppsFolderPickerPosition.BOTTOM_STRIP
        assertEquals(side, auto.next())
        assertEquals(bottom, side.next())
        assertEquals(auto, bottom.next())
        assertEquals(auto, AppsFolderPickerPosition.fromStableId(null))
        assertEquals(auto, AppsFolderPickerPosition.fromStableId("unknown"))
        assertEquals(side, AppsFolderPickerPosition.fromStableId("side_rail"))
        assertEquals(bottom, AppsFolderPickerPosition.fromStableId("bottom_strip"))

        val header = AppsFolderPickerPlacement.HEADER_BUTTON
        val rail = AppsFolderPickerPlacement.SIDE_RAIL
        val strip = AppsFolderPickerPlacement.BOTTOM_STRIP
        for (layout in AppsDrawerLayout.entries) {
            assertEquals(header, auto.resolve(layout, fitsRail = false))
            assertEquals(
                if (layout == AppsDrawerLayout.CURRENT) header else rail,
                auto.resolve(layout, fitsRail = true)
            )
            assertEquals(header, side.resolve(layout, fitsRail = false))
            assertEquals(rail, side.resolve(layout, fitsRail = true))
            assertEquals(strip, bottom.resolve(layout, fitsRail = false))
            assertEquals(strip, bottom.resolve(layout, fitsRail = true))
        }
    }

    @Test
    fun appsDrawerPreferencesArePerSurfaceAndKeepFolderSearchAcrossSettingsDetour() {
        val state = activeSecondaryState()
        val bottom = LauncherSurface.SECONDARY
        val alpha = testApp("Alpha")
        val beta = testApp("Beta")
        state.showApps(listOf(alpha, beta))
        state.setSpace(bottom, SpaceId.APPLICATIONS)
        state.updateAppFolders(listOf(AppFolder("Tools", setOf(beta.componentKey))))
        state.touchChooseAppCollection(bottom, "Tools")
        state.touchSearch(bottom)
        state.updateApplicationsQuery(bottom, "alpha")
        state.touchSelect(bottom, alpha.componentKey)
        val before = state.applicationsState(bottom)
        val topMeasurement = state.applicationsViewportMeasurementIdentity(LauncherSurface.PRIMARY)
        val bottomMeasurement = state.applicationsViewportMeasurementIdentity(bottom)

        state.changeSpace(bottom, 1) // Ambient sits between Apps and Settings on secondary.
        state.changeSpace(bottom, 1)
        assertEquals(SpaceId.SETTINGS, state.space(bottom))
        state.updateAppsDrawerLayouts(
            AppsDrawerLayouts(secondary = AppsDrawerLayout.fromStableId("rail_list"))
        )
        state.updateAppsSelectionPanels(
            AppsSelectionPanels(secondary = AppsSelectionPanel.fromStableId("hidden"))
        )
        state.updateAppsFolderPickerPositions(
            AppsFolderPickerPositions(secondary = AppsFolderPickerPosition.fromStableId("bottom_strip"))
        )
        state.setSpace(bottom, SpaceId.APPLICATIONS)

        assertEquals(AppsDrawerLayout.CURRENT, state.appsDrawerLayouts[LauncherSurface.PRIMARY])
        assertEquals(AppsDrawerLayout.RAIL_LIST, state.appsDrawerLayouts[bottom])
        assertEquals(AppsSelectionPanel.AUTO, state.appsSelectionPanels[LauncherSurface.PRIMARY])
        assertEquals(AppsSelectionPanel.HIDDEN, state.appsSelectionPanels[bottom])
        assertEquals(AppsFolderPickerPosition.AUTO, state.appsFolderPickerPositions[LauncherSurface.PRIMARY])
        assertEquals(AppsFolderPickerPosition.BOTTOM_STRIP, state.appsFolderPickerPositions[bottom])
        assertEquals(topMeasurement, state.applicationsViewportMeasurementIdentity(LauncherSurface.PRIMARY))
        assertEquals(
            bottomMeasurement.copy(folderPickerPosition = AppsFolderPickerPosition.BOTTOM_STRIP),
            state.applicationsViewportMeasurementIdentity(bottom)
        )
        assertEquals(before, state.applicationsState(bottom))
        state.handleBack(BackOrigin.SEMANTIC_INPUT, bottom, LauncherHostRole.EXPLICIT_SECONDARY_WORKSPACE)
        assertEquals(listOf(beta), state.projectedApps(bottom))
    }

    @Test
    fun appItemFillChangesOnlyTheRequestedSurfacesAppearance() {
        val state = activeSecondaryState()
        val top = LauncherSurface.PRIMARY
        val bottom = LauncherSurface.SECONDARY
        val drawerBefore = state.applicationsState(bottom)
        val topMeasurement = state.applicationsViewportMeasurementIdentity(top)
        val bottomMeasurement = state.applicationsViewportMeasurementIdentity(bottom)

        state.updateAppsItemFills(AppsItemFills(secondary = AppsItemFill.NONE))

        assertEquals(AppsItemFill.THEME_DEFAULT, state.appsItemFills[top])
        assertEquals(AppsItemFill.NONE, state.appsItemFills[bottom])
        assertEquals(drawerBefore, state.applicationsState(bottom))
        assertEquals(topMeasurement, state.applicationsViewportMeasurementIdentity(top))
        assertEquals(bottomMeasurement, state.applicationsViewportMeasurementIdentity(bottom))
    }

    @Test
    fun appsSelectionPanelDefaultsToAutoAndNeverShowsInspectorWhenNarrow() {
        val auto = AppsSelectionPanel.fromStableId(null)
        val compact = AppsSelectionPanel.fromStableId("compact_bar")
        val hidden = AppsSelectionPanel.fromStableId("hidden")
        assertEquals(AppsSelectionPanel.AUTO, auto)
        assertEquals(auto, AppsSelectionPanel.fromStableId("unknown"))
        assertEquals(auto, AppsSelectionPanel.fromStableId("auto"))
        assertEquals(AppsSelectionPanel.COMPACT_BAR, compact)
        assertEquals(compact, auto.next())
        assertEquals(AppsSelectionPanel.HIDDEN, hidden)
        assertEquals(hidden, compact.next())
        assertEquals(auto, hidden.next())
        assertTrue(auto.showsInspector(isWide = true))
        assertFalse(auto.showsInspector(isWide = false))
        assertFalse(compact.showsInspector(isWide = true))
        assertFalse(compact.showsInspector(isWide = false))
        assertFalse(hidden.showsInspector(isWide = true))
        assertFalse(hidden.showsInspector(isWide = false))
    }

    @Test
    fun folderChoicesAreLocalAndCatalogChangesKeepEmptyFoldersBrowsable() {
        val state = activeSecondaryState()
        val top = LauncherSurface.PRIMARY
        val bottom = LauncherSurface.SECONDARY
        val alpha = testApp("Alpha")
        val beta = testApp("Beta")
        state.setSpace(top, SpaceId.APPLICATIONS)
        state.showApps(listOf(alpha, beta))
        val folder = AppFolder("Tools", setOf(beta.componentKey, "missing"))
        state.updateAppFolders(listOf(folder))
        state.chooseAppCollection(top, folder.name)

        assertEquals(listOf(beta), state.projectedApps(top))
        assertEquals(listOf(alpha, beta), state.projectedApps(bottom))
        assertSame(beta, state.selectedApp(top))
        assertEquals(ApplicationsConfirmResult.LAUNCH_SELECTED, state.confirmApplications(top))
        state.toggleAppContextMenu(top)
        assertTrue(state.appContextActionEnabled(AppContextAction.REMOVE_FROM_FOLDER))
        state.dismissAppContextMenu(top)

        state.showApps(listOf(alpha))
        assertNull(state.selectedApp(top))
        state.browseAppFolders()
        assertEquals(
            listOf(AppFolderChoice.AllApps, AppFolderChoice.Folder("Tools"), AppFolderChoice.Manage),
            state.appFolderPicker?.choices(state.appFolders)
        )
        state.chooseAppCollection(top, null)
        assertEquals(listOf(alpha), state.projectedApps(top))

        state.showApps(listOf(alpha, beta))
        state.chooseAppCollection(bottom, folder.name)
        assertSame(beta, state.selectedApp(bottom))
        state.updateAppFolders(listOf(folder.copy(memberKeys = emptySet())))
        assertNull(state.selectedApp(bottom))
        assertEquals(listOf(alpha, beta), state.projectedApps(top))
    }

    @Test
    fun renameFollowsTheViewedAndSearchReturnFolderWithoutResettingEitherDisplay() {
        val state = activeSecondaryState()
        val top = LauncherSurface.PRIMARY
        val bottom = LauncherSurface.SECONDARY
        val alpha = testApp("Alpha")
        val beta = testApp("Beta")
        val gamma = testApp("Gamma")
        state.setSpace(top, SpaceId.APPLICATIONS)
        state.setSpace(bottom, SpaceId.APPLICATIONS)
        state.showApps(listOf(alpha, beta, gamma))
        val folders = mutableListOf(AppFolder("Tools", setOf(beta.componentKey, gamma.componentKey)))
        state.updateAppFolders(folders.toList())
        for (surface in listOf(top, bottom)) {
            state.chooseAppCollection(surface, "Tools")
            state.select(surface, 1)
        }
        state.touchSearch(bottom)
        state.updateApplicationsQuery(bottom, "alpha")
        val previousTop = state.applicationsState(top)
        val previousBottom = state.applicationsState(bottom)
        val rename = AppFolderRename("Tools", "Utilities")
        assertNull(rename.applyTo(folders))
        state.updateAppFolders(folders.toList(), rename)
        state.updateAppFolders(folders.toList()) // Observer can echo the committed list.

        assertEquals(previousTop.copy(folderName = "Utilities"), state.applicationsState(top))
        assertEquals(previousBottom.copy(folderName = "Utilities"), state.applicationsState(bottom))
        assertSame(gamma, state.selectedApp(top))
        assertSame(alpha, state.selectedApp(bottom))
        assertFalse(state.toggleApplicationsSearch())
        assertSame(gamma, state.selectedApp(bottom))
        assertEquals("Utilities", state.viewedFolder(bottom)?.name)
    }

    @Test
    fun deleteFallsBackOnlyOnAffectedDisplaysAndKeepsAnOngoingGlobalQuery() {
        val state = activeSecondaryState()
        val top = LauncherSurface.PRIMARY
        val bottom = LauncherSurface.SECONDARY
        val alpha = testApp("Alpha")
        val beta = testApp("Beta")
        state.setSpace(top, SpaceId.APPLICATIONS)
        state.setSpace(bottom, SpaceId.APPLICATIONS)
        state.showApps(listOf(alpha, beta))
        val shared = AppFolder("Shared", setOf(beta.componentKey))
        val folders = mutableListOf(AppFolder("Tools", setOf(beta.componentKey)), shared)
        state.updateAppFolders(folders.toList())
        state.chooseAppCollection(top, "Tools")
        state.chooseAppCollection(bottom, "Shared")
        state.touchSearch(bottom)
        state.updateApplicationsQuery(bottom, "beta")
        val unrelated = state.applicationsState(bottom)

        assertNull(deleteAppFolder(folders, "Tools"))
        state.updateAppFolders(folders.toList())
        assertNull(state.viewedFolder(top))
        assertEquals(listOf(alpha, beta), state.projectedApps(top))
        assertSame(beta, state.selectedApp(top))
        assertEquals(listOf(shared), state.appFolders)
        assertEquals(unrelated, state.applicationsState(bottom))

        assertNull(deleteAppFolder(folders, "Shared"))
        state.updateAppFolders(folders.toList())
        assertEquals(unrelated.copy(folderName = null, folderSearch = null), state.applicationsState(bottom))
        assertEquals(listOf(beta), state.projectedApps(bottom))
        assertEquals(listOf(alpha, beta), state.apps)
    }

    @Test
    fun deleteConfirmationDefaultsToCancelAndStaleTargetReturnsToManageList() {
        val state = LauncherState()
        val surface = LauncherSurface.PRIMARY
        state.setSpace(surface, SpaceId.APPLICATIONS)
        val folder = AppFolder("Tools", emptySet())
        state.updateAppFolders(listOf(folder))
        state.browseAppFolders()
        val picker = checkNotNull(state.appFolderPicker)
        val confirmation = picker.goTo(AppFolderPage.DELETE, folder.name)
        state.updateAppFolderPicker(confirmation)
        assertEquals(AppFolderChoice.Cancel, confirmation.choices(state.appFolders)[confirmation.highlighted])

        state.handleBack(BackOrigin.SEMANTIC_INPUT, surface, LauncherHostRole.PRIMARY_HOME)
        assertEquals(AppFolderPage.ACTIONS, state.appFolderPicker?.page)
        assertEquals(listOf(folder), state.appFolders)
        state.updateAppFolderPicker(confirmation)
        state.updateAppFolders(emptyList())
        assertEquals(AppFolderPage.MANAGE, state.appFolderPicker?.page)
        assertEquals(FOLDER_UNAVAILABLE, state.appFolderPicker?.error)
        assertTrue(confirmation.pageToken !== state.appFolderPicker?.pageToken)
    }

    @Test
    fun directFolderActionsPreserveCollectionAndQueryAndBackReturnsToApps() {
        val state = LauncherState()
        val surface = LauncherSurface.PRIMARY
        val app = testApp("Alpha")
        state.showApps(listOf(app))
        state.setSpace(surface, SpaceId.APPLICATIONS)
        state.updateAppFolders(listOf(AppFolder("Tools", setOf(app.componentKey)), AppFolder("Games", emptySet())))
        state.touchChooseAppCollection(surface, "Tools")
        state.touchSearch(surface)
        state.updateApplicationsQuery(surface, "alpha")
        val appsBefore = state.applicationsState(surface)

        state.touchOpenAppFolderActions(surface, "Games")
        val actions = checkNotNull(state.appFolderPicker)
        assertEquals(AppFolderPage.ACTIONS, actions.page)
        assertEquals("Games", actions.folderName)
        assertEquals(appsBefore, state.applicationsState(surface))

        state.touchOpenAppFolderActions(surface, "Tools")
        state.touchChooseAppCollection(surface, "Games")
        assertSame(actions, state.appFolderPicker)
        assertEquals(appsBefore, state.applicationsState(surface))

        state.updateAppFolderPicker(actions.goTo(AppFolderPage.RENAME, "Games", draft = "Games"))
        state.handleBack(BackOrigin.SEMANTIC_INPUT, surface, LauncherHostRole.PRIMARY_HOME)
        assertEquals(AppFolderPage.ACTIONS, state.appFolderPicker?.page)
        assertEquals("Games", state.appFolderPicker?.folderName)
        state.handleBack(BackOrigin.SEMANTIC_INPUT, surface, LauncherHostRole.PRIMARY_HOME)
        assertNull(state.appFolderPicker)
        assertEquals(appsBefore, state.applicationsState(surface))

        state.browseAppFolders(surface)
        assertEquals(AppFolderPage.PICK, state.appFolderPicker?.page)
        assertEquals(AppFolderChoice.Manage, state.appFolderPicker?.choices(state.appFolders)?.last())
    }

    @Test
    fun directFolderActionsRejectNonFoldersAndDismissWhenTargetDisappears() {
        val state = LauncherState()
        val surface = LauncherSurface.PRIMARY
        val folder = AppFolder("Games", emptySet())
        state.setSpace(surface, SpaceId.APPLICATIONS)
        state.updateAppFolders(listOf(folder))

        state.touchOpenAppFolderActions(surface, "All Apps")
        state.touchOpenAppFolderActions(surface, "games")
        assertNull(state.appFolderPicker)
        state.touchOpenAppFolderActions(surface, folder.name)
        val actions = checkNotNull(state.appFolderPicker)
        state.updateAppFolderPicker(actions.goTo(AppFolderPage.DELETE, folder.name))
        state.updateAppFolders(emptyList())
        assertNull(state.appFolderPicker)
        state.touchOpenAppFolderActions(surface, folder.name)
        assertNull(state.appFolderPicker)
    }

    @Test
    fun collectionCycleWrapsInUiOrderOnlyOnTheFocusedAppsSurface() {
        val state = activeSecondaryState()
        val top = LauncherSurface.PRIMARY
        val bottom = LauncherSurface.SECONDARY
        val alpha = testApp("Alpha")
        val beta = testApp("Beta")
        state.showApps(listOf(alpha, beta))
        state.setSpace(top, SpaceId.APPLICATIONS)
        state.setSpace(bottom, SpaceId.APPLICATIONS)
        state.updateAppFolders(listOf(
            AppFolder("Utilities", setOf(beta.componentKey)),
            AppFolder("Empty", emptySet())
        ))
        state.updateApplicationsQuery(top, "alpha")
        state.updateApplicationsQuery(bottom, "alpha")
        val topBefore = state.applicationsState(top)
        state.toggleLogicalFocus()

        state.cycleAppCollection(1)
        assertEquals("Utilities", state.applicationsState(bottom).folderName)
        assertEquals("", state.applicationsState(bottom).query)
        assertSame(beta, state.selectedApp(bottom))
        state.cycleAppCollection(1)
        assertEquals("Empty", state.applicationsState(bottom).folderName)
        assertNull(state.selectedApp(bottom))
        state.cycleAppCollection(1)
        assertNull(state.applicationsState(bottom).folderName)
        state.cycleAppCollection(-1)
        assertEquals("Empty", state.applicationsState(bottom).folderName)
        assertTrue(state.toggleApplicationsSearch())
        state.updateApplicationsQuery(bottom, "alpha")
        state.navigate(LauncherCommand.DOWN, bottom)
        state.cycleAppCollection(1)
        assertEquals("Utilities", state.applicationsState(bottom).folderName)
        assertEquals("", state.applicationsState(bottom).query)
        assertNull(state.applicationsState(bottom).folderSearch)
        assertEquals(topBefore, state.applicationsState(top))
        assertEquals(bottom, state.logicalFocus)

        state.setSpace(bottom, SpaceId.SETTINGS)
        state.cycleAppCollection(1)
        assertEquals("Utilities", state.applicationsState(bottom).folderName)
        assertEquals(topBefore, state.applicationsState(top))
    }

    @Test
    fun collectionCycleLeavesEditorOverlaysAndAnOnlyCollectionAlone() {
        val state = LauncherState()
        val surface = LauncherSurface.PRIMARY
        val app = testApp("Alpha")
        state.showApps(listOf(app))
        state.setSpace(surface, SpaceId.APPLICATIONS)
        state.updateApplicationsQuery(surface, "alpha")
        val allApps = state.applicationsState(surface)
        state.cycleAppCollection(1)
        assertEquals(allApps, state.applicationsState(surface))
        state.updateAppFolders(listOf(AppFolder("Tools", setOf(app.componentKey))))

        assertTrue(state.toggleApplicationsSearch())
        val editing = state.applicationsState(surface)
        state.cycleAppCollection(1)
        assertEquals(editing, state.applicationsState(surface))
        assertFalse(state.toggleApplicationsSearch())
        state.toggleAppContextMenu()
        state.cycleAppCollection(1)
        assertNull(state.applicationsState(surface).folderName)
        assertSame(app, state.appContextMenu?.app)
        state.dismissAppContextMenu(surface)
        state.browseAppFolders()
        val picker = checkNotNull(state.appFolderPicker)
        state.cycleAppCollection(-1)
        assertNull(state.applicationsState(surface).folderName)
        assertSame(picker, state.appFolderPicker)
    }

    @Test
    fun folderSearchIsGlobalAndRestoresPreviousFolderSelectionOnXOrBack() {
        val state = LauncherState()
        val surface = LauncherSurface.PRIMARY
        val alpha = testApp("Alpha")
        val beta = testApp("Beta")
        val gamma = testApp("Gamma")
        state.setSpace(surface, SpaceId.APPLICATIONS)
        state.showApps(listOf(alpha, beta, gamma))
        state.updateAppFolders(listOf(AppFolder("Tools", setOf(beta.componentKey, gamma.componentKey))))
        state.chooseAppCollection(surface, "Tools")
        state.select(surface, 1)

        assertTrue(state.toggleApplicationsSearch())
        state.updateApplicationsQuery(surface, "alpha")
        assertEquals(listOf(alpha), state.projectedApps(surface))
        assertFalse(state.toggleApplicationsSearch())
        assertSame(gamma, state.selectedApp(surface))

        assertTrue(state.toggleApplicationsSearch())
        state.updateApplicationsQuery(surface, "alpha")
        state.navigate(LauncherCommand.DOWN, surface)
        assertSame(alpha, state.selectedApp(surface))
        state.handleBack(BackOrigin.SEMANTIC_INPUT, surface, LauncherHostRole.PRIMARY_HOME)
        assertEquals(listOf(beta, gamma), state.projectedApps(surface))
        assertSame(gamma, state.selectedApp(surface))
        assertEquals("", state.applicationsState(surface).query)
    }

    @Test
    fun clearingFolderSearchReturnsToItsOriginalSelectionOnOnlyThatDisplay() {
        val state = activeSecondaryState()
        val top = LauncherSurface.PRIMARY
        val bottom = LauncherSurface.SECONDARY
        val alpha = testApp("Alpha")
        val beta = testApp("Beta")
        val gamma = testApp("Gamma")
        state.showApps(listOf(alpha, beta, gamma))
        state.setSpace(top, SpaceId.APPLICATIONS)
        state.setSpace(bottom, SpaceId.APPLICATIONS)
        state.updateAppFolders(listOf(AppFolder("Tools", setOf(beta.componentKey, gamma.componentKey))))
        state.updateApplicationsQuery(top, "beta")
        state.chooseAppCollection(bottom, "Tools")
        state.select(bottom, 1)
        assertTrue(state.touchSearch(bottom))
        state.updateApplicationsQuery(bottom, "alpha")
        val topBefore = state.applicationsState(top)

        assertTrue(state.touchClearApplicationsQuery(bottom))

        val cleared = state.applicationsState(bottom)
        assertEquals("", cleared.query)
        assertNull(cleared.folderSearch)
        assertNull(cleared.pendingImeRequestRevision)
        assertEquals(ApplicationsInteractionTarget.LIST, cleared.interactionTarget)
        assertEquals(listOf(beta, gamma), state.projectedApps(bottom))
        assertSame(gamma, state.selectedApp(bottom))
        assertEquals(topBefore, state.applicationsState(top))
    }

    @Test
    fun clearingAllAppsSearchDoesNotRetargetInputOrRequestIme() {
        val state = LauncherState()
        val surface = LauncherSurface.PRIMARY
        val alpha = testApp("Alpha")
        val beta = testApp("Beta")
        state.showApps(listOf(alpha, beta))
        state.setSpace(surface, SpaceId.APPLICATIONS)
        state.updateApplicationsQuery(surface, "beta")
        val before = state.applicationsState(surface)

        assertTrue(state.touchClearApplicationsQuery(surface))
        assertEquals(before.copy(query = ""), state.applicationsState(surface))
        assertEquals(listOf(alpha, beta), state.projectedApps(surface))
        assertFalse(state.touchClearApplicationsQuery(surface))

        assertTrue(state.touchSearch(surface))
        val revision = checkNotNull(state.applicationsState(surface).pendingImeRequestRevision)
        state.consumeApplicationsImeRequest(surface, revision)
        state.updateApplicationsQuery(surface, "beta")
        val editing = state.applicationsState(surface)

        assertTrue(state.touchClearApplicationsQuery(surface))
        assertEquals(editing.copy(query = ""), state.applicationsState(surface))
    }

    @Test
    fun addPickerCapturesSourceAppAndBackFromNamingReturnsToPicker() {
        val state = LauncherState()
        val surface = LauncherSurface.PRIMARY
        val app = testApp("Alpha")
        state.setSpace(surface, SpaceId.APPLICATIONS)
        state.showApps(listOf(app))
        state.toggleAppContextMenu()
        val request = checkNotNull(state.takeAppContextAction(surface, AppContextAction.ADD_TO_FOLDER))
        state.openAddToFolder(request)

        val picker = checkNotNull(state.appFolderPicker)
        assertSame(app, picker.app)
        assertEquals(listOf(AppFolderChoice.NewFolder), picker.choices(state.appFolders))
        state.updateAppFolderPicker(picker.copy(draft = "Tools"))
        state.handleBack(BackOrigin.SEMANTIC_INPUT, surface, LauncherHostRole.PRIMARY_HOME)
        val returned = checkNotNull(state.appFolderPicker)
        assertEquals(picker.copy(pageToken = returned.pageToken), returned)
        state.handleBack(BackOrigin.SEMANTIC_INPUT, surface, LauncherHostRole.PRIMARY_HOME)
        assertNull(state.appFolderPicker)
        assertSame(app, state.selectedApp(surface))
        assertNull(appFolderNameError("Tools", emptyList()))
        assertTrue(appFolderNameError("tools", listOf(AppFolder("Tools", emptySet()))) != null)
        assertTrue(appFolderNameError("all apps", emptyList()) != null)
    }

    @Test
    fun contextLaunchUsesLogicalSourceAppWithoutChangingEitherSelection() {
        val state = activeSecondaryState()
        val top = testApp("Top")
        val bottom = testApp("Bottom")
        state.showApps(listOf(top, bottom))
        state.setSpace(LauncherSurface.PRIMARY, SpaceId.APPLICATIONS)
        state.select(LauncherSurface.SECONDARY, 1)

        state.toggleAppContextMenu()
        state.moveAppContextSelection(1)
        assertEquals(AppContextAction.OPEN_BOTTOM, state.appContextMenu?.highlighted)
        val openBottom = checkNotNull(
            state.takeAppContextAction(LauncherSurface.PRIMARY, AppContextAction.OPEN_BOTTOM)
        )
        assertSame(top, openBottom.app)
        assertEquals(LauncherSurface.SECONDARY, openBottom.target)
        assertEquals(LauncherSurface.PRIMARY, state.logicalFocus)
        assertSame(bottom, state.selectedApp(LauncherSurface.SECONDARY))

        state.toggleLogicalFocus()
        state.toggleAppContextMenu()
        assertNull(state.takeAppContextAction(LauncherSurface.PRIMARY, AppContextAction.OPEN_TOP))
        val openTop = checkNotNull(
            state.takeAppContextAction(LauncherSurface.SECONDARY, AppContextAction.OPEN_TOP)
        )
        assertSame(bottom, openTop.app)
        assertEquals(LauncherSurface.PRIMARY, openTop.target)
        assertEquals(LauncherSurface.SECONDARY, state.logicalFocus)
        assertSame(top, state.selectedApp(LauncherSurface.PRIMARY))
        assertNull(state.appContextMenu)
    }

    @Test
    fun pointedAppOptionsUseTheExactVisibleAppOnThePointedSurface() {
        val state = activeSecondaryState()
        val top = LauncherSurface.PRIMARY
        val bottom = LauncherSurface.SECONDARY
        val alpha = testApp("Alpha")
        val beta = testApp("Beta")
        state.setSpace(top, SpaceId.APPLICATIONS)
        state.setSpace(bottom, SpaceId.APPLICATIONS)
        state.showApps(listOf(alpha, beta))
        state.updateApplicationsQuery(bottom, "alpha")

        assertNull(state.selectPointedApp(bottom, beta))
        assertEquals(top, state.logicalFocus)
        state.updateApplicationsQuery(bottom, "")
        val target = checkNotNull(state.selectPointedApp(bottom, beta))
        state.showAppContextMenu(bottom, target)

        assertEquals(bottom, state.logicalFocus)
        assertSame(beta, state.selectedApp(bottom))
        assertSame(alpha, state.selectedApp(top))
        assertEquals(bottom, state.appContextMenu?.source)
        assertSame(beta, state.appContextMenu?.app)
        assertNull(state.selectPointedApp(bottom, alpha))
        state.dismissAppContextMenu(bottom)
        state.updateDisplays(4, SecondaryDisplayPowerState.OFF)
        assertNull(state.selectPointedApp(bottom, beta))
        assertEquals(top, state.logicalFocus)
    }

    @Test
    fun contextMenuSkipsAndRejectsBottomAfterDisplayBecomesUnavailable() {
        val state = activeSecondaryState()
        state.showApps(listOf(testApp("App")))
        state.setSpace(LauncherSurface.PRIMARY, SpaceId.APPLICATIONS)
        state.toggleAppContextMenu()
        state.moveAppContextSelection(1)

        state.updateDisplays(4, SecondaryDisplayPowerState.OFF)

        assertEquals(AppContextAction.APP_INFO, state.appContextMenu?.highlighted)
        assertNull(state.takeAppContextAction(LauncherSurface.PRIMARY, AppContextAction.OPEN_BOTTOM))
        state.moveAppContextSelection(-1)
        assertEquals(AppContextAction.OPEN_TOP, state.appContextMenu?.highlighted)
        state.toggleAppContextMenu()
        assertNull(state.appContextMenu)
    }

    @Test
    fun contextBackDismissesBeforeSearchAndPreservesBackOrigins() {
        val state = activeSecondaryState()
        state.showApps(listOf(testApp("App")))
        state.activate(LauncherSurface.SECONDARY)
        state.updateApplicationsQuery(LauncherSurface.SECONDARY, "App")
        state.toggleApplicationsSearch()
        state.toggleAppContextMenu()

        val semantic = state.handleBack(
            BackOrigin.SEMANTIC_INPUT, LauncherSurface.PRIMARY, LauncherHostRole.PRIMARY_HOME
        )
        assertEquals(LauncherSurface.SECONDARY, semantic.targetSurface)
        assertNull(state.appContextMenu)
        assertEquals(ApplicationsInteractionTarget.SEARCH, state.applicationsState(LauncherSurface.SECONDARY).interactionTarget)

        state.toggleAppContextMenu()
        val android = state.handleBack(
            BackOrigin.ANDROID_SYSTEM, LauncherSurface.SECONDARY, LauncherHostRole.EXPLICIT_SECONDARY_WORKSPACE
        )
        assertEquals(BackOutcome.LOCAL_UNWIND, android.outcome)
        assertNull(state.appContextMenu)
        assertEquals(ApplicationsInteractionTarget.SEARCH, state.applicationsState(LauncherSurface.SECONDARY).interactionTarget)
        assertEquals("App", state.applicationsState(LauncherSurface.SECONDARY).query)

        state.toggleAppContextMenu()
        val remoteAndroid = state.handleBack(
            BackOrigin.ANDROID_SYSTEM, LauncherSurface.PRIMARY, LauncherHostRole.PRIMARY_HOME
        )
        assertEquals(LauncherSurface.PRIMARY, remoteAndroid.targetSurface)
        assertEquals(BackOutcome.CONSUMED_AT_ROOT, remoteAndroid.outcome)
        assertEquals(LauncherSurface.PRIMARY, state.logicalFocus)
        assertEquals(ApplicationsInteractionTarget.SEARCH, state.applicationsState(LauncherSurface.SECONDARY).interactionTarget)
    }

    @Test
    fun primaryTouchSelectsAndTakesLogicalFocus() {
        val state = activeSecondaryState()
        state.activate(LauncherSurface.SECONDARY)
        state.setSpace(LauncherSurface.PRIMARY, SpaceId.SETTINGS)

        state.touchSelectSetting(LauncherSurface.PRIMARY, 1)

        assertEquals(LauncherSurface.PRIMARY, state.logicalFocus)
        assertEquals(1, state.selection(LauncherSurface.PRIMARY))
    }

    @Test
    fun activeSecondaryTouchChangesSpaceAndTakesLogicalFocus() {
        val state = activeSecondaryState()

        state.touchSpace(LauncherSurface.SECONDARY, SpaceId.SETTINGS)

        assertEquals(LauncherSurface.SECONDARY, state.logicalFocus)
        assertEquals(SpaceId.SETTINGS, state.space(LauncherSurface.SECONDARY))
    }

    @Test
    fun secondaryTouchWhileOffUnavailableOrMissingSurfaceCannotAct() {
        val off = activeSecondaryState(diagnosticsAvailable = true)
        off.setSpace(LauncherSurface.SECONDARY, SpaceId.SETTINGS)
        off.select(LauncherSurface.SECONDARY, 1)
        val offSelection = off.selection(LauncherSurface.SECONDARY)
        off.updateDisplays(4, SecondaryDisplayPowerState.OFF)
        assertFalse(off.touchSelectSetting(LauncherSurface.SECONDARY, 2))
        assertEquals(LauncherSurface.PRIMARY, off.logicalFocus)
        assertEquals(offSelection, off.selection(LauncherSurface.SECONDARY))
        assertFalse(off.touchActivate(LauncherSurface.SECONDARY))

        val unavailable = activeSecondaryState()
        val unavailableSpace = unavailable.space(LauncherSurface.SECONDARY)
        unavailable.updateDisplays(null)
        assertFalse(unavailable.touchSpace(LauncherSurface.SECONDARY, SpaceId.SETTINGS))
        assertEquals(unavailableSpace, unavailable.space(LauncherSurface.SECONDARY))

        val missingSurface = LauncherState().apply { updateDisplays(4) }
        assertFalse(missingSurface.touchSpace(LauncherSurface.SECONDARY, SpaceId.SETTINGS))
        assertEquals(LauncherSurface.PRIMARY, missingSurface.logicalFocus)
    }

    @Test
    fun controllerNavigationContinuesFromTouchedSurfaceSelection() {
        val state = activeSecondaryState(diagnosticsAvailable = true)
        state.touchSpace(LauncherSurface.SECONDARY, SpaceId.SETTINGS)
        state.touchSelectSetting(LauncherSurface.SECONDARY, 0)

        state.navigate(LauncherCommand.DOWN)

        assertEquals(LauncherSurface.SECONDARY, state.logicalFocus)
        assertEquals(1, state.selection(LauncherSurface.SECONDARY))
    }

    @Test
    fun knownCatalogRemainsUsableThroughRefreshFailure() {
        val state = LauncherState()
        val apps = listOf(testApp("A"), testApp("B"))
        state.showApps(apps)
        state.setSpace(LauncherSurface.PRIMARY, SpaceId.APPLICATIONS)
        state.select(LauncherSurface.PRIMARY, 1)

        state.beginDiscovery()
        assertEquals(apps, state.apps)
        assertEquals("B", state.selectedApp(LauncherSurface.PRIMARY)?.label)
        state.showError("refresh failed")

        assertEquals(apps, state.apps)
        assertEquals("B", state.selectedApp(LauncherSurface.PRIMARY)?.label)
        assertEquals(null, state.error)
        assertFalse(state.canRetryDiscovery)
    }

    @Test
    fun initialFailureIsEmptyAndRetryable() {
        val state = LauncherState()

        state.beginDiscovery()
        state.showError("initial failed")

        assertTrue(state.apps.isEmpty())
        assertEquals("initial failed", state.error)
        assertTrue(state.canRetryDiscovery)
    }

    @Test
    fun showAppsPreservesEachSurfaceComponentAcrossReorder() {
        val state = LauncherState()
        val a = testApp("A")
        val b = testApp("B")
        val c = testApp("C")
        state.showApps(listOf(a, b, c))
        state.setSpace(LauncherSurface.PRIMARY, SpaceId.APPLICATIONS)
        state.select(LauncherSurface.PRIMARY, 1)
        state.select(LauncherSurface.SECONDARY, 2)

        state.showApps(listOf(testApp("C"), testApp("A"), testApp("B")))

        assertEquals(b.componentKey, state.selectedApp(LauncherSurface.PRIMARY)?.componentKey)
        assertEquals(2, state.selection(LauncherSurface.PRIMARY))
        assertEquals(c.componentKey, state.selectedApp(LauncherSurface.SECONDARY)?.componentKey)
        assertEquals(0, state.selection(LauncherSurface.SECONDARY))
    }

    @Test
    fun showAppsClampsGracefullyWhenSelectedComponentsDisappear() {
        val state = LauncherState()
        state.showApps(listOf(testApp("A"), testApp("B"), testApp("C")))
        state.setSpace(LauncherSurface.PRIMARY, SpaceId.APPLICATIONS)
        state.select(LauncherSurface.PRIMARY, 2)
        state.select(LauncherSurface.SECONDARY, 1)

        val remaining = testApp("D")
        state.showApps(listOf(remaining))

        assertEquals(0, state.selection(LauncherSurface.PRIMARY))
        assertEquals(0, state.selection(LauncherSurface.SECONDARY))
        assertEquals(remaining.componentKey, state.selectedApp(LauncherSurface.PRIMARY)?.componentKey)
        assertEquals(remaining.componentKey, state.selectedApp(LauncherSurface.SECONDARY)?.componentKey)
    }

    @Test
    fun defaultSpaceOrdersAnchorsAndMovementAreIndependentAndClamped() {
        val state = LauncherState()

        assertEquals(
            listOf(SpaceId.AMBIENT, SpaceId.APPLICATIONS, SpaceId.SETTINGS),
            state.spaceConfiguration(LauncherSurface.PRIMARY).order
        )
        assertEquals(SpaceId.AMBIENT, state.spaceConfiguration(LauncherSurface.PRIMARY).anchor)
        assertEquals(
            listOf(SpaceId.APPLICATIONS, SpaceId.AMBIENT, SpaceId.SETTINGS),
            state.spaceConfiguration(LauncherSurface.SECONDARY).order
        )
        assertEquals(SpaceId.APPLICATIONS, state.spaceConfiguration(LauncherSurface.SECONDARY).anchor)
        assertEquals(SpaceId.AMBIENT, state.space(LauncherSurface.PRIMARY))
        assertEquals(SpaceId.APPLICATIONS, state.space(LauncherSurface.SECONDARY))

        state.changeSpace(LauncherSurface.PRIMARY, -1)
        assertEquals(SpaceId.AMBIENT, state.space(LauncherSurface.PRIMARY))
        state.changeSpace(LauncherSurface.PRIMARY, 1)
        assertEquals(SpaceId.APPLICATIONS, state.space(LauncherSurface.PRIMARY))
        assertEquals(SpaceId.APPLICATIONS, state.space(LauncherSurface.SECONDARY))

        state.changeSpace(LauncherSurface.SECONDARY, 1)
        state.changeSpace(LauncherSurface.SECONDARY, 1)
        assertEquals(SpaceId.SETTINGS, state.space(LauncherSurface.SECONDARY))
    }

    @Test
    fun customOrdersAnchorsAndDirectNavigationRemainSurfaceLocal() {
        val state = LauncherState(
            primaryConfigurationInput = SpaceConfigurationInput(
                listOf("settings", "applications"),
                "settings"
            ),
            secondaryConfigurationInput = SpaceConfigurationInput(
                listOf("ambient", "settings"),
                "ambient"
            )
        )

        assertEquals(SpaceId.SETTINGS, state.space(LauncherSurface.PRIMARY))
        assertEquals(SpaceId.AMBIENT, state.space(LauncherSurface.SECONDARY))
        state.changeSpace(LauncherSurface.PRIMARY, 1)
        assertEquals(SpaceId.APPLICATIONS, state.space(LauncherSurface.PRIMARY))
        assertEquals(SpaceId.AMBIENT, state.space(LauncherSurface.SECONDARY))
        assertFalse(state.setSpace(LauncherSurface.PRIMARY, SpaceId.AMBIENT))
        assertEquals(SpaceId.APPLICATIONS, state.space(LauncherSurface.PRIMARY))
    }

    @Test
    fun omittedApplicationsAlsoOmitsDrawerCategory() {
        val state = LauncherState(
            diagnosticsAvailable = true,
            primaryConfigurationInput = SpaceConfigurationInput(
                orderedSpaceIds = listOf("ambient", "settings"),
                anchorSpaceId = "ambient"
            )
        )

        val top = LauncherSurface.PRIMARY
        state.setSpace(top, SpaceId.SETTINGS)
        assertFalse(SomnSettingsAction.OPEN_DRAWER in state.settingsActions(top))
        state.openSettingsCategory(top, SettingsCategory.DRAWER)
        assertNull(state.surfaceState(top).settingsCategory)
    }

    @Test
    fun malformedStableIdConfigurationIsRepairedDeterministically() {
        assertEquals(
            SpaceConfiguration(
                order = listOf(SpaceId.SETTINGS, SpaceId.APPLICATIONS),
                anchor = SpaceId.SETTINGS
            ),
            normalizeSpaceConfiguration(
                SpaceConfigurationInput(
                    orderedSpaceIds = listOf("unknown", "settings", "settings", "applications"),
                    anchorSpaceId = "ambient"
                )
            )
        )
        assertEquals(
            SpaceConfiguration(
                order = listOf(SpaceId.AMBIENT, SpaceId.APPLICATIONS, SpaceId.SETTINGS),
                anchor = SpaceId.AMBIENT
            ),
            normalizeSpaceConfiguration(
                SpaceConfigurationInput(emptyList(), anchorSpaceId = "missing")
            )
        )
        assertEquals(
            SpaceConfiguration(
                order = listOf(SpaceId.APPLICATIONS, SpaceId.SETTINGS),
                anchor = SpaceId.APPLICATIONS
            ),
            normalizeSpaceConfiguration(
                SpaceConfigurationInput(
                    orderedSpaceIds = listOf("applications", "settings"),
                    anchorSpaceId = null
                )
            )
        )
    }

    @Test
    fun homeTargetsOnlyReceivingSurfaceAndRepeatedHomeIsIdempotent() {
        val state = activeSecondaryState(diagnosticsAvailable = true)
        state.setSpace(LauncherSurface.PRIMARY, SpaceId.SETTINGS)
        state.select(LauncherSurface.PRIMARY, 2)
        state.setSpace(LauncherSurface.SECONDARY, SpaceId.SETTINGS)
        state.select(LauncherSurface.SECONDARY, 1)

        state.handleHome(LauncherSurface.SECONDARY)

        assertEquals(SpaceId.SETTINGS, state.space(LauncherSurface.PRIMARY))
        assertEquals(2, state.surfaceState(LauncherSurface.PRIMARY).settingsSelection)
        assertEquals(SpaceId.APPLICATIONS, state.space(LauncherSurface.SECONDARY))
        assertEquals(1, state.surfaceState(LauncherSurface.SECONDARY).settingsSelection)
        assertEquals(LauncherSurface.SECONDARY, state.logicalFocus)

        val secondaryBeforeRepeat = state.surfaceState(LauncherSurface.SECONDARY)
        state.handleHome(LauncherSurface.SECONDARY)
        assertEquals(secondaryBeforeRepeat, state.surfaceState(LauncherSurface.SECONDARY))

        state.handleHome(LauncherSurface.PRIMARY)
        assertEquals(SpaceId.AMBIENT, state.space(LauncherSurface.PRIMARY))
        assertEquals(SpaceId.APPLICATIONS, state.space(LauncherSurface.SECONDARY))
        assertEquals(LauncherSurface.PRIMARY, state.logicalFocus)
    }

    @Test
    fun rejectedSecondaryHomeDoesNotMutateHiddenSpaceStateOrFocus() {
        val off = activeSecondaryState()
        off.setSpace(LauncherSurface.SECONDARY, SpaceId.SETTINGS)
        off.updateDisplays(4, SecondaryDisplayPowerState.OFF)

        off.handleHome(LauncherSurface.SECONDARY)

        assertEquals(LauncherSurface.PRIMARY, off.logicalFocus)
        assertEquals(SpaceId.SETTINGS, off.space(LauncherSurface.SECONDARY))
        assertEquals("Secondary display is off", off.status)

        val unavailable = activeSecondaryState()
        unavailable.setSpace(LauncherSurface.SECONDARY, SpaceId.AMBIENT)
        unavailable.updateDisplays(null)

        unavailable.handleHome(LauncherSurface.SECONDARY)

        assertEquals(LauncherSurface.PRIMARY, unavailable.logicalFocus)
        assertEquals(SpaceId.AMBIENT, unavailable.space(LauncherSurface.SECONDARY))
        assertEquals("No secondary display is available", unavailable.status)
    }

    @Test
    fun repeatedIdenticalStatusEventsStillAdvanceTransientRevision() {
        val state = LauncherState()

        state.updateStatus("Same message")
        val firstRevision = state.statusRevision
        val firstExpiry = state.statusExpiresAtNanos
        state.updateStatus("Same message")

        assertEquals("Same message", state.status)
        assertEquals(firstRevision + 1, state.statusRevision)
        assertTrue(state.statusExpiresAtNanos >= firstExpiry)
        assertEquals(
            TRANSIENT_STATUS_DURATION_MILLIS,
            remainingStatusMillis(
                expiresAtNanos = nextStatusExpiryNanos(nowNanos = 1_000L),
                nowNanos = 1_000L
            )
        )
        assertEquals(0L, remainingStatusMillis(expiresAtNanos = 500L, nowNanos = 1_000L))
    }

    @Test
    fun losingSecondaryPowerOrSurfaceReturnsFocusToPrimary() {
        val state = LauncherState()
        state.updateDisplays(4)
        state.updateSecondaryActivity(true, SecondaryActivityRole.EXPLICIT_WORKSPACE)
        state.activate(LauncherSurface.SECONDARY)
        assertEquals(LauncherSurface.SECONDARY, state.logicalFocus)

        state.updateDisplays(4, SecondaryDisplayPowerState.OFF)
        assertEquals(LauncherSurface.PRIMARY, state.logicalFocus)
        state.activate(LauncherSurface.SECONDARY)
        assertEquals(LauncherSurface.PRIMARY, state.logicalFocus)

        state.updateDisplays(4, SecondaryDisplayPowerState.ON)
        state.activate(LauncherSurface.SECONDARY)
        state.updateSecondaryActivity(false)
        assertEquals(LauncherSurface.PRIMARY, state.logicalFocus)
    }

    @Test
    fun secondaryHomePresenceDoesNotChangeLogicalFocus() {
        val state = LauncherState()
        state.updateDisplays(4)
        state.updateSecondaryActivity(true, SecondaryActivityRole.NATIVE_SECONDARY_HOME)

        assertEquals(LauncherSurface.PRIMARY, state.logicalFocus)
    }

    @Test
    fun yRequiresAnOnDisplayAndPresentSecondarySurface() {
        val state = LauncherState()
        state.updateDisplays(4)

        state.toggleLogicalFocus()
        assertEquals(LauncherSurface.PRIMARY, state.logicalFocus)

        state.updateSecondaryActivity(true, SecondaryActivityRole.EXPLICIT_WORKSPACE)
        state.toggleLogicalFocus()
        assertEquals(LauncherSurface.SECONDARY, state.logicalFocus)
    }

    @Test
    fun interactiveSpaceLocalSelectionSurvivesSpaceChanges() {
        val state = LauncherState(diagnosticsAvailable = true)
        state.showApps(listOf(testApp("A"), testApp("B")))
        state.setSpace(LauncherSurface.PRIMARY, SpaceId.APPLICATIONS)
        state.select(LauncherSurface.PRIMARY, 1)
        state.setSpace(LauncherSurface.PRIMARY, SpaceId.SETTINGS)
        state.select(LauncherSurface.PRIMARY, 1)
        state.setSpace(LauncherSurface.PRIMARY, SpaceId.APPLICATIONS)
        assertEquals(1, state.selection(LauncherSurface.PRIMARY))
        state.setSpace(LauncherSurface.PRIMARY, SpaceId.SETTINGS)
        assertEquals(1, state.selection(LauncherSurface.PRIMARY))
    }

    @Test
    fun primaryAndSecondarySpaceStateRemainIndependent() {
        val state = LauncherState(diagnosticsAvailable = true)
        state.showApps(listOf(testApp("A"), testApp("B")))

        state.setSpace(LauncherSurface.PRIMARY, SpaceId.SETTINGS)
        state.select(LauncherSurface.PRIMARY, 1)
        state.select(LauncherSurface.SECONDARY, 1)

        assertEquals(SpaceId.SETTINGS, state.space(LauncherSurface.PRIMARY))
        assertEquals(1, state.selection(LauncherSurface.PRIMARY))
        assertEquals(SpaceId.APPLICATIONS, state.space(LauncherSurface.SECONDARY))
        assertEquals(1, state.selection(LauncherSurface.SECONDARY))
    }

    @Test
    fun ambientHasNoHiddenSelectionForDirectionalInput() {
        val state = LauncherState()

        state.select(LauncherSurface.PRIMARY, 1)
        state.navigate(LauncherCommand.DOWN, LauncherSurface.PRIMARY)

        assertEquals(SpaceId.AMBIENT, state.space(LauncherSurface.PRIMARY))
        assertEquals(0, state.selection(LauncherSurface.PRIMARY))
    }

    @Test
    fun secondaryActivityRoleIsPresenceStateNotVisibilityState() {
        val state = LauncherState()
        state.updateDisplays(4)
        state.updateSecondaryActivity(true, SecondaryActivityRole.EXPLICIT_WORKSPACE)

        assertTrue(state.secondaryActivityPresent)
        assertEquals(SecondaryActivityRole.EXPLICIT_WORKSPACE, state.secondaryActivityRole)

        // Stopping beneath another display task does not call this transition; only destruction does.
        state.updateSecondaryActivity(false)
        assertFalse(state.secondaryActivityPresent)
        assertEquals(null, state.secondaryActivityRole)
    }

    @Test
    fun backAtTopLevelSpaceIsLocalAndConsumed() {
        val state = activeSecondaryState()
        state.setSpace(LauncherSurface.PRIMARY, SpaceId.SETTINGS)
        state.setSpace(LauncherSurface.SECONDARY, SpaceId.APPLICATIONS)

        assertEquals(
            BackOutcome.CONSUMED_AT_ROOT,
            state.handleBack(
                BackOrigin.ANDROID_SYSTEM,
                LauncherSurface.SECONDARY,
                LauncherHostRole.EXPLICIT_SECONDARY_WORKSPACE
            ).outcome
        )
        assertEquals(SpaceId.SETTINGS, state.space(LauncherSurface.PRIMARY))
        assertEquals(SpaceId.APPLICATIONS, state.space(LauncherSurface.SECONDARY))
        assertEquals(LauncherSurface.SECONDARY, state.logicalFocus)
    }

    @Test
    fun launcherRootsConsumeBackButOrdinaryPrimaryAppMayExit() {
        val state = LauncherState()
        state.setSpace(LauncherSurface.SECONDARY, SpaceId.AMBIENT)

        assertEquals(
            BackOutcome.CONSUMED_AT_ROOT,
            state.handleBack(
                BackOrigin.ANDROID_SYSTEM,
                LauncherSurface.PRIMARY,
                LauncherHostRole.PRIMARY_HOME
            ).outcome
        )
        assertEquals(
            BackOutcome.CONSUMED_AT_ROOT,
            state.handleBack(
                BackOrigin.ANDROID_SYSTEM,
                LauncherSurface.SECONDARY,
                LauncherHostRole.EXPLICIT_SECONDARY_WORKSPACE
            ).outcome
        )
        state.setSpace(LauncherSurface.PRIMARY, SpaceId.SETTINGS)
        assertEquals(
            BackOutcome.EXIT_HOST,
            state.handleBack(
                BackOrigin.ANDROID_SYSTEM,
                LauncherSurface.PRIMARY,
                LauncherHostRole.PRIMARY_APP_FALLBACK
            ).outcome
        )
    }

    @Test
    fun androidSystemBackTransfersFocusToEligibleReceiver() {
        val state = LauncherState()
        state.updateDisplays(4)
        state.updateSecondaryActivity(true, SecondaryActivityRole.EXPLICIT_WORKSPACE)
        state.activate(LauncherSurface.SECONDARY)

        state.handleBack(
            BackOrigin.ANDROID_SYSTEM,
            LauncherSurface.PRIMARY,
            LauncherHostRole.PRIMARY_HOME
        )

        assertEquals(LauncherSurface.PRIMARY, state.logicalFocus)
    }

    @Test
    fun semanticBackReceivedByPrimaryTargetsLogicalSecondaryWithoutChangingSpaces() {
        val state = LauncherState()
        state.updateDisplays(4)
        state.updateSecondaryActivity(true, SecondaryActivityRole.EXPLICIT_WORKSPACE)
        state.setSpace(LauncherSurface.PRIMARY, SpaceId.SETTINGS)
        state.setSpace(LauncherSurface.SECONDARY, SpaceId.APPLICATIONS)
        state.activate(LauncherSurface.SECONDARY)

        val result = state.handleBack(
            BackOrigin.SEMANTIC_INPUT,
            LauncherSurface.PRIMARY,
            LauncherHostRole.PRIMARY_HOME
        )

        assertEquals(LauncherSurface.SECONDARY, result.targetSurface)
        assertEquals(SpaceId.SETTINGS, state.space(LauncherSurface.PRIMARY))
        assertEquals(SpaceId.APPLICATIONS, state.space(LauncherSurface.SECONDARY))
        assertFalse(result.finishReceiver)
    }

    @Test
    fun semanticBackReceivedBySecondaryTargetsLogicalPrimaryWithoutChangingSpaces() {
        val state = LauncherState()
        state.setSpace(LauncherSurface.PRIMARY, SpaceId.SETTINGS)
        state.setSpace(LauncherSurface.SECONDARY, SpaceId.APPLICATIONS)

        val result = state.handleBack(
            BackOrigin.SEMANTIC_INPUT,
            LauncherSurface.SECONDARY,
            LauncherHostRole.EXPLICIT_SECONDARY_WORKSPACE
        )

        assertEquals(LauncherSurface.PRIMARY, result.targetSurface)
        assertEquals(SpaceId.SETTINGS, state.space(LauncherSurface.PRIMARY))
        assertEquals(SpaceId.APPLICATIONS, state.space(LauncherSurface.SECONDARY))
        assertFalse(result.finishReceiver)
    }

    @Test
    fun systemBackTargetsReceiverDespiteOppositeLogicalFocus() {
        val state = LauncherState()
        state.updateDisplays(4)
        state.updateSecondaryActivity(true, SecondaryActivityRole.EXPLICIT_WORKSPACE)
        state.setSpace(LauncherSurface.PRIMARY, SpaceId.SETTINGS)
        state.setSpace(LauncherSurface.SECONDARY, SpaceId.APPLICATIONS)
        state.activate(LauncherSurface.SECONDARY)

        val result = state.handleBack(
            BackOrigin.ANDROID_SYSTEM,
            LauncherSurface.PRIMARY,
            LauncherHostRole.PRIMARY_HOME
        )

        assertEquals(LauncherSurface.PRIMARY, result.targetSurface)
        assertEquals(LauncherSurface.PRIMARY, state.logicalFocus)
        assertEquals(SpaceId.SETTINGS, state.space(LauncherSurface.PRIMARY))
        assertEquals(SpaceId.APPLICATIONS, state.space(LauncherSurface.SECONDARY))
    }

    @Test
    fun androidSystemBackCannotFocusIneligibleSecondaryReceiver() {
        val state = activeSecondaryState()
        state.setSpace(LauncherSurface.SECONDARY, SpaceId.SETTINGS)
        state.updateDisplays(4, SecondaryDisplayPowerState.OFF)

        val result = state.handleBack(
            BackOrigin.ANDROID_SYSTEM,
            LauncherSurface.SECONDARY,
            LauncherHostRole.EXPLICIT_SECONDARY_WORKSPACE
        )

        assertEquals(LauncherSurface.SECONDARY, result.targetSurface)
        assertEquals(SpaceId.SETTINGS, state.space(LauncherSurface.SECONDARY))
        assertEquals(LauncherSurface.PRIMARY, state.logicalFocus)
    }

    @Test
    fun remoteSemanticRootBackCannotExitPrimaryFallbackReceiver() {
        val state = LauncherState()
        state.updateDisplays(4)
        state.updateSecondaryActivity(true, SecondaryActivityRole.EXPLICIT_WORKSPACE)
        state.setSpace(LauncherSurface.SECONDARY, SpaceId.AMBIENT)
        state.activate(LauncherSurface.SECONDARY)

        val result = state.handleBack(
            BackOrigin.SEMANTIC_INPUT,
            LauncherSurface.PRIMARY,
            LauncherHostRole.PRIMARY_APP_FALLBACK
        )

        assertEquals(LauncherSurface.SECONDARY, result.targetSurface)
        assertEquals(BackOutcome.CONSUMED_AT_ROOT, result.outcome)
        assertFalse(result.finishReceiver)
    }

    @Test
    fun nativeSecondaryPresenceTakesPrecedenceOverExplicitWorkspace() {
        val registry = SecondaryHostRegistry()
        registry.updateTopology(4, SecondaryDisplayPowerState.ON)
        registry.registerActivity(Any(), SecondaryActivityRole.EXPLICIT_WORKSPACE, 4)
        registry.registerActivity(Any(), SecondaryActivityRole.NATIVE_SECONDARY_HOME, 4)

        assertEquals(SecondaryActivityRole.NATIVE_SECONDARY_HOME, registry.summary().preferredActivityRole)
    }

    @Test
    fun offForcesPrimaryAndBlocksLaunchWhilePreservingSecondaryState() {
        val state = LauncherState(diagnosticsAvailable = true)
        state.updateDisplays(4, SecondaryDisplayPowerState.ON)
        state.updateSecondaryActivity(true, SecondaryActivityRole.EXPLICIT_WORKSPACE)
        state.setSpace(LauncherSurface.SECONDARY, SpaceId.SETTINGS)
        state.select(LauncherSurface.SECONDARY, 1)
        state.activate(LauncherSurface.SECONDARY)

        state.updateDisplays(4, SecondaryDisplayPowerState.OFF)

        assertEquals(LauncherSurface.PRIMARY, state.logicalFocus)
        assertEquals(SpaceId.SETTINGS, state.space(LauncherSurface.SECONDARY))
        assertEquals(1, state.selection(LauncherSurface.SECONDARY))
        assertFalse(state.secondaryDisplayUsable)
        assertFalse(state.secondaryInteractive)
        assertFalse(state.secondaryLaunchEligible)
    }

    @Test
    fun unavailableForcesPrimaryAndBlocksLaunchWhilePreservingSecondaryState() {
        val state = LauncherState(diagnosticsAvailable = true)
        state.updateDisplays(4)
        state.updateSecondaryActivity(true, SecondaryActivityRole.EXPLICIT_WORKSPACE)
        state.setSpace(LauncherSurface.SECONDARY, SpaceId.SETTINGS)
        state.select(LauncherSurface.SECONDARY, 1)
        state.activate(LauncherSurface.SECONDARY)

        state.updateDisplays(null)

        assertEquals(LauncherSurface.PRIMARY, state.logicalFocus)
        assertEquals(SpaceId.SETTINGS, state.space(LauncherSurface.SECONDARY))
        assertEquals(1, state.selection(LauncherSurface.SECONDARY))
        assertFalse(state.secondaryInteractive)
        assertFalse(state.secondaryLaunchEligible)
    }

    @Test
    fun displayReturningOnRestoresEligibilityWithoutStealingFocus() {
        val state = LauncherState()
        state.updateDisplays(4, SecondaryDisplayPowerState.ON)
        state.updateSecondaryActivity(true, SecondaryActivityRole.EXPLICIT_WORKSPACE)
        state.activate(LauncherSurface.SECONDARY)
        state.updateDisplays(4, SecondaryDisplayPowerState.OFF)

        state.updateDisplays(4, SecondaryDisplayPowerState.ON)

        assertEquals(LauncherSurface.PRIMARY, state.logicalFocus)
        assertTrue(state.secondaryInteractive)
        assertTrue(state.secondaryLaunchEligible)
    }

    @Test
    fun onDisplayWithoutSurfaceRemainsIneligibleUntilSurfaceReturns() {
        val state = LauncherState()
        state.updateDisplays(4, SecondaryDisplayPowerState.ON)
        state.updateSecondaryActivity(true, SecondaryActivityRole.EXPLICIT_WORKSPACE)
        state.updateSecondaryActivity(false)

        assertFalse(state.secondaryInteractive)
        assertFalse(state.secondaryLaunchEligible)
        state.toggleLogicalFocus()
        assertEquals(LauncherSurface.PRIMARY, state.logicalFocus)

        state.updateSecondaryActivity(true, SecondaryActivityRole.EXPLICIT_WORKSPACE)

        assertTrue(state.secondaryInteractive)
        assertTrue(state.secondaryLaunchEligible)
        assertEquals(LauncherSurface.PRIMARY, state.logicalFocus)
    }

    @Test
    fun thorModeTransitionsUsePhysicalStateAndDoNotRestoreFocus() {
        val state = LauncherState()
        state.updateDisplays(4, applySecondaryPanelPolicy(SecondaryDisplayPowerState.ON, true, 0))
        state.updateSecondaryActivity(true, SecondaryActivityRole.EXPLICIT_WORKSPACE)
        state.activate(LauncherSurface.SECONDARY)

        state.updateDisplays(4, applySecondaryPanelPolicy(SecondaryDisplayPowerState.ON, true, 1))
        assertEquals(LauncherSurface.PRIMARY, state.logicalFocus)
        assertFalse(state.secondaryLaunchEligible)

        state.updateDisplays(4, applySecondaryPanelPolicy(SecondaryDisplayPowerState.ON, true, 2))
        assertEquals(LauncherSurface.PRIMARY, state.logicalFocus)
        assertTrue(state.secondaryLaunchEligible)
    }

    @Test
    fun settingsActionCountAndSelectionMatchDiagnosticsAvailability() {
        val release = LauncherState(diagnosticsAvailable = false)
        release.setSpace(LauncherSurface.PRIMARY, SpaceId.SETTINGS)
        release.select(LauncherSurface.PRIMARY, 10)
        assertEquals(4, release.settingsActions(LauncherSurface.PRIMARY).size)
        assertEquals(SomnSettingsAction.OPEN_CONTROLS, release.selectedSettingsAction(LauncherSurface.PRIMARY))

        val debug = LauncherState(diagnosticsAvailable = true)
        debug.setSpace(LauncherSurface.PRIMARY, SpaceId.SETTINGS)
        debug.select(LauncherSurface.PRIMARY, 10)
        assertEquals(5, debug.settingsActions(LauncherSurface.PRIMARY).size)
        assertEquals(SomnSettingsAction.OPEN_DIAGNOSTICS, debug.selectedSettingsAction(LauncherSurface.PRIMARY))
    }

    @Test
    fun categoryBackUnwindsOnTargetSurfaceAndKeepsSettingsSelection() {
        val state = activeSecondaryState()
        val top = LauncherSurface.PRIMARY
        val bottom = LauncherSurface.SECONDARY
        state.setSpace(top, SpaceId.SETTINGS)
        state.setSpace(bottom, SpaceId.SETTINGS)
        state.select(bottom, 3)
        state.openSettingsCategory(top, SettingsCategory.APPEARANCE)
        state.openSettingsCategory(bottom, SettingsCategory.CONTROLS)
        state.activate(bottom)
        state.navigate(LauncherCommand.DOWN)

        assertEquals(2, state.selection(bottom))
        assertNull(state.selectedSettingsAction(bottom)) // The reference row cannot be activated.
        val semantic = state.handleBack(BackOrigin.SEMANTIC_INPUT, top, LauncherHostRole.PRIMARY_APP_FALLBACK)
        assertEquals(BackResult(bottom, BackOutcome.LOCAL_UNWIND, false), semantic)
        assertNull(state.surfaceState(bottom).settingsCategory)
        assertEquals(SpaceId.SETTINGS, state.space(bottom))
        assertEquals(3, state.selection(bottom))
        assertEquals(SettingsCategory.APPEARANCE, state.surfaceState(top).settingsCategory)
        assertEquals(SomnSettingsAction.CYCLE_APPEARANCE, state.selectedSettingsAction(top))

        val android = state.handleBack(BackOrigin.ANDROID_SYSTEM, top, LauncherHostRole.PRIMARY_APP_FALLBACK)
        assertEquals(BackResult(top, BackOutcome.LOCAL_UNWIND, false), android)
        assertNull(state.surfaceState(top).settingsCategory)
    }

    @Test
    fun categoryResetsAfterSpaceChangeAndHomeEvenWhenSettingsIsHome() {
        val state = LauncherState(
            primaryConfigurationInput = SpaceConfigurationInput(
                listOf("applications", "settings"),
                "settings"
            )
        )
        val top = LauncherSurface.PRIMARY
        state.select(top, 1)
        state.openSettingsCategory(top, SettingsCategory.DRAWER)
        assertEquals(SomnSettingsAction.CYCLE_APPS_DRAWER_LAYOUT, state.selectedSettingsAction(top))
        state.navigate(LauncherCommand.DOWN)
        assertEquals(SomnSettingsAction.CYCLE_APPS_SELECTION_PANEL, state.selectedSettingsAction(top))
        state.changeSpace(top, -1)
        state.changeSpace(top, 1)
        assertNull(state.surfaceState(top).settingsCategory)
        assertEquals(SomnSettingsAction.OPEN_DRAWER, state.selectedSettingsAction(top))

        state.openSettingsCategory(top, SettingsCategory.DRAWER)
        assertEquals(SomnSettingsAction.CYCLE_APPS_DRAWER_LAYOUT, state.selectedSettingsAction(top))
        state.handleHome(top)
        assertEquals(SpaceId.SETTINGS, state.space(top))
        assertNull(state.surfaceState(top).settingsCategory)
        assertEquals(SomnSettingsAction.OPEN_DRAWER, state.selectedSettingsAction(top))
    }

    @Test
    fun categoryBackButtonIsSelectableWithNavigationAndTouch() {
        val state = LauncherState()
        val top = LauncherSurface.PRIMARY
        state.setSpace(top, SpaceId.SETTINGS)
        state.select(top, 2)
        state.openSettingsCategory(top, SettingsCategory.DISPLAY)
        assertEquals(SomnSettingsAction.TOGGLE_IMMERSIVE, state.selectedSettingsAction(top))
        state.navigate(LauncherCommand.UP)
        assertEquals(SomnSettingsAction.BACK_TO_SETTINGS, state.selectedSettingsAction(top))
        assertTrue(state.closeSettingsCategory(top))
        assertEquals(SomnSettingsAction.OPEN_DISPLAY, state.selectedSettingsAction(top))

        state.openSettingsCategory(top, SettingsCategory.DISPLAY)
        assertTrue(state.touchSelectSetting(top, 0))
        assertEquals(SomnSettingsAction.BACK_TO_SETTINGS, state.selectedSettingsAction(top))
    }

    @Test
    fun immersiveDefaultsOffAndKeepsBothDrawerStates() {
        val state = activeSecondaryState()
        val top = LauncherSurface.PRIMARY
        val bottom = LauncherSurface.SECONDARY
        assertFalse(state.immersiveModes[top])
        assertFalse(state.immersiveModes[bottom])
        state.showApps(listOf(testApp("Alpha"), testApp("Beta")))
        state.setSpace(top, SpaceId.APPLICATIONS)
        state.updateApplicationsQuery(top, "Alpha")
        state.setSpace(bottom, SpaceId.APPLICATIONS)
        state.updateApplicationsQuery(bottom, "Beta")
        val topDrawer = state.applicationsState(top)
        val bottomDrawer = state.applicationsState(bottom)

        state.updateImmersiveModes(LauncherImmersiveModes(secondary = true))
        assertFalse(state.immersiveModes[top])
        assertTrue(state.immersiveModes[bottom])
        state.updateImmersiveModes(LauncherImmersiveModes(primary = true))
        assertTrue(state.immersiveModes[top])
        assertFalse(state.immersiveModes[bottom])
        assertEquals(topDrawer, state.applicationsState(top))
        assertEquals(bottomDrawer, state.applicationsState(bottom))
    }

    @Test
    fun applicationQueriesAndSelectionsAreIndependentPerSurface() {
        val state = activeSecondaryState()
        val alpha = testApp("Alpha")
        val beta = testApp("Beta")
        state.showApps(listOf(alpha, beta))
        state.setSpace(LauncherSurface.PRIMARY, SpaceId.APPLICATIONS)

        state.updateApplicationsQuery(LauncherSurface.PRIMARY, "alpha")
        state.updateApplicationsQuery(LauncherSurface.SECONDARY, "beta")

        assertEquals(listOf(alpha), state.projectedApps(LauncherSurface.PRIMARY))
        assertEquals(listOf(beta), state.projectedApps(LauncherSurface.SECONDARY))
        assertEquals(alpha.componentKey, state.selectedApp(LauncherSurface.PRIMARY)?.componentKey)
        assertEquals(beta.componentKey, state.selectedApp(LauncherSurface.SECONDARY)?.componentKey)
    }

    @Test
    fun applicationsControllerMovesBetweenSearchAndProjectedList() {
        val state = LauncherState()
        val apps = listOf(testApp("Alpha"), testApp("Beta"), testApp("Gamma"))
        state.showApps(apps)
        state.setSpace(LauncherSurface.PRIMARY, SpaceId.APPLICATIONS)
        state.updateApplicationsQuery(LauncherSurface.PRIMARY, "a")

        state.navigate(LauncherCommand.UP, LauncherSurface.PRIMARY)
        assertEquals(
            ApplicationsInteractionTarget.SEARCH,
            state.applicationsState(LauncherSurface.PRIMARY).interactionTarget
        )
        assertEquals(null, state.applicationsState(LauncherSurface.PRIMARY).pendingImeRequestRevision)

        state.navigate(LauncherCommand.DOWN, LauncherSurface.PRIMARY)
        assertEquals(
            ApplicationsInteractionTarget.LIST,
            state.applicationsState(LauncherSurface.PRIMARY).interactionTarget
        )
        state.navigate(LauncherCommand.DOWN, LauncherSurface.PRIMARY)
        assertEquals(apps[1].componentKey, state.selectedApp(LauncherSurface.PRIMARY)?.componentKey)
        state.navigate(LauncherCommand.UP, LauncherSurface.PRIMARY)
        assertEquals(apps[0].componentKey, state.selectedApp(LauncherSurface.PRIMARY)?.componentKey)
    }

    @Test
    fun applicationHomeNormalizesOnlyTargetLandingEvenWhenMovingThere() {
        val state = activeSecondaryState()
        state.showApps(listOf(testApp("Alpha"), testApp("Beta")))
        state.setSpace(LauncherSurface.SECONDARY, SpaceId.SETTINGS)
        state.updateApplicationsQuery(LauncherSurface.SECONDARY, "beta")
        state.touchSearch(LauncherSurface.SECONDARY)
        state.updateApplicationsQuery(LauncherSurface.PRIMARY, "alpha")

        state.handleHome(LauncherSurface.SECONDARY)

        assertEquals(SpaceId.APPLICATIONS, state.space(LauncherSurface.SECONDARY))
        assertEquals("", state.applicationsState(LauncherSurface.SECONDARY).query)
        assertEquals(
            ApplicationsInteractionTarget.LIST,
            state.applicationsState(LauncherSurface.SECONDARY).interactionTarget
        )
        assertEquals(null, state.applicationsState(LauncherSurface.SECONDARY).pendingImeRequestRevision)
        assertEquals("alpha", state.applicationsState(LauncherSurface.PRIMARY).query)
    }

    @Test
    fun applicationsBackUnwindsSearchThenQueryBeforeResettingListInFallback() {
        val state = LauncherState(
            primaryConfigurationInput = SpaceConfigurationInput(
                orderedSpaceIds = listOf("applications"),
                anchorSpaceId = "applications"
            )
        )
        state.showApps(listOf(testApp("Alpha"), testApp("Beta")))
        state.updateApplicationsQuery(LauncherSurface.PRIMARY, "beta")
        state.touchSearch(LauncherSurface.PRIMARY)

        val searchBack = state.handleBack(
            BackOrigin.ANDROID_SYSTEM,
            LauncherSurface.PRIMARY,
            LauncherHostRole.PRIMARY_APP_FALLBACK
        )
        assertEquals(BackOutcome.LOCAL_UNWIND, searchBack.outcome)
        assertEquals("beta", state.applicationsState(LauncherSurface.PRIMARY).query)
        assertEquals(null, state.applicationsState(LauncherSurface.PRIMARY).navigationRequest)
        assertEquals(
            ApplicationsInteractionTarget.LIST,
            state.applicationsState(LauncherSurface.PRIMARY).interactionTarget
        )

        val queryBack = state.handleBack(
            BackOrigin.ANDROID_SYSTEM,
            LauncherSurface.PRIMARY,
            LauncherHostRole.PRIMARY_APP_FALLBACK
        )
        assertEquals(BackOutcome.LOCAL_UNWIND, queryBack.outcome)
        assertEquals("", state.applicationsState(LauncherSurface.PRIMARY).query)
        assertEquals(1, state.selection(LauncherSurface.PRIMARY))
        assertEquals(null, state.applicationsState(LauncherSurface.PRIMARY).navigationRequest)

        val reset = state.handleBack(
            BackOrigin.ANDROID_SYSTEM,
            LauncherSurface.PRIMARY,
            LauncherHostRole.PRIMARY_APP_FALLBACK
        )
        assertEquals(BackOutcome.LOCAL_UNWIND, reset.outcome)
        assertFalse(reset.finishReceiver)
        assertEquals(SpaceId.APPLICATIONS, state.space(LauncherSurface.PRIMARY))
        assertEquals(0, state.selection(LauncherSurface.PRIMARY))
        assertTrue(state.applicationsState(LauncherSurface.PRIMARY).navigationRequest
            is ApplicationsNavigationRequest.ResetToTop)
    }

    @Test
    fun appsBackRequestsTopEvenWhenFirstIsAlreadySelectedAndRoutesByOrigin() {
        val state = activeSecondaryState()
        val primary = LauncherSurface.PRIMARY
        val secondary = LauncherSurface.SECONDARY
        state.setSpace(primary, SpaceId.APPLICATIONS)
        state.showApps(listOf(testApp("Alpha"), testApp("Beta")))
        state.select(primary, 1)
        state.activate(secondary)

        fun back(origin: BackOrigin) = state.handleBack(origin, primary, LauncherHostRole.PRIMARY_HOME)
        assertEquals(secondary, back(BackOrigin.SEMANTIC_INPUT).targetSurface)
        val firstRequest = state.applicationsState(secondary).navigationRequest
        assertTrue(firstRequest is ApplicationsNavigationRequest.ResetToTop)
        assertEquals(1, state.selection(primary))
        back(BackOrigin.SEMANTIC_INPUT)
        val secondRequest = state.applicationsState(secondary).navigationRequest
        assertTrue(secondRequest is ApplicationsNavigationRequest.ResetToTop && secondRequest !== firstRequest)

        assertEquals(primary, back(BackOrigin.ANDROID_SYSTEM).targetSurface)
        assertEquals(0, state.selection(primary))
        assertTrue(state.applicationsState(secondary).navigationRequest === secondRequest)
    }

    @Test
    fun appsSearchShortcutTargetsLogicalAppsAndReturnsWithoutClearingQuery() {
        val state = activeSecondaryState()
        val secondary = LauncherSurface.SECONDARY
        assertFalse(state.applicationsSearchShortcutEnabled)
        assertFalse(state.toggleApplicationsSearch())
        state.activate(secondary)
        state.navigate(LauncherCommand.UP)
        assertEquals(null, state.applicationsState(secondary).pendingImeRequestRevision)

        assertTrue(state.applicationsSearchShortcutEnabled)
        assertTrue(state.toggleApplicationsSearch())
        val revision = checkNotNull(state.applicationsState(secondary).pendingImeRequestRevision)
        state.consumeApplicationsImeRequest(secondary, revision)
        state.updateApplicationsQuery(secondary, "beta")
        assertFalse(state.toggleApplicationsSearch())
        assertEquals(ApplicationsInteractionTarget.LIST, state.applicationsState(secondary).interactionTarget)
        assertEquals("beta", state.applicationsState(secondary).query)
        assertEquals(ApplicationsState(), state.applicationsState(LauncherSurface.PRIMARY))
    }

    @Test
    fun touchUsesStableIdentityAndRejectsIneligibleSecondaryWithoutMutation() {
        val state = activeSecondaryState()
        val alpha = testApp("Alpha")
        val beta = testApp("Beta")
        state.showApps(listOf(alpha, beta))

        assertTrue(state.touchSelect(LauncherSurface.SECONDARY, beta.componentKey))
        assertEquals(LauncherSurface.SECONDARY, state.logicalFocus)
        assertEquals(beta.componentKey, state.selectedApp(LauncherSurface.SECONDARY)?.componentKey)

        state.updateDisplays(4, SecondaryDisplayPowerState.OFF)
        val before = state.applicationsState(LauncherSurface.SECONDARY)
        assertFalse(state.touchSelect(LauncherSurface.SECONDARY, alpha.componentKey))
        assertFalse(state.touchSearch(LauncherSurface.SECONDARY))
        assertEquals(before, state.applicationsState(LauncherSurface.SECONDARY))
        assertEquals(LauncherSurface.PRIMARY, state.logicalFocus)
    }

    @Test
    fun confirmInSearchRequestsImeWithoutHostEffect() {
        val state = LauncherState()
        state.showApps(listOf(testApp("Alpha")))
        state.setSpace(LauncherSurface.PRIMARY, SpaceId.APPLICATIONS)
        state.navigate(LauncherCommand.UP, LauncherSurface.PRIMARY)
        val before = state.applicationsState(LauncherSurface.PRIMARY).imeRequestRevision

        assertEquals(
            ApplicationsConfirmResult.IME_REQUESTED,
            state.confirmApplications(LauncherSurface.PRIMARY)
        )
        assertEquals(
            before + 1,
            state.applicationsState(LauncherSurface.PRIMARY).imeRequestRevision
        )
    }

    @Test
    fun shoulderNavigationPreservesQueryButCannotReplayImeRequest() {
        val state = LauncherState()
        state.showApps(listOf(testApp("Alpha"), testApp("Beta")))
        state.setSpace(LauncherSurface.PRIMARY, SpaceId.APPLICATIONS)
        state.updateApplicationsQuery(LauncherSurface.PRIMARY, "beta")
        state.touchSearch(LauncherSurface.PRIMARY)
        assertTrue(state.applicationsState(LauncherSurface.PRIMARY).pendingImeRequestRevision != null)

        state.navigate(LauncherCommand.PREVIOUS_SPACE, LauncherSurface.PRIMARY)
        state.navigate(LauncherCommand.NEXT_SPACE, LauncherSurface.PRIMARY)

        assertEquals("beta", state.applicationsState(LauncherSurface.PRIMARY).query)
        assertEquals(
            ApplicationsInteractionTarget.SEARCH,
            state.applicationsState(LauncherSurface.PRIMARY).interactionTarget
        )
        assertEquals(null, state.applicationsState(LauncherSurface.PRIMARY).pendingImeRequestRevision)
    }

    @Test
    fun logicalFocusJumpUsesIndependentSurfaceViewportCapacities() {
        val state = activeSecondaryState()
        val apps = List(12) { testApp("App$it") }
        state.showApps(apps)
        state.setSpace(LauncherSurface.PRIMARY, SpaceId.APPLICATIONS)
        val registry = ApplicationsViewportRegistry()
        val primaryOwner = registry.registerOwner(LauncherSurface.PRIMARY)
        val secondaryOwner = registry.registerOwner(LauncherSurface.SECONDARY)
        val identity = ApplicationsProjectionIdentity.of(apps.map(LauncherApp::componentKey))
        registry.activate(LauncherSurface.PRIMARY, primaryOwner)
        registry.activate(LauncherSurface.SECONDARY, secondaryOwner)
        registry.publish(
            LauncherSurface.PRIMARY,
            primaryOwner,
            stateViewport(identity, fullyVisibleRows = 2)
        )
        registry.publish(
            LauncherSurface.SECONDARY,
            secondaryOwner,
            stateViewport(identity, fullyVisibleRows = 5)
        )

        navigateFromLogicalFocus(state, LauncherCommand.RIGHT, registry)
        assertEquals(apps[1].componentKey, state.selectedApp(LauncherSurface.PRIMARY)?.componentKey)
        assertEquals(apps[0].componentKey, state.selectedApp(LauncherSurface.SECONDARY)?.componentKey)

        assertTrue(state.activate(LauncherSurface.SECONDARY))
        navigateFromLogicalFocus(state, LauncherCommand.RIGHT, registry)
        assertEquals(apps[1].componentKey, state.selectedApp(LauncherSurface.PRIMARY)?.componentKey)
        assertEquals(apps[2].componentKey, state.selectedApp(LauncherSurface.SECONDARY)?.componentKey)
    }

    @Test
    fun logicalFocusGridUsesTargetGeometryAndRejectsStaleHostOrProjection() {
        val state = activeSecondaryState()
        val top = LauncherSurface.PRIMARY
        val bottom = LauncherSurface.SECONDARY
        val apps = List(8) { testApp("App$it") }
        state.showApps(apps)
        state.setSpace(top, SpaceId.APPLICATIONS)
        state.setSpace(bottom, SpaceId.APPLICATIONS)
        state.updateAppsDrawerLayouts(
            AppsDrawerLayouts(AppsDrawerLayout.RAIL_GRID, AppsDrawerLayout.RAIL_GRID)
        )
        val registry = ApplicationsViewportRegistry()
        val topOwner = registry.registerOwner(top)
        val bottomOwner = registry.registerOwner(bottom)
        val generation = ApplicationsViewportGeneration.next()
        val projection = ApplicationsProjectionIdentity.of(apps.map(LauncherApp::componentKey))
        fun geometry(surface: LauncherSurface, columns: Int) = ApplicationsGridGeometry(
            generation, projection, state.applicationsViewportMeasurementIdentity(surface), columns
        )
        registry.activate(top, topOwner, generation)
        registry.activate(bottom, bottomOwner, generation)
        registry.publishGrid(top, topOwner, generation, geometry(top, 4))
        registry.publishGrid(bottom, bottomOwner, generation, geometry(bottom, 3))

        assertTrue(state.activate(top))
        navigateFromLogicalFocus(state, LauncherCommand.DOWN, registry)
        assertEquals(apps[4].componentKey, state.selectedApp(top)?.componentKey)
        assertEquals(
            LauncherCommand.DOWN,
            (state.applicationsState(top).navigationRequest as
                ApplicationsNavigationRequest.RevealGridSelection).direction
        )
        assertTrue(state.activate(bottom))
        navigateFromLogicalFocus(state, LauncherCommand.DOWN, registry)
        assertEquals(apps[3].componentKey, state.selectedApp(bottom)?.componentKey)

        state.updateApplicationsQuery(bottom, "App") // Same keys; old query measurement isn't current.
        navigateFromLogicalFocus(state, LauncherCommand.RIGHT, registry)
        assertEquals(apps[3].componentKey, state.selectedApp(bottom)?.componentKey)
        registry.publishGrid(bottom, bottomOwner, generation, geometry(bottom, 3))
        navigateFromLogicalFocus(state, LauncherCommand.RIGHT, registry)
        assertEquals(apps[4].componentKey, state.selectedApp(bottom)?.componentKey)
        assertEquals(
            LauncherCommand.RIGHT,
            (state.applicationsState(bottom).navigationRequest as
                ApplicationsNavigationRequest.RevealGridSelection).direction
        )

        val replacement = registry.registerOwner(bottom)
        val replacementGeneration = ApplicationsViewportGeneration.next()
        registry.activate(bottom, replacement, replacementGeneration)
        registry.publishGrid(bottom, bottomOwner, generation, geometry(bottom, 3))
        // Even an otherwise usable list observation must not drive the grid.
        registry.publish(bottom, replacement, stateViewport(projection, 2, replacementGeneration))
        navigateFromLogicalFocus(state, LauncherCommand.RIGHT, registry)
        assertEquals(apps[4].componentKey, state.selectedApp(bottom)?.componentKey)
        assertEquals(apps[4].componentKey, state.selectedApp(top)?.componentKey)
    }

    @Test
    fun gridNavigationClampsAtRowEdgesAndBackIssuesAnExplicitTopRequest() {
        fun move(index: Int, command: LauncherCommand, columns: Int = 3) =
            applicationsGridDestination(index, count = 8, columns = columns, command = command)
        assertNull(move(2, LauncherCommand.RIGHT))
        assertNull(move(3, LauncherCommand.LEFT))
        assertNull(move(2, LauncherCommand.UP))
        assertEquals(4, move(3, LauncherCommand.RIGHT))
        assertEquals(7, move(5, LauncherCommand.DOWN))
        assertNull(move(7, LauncherCommand.RIGHT))
        assertNull(move(6, LauncherCommand.DOWN))
        assertEquals(4, move(7, LauncherCommand.UP))
        assertEquals(1, move(0, LauncherCommand.DOWN, columns = 1))
        assertNull(move(0, LauncherCommand.RIGHT, columns = 1))

        val state = LauncherState()
        val top = LauncherSurface.PRIMARY
        val app = testApp("Alpha")
        state.setSpace(top, SpaceId.APPLICATIONS)
        state.showApps(listOf(app))
        state.updateAppsDrawerLayouts(AppsDrawerLayouts(primary = AppsDrawerLayout.RAIL_GRID))
        state.handleBack(BackOrigin.SEMANTIC_INPUT, top, LauncherHostRole.PRIMARY_APP_FALLBACK)
        assertEquals(app.componentKey, state.selectedApp(top)?.componentKey)
        assertTrue(state.applicationsState(top).navigationRequest is ApplicationsNavigationRequest.ResetToTop)
    }

    @Test
    fun validIdlePublicationSurvivesSameOwnerActivationAndIsConsumedByJump() {
        val state = LauncherState()
        val apps = List(6) { testApp("App$it") }
        state.showApps(apps)
        state.setSpace(LauncherSurface.PRIMARY, SpaceId.APPLICATIONS)
        val identity = ApplicationsProjectionIdentity.of(apps.map(LauncherApp::componentKey))
        val generation = ApplicationsViewportGeneration.next()
        val registry = ApplicationsViewportRegistry()
        val owner = registry.registerOwner(LauncherSurface.PRIMARY)
        val viewport = stateViewport(identity, 3, generation)

        registry.activate(LauncherSurface.PRIMARY, owner)
        registry.activate(LauncherSurface.PRIMARY, owner, generation)
        registry.publish(LauncherSurface.PRIMARY, owner, viewport, generation)
        registry.activate(LauncherSurface.PRIMARY, owner)

        navigateFromLogicalFocus(state, LauncherCommand.RIGHT, registry)
        assertEquals(apps[1].componentKey, state.selectedApp(LauncherSurface.PRIMARY)?.componentKey)
        assertEquals(null, registry.current(LauncherSurface.PRIMARY, identity))
        val request = state.applicationsState(LauncherSurface.PRIMARY)
            .navigationRequest as ApplicationsNavigationRequest.LandViewport
        assertEquals(ApplicationsViewportLanding(1, 0, apps[1].componentKey), request.landing)
        assertEquals(generation, request.generation)

        navigateFromLogicalFocus(state, LauncherCommand.RIGHT, registry)
        assertEquals(request, state.applicationsState(LauncherSurface.PRIMARY).navigationRequest)

        registry.publish(
            LauncherSurface.PRIMARY,
            owner,
            viewport.copy(visibleRows = viewport.visibleRows.map { row ->
                row.copy(componentKey = identity.componentKeys[row.index + 1], index = row.index + 1)
            }),
            generation
        )
        navigateFromLogicalFocus(state, LauncherCommand.LEFT, registry)
        assertEquals(apps[0].componentKey, state.selectedApp(LauncherSurface.PRIMARY)?.componentKey)
    }

    @Test
    fun applicationsJumpHasNoFallbackAndSearchOrNoResultsAreNoOps() {
        val state = LauncherState()
        val apps = listOf(testApp("Alpha"), testApp("Beta"), testApp("Gamma"))
        state.showApps(apps)
        state.setSpace(LauncherSurface.PRIMARY, SpaceId.APPLICATIONS)

        state.navigate(LauncherCommand.RIGHT, LauncherSurface.PRIMARY)
        assertEquals(apps[0].componentKey, state.selectedApp(LauncherSurface.PRIMARY)?.componentKey)

        val identity = ApplicationsProjectionIdentity.of(apps.map(LauncherApp::componentKey))
        val viewport = stateViewport(identity, fullyVisibleRows = 2)
        state.navigate(LauncherCommand.UP, LauncherSurface.PRIMARY)
        state.navigate(LauncherCommand.RIGHT, LauncherSurface.PRIMARY, viewport)
        assertEquals(
            ApplicationsInteractionTarget.SEARCH,
            state.applicationsState(LauncherSurface.PRIMARY).interactionTarget
        )
        assertEquals(apps[0].componentKey, state.selectedApp(LauncherSurface.PRIMARY)?.componentKey)

        state.updateApplicationsQuery(LauncherSurface.PRIMARY, "missing")
        state.navigate(LauncherCommand.DOWN, LauncherSurface.PRIMARY)
        state.navigate(LauncherCommand.RIGHT, LauncherSurface.PRIMARY, viewport)
        assertEquals(null, state.selectedApp(LauncherSurface.PRIMARY))
    }

    @Test
    fun applicationsJumpResolvesFilteredTargetByStableIdentity() {
        val state = LauncherState()
        val apps = listOf(
            testApp("Alpha"),
            testApp("Beta"),
            testApp("Betamax"),
            testApp("Gamma")
        )
        state.showApps(apps)
        state.setSpace(LauncherSurface.PRIMARY, SpaceId.APPLICATIONS)
        state.updateApplicationsQuery(LauncherSurface.PRIMARY, "beta")
        val filtered = state.projectedApps(LauncherSurface.PRIMARY)
        val identity = ApplicationsProjectionIdentity.of(filtered.map(LauncherApp::componentKey))

        state.navigate(
            LauncherCommand.RIGHT,
            LauncherSurface.PRIMARY,
            stateViewport(identity, fullyVisibleRows = 1)
        )

        assertEquals(apps[2].componentKey, state.selectedApp(LauncherSurface.PRIMARY)?.componentKey)
    }

    @Test
    fun secondaryTopologyRevisionFencesOffOnEvenWhenFinalTopologyMatches() {
        val state = LauncherState()

        state.updateDisplays(4, SecondaryDisplayPowerState.ON)
        val beforeOff = state.secondaryTopologyRevision
        state.updateDisplays(4, SecondaryDisplayPowerState.OFF)
        state.updateDisplays(4, SecondaryDisplayPowerState.ON)

        assertEquals(beforeOff + 2, state.secondaryTopologyRevision)
        assertEquals(SecondaryDisplayPowerState.ON, state.secondaryDisplayPowerState)

        state.updateSecondaryActivity(
            present = true,
            role = SecondaryActivityRole.NATIVE_SECONDARY_HOME
        )
        assertEquals(beforeOff + 2, state.secondaryTopologyRevision)
    }
}

private fun stateViewport(
    identity: ApplicationsProjectionIdentity,
    fullyVisibleRows: Int,
    generation: ApplicationsViewportGeneration = ApplicationsViewportGeneration.INITIAL
): ApplicationsViewportObservation =
    checkNotNull(
        applicationsViewportObservation(
            expectedProjection = identity,
            viewportStartOffset = 0,
            viewportEndOffset = fullyVisibleRows * 10,
            totalItemsCount = identity.size,
            visibleRows = List(fullyVisibleRows.coerceAtMost(identity.size)) { index ->
                ApplicationsVisibleRow(identity.componentKeys[index], index, index * 10, 10)
            },
            isScrollInProgress = false,
            generation = generation
        )
    )

private fun activeSecondaryState(diagnosticsAvailable: Boolean = false): LauncherState =
    LauncherState(diagnosticsAvailable).apply {
    updateDisplays(4)
    updateSecondaryActivity(true, SecondaryActivityRole.EXPLICIT_WORKSPACE)
}

private val testUser: UserHandle by lazy {
    unsafe.allocateInstance(UserHandle::class.java) as UserHandle
}

private val unsafe: Unsafe by lazy {
    Unsafe::class.java.getDeclaredField("theUnsafe")
        .apply { isAccessible = true }
        .get(null) as Unsafe
}

private fun testApp(name: String) = LauncherApp(
    label = name,
    component = unsafe.allocateInstance(ComponentName::class.java) as ComponentName,
    user = testUser,
    componentKey = "test.pkg.$name/test.$name",
    packageName = "test.pkg.$name"
)

private fun LauncherState.updateDisplays(
    displayId: Int?,
    powerState: SecondaryDisplayPowerState =
        if (displayId == null) SecondaryDisplayPowerState.UNAVAILABLE else SecondaryDisplayPowerState.ON
) {
    consumeSecondarySummary(
        secondaryTopology.copy(
            candidateDisplayId = displayId,
            candidatePowerState = if (displayId == null) SecondaryDisplayPowerState.UNAVAILABLE else powerState
        )
    )
}

private fun LauncherState.updateSecondaryActivity(present: Boolean, role: SecondaryActivityRole? = null) {
    consumeSecondarySummary(
        secondaryTopology.copy(
            activityPresent = present,
            preferredActivityRole = if (present) role else null,
            preferredHostDisplayId = if (present) secondaryDisplayId else null,
            preferredHostLifecycle = if (present) SecondaryHostLifecycle.CREATED else null
        )
    )
}
