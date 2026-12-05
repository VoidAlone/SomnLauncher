package com.voidalone.somnlauncher

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow

@Composable
internal fun ApplicationsPage(
    state: LauncherState,
    applicationIconLoader: ApplicationIconLoader,
    surface: LauncherSurface,
    onSelect: (String) -> Unit,
    onActivate: () -> Unit,
    onRetryDiscovery: () -> Unit,
    onToggleFocus: () -> Unit,
    onQueryChange: (String) -> Unit,
    onSearchTouch: () -> Unit,
    onConsumeImeRequest: (Long) -> Unit,
    onTextInputActiveChanged: (Boolean) -> Unit
) {
    val applications = state.applicationsState(surface)
    val projectedApps = state.projectedApps(surface)
    val listState = rememberLazyListState()
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val showSidePane = maxWidth >= SomnDensityTokens.WideBreakpoint
        val compact = maxHeight < SomnDensityTokens.CompactHeightBreakpoint
        val list: @Composable (Modifier) -> Unit = { modifier ->
            ApplicationList(
                state = state,
                applicationIconLoader = applicationIconLoader,
                applications = applications,
                projectedApps = projectedApps,
                compact = compact,
                modifier = modifier,
                listState = listState,
                onSelect = onSelect,
                onRetryDiscovery = onRetryDiscovery,
                onQueryChange = onQueryChange,
                onSearchTouch = onSearchTouch,
                onConsumeImeRequest = onConsumeImeRequest,
                onTextInputActiveChanged = onTextInputActiveChanged
            )
        }
        if (showSidePane) {
            Row(
                Modifier.fillMaxSize(),
                horizontalArrangement = Arrangement.spacedBy(SomnSpacing.Panel)
            ) {
                list(Modifier.weight(1.6f).fillMaxHeight())
                SelectionPane(
                    state,
                    surface,
                    Modifier.weight(1f).fillMaxHeight(),
                    onActivate,
                    onToggleFocus
                )
            }
        } else {
            Column(
                Modifier.fillMaxSize(),
                verticalArrangement = Arrangement.spacedBy(SomnSpacing.Standard)
            ) {
                list(Modifier.weight(1f).fillMaxWidth())
                CompactSelectionBar(state, surface, onActivate)
            }
        }
    }
}

@Composable
private fun ApplicationList(
    state: LauncherState,
    applicationIconLoader: ApplicationIconLoader,
    applications: ApplicationsState,
    projectedApps: List<LauncherApp>,
    compact: Boolean,
    modifier: Modifier,
    listState: LazyListState,
    onSelect: (String) -> Unit,
    onRetryDiscovery: () -> Unit,
    onQueryChange: (String) -> Unit,
    onSearchTouch: () -> Unit,
    onConsumeImeRequest: (Long) -> Unit,
    onTextInputActiveChanged: (Boolean) -> Unit
) {
    val selectedIndex = projectedApps.indexOfFirst {
        it.componentKey == applications.selectedComponentKey
    }
    LaunchedEffect(applications.selectedComponentKey, selectedIndex, projectedApps.size) {
        if (selectedIndex >= 0) listState.animateScrollToItem(selectedIndex)
    }
    Column(modifier.border(SomnBorderTokens.StandardWidth, SomnColors.Border)) {
        ApplicationSearch(
            applications = applications,
            resultCount = projectedApps.size,
            totalCount = state.apps.size,
            compact = compact,
            onQueryChange = onQueryChange,
            onSearchTouch = onSearchTouch,
            onConsumeImeRequest = onConsumeImeRequest,
            onTextInputActiveChanged = onTextInputActiveChanged
        )
        Row(
            Modifier
                .fillMaxWidth()
                .background(SomnColors.RaisedPanel)
                .padding(
                    horizontal = SomnSpacing.Panel,
                    vertical = if (compact) {
                        SomnDensityTokens.CompactListHeaderVertical
                    } else {
                        SomnDensityTokens.ListHeaderVertical
                    }
                )
        ) {
            Text(
                "IDX  APPLICATION",
                color = SomnColors.MutedText,
                fontFamily = SomnTypographyRoles.Metadata.fontFamily,
                fontSize = SomnTypographyRoles.Metadata.fontSize
            )
            Spacer(Modifier.weight(1f))
            Text(
                if (applications.query.isEmpty()) {
                    state.apps.size.toString().padStart(3, '0')
                } else {
                    "${projectedApps.size.toString().padStart(3, '0')} / " +
                        state.apps.size.toString().padStart(3, '0')
                },
                color = SomnColors.MutedText,
                fontFamily = SomnTypographyRoles.Metadata.fontFamily,
                fontSize = SomnTypographyRoles.Metadata.fontSize
            )
        }
        when {
            state.loading && state.apps.isEmpty() ->
                MessagePanel("SCANNING CURRENT USER…", SomnColors.Attention)
            state.error != null && state.apps.isEmpty() ->
                MessagePanel(
                    "ERROR // ${state.error} • TOUCH / A TO RETRY",
                    SomnColors.Error,
                    onRetryDiscovery
                )
            state.apps.isEmpty() ->
                MessagePanel("NO LAUNCHABLE APPLICATIONS FOUND", SomnColors.MutedText)
            projectedApps.isEmpty() ->
                MessagePanel("NO APPLICATIONS MATCH THIS SEARCH", SomnColors.MutedText)
            else ->
                LazyColumn(Modifier.fillMaxSize(), state = listState) {
                    items(
                        projectedApps,
                        key = LauncherApp::componentKey
                    ) { app ->
                        val catalogIndex = state.apps.indexOfFirst {
                            it.componentKey == app.componentKey
                        }.coerceAtLeast(0)
                        ApplicationRow(
                            app = app,
                            applicationIconLoader = applicationIconLoader,
                            catalogIndex = catalogIndex,
                            isSelected = app.componentKey == applications.selectedComponentKey,
                            compact = compact,
                            compactDisambiguator = if (
                                compact && projectedApps.count {
                                    it.label.equals(app.label, ignoreCase = true) &&
                                        it.packageName == app.packageName
                                } > 1
                            ) {
                                app.component.shortClassName.removePrefix(".")
                            } else {
                                null
                            },
                            onSelect = onSelect
                        )
                    }
                }
        }
    }
}

@Composable
private fun ApplicationRow(
    app: LauncherApp,
    applicationIconLoader: ApplicationIconLoader,
    catalogIndex: Int,
    isSelected: Boolean,
    compact: Boolean,
    compactDisambiguator: String?,
    onSelect: (String) -> Unit
) {
    Row(
        Modifier
            .fillMaxWidth()
            .heightIn(min = SomnApplicationRowTokens.minimumHeight(compact))
            .background(if (isSelected) SomnSelectionTokens.Background else Color.Transparent)
            .border(
                if (isSelected) SomnBorderTokens.StandardWidth else SomnBorderTokens.NoWidth,
                if (isSelected) SomnSelectionTokens.Border else Color.Transparent
            )
            .clickable { onSelect(app.componentKey) }
            .padding(
                horizontal = SomnSpacing.Comfortable,
                vertical = if (compact) {
                    SomnDensityTokens.CompactListRowVertical
                } else {
                    SomnDensityTokens.ListRowVertical
                }
            ),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            if (isSelected) "▶" else " ",
            color = SomnSelectionTokens.Indicator,
            fontFamily = SomnTypographyRoles.MonospaceBody.fontFamily
        )
        Text(
            (catalogIndex + 1).toString().padStart(3, '0'),
            Modifier.padding(horizontal = SomnSpacing.Standard),
            color = if (isSelected) SomnSelectionTokens.SelectedIndex else SomnColors.MutedText,
            fontFamily = SomnTypographyRoles.Metadata.fontFamily,
            fontSize = SomnTypographyRoles.Metadata.fontSize
        )
        ApplicationIcon(
            app = app,
            applicationIconLoader = applicationIconLoader,
            compact = compact
        )
        Spacer(Modifier.width(SomnSpacing.Comfortable))
        Column(Modifier.weight(1f)) {
            Text(
                if (compactDisambiguator == null) app.label
                else "${app.label} · $compactDisambiguator",
                color = if (isSelected) SomnColors.PrimaryText else SomnColors.ListText,
                fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Normal,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            if (!compact) {
                Text(
                    app.component.flattenToShortString(),
                    color = SomnColors.MutedText,
                    fontFamily = SomnTypographyRoles.TinyMetadata.fontFamily,
                    fontSize = SomnTypographyRoles.TinyMetadata.fontSize,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

@Composable
private fun ApplicationIcon(
    app: LauncherApp,
    applicationIconLoader: ApplicationIconLoader,
    compact: Boolean
) {
    val globalCacheEpoch = applicationIconLoader.globalCacheEpoch
    val iconSize = SomnApplicationRowTokens.iconSize(compact)
    val targetSizePx = with(LocalDensity.current) { iconSize.roundToPx() }
    val densityDpi = LocalConfiguration.current.densityDpi
    val requestIdentity = applicationIconLoader.requestIdentity(app, targetSizePx, densityDpi)

    // A new keyed group creates null state during this composition, before replacement I/O starts.
    key(requestIdentity, globalCacheEpoch) {
        ApplicationIconRequest(app, applicationIconLoader, iconSize, requestIdentity)
    }
}

@Composable
private fun ApplicationIconRequest(
    app: LauncherApp,
    applicationIconLoader: ApplicationIconLoader,
    iconSize: androidx.compose.ui.unit.Dp,
    requestIdentity: ApplicationIconCacheKey
) {
    var bitmap by remember { mutableStateOf<android.graphics.Bitmap?>(null) }
    LaunchedEffect(Unit) {
        bitmap = applicationIconLoader.load(app, requestIdentity)
    }
    val renderedBitmap = bitmap
    if (renderedBitmap == null) {
        Box(
            Modifier
                .size(iconSize)
                .background(SomnColors.RaisedPanel)
                .border(SomnBorderTokens.StandardWidth, SomnColors.Border)
        )
    } else {
        Image(
            bitmap = renderedBitmap.asImageBitmap(),
            contentDescription = null,
            contentScale = ContentScale.Fit,
            modifier = Modifier.size(iconSize)
        )
    }
}

@Composable
private fun SelectionPane(
    state: LauncherState,
    surface: LauncherSurface,
    modifier: Modifier,
    onActivate: () -> Unit,
    onToggleFocus: () -> Unit
) {
    val app = state.selectedApp(surface)
    Column(
        modifier
            .border(SomnBorderTokens.StandardWidth, SomnColors.Border)
            .background(SomnBackdropTokens.panel(LocalSomnBackdropRendered.current, configuredAlpha = 0.94f))
            .padding(SomnSpacing.Panel)
    ) {
        Text(
            "SELECTION",
            color = SomnColors.Accent,
            fontFamily = SomnTypographyRoles.PanelTitle.fontFamily,
            fontWeight = SomnTypographyRoles.PanelTitle.fontWeight
        )
        Spacer(Modifier.height(SomnSpacing.Compact))
        Text(
            app?.label ?: "Nothing selected",
            color = SomnColors.PrimaryText,
            fontWeight = FontWeight.Bold,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis
        )
        Text(
            app?.component?.flattenToShortString() ?: "—",
            color = SomnColors.MutedText,
            fontFamily = SomnTypographyRoles.SmallMetadata.fontFamily,
            fontSize = SomnTypographyRoles.SmallMetadata.fontSize,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis
        )
        Spacer(Modifier.weight(1f))
        ActionLine("OPEN", "A / ENTER", app != null, onActivate)
        ActionLine("LOGICAL FOCUS", "Y / F", true, onToggleFocus)
    }
}

@Composable
private fun CompactSelectionBar(
    state: LauncherState,
    surface: LauncherSurface,
    onActivate: () -> Unit
) {
    val app = state.selectedApp(surface)
    Row(
        Modifier
            .fillMaxWidth()
            .border(SomnBorderTokens.StandardWidth, SomnColors.Border)
            .background(SomnBackdropTokens.panel(LocalSomnBackdropRendered.current, configuredAlpha = 0.94f))
            .padding(SomnSpacing.Standard),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(Modifier.weight(1f)) {
            Text(
                app?.label ?: "Nothing selected",
                color = SomnColors.PrimaryText,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                app?.component?.flattenToShortString() ?: "—",
                color = SomnColors.MutedText,
                fontFamily = SomnTypographyRoles.TinyMetadata.fontFamily,
                fontSize = SomnTypographyRoles.TinyMetadata.fontSize,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        Box(
            Modifier
                .border(SomnBorderTokens.StandardWidth, SomnColors.Accent)
                .clickable(enabled = app != null, onClick = onActivate)
                .padding(horizontal = SomnSpacing.Spacious, vertical = SomnSpacing.Comfortable)
        ) {
            Text(
                "OPEN",
                color = if (app != null) SomnColors.Accent else SomnColors.MutedText,
                fontFamily = SomnTypographyRoles.PanelTitle.fontFamily,
                fontWeight = SomnTypographyRoles.PanelTitle.fontWeight
            )
        }
    }
}
