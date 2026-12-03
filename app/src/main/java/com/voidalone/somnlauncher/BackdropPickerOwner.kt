package com.voidalone.somnlauncher

import android.content.Intent
import android.net.Uri
import android.util.Log
import androidx.activity.ComponentActivity
import androidx.activity.result.contract.ActivityResultContracts

internal interface BackdropPickerOwner {
    fun chooseBackdrop()
}

internal class BackdropPickerDelegate(
    private val activity: ComponentActivity,
    private val session: () -> LauncherSession
) : BackdropPickerOwner {
    private val launcher = activity.registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        uri?.let(::accept)
    }

    override fun chooseBackdrop() {
        launcher.launch(arrayOf("image/*"))
    }

    private fun accept(uri: Uri) {
        val durable = runCatching {
            activity.contentResolver.takePersistableUriPermission(
                uri,
                Intent.FLAG_GRANT_READ_URI_PERMISSION
            )
        }.onFailure {
            Log.w("SomnLauncher", "event=backdrop_permission_not_persisted uri=$uri", it)
        }.isSuccess
        session().acceptBackdropUri(uri.toString(), durable)
    }
}
