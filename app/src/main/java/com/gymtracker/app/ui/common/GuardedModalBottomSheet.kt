package com.gymtracker.app.ui.common

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.ModalBottomSheetProperties
import androidx.compose.material3.SheetValue
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import com.gymtracker.app.R

/**
 * Shared [ModalBottomSheet] wrapper that guards against accidental swipe-down, scrim tap,
 * or system back dismissal when [isDirty] is true, presenting an explicit discard confirmation dialog.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun GuardedModalBottomSheet(
    isDirty: Boolean,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
    skipPartiallyExpanded: Boolean = true,
    containerColor: Color = MaterialTheme.colorScheme.surface,
    content: @Composable ColumnScope.(requestDismiss: () -> Unit) -> Unit
) {
    var showDiscardConfirm by remember { mutableStateOf(false) }

    val requestDismiss: () -> Unit = {
        if (isDirty) {
            showDiscardConfirm = true
        } else {
            onDismiss()
        }
    }

    val sheetState = rememberModalBottomSheetState(
        skipPartiallyExpanded = skipPartiallyExpanded,
        confirmValueChange = { targetValue ->
            if (targetValue == SheetValue.Hidden && isDirty) {
                showDiscardConfirm = true
                false
            } else {
                true
            }
        }
    )

    ModalBottomSheet(
        onDismissRequest = requestDismiss,
        sheetState = sheetState,
        containerColor = containerColor,
        properties = ModalBottomSheetProperties(shouldDismissOnBackPress = !isDirty),
        modifier = modifier
    ) {
        BackHandler(enabled = isDirty) {
            showDiscardConfirm = true
        }
        content(requestDismiss)
    }

    if (showDiscardConfirm) {
        DiscardChangesConfirmDialog(
            onDiscard = {
                showDiscardConfirm = false
                onDismiss()
            },
            onKeepEditing = {
                showDiscardConfirm = false
            }
        )
    }
}

@Composable
fun DiscardChangesConfirmDialog(
    onDiscard: () -> Unit,
    onKeepEditing: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onKeepEditing,
        title = { Text(stringResource(R.string.discard_unsaved_title)) },
        text = { Text(stringResource(R.string.discard_unsaved_body)) },
        confirmButton = {
            TextButton(onClick = onDiscard) {
                Text(
                    text = stringResource(R.string.action_discard),
                    color = MaterialTheme.colorScheme.error
                )
            }
        },
        dismissButton = {
            TextButton(onClick = onKeepEditing) {
                Text(stringResource(R.string.action_keep_editing))
            }
        }
    )
}
