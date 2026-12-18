package com.voidalone.somnlauncher

import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.flow.first

private const val ALL_APPS = "All Apps"
private const val ALL_APPS_KEY = 1

@Composable
internal fun AppsCollectionStrip(
    state: LauncherState,
    surface: LauncherSurface,
    applications: ApplicationsState
) {
    val folders = state.appFolders
    val entries = remember(folders) { listOf(null) + folders }
    val style = state.folderStripStyles[surface]
    val plainLabels = state.launcherThemes[surface] == LauncherTheme.SOFT
    val activeFolder = applications.folderName.takeIf { applications.folderSearch == null }
    val selectedIndex = folders.indexOfFirst { it.name == activeFolder } + 1
    val stripState = rememberLazyListState()
    LaunchedEffect(style, activeFolder, selectedIndex) {
        val layout = snapshotFlow { stripState.layoutInfo }.first {
            it.totalItemsCount == entries.size && it.viewportEndOffset > it.viewportStartOffset
        }
        val item = layout.visibleItemsInfo.firstOrNull {
            it.index == selectedIndex && it.key == (activeFolder ?: ALL_APPS_KEY)
        }
        if (item == null || item.offset < layout.viewportStartOffset ||
            item.offset + item.size > layout.viewportEndOffset
        ) stripState.scrollToItem(selectedIndex)
    }

    val appearance = LocalSomnAppearance.current
    Column(
        Modifier.fillMaxWidth().padding(horizontal = SomnSpacing.Compact, vertical = SomnSpacing.Small),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        LazyRow(
            Modifier.fillMaxWidth().height(SomnDensityTokens.ChromeTouchTarget).selectableGroup(),
            state = stripState,
            horizontalArrangement = Arrangement.spacedBy(
                if (style == FolderStripStyle.LABELS) SomnSpacing.Standard else SomnSpacing.Small,
                Alignment.CenterHorizontally
            )
        ) {
            items(entries, key = { it?.name ?: ALL_APPS_KEY }) { folder ->
                val name = folder?.name
                val label = name ?: ALL_APPS
                val selected = activeFolder == name
                val onSelect = { state.touchChooseAppCollection(surface, name) }
                val onOptions = name?.let { { state.touchOpenAppFolderActions(surface, it) } }
                if (style == FolderStripStyle.LABELS) {
                    AppsCollectionItem(
                        label, selected, chip = true, plainLabel = plainLabels,
                        onSelect = onSelect, onOptions = onOptions
                    )
                } else {
                    FolderStripIconTab(name, label, selected, style, onSelect, onOptions)
                }
            }
        }
        if (style == FolderStripStyle.ADAPTIVE_DOTS) {
            Text(
                activeFolder ?: ALL_APPS,
                Modifier.padding(bottom = SomnSpacing.Small).clearAndSetSemantics {},
                color = appearance.colors.accent,
                fontSize = 12.sp,
                letterSpacing = 1.5.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
internal fun Modifier.appCollectionTab(
    selected: Boolean,
    onSelect: () -> Unit,
    onOptions: (() -> Unit)?,
    accessibleLabel: String? = null
): Modifier = semantics {
    this.selected = selected
    if (accessibleLabel != null) contentDescription = accessibleLabel
}.combinedClickable(
    interactionSource = null,
    indication = somnItemIndication(),
    role = Role.Tab,
    onLongClickLabel = if (onOptions != null) "Folder options" else null,
    onLongClick = onOptions,
    onClick = onSelect
).mouseItemClicks(onPrimaryClick = onSelect, onSecondaryClick = onOptions)

@Composable
private fun FolderStripIconTab(
    name: String?,
    label: String,
    selected: Boolean,
    style: FolderStripStyle,
    onSelect: () -> Unit,
    onOptions: (() -> Unit)?
) {
    val appearance = LocalSomnAppearance.current
    val colors = appearance.colors
    val tint = if (selected) colors.accent else colors.mutedText
    val compactTab = style == FolderStripStyle.COMPACT_TABS
    val touchTarget = SomnDensityTokens.ChromeTouchTarget
    Box(
        Modifier
            .widthIn(min = touchTarget, max = if (compactTab) 120.dp else touchTarget)
            .fillMaxHeight()
            .appCollectionTab(selected, onSelect, onOptions, accessibleLabel = label),
        contentAlignment = Alignment.Center
    ) {
        if (compactTab) {
            Column(
                Modifier.padding(horizontal = SomnSpacing.Small)
                    .clearAndSetSemantics {},
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                FolderStripIcon(name, tint)
                Text(
                    if (name == null) "All" else label,
                    color = tint,
                    fontSize = 11.sp,
                    lineHeight = 13.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Box(
                    Modifier.size(width = 20.dp, height = 2.dp)
                        .background(if (selected) tint else Color.Transparent, appearance.itemShape)
                )
            }
        } else if (style == FolderStripStyle.ADAPTIVE_DOTS && !selected) {
            Box(Modifier.size(6.dp).background(tint, CircleShape))
        } else {
            Box(
                Modifier.size(34.dp).then(
                    if (selected) Modifier.background(colors.selection, CircleShape) else Modifier
                ),
                contentAlignment = Alignment.Center
            ) {
                FolderStripIcon(name, tint)
            }
        }
    }
}

@Composable
private fun FolderStripIcon(name: String?, tint: Color) {
    Icon(
        painterResource(folderStripIcon(name)), contentDescription = null,
        modifier = Modifier.size(18.dp), tint = tint
    )
}

internal fun folderStripIcon(name: String?): Int = when (name?.trim()?.lowercase()) {
    null -> R.drawable.ic_folder_strip_all
    "game", "games", "gaming", "emu", "emulation", "emulators", "retro" -> R.drawable.ic_folder_strip_games
    "media", "music", "video", "videos", "movies" -> R.drawable.ic_folder_strip_media
    "utilities", "utility", "utils", "tools", "util" -> R.drawable.ic_folder_strip_utilities
    "system", "settings" -> R.drawable.ic_folder_strip_system
    else -> R.drawable.ic_folder_strip_folder
}
