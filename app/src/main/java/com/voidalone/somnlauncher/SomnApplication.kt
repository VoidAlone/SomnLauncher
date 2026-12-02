package com.voidalone.somnlauncher

import android.app.Application

class SomnApplication : Application() {
    val launcherSession: LauncherSession by lazy { LauncherSession(this) }
}
