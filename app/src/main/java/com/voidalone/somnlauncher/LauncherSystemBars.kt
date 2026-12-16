package com.voidalone.somnlauncher

import androidx.activity.ComponentActivity
import androidx.compose.runtime.snapshotFlow
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.core.view.doOnAttach
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.launch

/** One visibility request per preference change, scoped to this activity's window. */
internal fun ComponentActivity.bindLauncherSystemBars(state: LauncherState, surface: LauncherSurface) {
    window.decorView.doOnAttach { decor ->
        lifecycleScope.launch {
            val controller = WindowCompat.getInsetsController(window, decor)
            val bars = WindowInsetsCompat.Type.statusBars() or WindowInsetsCompat.Type.navigationBars()
            var previousBehavior: Int? = null
            // Android retains the window's request and arbitrates control on focus changes.
            // Don't re-hide for transient swipe bars, IME changes, or another window taking focus.
            snapshotFlow { state.immersiveModes[surface] }.collect { immersive ->
                if (immersive) {
                    previousBehavior = controller.systemBarsBehavior
                    controller.systemBarsBehavior =
                        WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
                    controller.hide(bars)
                } else {
                    previousBehavior?.let {
                        controller.systemBarsBehavior = it
                        controller.show(bars)
                    }
                    previousBehavior = null
                }
            }
        }
    }
}
