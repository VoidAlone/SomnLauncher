package com.voidalone.somnlauncher

import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.PointerType
import androidx.compose.ui.input.pointer.isPrimaryPressed
import androidx.compose.ui.input.pointer.isSecondaryPressed
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics

internal enum class AppItemAction { OPEN, OPTIONS }

@Composable
internal fun Modifier.appItemActions(
    isSelected: Boolean,
    onAction: (AppItemAction) -> Unit
): Modifier {
    val dispatch by rememberUpdatedState(onAction)
    return semantics { selected = isSelected }
        // The lazy scroller cancels combinedClickable when a touch becomes a drag.
        // If it is already flinging, it consumes the initial down before the item sees it.
        .combinedClickable(
            role = Role.Button,
            onClickLabel = "Open",
            onLongClickLabel = "Options",
            onLongClick = { dispatch(AppItemAction.OPTIONS) },
            onClick = { dispatch(AppItemAction.OPEN) }
        )
        // Handle mouse buttons first in the Main pass (inner modifier). Otherwise Android's
        // combinedClickable treats a secondary button like a primary touch down.
        .pointerInput(Unit) {
            awaitEachGesture {
                val down = awaitFirstDown()
                if (down.type != PointerType.Mouse) return@awaitEachGesture
                val action = when {
                    currentEvent.buttons.isSecondaryPressed -> AppItemAction.OPTIONS
                    currentEvent.buttons.isPrimaryPressed -> AppItemAction.OPEN
                    else -> null
                }
                down.consume()
                val up = waitForUpOrCancellation()
                if (up != null && action != null) {
                    up.consume()
                    dispatch(action)
                }
            }
        }
}
