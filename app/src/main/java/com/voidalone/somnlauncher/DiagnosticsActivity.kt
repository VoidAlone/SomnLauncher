package com.voidalone.somnlauncher

import android.app.ActivityOptions
import android.app.Presentation
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.hardware.display.DisplayManager
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.util.Log
import android.view.Display
import android.view.Gravity
import android.view.InputDevice
import android.view.InputEvent
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.TextView
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color as ComposeColor
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.voidalone.somnlauncher.ui.theme.SomnLauncherTheme
import java.util.Locale

private const val TAG = "SomnDiagnostics"

data class DisplayRecord(val id: Int, val description: String, val isSecondary: Boolean)

class DiagnosticsActivity : ComponentActivity(), DisplayManager.DisplayListener {
    private lateinit var displayManager: DisplayManager
    private var displays by mutableStateOf<List<DisplayRecord>>(emptyList())
    private var selectedDisplayId by mutableStateOf<Int?>(null)
    private var recentInput by mutableStateOf<List<String>>(emptyList())
    private var status by mutableStateOf("Starting diagnostics…")
    private var logicalFocus by mutableStateOf("PRIMARY")
    private var presentation by mutableStateOf<DiagnosticsPresentation?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        displayManager = getSystemService(DisplayManager::class.java)
        refreshDisplays("initial scan")
        enableEdgeToEdge()
        setContent {
            SomnLauncherTheme(dynamicColor = false) {
                DiagnosticsScreen(
                    displays = displays,
                    selectedDisplayId = selectedDisplayId,
                    recentInput = recentInput,
                    status = status,
                    logicalFocus = logicalFocus,
                    presentationVisible = presentation?.isShowing == true,
                    onSelect = ::selectDisplay,
                    onPrevious = { stepDisplay(-1) },
                    onNext = { stepDisplay(1) },
                    onToggleFocus = ::toggleLogicalFocus,
                    onTogglePresentation = ::togglePresentation,
                    onLaunchTest = ::launchDisplayTest
                )
            }
        }
    }

    override fun onStart() {
        super.onStart()
        displayManager.registerDisplayListener(this, Handler(Looper.getMainLooper()))
        refreshDisplays("activity started")
    }

    override fun onStop() {
        displayManager.unregisterDisplayListener(this)
        super.onStop()
    }

    override fun onDestroy() {
        presentation?.dismiss()
        presentation = null
        super.onDestroy()
    }

    override fun onDisplayAdded(displayId: Int) = refreshDisplays("display added: $displayId")
    override fun onDisplayRemoved(displayId: Int) {
        if (presentation?.display?.displayId == displayId) {
            presentation?.dismiss()
            presentation = null
        }
        refreshDisplays("display removed: $displayId")
    }
    override fun onDisplayChanged(displayId: Int) = refreshDisplays("display changed: $displayId")

    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        recordInput(describeKey(event, display?.displayId))
        if (event.action == KeyEvent.ACTION_DOWN && event.repeatCount == 0) {
            val handled = when (event.keyCode) {
                KeyEvent.KEYCODE_BUTTON_L1, KeyEvent.KEYCODE_LEFT_BRACKET -> { stepDisplay(-1); true }
                KeyEvent.KEYCODE_BUTTON_R1, KeyEvent.KEYCODE_RIGHT_BRACKET -> { stepDisplay(1); true }
                KeyEvent.KEYCODE_BUTTON_Y, KeyEvent.KEYCODE_F -> { toggleLogicalFocus(); true }
                KeyEvent.KEYCODE_BUTTON_X, KeyEvent.KEYCODE_P -> { togglePresentation(); true }
                KeyEvent.KEYCODE_BUTTON_START, KeyEvent.KEYCODE_T -> { launchDisplayTest(); true }
                else -> false
            }
            if (handled) return true
        }
        return super.dispatchKeyEvent(event)
    }

    override fun dispatchTouchEvent(event: MotionEvent): Boolean {
        recordInput(describeMotion(event, display?.displayId))
        return super.dispatchTouchEvent(event)
    }

    override fun dispatchGenericMotionEvent(event: MotionEvent): Boolean {
        recordInput(describeMotion(event, display?.displayId))
        return super.dispatchGenericMotionEvent(event)
    }

    private fun refreshDisplays(reason: String) {
        displays = displayManager.displays
            .sortedBy { it.displayId }
            .map { DisplayRecord(it.displayId, describeDisplay(it), it.displayId != Display.DEFAULT_DISPLAY) }
        val secondaryIds = displays.filter { it.isSecondary }.map { it.id }
        if (selectedDisplayId !in secondaryIds) selectedDisplayId = secondaryIds.firstOrNull()
        status = "$reason • ${displays.size} display(s) • ${secondaryIds.size} secondary"
        Log.i(TAG, "event=display_refresh reason=${reason.replace(' ', '_')} ids=${displays.map { it.id }} selected=$selectedDisplayId")
    }

    private fun selectDisplay(id: Int) {
        if (displays.any { it.id == id && it.isSecondary }) {
            selectedDisplayId = id
            status = "Selected secondary display $id"
            Log.i(TAG, "event=display_selected displayId=$id")
        } else {
            status = "Display $id is the primary display; select a secondary display"
        }
    }

    private fun stepDisplay(delta: Int) {
        val ids = displays.filter { it.isSecondary }.map { it.id }
        if (ids.isEmpty()) {
            status = "No secondary display is available"
            return
        }
        val current = ids.indexOf(selectedDisplayId).takeIf { it >= 0 } ?: 0
        selectedDisplayId = ids[(current + delta).mod(ids.size)]
        status = "Selected secondary display $selectedDisplayId"
    }

    private fun toggleLogicalFocus() {
        logicalFocus = if (logicalFocus == "PRIMARY") "SECONDARY" else "PRIMARY"
        status = "Logical launcher focus → $logicalFocus (Android window focus unchanged)"
        Log.i(TAG, "event=logical_focus value=$logicalFocus")
    }

    private fun togglePresentation() {
        presentation?.let {
            it.dismiss()
            presentation = null
            status = "Presentation dismissed"
            Log.i(TAG, "event=presentation_dismissed")
            return
        }
        val id = selectedDisplayId
        val display = id?.let(displayManager::getDisplay)
        if (display == null) {
            status = "Cannot show Presentation: no valid secondary display selected"
            Log.w(TAG, "event=presentation_failed reason=no_selected_display")
            return
        }
        try {
            val dialog = DiagnosticsPresentation(this, display, ::recordInput) {
                presentation = null
                status = "Presentation dismissed from display ${display.displayId}"
            }
            presentation = dialog
            dialog.show()
            status = "Presentation showing on display ${display.displayId}"
            Log.i(TAG, "event=presentation_shown displayId=${display.displayId}")
        } catch (error: Exception) {
            presentation = null
            status = "Presentation failed: ${error.javaClass.simpleName}: ${error.message}"
            Log.e(TAG, "event=presentation_failed displayId=$id", error)
        }
    }

    private fun launchDisplayTest() {
        val id = selectedDisplayId
        if (id == null || displayManager.getDisplay(id) == null) {
            status = "Launch failed: no valid secondary display selected"
            Log.w(TAG, "event=launch_failed reason=no_selected_display")
            return
        }
        try {
            presentation?.dismiss()
            presentation = null
            val options = ActivityOptions.makeBasic().apply { launchDisplayId = id }
            startActivity(
                Intent(this, DisplayTestActivity::class.java)
                    .putExtra("requested_display_id", id)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP),
                options.toBundle()
            )
            status = "Launch requested on display $id (verify the test window appears there)"
            Log.i(TAG, "event=launch_requested displayId=$id")
        } catch (error: Exception) {
            status = "Launch on display $id failed: ${error.javaClass.simpleName}: ${error.message}"
            Log.e(TAG, "event=launch_failed displayId=$id", error)
        }
    }

    private fun recordInput(text: String) {
        val line = "${System.currentTimeMillis() % 100000}  $text"
        recentInput = (listOf(line) + recentInput).take(12)
        Log.d(TAG, "event=input detail=${text.replace(' ', '_')}")
    }
}

@Composable
private fun DiagnosticsScreen(
    displays: List<DisplayRecord>,
    selectedDisplayId: Int?,
    recentInput: List<String>,
    status: String,
    logicalFocus: String,
    presentationVisible: Boolean,
    onSelect: (Int) -> Unit,
    onPrevious: () -> Unit,
    onNext: () -> Unit,
    onToggleFocus: () -> Unit,
    onTogglePresentation: () -> Unit,
    onLaunchTest: () -> Unit
) {
    Surface(modifier = Modifier.fillMaxSize(), color = ComposeColor(0xFF10171A)) {
        LazyColumn(
            modifier = Modifier.fillMaxSize().padding(horizontal = 16.dp, vertical = 30.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            item {
                Text("SOMN // DISPLAY + INPUT PROBE", color = ComposeColor(0xFF72F1C8), fontWeight = FontWeight.Bold, fontFamily = FontFamily.Monospace)
                Text(status, color = ComposeColor(0xFFFFD166), fontFamily = FontFamily.Monospace)
                Text("Logical focus: $logicalFocus", color = ComposeColor.White, fontWeight = FontWeight.Bold, fontFamily = FontFamily.Monospace)
            }
            item {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                    Button(onClick = onPrevious, modifier = Modifier.weight(1f)) { Text("◀ DISPLAY") }
                    Button(onClick = onNext, modifier = Modifier.weight(1f)) { Text("DISPLAY ▶") }
                }
                Spacer(Modifier.height(6.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                    Button(onClick = onToggleFocus, modifier = Modifier.weight(1f)) { Text("FOCUS [Y/F]") }
                    Button(onClick = onTogglePresentation, modifier = Modifier.weight(1f)) { Text(if (presentationVisible) "DISMISS [X/P]" else "PRESENT [X/P]") }
                }
                Spacer(Modifier.height(6.dp))
                Button(onClick = onLaunchTest, modifier = Modifier.fillMaxWidth()) { Text("LAUNCH TEST [START/T]") }
                Text("Shoulders or [ ] select • D-pad/keyboard traverses controls", color = ComposeColor(0xFFA8B8BC), fontFamily = FontFamily.Monospace)
            }
            item { SectionTitle("DISPLAYS") }
            items(displays, key = { it.id }) { display ->
                val selected = display.id == selectedDisplayId
                Column(
                    modifier = Modifier.fillMaxWidth()
                        .border(2.dp, if (selected) ComposeColor(0xFF72F1C8) else ComposeColor(0xFF405057))
                        .background(if (selected) ComposeColor(0xFF18332E) else ComposeColor(0xFF172126))
                        .clickable { onSelect(display.id) }
                        .padding(10.dp)
                ) {
                    Text(if (selected) "▶ SELECTED" else if (display.isSecondary) "  SELECTABLE" else "  PRIMARY", color = if (selected) ComposeColor(0xFF72F1C8) else ComposeColor(0xFFA8B8BC), fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Bold)
                    Text(display.description, color = ComposeColor.White, fontFamily = FontFamily.Monospace, style = MaterialTheme.typography.bodySmall)
                }
            }
            item { SectionTitle("RECENT INPUT (${recentInput.size})") }
            if (recentInput.isEmpty()) {
                item { Text("Move a stick, press a key/button, or touch the screen.", color = ComposeColor(0xFFA8B8BC), fontFamily = FontFamily.Monospace) }
            } else {
                items(recentInput) { line -> Text(line, color = ComposeColor(0xFFD7E1E4), fontFamily = FontFamily.Monospace, style = MaterialTheme.typography.bodySmall) }
            }
        }
    }
}

@Composable
private fun SectionTitle(text: String) {
    Text("── $text ──", color = ComposeColor(0xFF72F1C8), fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Bold)
}

private class DiagnosticsPresentation(
    context: Context,
    private val targetDisplay: Display,
    private val inputSink: (String) -> Unit,
    private val dismissed: () -> Unit
) : Presentation(context, targetDisplay) {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val panel = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setPadding(48, 48, 48, 48)
            setBackgroundColor(Color.rgb(0, 230, 180))
            addView(TextView(context).apply {
                text = "SECONDARY DISPLAY ACTIVE\n\nPRESENTATION // DISPLAY ${targetDisplay.displayId}"
                textSize = 34f
                gravity = Gravity.CENTER
                setTextColor(Color.BLACK)
                setTypeface(typeface, android.graphics.Typeface.BOLD)
            }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
            addView(TextView(context).apply {
                text = "Input probe is listening\nPress B / BACK / P to dismiss"
                textSize = 18f
                gravity = Gravity.CENTER
                setTextColor(Color.rgb(10, 35, 30))
            }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { topMargin = 32 })
        }
        setContentView(panel)
        setOnDismissListener { dismissed() }
    }

    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        inputSink(describeKey(event, targetDisplay.displayId))
        if (event.action == KeyEvent.ACTION_DOWN && event.keyCode in listOf(KeyEvent.KEYCODE_BACK, KeyEvent.KEYCODE_BUTTON_B, KeyEvent.KEYCODE_P)) {
            dismiss()
            return true
        }
        return super.dispatchKeyEvent(event)
    }

    override fun dispatchTouchEvent(event: MotionEvent): Boolean {
        inputSink(describeMotion(event, targetDisplay.displayId))
        return super.dispatchTouchEvent(event)
    }

    override fun dispatchGenericMotionEvent(event: MotionEvent): Boolean {
        inputSink(describeMotion(event, targetDisplay.displayId))
        return super.dispatchGenericMotionEvent(event)
    }
}

private fun describeDisplay(display: Display): String {
    val mode = display.mode
    val flags = buildList {
        if (display.flags and Display.FLAG_PRESENTATION != 0) add("PRESENTATION")
        if (display.flags and Display.FLAG_SECURE != 0) add("SECURE")
        if (display.flags and Display.FLAG_PRIVATE != 0) add("PRIVATE")
        if (display.flags and Display.FLAG_ROUND != 0) add("ROUND")
        if (display.flags and Display.FLAG_SUPPORTS_PROTECTED_BUFFERS != 0) add("PROTECTED")
    }.ifEmpty { listOf("none") }.joinToString("|")
    return buildString {
        append("id=${display.displayId}  name=${display.name}\n")
        append("state=${displayStateName(display.state)}  valid=${display.isValid}  type=${displayTypeName(displayType(display))}\n")
        append("mode=${mode.modeId} ${mode.physicalWidth}x${mode.physicalHeight} @ ${"%.2f".format(Locale.US, mode.refreshRate)}Hz  supported=${display.supportedModes.size}\n")
        append("rotation=${display.rotation}  flags=0x${display.flags.toString(16)} [$flags]")
    }
}

private fun displayStateName(state: Int) = when (state) {
    Display.STATE_OFF -> "OFF"
    Display.STATE_ON -> "ON"
    Display.STATE_DOZE -> "DOZE"
    Display.STATE_DOZE_SUSPEND -> "DOZE_SUSPEND"
    Display.STATE_ON_SUSPEND -> "ON_SUSPEND"
    Display.STATE_VR -> "VR"
    else -> "UNKNOWN($state)"
}

private fun displayTypeName(type: Int) = when (type) {
    1 -> "BUILT_IN"
    2 -> "HDMI"
    3 -> "WIFI"
    4 -> "OVERLAY"
    5 -> "VIRTUAL"
    0 -> "UNKNOWN"
    else -> "OTHER($type)"
}

// Display type and input display association are present on many Android builds but are
// not exposed by every public SDK surface. Keep the probe buildable and report unavailable.
private fun displayType(display: Display): Int = runCatching {
    Display::class.java.getMethod("getType").invoke(display) as Int
}.getOrDefault(0)

private fun inputDisplayId(event: InputEvent): String = runCatching {
    InputEvent::class.java.getMethod("getDisplayId").invoke(event)?.toString() ?: "unavailable"
}.getOrDefault("unavailable")

private fun describeKey(event: KeyEvent, receiverDisplayId: Int?): String {
    val device = InputDevice.getDevice(event.deviceId)?.name ?: "unknown"
    val action = if (event.action == KeyEvent.ACTION_DOWN) "DOWN" else if (event.action == KeyEvent.ACTION_UP) "UP" else event.action.toString()
    return "KEY $action ${KeyEvent.keyCodeToString(event.keyCode)} source=0x${event.source.toString(16)} device=${event.deviceId}:$device eventDisplay=${inputDisplayId(event)} receiverDisplay=${receiverDisplayId ?: "unavailable"}"
}

private fun describeMotion(event: MotionEvent, receiverDisplayId: Int?): String {
    val device = InputDevice.getDevice(event.deviceId)?.name ?: "unknown"
    val axes = listOf(
        MotionEvent.AXIS_X to "X", MotionEvent.AXIS_Y to "Y", MotionEvent.AXIS_Z to "Z", MotionEvent.AXIS_RZ to "RZ",
        MotionEvent.AXIS_HAT_X to "HAT_X", MotionEvent.AXIS_HAT_Y to "HAT_Y",
        MotionEvent.AXIS_LTRIGGER to "LT", MotionEvent.AXIS_RTRIGGER to "RT"
    ).mapNotNull { (axis, name) -> event.getAxisValue(axis).takeIf { kotlin.math.abs(it) > 0.01f }?.let { "$name=${"%.2f".format(Locale.US, it)}" } }
    val action = MotionEvent.actionToString(event.actionMasked)
    return "MOTION $action source=0x${event.source.toString(16)} ${axes.joinToString(" ")} device=${event.deviceId}:$device eventDisplay=${inputDisplayId(event)} receiverDisplay=${receiverDisplayId ?: "unavailable"}"
}
