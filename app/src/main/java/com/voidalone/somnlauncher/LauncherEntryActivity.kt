package com.voidalone.somnlauncher

import android.app.ActivityOptions
import android.content.Intent
import android.os.Bundle
import android.util.Log
import android.view.Display
import androidx.activity.ComponentActivity

enum class LauncherEntryTarget { PRIMARY, SECONDARY }

data class LauncherEntryDecision(val target: LauncherEntryTarget, val reason: String)

/** Pure decision used by the short-lived LAUNCHER entry activity. */
fun decideLauncherEntryTarget(
    launchDisplayId: Int?,
    displayIsValid: Boolean,
    primaryDisplayId: Int = Display.DEFAULT_DISPLAY
): LauncherEntryDecision = when {
    launchDisplayId == null -> LauncherEntryDecision(LauncherEntryTarget.PRIMARY, "display_unavailable")
    !displayIsValid -> LauncherEntryDecision(LauncherEntryTarget.PRIMARY, "display_invalid")
    launchDisplayId == primaryDisplayId -> LauncherEntryDecision(LauncherEntryTarget.PRIMARY, "primary_display")
    else -> LauncherEntryDecision(LauncherEntryTarget.SECONDARY, "valid_non_primary_display")
}

/** Routes an icon launch without ever inflating launcher UI on the wrong display. */
class LauncherEntryActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val session = (application as SomnApplication).launcherSession
        val launchDisplayId = display?.displayId
        val launchDisplay = launchDisplayId?.let(session.displayManager::getDisplay)
        val decision = decideLauncherEntryTarget(launchDisplayId, launchDisplay?.isValid == true)

        Log.i(
            "SomnLauncher",
            "event=launcher_entry_route sourceDisplayId=${launchDisplayId ?: "unknown"} " +
                "sourceValid=${launchDisplay?.isValid == true} target=${decision.target} reason=${decision.reason}"
        )
        try {
            when (decision.target) {
                LauncherEntryTarget.PRIMARY -> {
                    val options = ActivityOptions.makeBasic().apply {
                        setLaunchDisplayId(Display.DEFAULT_DISPLAY)
                    }
                    startActivity(
                        Intent(this, MainActivity::class.java).addFlags(
                            Intent.FLAG_ACTIVITY_NEW_TASK or
                                Intent.FLAG_ACTIVITY_CLEAR_TOP or
                                Intent.FLAG_ACTIVITY_SINGLE_TOP
                        ),
                        options.toBundle()
                    )
                }
                LauncherEntryTarget.SECONDARY -> {
                    session.launchExplicitSecondaryWorkspace(
                        requireNotNull(launchDisplayId),
                        reason = "launcher_entry"
                    )
                }
            }
        } catch (error: Exception) {
            Log.e("SomnLauncher", "event=launcher_entry_failed target=${decision.target}", error)
        } finally {
            finish()
            overridePendingTransition(0, 0)
        }
    }
}
