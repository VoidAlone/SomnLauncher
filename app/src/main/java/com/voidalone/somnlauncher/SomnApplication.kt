package com.voidalone.somnlauncher

import android.app.Application

class SomnApplication : Application() {
    private val launcherSessionDelegate = lazy { LauncherSession(this) }
    val launcherSession: LauncherSession by launcherSessionDelegate

    override fun onTrimMemory(level: Int) {
        super.onTrimMemory(level)
        val cacheShouldBeCleared =
            level == TRIM_MEMORY_RUNNING_LOW ||
                level == TRIM_MEMORY_RUNNING_CRITICAL ||
                level >= TRIM_MEMORY_BACKGROUND
        if (cacheShouldBeCleared && launcherSessionDelegate.isInitialized()) {
            launcherSession.applicationIconLoader.clear()
        }
    }

    override fun onLowMemory() {
        super.onLowMemory()
        if (launcherSessionDelegate.isInitialized()) {
            launcherSession.applicationIconLoader.clear()
        }
    }
}
