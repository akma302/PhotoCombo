package com.combo.ui.common

import androidx.compose.runtime.Composable
import com.combo.ui.common.designsystem.components.PcButton
import com.combo.ui.common.designsystem.components.PcButtonVariant
import com.combo.ui.common.designsystem.components.PcDialog
import com.combo.ui.common.designsystem.primitives.PcText

@Composable
fun ConfirmLibraryDeletion(
    description: String,
    onDismiss: () -> Unit,
    multiple: Boolean = false,
    onConfirm: () -> Unit,
) {
    val action = if (multiple) "Delete originals" else "Delete original"
    PcDialog(
        "$action?", onDismiss, dismissOnClickOutside = false,
        actions = {
            PcButton("Cancel", onDismiss, variant = PcButtonVariant.Ghost)
            PcButton(action, onConfirm, variant = PcButtonVariant.DangerFilled)
        },
    ) {
        PcText("$description All links to deleted originals will be removed from your catalogs.")
    }
}
