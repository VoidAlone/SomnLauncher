package com.voidalone.somnlauncher

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp

@Composable
internal fun ApplicationSearch(
    modifier: Modifier,
    applications: ApplicationsState,
    resultCount: Int,
    totalCount: Int,
    compact: Boolean,
    softGrid: Boolean,
    onQueryChange: (String) -> Unit,
    onClearQuery: () -> Unit,
    onSearchTouch: () -> Unit,
    onConsumeImeRequest: (Long) -> Unit,
    onTextInputActiveChanged: (Boolean) -> Unit,
    inputSuspended: Boolean
) {
    val focusRequester = remember { FocusRequester() }
    val focusManager = LocalFocusManager.current
    val keyboardController = LocalSoftwareKeyboardController.current
    var nativeFocused by remember { mutableStateOf(false) }
    val searchTargeted =
        !inputSuspended && applications.interactionTarget == ApplicationsInteractionTarget.SEARCH

    LaunchedEffect(applications.pendingImeRequestRevision) {
        val revision = applications.pendingImeRequestRevision ?: return@LaunchedEffect
        if (searchTargeted) {
            if (!nativeFocused) focusRequester.requestFocus()
            keyboardController?.show()
        }
        onConsumeImeRequest(revision)
    }
    LaunchedEffect(searchTargeted) {
        if (!searchTargeted) {
            focusManager.clearFocus(force = true)
            keyboardController?.hide()
        }
    }
    DisposableEffect(Unit) {
        onDispose { onTextInputActiveChanged(false) }
    }

    val appearance = LocalSomnAppearance.current
    val colors = appearance.colors
    Row(
        modifier
            .heightIn(min = SomnDensityTokens.ChromeTouchTarget)
            .background(
                if (searchTargeted) colors.selection else colors.raisedPanel,
                appearance.itemShape
            )
            .border(
                SomnBorderTokens.StandardWidth,
                when {
                    searchTargeted -> colors.focusBorder
                    softGrid -> Color.Transparent
                    else -> colors.border
                },
                appearance.itemShape
            ),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Row(
            modifier = Modifier
                .weight(1f)
                .heightIn(min = SomnDensityTokens.ChromeTouchTarget)
                .pointerInput(onSearchTouch, inputSuspended) {
                    if (inputSuspended) return@pointerInput
                    awaitPointerEventScope {
                        while (true) {
                            val event = awaitPointerEvent(PointerEventPass.Initial)
                            if (event.changes.any { it.pressed && !it.previousPressed }) onSearchTouch()
                        }
                    }
                }
                .padding(
                    horizontal = SomnSpacing.Panel,
                    vertical = if (compact) SomnSpacing.Small else SomnSpacing.Compact
                ),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column {
                Text(
                    if (searchTargeted) "▶ SEARCH" else "  SEARCH",
                    color = if (searchTargeted) colors.accent else colors.mutedText,
                    fontFamily = SomnTypographyRoles.Metadata.fontFamily,
                    fontSize = SomnTypographyRoles.Metadata.fontSize,
                    lineHeight = 13.sp,
                    fontWeight = if (searchTargeted) FontWeight.Bold else FontWeight.Normal
                )
                Text(
                    "All Apps",
                    color = colors.mutedText,
                    fontFamily = SomnTypographyRoles.Metadata.fontFamily,
                    fontSize = SomnTypographyRoles.SmallMetadata.fontSize,
                    lineHeight = 12.sp,
                    maxLines = 1
                )
            }
            BasicTextField(
                value = applications.query,
                onValueChange = onQueryChange,
                enabled = searchTargeted,
                modifier = Modifier
                    .weight(1f)
                    .padding(horizontal = SomnSpacing.Standard)
                    .focusRequester(focusRequester)
                    .onFocusChanged { focusState ->
                        nativeFocused = focusState.isFocused
                        onTextInputActiveChanged(focusState.isFocused)
                    },
                textStyle = TextStyle(
                    color = colors.primaryText,
                    fontFamily = SomnTypographyRoles.MonospaceBody.fontFamily
                ),
                singleLine = true,
                cursorBrush = SolidColor(colors.accent),
                decorationBox = { innerTextField ->
                    Box {
                        if (applications.query.isEmpty()) {
                            Text(
                                "LABEL OR PACKAGE",
                                color = colors.mutedText,
                                fontFamily = SomnTypographyRoles.Metadata.fontFamily,
                                fontSize = SomnTypographyRoles.Metadata.fontSize,
                                maxLines = 1
                            )
                        }
                        innerTextField()
                    }
                }
            )
            Text(
                if (applications.query.isEmpty()) "$totalCount" else "$resultCount/$totalCount",
                color = colors.mutedText,
                fontFamily = SomnTypographyRoles.Metadata.fontFamily,
                fontSize = SomnTypographyRoles.Metadata.fontSize
            )
        }
        if (applications.query.isNotEmpty()) {
            // A sibling of the editor region: pointer-down here must not request the IME.
            Box(
                Modifier
                    .size(SomnDensityTokens.ChromeTouchTarget)
                    .focusProperties { canFocus = false }
                    .semantics { contentDescription = "Clear search" }
                    .clickable(enabled = !inputSuspended, role = Role.Button, onClick = onClearQuery),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    "×", Modifier.clearAndSetSemantics {},
                    color = colors.accent, fontSize = 22.sp
                )
            }
        }
    }
}
