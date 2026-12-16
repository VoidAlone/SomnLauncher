package com.voidalone.somnlauncher

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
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
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight

@Composable
internal fun ApplicationSearch(
    applications: ApplicationsState,
    resultCount: Int,
    totalCount: Int,
    compact: Boolean,
    onQueryChange: (String) -> Unit,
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

    Row(
        Modifier
            .fillMaxWidth()
            .heightIn(min = SomnDensityTokens.ChromeTouchTarget)
            .background(
                if (searchTargeted) SomnSelectionTokens.Background
                else SomnColors.RaisedPanel
            )
            .border(
                SomnBorderTokens.StandardWidth,
                if (searchTargeted) SomnSelectionTokens.Border else SomnColors.Border
            )
            .pointerInput(onSearchTouch) {
                awaitPointerEventScope {
                    while (true) {
                        val event = awaitPointerEvent(PointerEventPass.Initial)
                        if (event.changes.any { it.pressed && !it.previousPressed }) {
                            onSearchTouch()
                        }
                    }
                }
            }
            .padding(
                horizontal = SomnSpacing.Panel,
                vertical = if (compact) SomnSpacing.Small else SomnSpacing.Compact
            ),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            if (searchTargeted) "▶ SEARCH" else "  SEARCH",
            color = if (searchTargeted) SomnColors.Accent else SomnColors.MutedText,
            fontFamily = SomnTypographyRoles.Metadata.fontFamily,
            fontSize = SomnTypographyRoles.Metadata.fontSize,
            fontWeight = if (searchTargeted) FontWeight.Bold else FontWeight.Normal
        )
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
                color = SomnColors.PrimaryText,
                fontFamily = SomnTypographyRoles.MonospaceBody.fontFamily
            ),
            singleLine = true,
            cursorBrush = SolidColor(SomnColors.Accent),
            decorationBox = { innerTextField ->
                Box {
                    if (applications.query.isEmpty()) {
                        Text(
                            "LABEL OR PACKAGE",
                            color = SomnColors.MutedText,
                            fontFamily = SomnTypographyRoles.Metadata.fontFamily,
                            fontSize = SomnTypographyRoles.Metadata.fontSize
                        )
                    }
                    innerTextField()
                }
            }
        )
        Text(
            if (applications.query.isEmpty()) "$totalCount" else "$resultCount/$totalCount",
            color = SomnColors.MutedText,
            fontFamily = SomnTypographyRoles.Metadata.fontFamily,
            fontSize = SomnTypographyRoles.Metadata.fontSize
        )
    }
}
