package com.voidalone.somnlauncher

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.input.ImeAction

@Composable
internal fun AppFolderOverlay(
    picker: AppFolderPicker,
    folders: List<AppFolder>,
    onDraftChange: (String) -> Unit,
    onTextInputActiveChanged: (Boolean) -> Unit,
    onChoice: (AppFolderChoice) -> Unit,
    onDismiss: () -> Unit
) {
    val colors = LocalSomnAppearance.current.colors
    val draft = picker.draft
    val title = when {
        picker.page == AppFolderPage.MANAGE -> "Manage folders"
        picker.page == AppFolderPage.ACTIONS -> picker.folderName.orEmpty()
        picker.page == AppFolderPage.RENAME -> "Rename folder"
        picker.page == AppFolderPage.DELETE -> "Delete folder?"
        draft != null -> "New folder"
        picker.app != null -> "Add ${picker.app.label} to folder"
        else -> "App folders"
    }
    AppActionOverlay(title, "App folders", onDismiss) {
        picker.error?.let { Text(it, color = colors.error) }
        if (picker.saving) Text("Saving…", color = colors.mutedText)
        if (draft == null) {
            if (picker.page == AppFolderPage.MANAGE && folders.isEmpty()) {
                Text("No folders to manage", color = colors.mutedText)
            }
            if (picker.page == AppFolderPage.DELETE) {
                Text(
                    "Delete “${picker.folderName}”? Apps stay in All Apps and other folders.",
                    color = colors.primaryText
                )
            }
            picker.choices(folders).forEachIndexed { index, choice ->
                val label = when (choice) {
                    AppFolderChoice.AllApps -> "All Apps"
                    is AppFolderChoice.Folder -> choice.name
                    AppFolderChoice.NewFolder -> "New folder…"
                    AppFolderChoice.Manage -> "Manage folders…"
                    AppFolderChoice.Rename -> "Rename…"
                    AppFolderChoice.Delete -> "Delete…"
                    AppFolderChoice.ConfirmDelete -> "Delete folder"
                    AppFolderChoice.Cancel -> if (picker.page == AppFolderPage.DELETE) "Cancel" else "Back"
                    AppFolderChoice.Save -> return@forEachIndexed
                }
                AppActionRow(label, index == picker.highlighted, !picker.saving) { onChoice(choice) }
            }
        } else {
            val focusRequester = remember { FocusRequester() }
            val keyboard = LocalSoftwareKeyboardController.current
            LaunchedEffect(Unit) {
                focusRequester.requestFocus()
                keyboard?.show()
            }
            DisposableEffect(Unit) {
                onDispose {
                    keyboard?.hide()
                    onTextInputActiveChanged(false)
                }
            }
            OutlinedTextField(
                value = draft,
                onValueChange = onDraftChange,
                modifier = Modifier.fillMaxWidth()
                    .focusRequester(focusRequester)
                    .onFocusChanged { onTextInputActiveChanged(it.isFocused) },
                label = { Text("Folder name") },
                singleLine = true,
                readOnly = picker.saving,
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                keyboardActions = KeyboardActions(onDone = { onChoice(AppFolderChoice.Save) })
            )
            val saveLabel = if (picker.page == AppFolderPage.RENAME) "Rename  ·  A" else "Create and add  ·  A"
            AppActionRow(saveLabel, active = false, enabled = !picker.saving) {
                onChoice(AppFolderChoice.Save)
            }
            AppActionRow("Cancel  ·  B", active = false, enabled = !picker.saving) {
                onChoice(AppFolderChoice.Cancel)
            }
        }
    }
}
