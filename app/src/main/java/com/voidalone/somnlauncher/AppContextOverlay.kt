package com.voidalone.somnlauncher

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp

/** In the host's Compose tree; semantic input continues to arrive at the existing host. */
@Composable
internal fun AppContextOverlay(
    menu: AppContextMenu,
    actions: List<AppContextAction>,
    isEnabled: (AppContextAction) -> Boolean,
    onAction: (AppContextAction) -> Unit,
    onDismiss: () -> Unit
) {
    AppActionOverlay(menu.app.label, "App options", onDismiss) {
        for (action in actions) {
            val enabled = isEnabled(action)
            AppActionRow(
                label = if (enabled) action.title else "${action.title} (unavailable)",
                active = menu.highlighted == action && enabled,
                enabled = enabled,
                onClick = { onAction(action) }
            )
        }
    }
}

@Composable
internal fun AppActionOverlay(
    title: String,
    pane: String,
    onDismiss: () -> Unit,
    content: @Composable ColumnScope.() -> Unit
) {
    val colors = LocalSomnAppearance.current.colors
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        Box(
            Modifier
                .fillMaxSize()
                .background(Color.Black.copy(alpha = 0.65f))
                .clickable(
                    interactionSource = null,
                    indication = null,
                    onClickLabel = "Dismiss ${pane.lowercase()}",
                    onClick = onDismiss
                )
        )
        Column(
            Modifier
                .padding(SomnSpacing.Panel)
                .widthIn(max = 360.dp)
                .fillMaxWidth()
                .background(colors.raisedPanel)
                .border(SomnBorderTokens.StandardWidth, colors.border)
                .semantics { paneTitle = pane }
                .verticalScroll(rememberScrollState())
                .padding(SomnSpacing.Panel)
        ) {
            Text(
                title,
                color = colors.primaryText,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(bottom = SomnSpacing.Small)
            )
            content()
        }
    }
}

@Composable
internal fun AppActionRow(
    label: String,
    active: Boolean,
    enabled: Boolean = true,
    onClick: () -> Unit
) {
    val colors = LocalSomnAppearance.current.colors
    val bringIntoView = remember { BringIntoViewRequester() }
    LaunchedEffect(active) {
        if (active) bringIntoView.bringIntoView()
    }
    Row(
        Modifier
            .fillMaxWidth()
            .heightIn(min = SomnDensityTokens.ChromeTouchTarget)
            .bringIntoViewRequester(bringIntoView)
            .background(if (active) colors.selection else Color.Transparent)
            .border(
                SomnBorderTokens.StandardWidth,
                if (active) colors.focusBorder else colors.border
            )
            .semantics { selected = active }
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = SomnSpacing.Standard),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(if (active) "▶ " else "  ", color = colors.accent)
        Text(label, color = if (enabled) colors.primaryText else colors.mutedText)
    }
}
