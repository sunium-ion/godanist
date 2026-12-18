package io.github.suniumion.godanist.ime

import android.content.Context
import android.view.View
import android.view.WindowManager
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.view.ContextThemeWrapper
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import io.github.suniumion.godanist.R
import io.github.suniumion.godanist.mozc.MozcCandidateItem

internal class ImeCandidateDeleteDialog {

    private var activeDialog: AlertDialog? = null

    fun dismiss() {
        activeDialog?.let {
            if (it.isShowing) {
                runCatching { it.dismiss() }
            }
        }
        activeDialog = null
    }

    fun show(
        context: Context,
        anchorView: View,
        item: MozcCandidateItem,
        onConfirm: () -> Unit,
    ) {
        val token = anchorView.windowToken ?: return
        dismiss()
        val themedContext = ContextThemeWrapper(context, R.style.Theme_Godanist)
        val dialog = MaterialAlertDialogBuilder(themedContext)
            .setMessage(context.getString(R.string.candidate_delete_confirm, item.value))
            .setPositiveButton(android.R.string.ok) { _, _ -> onConfirm() }
            .setNegativeButton(android.R.string.cancel, null)
            .create()
        dialog.setOnDismissListener {
            if (activeDialog === dialog) {
                activeDialog = null
            }
        }
        dialog.window?.let { win ->
            val attrs = win.attributes
            attrs.token = token
            attrs.type = WindowManager.LayoutParams.TYPE_APPLICATION_ATTACHED_DIALOG
            win.attributes = attrs
        }
        activeDialog = dialog
        dialog.show()
    }
}
