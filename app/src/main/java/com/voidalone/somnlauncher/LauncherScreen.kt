package com.voidalone.somnlauncher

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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private val Ink = Color(0xFF091113)
private val Panel = Color(0xFF111C20)
private val Panel2 = Color(0xFF17262B)
private val Mint = Color(0xFF72F1C8)
private val Amber = Color(0xFFFFD166)
private val Muted = Color(0xFF91A5AA)
private val Border = Color(0xFF34474D)

@Composable
fun LauncherScreen(
    state: LauncherState,
    surface: LauncherSurface,
    onSelect: (Int) -> Unit,
    onSelectAndActivate: (Int) -> Unit,
    onActivate: () -> Unit,
    onPageChange: (PageId) -> Unit,
    onRetryDiscovery: () -> Unit,
    onToggleFocus: () -> Unit,
    onToggleSecondary: () -> Unit,
    onDiagnostics: () -> Unit,
    onReactivateSecondary: () -> Unit
) {
    if (surface == LauncherSurface.SECONDARY && state.effectiveSecondaryBehavior == SecondaryBehavior.IDLE) {
        SecondaryIdleScreen(state, onReactivateSecondary)
        return
    }
    val page = state.page(surface)
    val active = state.logicalFocus == surface
    Column(Modifier.fillMaxSize().background(Ink).padding(12.dp)) {
        Row(
            Modifier.fillMaxWidth().border(1.dp, Mint).background(Panel).padding(horizontal = 10.dp, vertical = 7.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text("SOMN // ${page.title}", color = Mint, fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Bold)
            Spacer(Modifier.weight(1f))
            Text(
                "${surface.name} ${if (active) "● FOCUSED" else "○ READY"}",
                color = if (active) Amber else Muted,
                fontFamily = FontFamily.Monospace,
                fontWeight = FontWeight.Bold,
                fontSize = 12.sp
            )
        }
        Row(Modifier.fillMaxWidth().background(Panel2)) {
            PageId.entries.forEach { tab ->
                val selected = tab == page
                Text(
                    tab.title,
                    modifier = Modifier.weight(1f)
                        .background(if (selected) Color(0xFF183A34) else Color.Transparent)
                        .clickable { onPageChange(tab) }
                        .padding(vertical = 7.dp),
                    color = if (selected) Mint else Muted,
                    fontFamily = FontFamily.Monospace,
                    fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal,
                    fontSize = 11.sp
                )
            }
        }
        Text(
            state.status,
            modifier = Modifier.fillMaxWidth().background(Panel2).padding(horizontal = 10.dp, vertical = 4.dp),
            color = Muted,
            fontFamily = FontFamily.Monospace,
            fontSize = 11.sp,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        Spacer(Modifier.height(7.dp))
        Box(Modifier.weight(1f).fillMaxWidth()) {
            when (page) {
                PageId.HOME -> HomePage(state, surface, onSelectAndActivate)
                PageId.APPLICATIONS -> ApplicationsPage(
                    state,
                    surface,
                    onSelect,
                    onActivate,
                    onRetryDiscovery,
                    onToggleFocus,
                    onToggleSecondary,
                    onDiagnostics
                )
                PageId.SETTINGS -> SettingsPage(state, surface, onSelectAndActivate)
            }
        }
        Spacer(Modifier.height(7.dp))
        Text(
            "L1/R1 [/] PAGE   ↑↓ SELECT   A CONFIRM   Y FOCUS   X ACTIVE/IDLE",
            modifier = Modifier.fillMaxWidth().background(Panel2).padding(6.dp),
            color = Muted,
            fontFamily = FontFamily.Monospace,
            fontSize = 10.sp,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
private fun HomePage(state: LauncherState, surface: LauncherSurface, onSelectAndActivate: (Int) -> Unit) {
    val clock by produceState(initialValue = formatTime()) {
        while (true) {
            value = formatTime()
            delay(30_000)
        }
    }
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val wide = maxWidth >= 600.dp
        val info: @Composable () -> Unit = {
            Column(Modifier.fillMaxWidth().border(1.dp, Border).background(Panel).padding(16.dp)) {
                Text(clock, color = Mint, fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Bold, fontSize = 34.sp)
                Text(SimpleDateFormat("EEE, dd MMM yyyy", Locale.getDefault()).format(Date()), color = Muted, fontFamily = FontFamily.Monospace)
                Spacer(Modifier.height(14.dp))
                InfoLine("SURFACE", surface.name)
                InfoLine("DISPLAY", if (surface == LauncherSurface.PRIMARY) state.primaryDisplayId.toString() else secondaryDisplayLabel(state))
                InfoLine("LOGICAL FOCUS", state.logicalFocus.name)
                InfoLine("APPLICATIONS", state.apps.size.toString())
                InfoLine("SECONDARY DISPLAY", secondaryDisplayLabel(state))
                InfoLine("SECONDARY SURFACE", secondarySurfaceLabel(state))
                InfoLine("SECONDARY REQUESTED", state.requestedSecondaryBehavior.name)
                InfoLine("SECONDARY EFFECTIVE", state.effectiveSecondaryBehavior.name)
            }
        }
        val shortcuts: @Composable () -> Unit = {
            Column(Modifier.fillMaxWidth().border(1.dp, Border).background(Panel).padding(12.dp)) {
                Text("SHORTCUTS", color = Mint, fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Bold)
                Spacer(Modifier.height(8.dp))
                SelectableAction(0, state.selection(surface), "APPLICATIONS", "Browse and launch installed apps", onSelectAndActivate)
                SelectableAction(1, state.selection(surface), "SETTINGS", "Inspect shell and display state", onSelectAndActivate)
                Spacer(Modifier.height(8.dp))
                Text("Use ↑↓ + A or touch a shortcut.", color = Muted, fontFamily = FontFamily.Monospace, fontSize = 11.sp)
            }
        }
        if (wide) Row(Modifier.fillMaxSize(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Box(Modifier.weight(1.25f)) { info() }
            Box(Modifier.weight(1f)) { shortcuts() }
        } else Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            info()
            shortcuts()
        }
    }
}

@Composable
private fun ApplicationsPage(
    state: LauncherState,
    surface: LauncherSurface,
    onSelect: (Int) -> Unit,
    onActivate: () -> Unit,
    onRetryDiscovery: () -> Unit,
    onToggleFocus: () -> Unit,
    onToggleSecondary: () -> Unit,
    onDiagnostics: () -> Unit
) {
    val selected = state.selection(surface)
    val listState = rememberLazyListState()
    LaunchedEffect(selected, state.apps.size) {
        if (state.apps.isNotEmpty()) listState.animateScrollToItem(selected)
    }
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val showSidePane = maxWidth >= 600.dp
        val compact = maxHeight < 500.dp
        val list: @Composable (Modifier) -> Unit = { modifier ->
            Column(modifier.border(1.dp, Border)) {
                Row(Modifier.fillMaxWidth().background(Panel2).padding(horizontal = 10.dp, vertical = if (compact) 3.dp else 6.dp)) {
                    Text("IDX  APPLICATION", color = Muted, fontFamily = FontFamily.Monospace, fontSize = 11.sp)
                    Spacer(Modifier.weight(1f))
                    Text(state.apps.size.toString().padStart(3, '0'), color = Muted, fontFamily = FontFamily.Monospace, fontSize = 11.sp)
                }
                when {
                    state.loading && state.apps.isEmpty() -> MessagePanel("SCANNING CURRENT USER…", Amber)
                    state.error != null && state.apps.isEmpty() -> MessagePanel(
                        "ERROR // ${state.error} • TOUCH / A TO RETRY",
                        Color(0xFFFF7B7B),
                        onRetryDiscovery
                    )
                    state.apps.isEmpty() -> MessagePanel("NO LAUNCHABLE APPLICATIONS FOUND", Muted)
                    else -> LazyColumn(Modifier.fillMaxSize(), state = listState) {
                        itemsIndexed(state.apps, key = { _, app -> app.component.flattenToString() }) { index, app ->
                            val isSelected = index == selected
                            Row(
                                Modifier.fillMaxWidth()
                                    .background(if (isSelected) Color(0xFF183A34) else Color.Transparent)
                                    .border(if (isSelected) 1.dp else 0.dp, if (isSelected) Mint else Color.Transparent)
                                    .clickable { onSelect(index) }
                                    .padding(horizontal = 8.dp, vertical = if (compact) 4.dp else 7.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(if (isSelected) "▶" else " ", color = Mint, fontFamily = FontFamily.Monospace)
                                Text((index + 1).toString().padStart(3, '0'), Modifier.padding(horizontal = 7.dp), color = if (isSelected) Amber else Muted, fontFamily = FontFamily.Monospace, fontSize = 11.sp)
                                Column(Modifier.weight(1f)) {
                                    Text(app.label, color = if (isSelected) Color.White else Color(0xFFD6E0E2), fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Normal, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    if (!compact) Text(app.component.packageName, color = Muted, fontFamily = FontFamily.Monospace, fontSize = 9.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                }
                            }
                        }
                    }
                }
            }
        }
        if (showSidePane) Row(Modifier.fillMaxSize(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            list(Modifier.weight(1.6f).fillMaxHeight())
            SelectionPane(state, surface, Modifier.weight(1f).fillMaxHeight(), onActivate, onToggleFocus, onToggleSecondary, onDiagnostics)
        } else Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(7.dp)) {
            list(Modifier.weight(1f).fillMaxWidth())
            CompactSelectionBar(state, surface, onActivate)
        }
    }
}

@Composable
private fun SelectionPane(state: LauncherState, surface: LauncherSurface, modifier: Modifier, onActivate: () -> Unit, onToggleFocus: () -> Unit, onToggleSecondary: () -> Unit, onDiagnostics: () -> Unit) {
    val app = state.selectedApp(surface)
    Column(modifier.border(1.dp, Border).background(Panel).padding(10.dp)) {
        Text("SELECTION", color = Mint, fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Bold)
        Spacer(Modifier.height(6.dp))
        Text(app?.label ?: "Nothing selected", color = Color.White, fontWeight = FontWeight.Bold, maxLines = 2, overflow = TextOverflow.Ellipsis)
        Text(app?.component?.packageName ?: "—", color = Muted, fontFamily = FontFamily.Monospace, fontSize = 10.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
        Spacer(Modifier.weight(1f))
        ActionLine("OPEN", "A / ENTER", app != null, onActivate)
        ActionLine("LOGICAL FOCUS", "Y / F", true, onToggleFocus)
        ActionLine(
            when {
                state.secondaryDisplayPowerState == SecondaryDisplayPowerState.OFF -> "SECONDARY DISPLAY OFF"
                state.requestedSecondaryBehavior == SecondaryBehavior.ACTIVE -> "SET SECONDARY IDLE"
                else -> "ACTIVATE SECONDARY"
            },
            "X / P",
            state.secondaryDisplayUsable,
            onToggleSecondary
        )
        ActionLine("DIAGNOSTICS", "START / T", true, onDiagnostics)
    }
}

@Composable
private fun CompactSelectionBar(state: LauncherState, surface: LauncherSurface, onActivate: () -> Unit) {
    val app = state.selectedApp(surface)
    Row(Modifier.fillMaxWidth().border(1.dp, Border).background(Panel).padding(7.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(app?.label ?: "Nothing selected", color = Color.White, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(app?.component?.packageName ?: "—", color = Muted, fontFamily = FontFamily.Monospace, fontSize = 9.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        Box(Modifier.border(1.dp, Mint).clickable(enabled = app != null, onClick = onActivate).padding(horizontal = 16.dp, vertical = 8.dp)) {
            Text("OPEN", color = if (app != null) Mint else Muted, fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Bold)
        }
    }
}

@Composable
private fun SettingsPage(state: LauncherState, surface: LauncherSurface, onSelectAndActivate: (Int) -> Unit) {
    val selected = state.selection(surface)
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val wide = maxWidth >= 600.dp
        val statusPanel: @Composable () -> Unit = {
            Column(Modifier.fillMaxWidth().border(1.dp, Border).background(Panel).padding(12.dp)) {
                Text("SHELL STATE", color = Mint, fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Bold)
                Spacer(Modifier.height(8.dp))
                InfoLine("LOGICAL FOCUS", state.logicalFocus.name)
                InfoLine("SECONDARY DISPLAY", secondaryDisplayLabel(state))
                InfoLine("SECONDARY SURFACE", secondarySurfaceLabel(state))
                InfoLine("SECONDARY REQUESTED", state.requestedSecondaryBehavior.name)
                InfoLine("SECONDARY EFFECTIVE", state.effectiveSecondaryBehavior.name)
                InfoLine("SECONDARY POLICY", state.secondaryPolicy.name)
                InfoLine("PRIMARY PAGE", state.page(LauncherSurface.PRIMARY).title)
                InfoLine("SECONDARY PAGE", state.page(LauncherSurface.SECONDARY).title)
                Spacer(Modifier.height(10.dp))
                Text("Configuration persistence is pending. Page and selection state currently live for this launcher session.", color = Muted, fontFamily = FontFamily.Monospace, fontSize = 11.sp)
            }
        }
        val actions: @Composable () -> Unit = {
            Column(Modifier.fillMaxWidth().border(1.dp, Border).background(Panel).padding(12.dp)) {
                Text("ACTIONS", color = Mint, fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Bold)
                Spacer(Modifier.height(6.dp))
                SelectableAction(0, selected, "OPEN APPLICATIONS", "Switch this surface", onSelectAndActivate)
                SelectableAction(
                    1,
                    selected,
                    when {
                        state.secondaryDisplayPowerState == SecondaryDisplayPowerState.OFF -> "SECONDARY DISPLAY OFF"
                        state.requestedSecondaryBehavior == SecondaryBehavior.ACTIVE -> "SET SECONDARY IDLE"
                        else -> "ACTIVATE SECONDARY"
                    },
                    "Requested mode is preserved while the panel is off",
                    onSelectAndActivate
                )
                SelectableAction(2, selected, "OPEN DIAGNOSTICS", "Display and input probe", onSelectAndActivate)
            }
        }
        if (wide) Row(Modifier.fillMaxSize(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Box(Modifier.weight(1.15f)) { statusPanel() }
            Box(Modifier.weight(1f)) { actions() }
        } else Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            statusPanel()
            actions()
        }
    }
}

@Composable
private fun SecondaryIdleScreen(state: LauncherState, onReactivate: () -> Unit) {
    val clock by produceState(initialValue = formatTime()) {
        while (true) {
            value = formatTime()
            delay(30_000)
        }
    }
    Box(
        Modifier.fillMaxSize().background(Ink).clickable(onClick = onReactivate).padding(24.dp),
        contentAlignment = Alignment.Center
    ) {
        Column(
            Modifier.fillMaxWidth().border(1.dp, Border).background(Panel).padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text("SOMN // SECONDARY WORKSPACE", color = Mint, fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Bold)
            Spacer(Modifier.height(18.dp))
            Text(clock, color = Mint, fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Bold, fontSize = 44.sp)
            Text(SimpleDateFormat("EEE, dd MMM yyyy", Locale.getDefault()).format(Date()), color = Muted, fontFamily = FontFamily.Monospace)
            Spacer(Modifier.height(18.dp))
            Text(
                if (state.secondaryDisplayPowerState == SecondaryDisplayPowerState.OFF) "DISPLAY OFF (OBSERVED)" else "IDLE",
                color = Amber,
                fontFamily = FontFamily.Monospace,
                fontWeight = FontWeight.Bold
            )
            Text("${secondaryDisplayLabel(state)} • ${secondarySurfaceLabel(state)}", color = Muted, fontFamily = FontFamily.Monospace, fontSize = 11.sp)
            Text("Requested ${state.requestedSecondaryBehavior.name} • Effective ${state.effectiveSecondaryBehavior.name}", color = Muted, fontFamily = FontFamily.Monospace, fontSize = 11.sp)
            Text(
                if (state.secondaryDisplayPowerState == SecondaryDisplayPowerState.OFF) "Somn observes panel state; it does not control panel power"
                else "Touch anywhere or press X / P to reactivate",
                color = Color.White,
                fontFamily = FontFamily.Monospace,
                fontSize = 12.sp,
                modifier = Modifier.padding(top = 10.dp)
            )
        }
    }
}

@Composable
private fun SelectableAction(index: Int, selected: Int, title: String, detail: String, onSelectAndActivate: (Int) -> Unit) {
    val active = index == selected
    Row(
        Modifier.fillMaxWidth().padding(top = 3.dp).border(1.dp, if (active) Mint else Border)
            .background(if (active) Color(0xFF183A34) else Color.Transparent)
            .clickable { onSelectAndActivate(index) }.padding(8.dp)
    ) {
        Text(if (active) "▶ " else "  ", color = Mint)
        Column {
            Text(title, color = Color.White, fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Bold, fontSize = 12.sp)
            Text(detail, color = Muted, fontFamily = FontFamily.Monospace, fontSize = 10.sp)
        }
    }
}

@Composable
private fun InfoLine(label: String, value: String) {
    Row(Modifier.fillMaxWidth().padding(vertical = 2.dp)) {
        Text(label, color = Muted, fontFamily = FontFamily.Monospace, fontSize = 11.sp)
        Spacer(Modifier.weight(1f))
        Text(value, color = Color.White, fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Bold, fontSize = 11.sp)
    }
}

@Composable
private fun MessagePanel(message: String, color: Color, onClick: (() -> Unit)? = null) {
    val modifier = if (onClick == null) {
        Modifier.fillMaxSize().padding(20.dp)
    } else {
        Modifier.fillMaxSize().clickable(onClick = onClick).padding(20.dp)
    }
    Box(modifier, contentAlignment = Alignment.Center) {
        Text(message, color = color, fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Bold)
    }
}

@Composable
private fun ActionLine(label: String, binding: String, enabled: Boolean, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().padding(top = 3.dp)
            .border(1.dp, if (enabled) Color(0xFF466069) else Color(0xFF26353A))
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = 7.dp, vertical = 5.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(label, color = if (enabled) Color.White else Muted, fontFamily = FontFamily.Monospace, fontSize = 11.sp)
        Spacer(Modifier.weight(1f))
        Text(binding, color = if (enabled) Amber else Muted, fontFamily = FontFamily.Monospace, fontSize = 10.sp)
    }
}

private fun formatTime(): String = SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date())

private fun secondarySurfaceLabel(state: LauncherState): String = when {
    state.secondaryActivityRole == SecondaryActivityRole.NATIVE_SECONDARY_HOME -> "NATIVE HOME"
    state.secondaryActivityRole == SecondaryActivityRole.EXPLICIT_WORKSPACE -> "EXPLICIT WORKSPACE"
    state.fallbackPresentationPresent -> "PRESENTATION FALLBACK"
    else -> "NOT PRESENT"
}

private fun secondaryDisplayLabel(state: LauncherState): String = when (state.secondaryDisplayPowerState) {
    SecondaryDisplayPowerState.ON -> "ON (${state.secondaryDisplayId ?: "—"})"
    SecondaryDisplayPowerState.OFF -> "OFF (${state.secondaryDisplayId ?: "—"})"
    SecondaryDisplayPowerState.UNAVAILABLE -> "UNAVAILABLE"
}
