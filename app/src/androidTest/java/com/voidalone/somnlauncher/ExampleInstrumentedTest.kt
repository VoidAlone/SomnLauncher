package com.voidalone.somnlauncher

import android.app.ActivityOptions
import android.content.Intent
import android.hardware.display.DisplayManager
import android.os.SystemClock
import android.util.Log
import android.view.Display
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.runner.lifecycle.ActivityLifecycleMonitorRegistry
import androidx.test.runner.lifecycle.Stage

import org.junit.Test
import org.junit.runner.RunWith

import org.junit.Assert.*
import org.junit.Assume.assumeNotNull

/**
 * Instrumented test, which will execute on an Android device.
 *
 * See [testing documentation](http://d.android.com/tools/testing).
 */
@RunWith(AndroidJUnit4::class)
class ExampleInstrumentedTest {
    @Test
    fun useAppContext() {
        // Context of the app under test.
        val appContext = InstrumentationRegistry.getInstrumentation().targetContext
        assertEquals("com.voidalone.somnlauncher", appContext.packageName)
    }

    @Test
    fun displayTestActivityLaunchesOnSecondaryDisplay() {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val context = instrumentation.targetContext
        val target = context.getSystemService(DisplayManager::class.java).displays
            .firstOrNull { it.displayId != Display.DEFAULT_DISPLAY && it.isValid }
        assumeNotNull(target)
        target!!

        val options = ActivityOptions.makeBasic().apply { launchDisplayId = target.displayId }
        context.startActivity(
            Intent(context, SecondaryWorkspaceActivity::class.java)
                .setAction(ACTION_EXPLICIT_SECONDARY_WORKSPACE)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            options.toBundle()
        )
        instrumentation.waitForIdleSync()
        SystemClock.sleep(250)

        context.startActivity(
            Intent(context, DisplayTestActivity::class.java)
                .putExtra("requested_display_id", target.displayId)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP),
            options.toBundle()
        )
        instrumentation.waitForIdleSync()
        SystemClock.sleep(500)

        var actualDisplayId: Int? = null
        var workspaceDisplayId: Int? = null
        instrumentation.runOnMainSync {
            val activities = Stage.entries
                .asSequence()
                .flatMap { ActivityLifecycleMonitorRegistry.getInstance().getActivitiesInStage(it).asSequence() }
                .distinct()
                .toList()
            actualDisplayId = activities
                .filterIsInstance<DisplayTestActivity>()
                .firstOrNull()
                ?.display
                ?.displayId
            workspaceDisplayId = activities
                .filterIsInstance<SecondaryWorkspaceActivity>()
                .firstOrNull()
                ?.display
                ?.displayId
        }
        assertEquals(target.displayId, workspaceDisplayId)
        assertEquals(target.displayId, actualDisplayId)
    }

    @Test
    fun diagnosticsLaunchDoesNotReparentSecondaryWorkspace() {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val context = instrumentation.targetContext
        val target = context.getSystemService(DisplayManager::class.java).displays
            .firstOrNull { it.displayId != Display.DEFAULT_DISPLAY && it.isValid }
        assumeNotNull(target)
        target!!

        val options = ActivityOptions.makeBasic().apply { launchDisplayId = target.displayId }
        context.startActivity(
            Intent(context, SecondaryWorkspaceActivity::class.java)
                .setAction(ACTION_EXPLICIT_SECONDARY_WORKSPACE)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP),
            options.toBundle()
        )
        instrumentation.waitForIdleSync()
        SystemClock.sleep(250)
        (context.applicationContext as SomnApplication).launcherSession.openDiagnostics()
        instrumentation.waitForIdleSync()
        SystemClock.sleep(500)

        var workspaceDisplayId: Int? = null
        var diagnosticsDisplayId: Int? = null
        var workspaceTaskId: Int? = null
        var diagnosticsTaskId: Int? = null
        instrumentation.runOnMainSync {
            val activities = Stage.entries.asSequence().filter { it != Stage.DESTROYED }
                .flatMap { ActivityLifecycleMonitorRegistry.getInstance().getActivitiesInStage(it).asSequence() }
                .distinct().toList()
            val workspace = activities.filterIsInstance<SecondaryWorkspaceActivity>().firstOrNull()
            val diagnostics = activities.filterIsInstance<DiagnosticsActivity>().firstOrNull()
            workspaceDisplayId = workspace?.display?.displayId
            diagnosticsDisplayId = diagnostics?.display?.displayId
            workspaceTaskId = workspace?.taskId
            diagnosticsTaskId = diagnostics?.taskId
        }
        assertEquals(target.displayId, workspaceDisplayId)
        assertEquals(Display.DEFAULT_DISPLAY, diagnosticsDisplayId)
        assertNotNull(workspaceTaskId)
        assertNotNull(diagnosticsTaskId)
        assertNotEquals(workspaceTaskId, diagnosticsTaskId)
        Log.i(
            "SomnDiagnosticsTest",
            "event=diagnostics_task_isolation workspaceDisplayId=$workspaceDisplayId workspaceTaskId=$workspaceTaskId " +
                "diagnosticsDisplayId=$diagnosticsDisplayId diagnosticsTaskId=$diagnosticsTaskId"
        )
    }
}
