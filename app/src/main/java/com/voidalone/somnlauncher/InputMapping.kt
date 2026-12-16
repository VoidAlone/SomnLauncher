package com.voidalone.somnlauncher

import android.view.InputDevice
import android.view.KeyEvent

enum class InputPhase { DOWN, UP }

enum class InputOrigin { KEYBOARD, DPAD, GAMEPAD, OTHER }

/** Stable logical identity produced from Android key details before command bindings are applied. */
enum class InputControl {
    DPAD_UP, DPAD_DOWN, DPAD_LEFT, DPAD_RIGHT,
    KEY_W, KEY_S, KEY_A, KEY_D,
    LEFT_SHOULDER, RIGHT_SHOULDER, LEFT_BRACKET, RIGHT_BRACKET,
    LEFT_TRIGGER, RIGHT_TRIGGER,
    BUTTON_A, DPAD_CENTER, ENTER, SPACE,
    BUTTON_B, BACK, ESCAPE,
    BUTTON_Y, KEY_F, BUTTON_X, KEY_P,
    BUTTON_SELECT, BUTTON_START, KEY_T,
    KEY_MENU, KEY_F8, KEY_F10
}

data class RawKeyInput(
    val keyCode: Int,
    val action: Int,
    val repeatCount: Int,
    val eventTime: Long,
    val source: Int = 0,
    val deviceId: Int = UNKNOWN_INPUT_DEVICE_ID,
    val ctrlPressed: Boolean = false,
    val shiftOnly: Boolean = false
)

data class NormalizedKeyInput(
    val control: InputControl,
    val phase: InputPhase,
    val repeatCount: Int,
    val eventTime: Long,
    val origin: InputOrigin,
    val deviceId: Int,
    val ctrlPressed: Boolean = false,
    val shiftOnly: Boolean = false
)

const val UNKNOWN_INPUT_DEVICE_ID = Int.MIN_VALUE

object AndroidKeyNormalizer {
    fun normalize(event: KeyEvent): NormalizedKeyInput? = normalize(
        RawKeyInput(
            event.keyCode, event.action, event.repeatCount, event.eventTime, event.source,
            event.deviceId,
            ctrlPressed = event.hasModifiers(KeyEvent.META_CTRL_ON),
            shiftOnly = event.hasModifiers(KeyEvent.META_SHIFT_ON)
        )
    )

    fun normalize(event: RawKeyInput): NormalizedKeyInput? {
        val control = when (event.keyCode) {
            KeyEvent.KEYCODE_DPAD_UP -> InputControl.DPAD_UP
            KeyEvent.KEYCODE_DPAD_DOWN -> InputControl.DPAD_DOWN
            KeyEvent.KEYCODE_DPAD_LEFT -> InputControl.DPAD_LEFT
            KeyEvent.KEYCODE_DPAD_RIGHT -> InputControl.DPAD_RIGHT
            KeyEvent.KEYCODE_W -> InputControl.KEY_W
            KeyEvent.KEYCODE_S -> InputControl.KEY_S
            KeyEvent.KEYCODE_A -> InputControl.KEY_A
            KeyEvent.KEYCODE_D -> InputControl.KEY_D
            KeyEvent.KEYCODE_BUTTON_L1 -> InputControl.LEFT_SHOULDER
            KeyEvent.KEYCODE_BUTTON_R1 -> InputControl.RIGHT_SHOULDER
            KeyEvent.KEYCODE_BUTTON_L2 -> InputControl.LEFT_TRIGGER
            KeyEvent.KEYCODE_BUTTON_R2 -> InputControl.RIGHT_TRIGGER
            KeyEvent.KEYCODE_LEFT_BRACKET -> InputControl.LEFT_BRACKET
            KeyEvent.KEYCODE_RIGHT_BRACKET -> InputControl.RIGHT_BRACKET
            KeyEvent.KEYCODE_BUTTON_A -> InputControl.BUTTON_A
            KeyEvent.KEYCODE_DPAD_CENTER -> InputControl.DPAD_CENTER
            KeyEvent.KEYCODE_ENTER -> InputControl.ENTER
            KeyEvent.KEYCODE_SPACE -> InputControl.SPACE
            KeyEvent.KEYCODE_BUTTON_B -> InputControl.BUTTON_B
            KeyEvent.KEYCODE_BACK -> InputControl.BACK
            KeyEvent.KEYCODE_ESCAPE -> InputControl.ESCAPE
            KeyEvent.KEYCODE_BUTTON_Y -> InputControl.BUTTON_Y
            KeyEvent.KEYCODE_F -> InputControl.KEY_F
            KeyEvent.KEYCODE_BUTTON_X -> InputControl.BUTTON_X
            KeyEvent.KEYCODE_P -> InputControl.KEY_P
            KeyEvent.KEYCODE_BUTTON_SELECT -> InputControl.BUTTON_SELECT
            KeyEvent.KEYCODE_BUTTON_START -> InputControl.BUTTON_START
            KeyEvent.KEYCODE_T -> InputControl.KEY_T
            KeyEvent.KEYCODE_MENU -> InputControl.KEY_MENU
            KeyEvent.KEYCODE_F8 -> InputControl.KEY_F8
            KeyEvent.KEYCODE_F10 -> InputControl.KEY_F10
            else -> return null
        }
        val phase = when (event.action) {
            KeyEvent.ACTION_DOWN -> InputPhase.DOWN
            KeyEvent.ACTION_UP -> InputPhase.UP
            else -> return null
        }
        return NormalizedKeyInput(
            control = control,
            phase = phase,
            repeatCount = event.repeatCount.coerceAtLeast(0),
            eventTime = event.eventTime,
            origin = when {
                event.source and InputDevice.SOURCE_GAMEPAD == InputDevice.SOURCE_GAMEPAD -> InputOrigin.GAMEPAD
                event.source and InputDevice.SOURCE_DPAD == InputDevice.SOURCE_DPAD -> InputOrigin.DPAD
                event.source and InputDevice.SOURCE_KEYBOARD == InputDevice.SOURCE_KEYBOARD -> InputOrigin.KEYBOARD
                else -> InputOrigin.OTHER
            },
            deviceId = event.deviceId,
            ctrlPressed = event.ctrlPressed,
            shiftOnly = event.shiftOnly
        )
    }
}

/** Current fixed bindings; normalized controls can later be rebound without changing Android decoding. */
class LauncherCommandBindings(
    private val bindings: Map<InputControl, LauncherCommand> = defaultBindings
) {
    fun command(control: InputControl): LauncherCommand? = bindings[control]

    companion object {
        val defaultBindings = mapOf(
            InputControl.DPAD_UP to LauncherCommand.UP,
            InputControl.KEY_W to LauncherCommand.UP,
            InputControl.DPAD_DOWN to LauncherCommand.DOWN,
            InputControl.KEY_S to LauncherCommand.DOWN,
            InputControl.DPAD_LEFT to LauncherCommand.LEFT,
            InputControl.KEY_A to LauncherCommand.LEFT,
            InputControl.DPAD_RIGHT to LauncherCommand.RIGHT,
            InputControl.KEY_D to LauncherCommand.RIGHT,
            InputControl.LEFT_SHOULDER to LauncherCommand.PREVIOUS_SPACE,
            InputControl.LEFT_BRACKET to LauncherCommand.PREVIOUS_SPACE,
            InputControl.RIGHT_SHOULDER to LauncherCommand.NEXT_SPACE,
            InputControl.RIGHT_BRACKET to LauncherCommand.NEXT_SPACE,
            InputControl.BUTTON_A to LauncherCommand.CONFIRM,
            InputControl.DPAD_CENTER to LauncherCommand.CONFIRM,
            InputControl.ENTER to LauncherCommand.CONFIRM,
            InputControl.SPACE to LauncherCommand.CONFIRM,
            InputControl.BUTTON_B to LauncherCommand.BACK,
            InputControl.BACK to LauncherCommand.BACK,
            InputControl.ESCAPE to LauncherCommand.BACK,
            InputControl.BUTTON_Y to LauncherCommand.TOGGLE_LOGICAL_FOCUS,
            InputControl.KEY_F to LauncherCommand.TOGGLE_LOGICAL_FOCUS,
            // X, Ctrl+F, Start and F8 are scoped bindings in SemanticInputMapper.
            InputControl.BUTTON_SELECT to LauncherCommand.CONTEXT_COMMANDS
        )
    }
}

data class SemanticInputResult(
    val command: LauncherCommand?,
    val consume: Boolean,
    val control: InputControl?,
    val isHardwareRepeat: Boolean = false
)

internal fun LauncherCommand.isApplicationsViewportJump(space: SpaceId): Boolean =
    space == SpaceId.APPLICATIONS && (this == LauncherCommand.LEFT || this == LauncherCommand.RIGHT)

internal fun SemanticInputResult.suppressesRepeatIn(
    space: SpaceId,
    drawerLayout: AppsDrawerLayout = AppsDrawerLayout.CURRENT
): Boolean = drawerLayout != AppsDrawerLayout.RAIL_GRID &&
    isHardwareRepeat && command?.isApplicationsViewportJump(space) == true

data class SemanticInputDispatchDecision(
    val command: LauncherCommand,
    val backOrigin: BackOrigin? = null
)

/** Keeps system Back identity distinct from semantic B/Escape after normalization and binding. */
fun semanticInputDispatchDecision(input: SemanticInputResult): SemanticInputDispatchDecision? {
    val command = input.command ?: return null
    return when {
        input.control == InputControl.BACK ->
            SemanticInputDispatchDecision(LauncherCommand.BACK, BackOrigin.ANDROID_SYSTEM)
        command == LauncherCommand.BACK ->
            SemanticInputDispatchDecision(command, BackOrigin.SEMANTIC_INPUT)
        else -> SemanticInputDispatchDecision(command)
    }
}

/**
 * Host-local semantic policy. It consumes bound key-up events, permits directional repeats,
 * blocks action repeats, and suppresses Thor's near-simultaneous A/center and B/back aliases.
 * [UNKNOWN_INPUT_DEVICE_ID] never deduplicates; Android's real virtual device ID (-1) may
 * deduplicate only an exact documented alias pair from that same virtual device.
 */
class SemanticInputMapper(
    private val bindings: LauncherCommandBindings = LauncherCommandBindings(),
    private val duplicateWindowMs: Long = 180
) {
    private var lastCommand: LauncherCommand? = null
    private var lastControl: InputControl? = null
    private var lastEventTime = Long.MIN_VALUE
    private var lastDeviceId = UNKNOWN_INPUT_DEVICE_ID
    private val pressedControls = mutableSetOf<Pair<Int, InputControl>>()
    private val pressedAppsShortcuts = mutableSetOf<Pair<Int, InputControl>>()

    fun process(
        event: KeyEvent,
        textInputActive: Boolean = false,
        applicationsSearchShortcutEnabled: Boolean = false
    ): SemanticInputResult =
        process(AndroidKeyNormalizer.normalize(event), textInputActive, applicationsSearchShortcutEnabled)

    fun process(
        input: NormalizedKeyInput?,
        textInputActive: Boolean = false,
        applicationsSearchShortcutEnabled: Boolean = false
    ): SemanticInputResult {
        input ?: return SemanticInputResult(null, consume = false, control = null)
        val pressedControl = input.deviceId to input.control
        if (input.phase == InputPhase.UP) {
            if (pressedAppsShortcuts.remove(pressedControl)) {
                return SemanticInputResult(null, consume = true, control = input.control)
            }
        } else if (input.repeatCount > 0 && pressedControl in pressedAppsShortcuts) {
            return SemanticInputResult(null, consume = true, control = input.control)
        } else {
            // The IME/window may have taken the previous key-up after focus changed.
            pressedAppsShortcuts.remove(pressedControl)
        }
        if (input.control == InputControl.KEY_MENU || input.control == InputControl.KEY_F10) {
            val opensOptions = input.control == InputControl.KEY_MENU || input.shiftOnly
            if (applicationsSearchShortcutEnabled && !textInputActive && opensOptions &&
                input.phase == InputPhase.DOWN && input.repeatCount == 0
            ) {
                pressedAppsShortcuts += pressedControl
                return SemanticInputResult(LauncherCommand.CONTEXT_COMMANDS, true, input.control)
            }
            return SemanticInputResult(null, consume = false, control = input.control)
        }
        val searchShortcut = input.control == InputControl.BUTTON_X ||
            (input.control == InputControl.KEY_F && input.origin == InputOrigin.KEYBOARD && input.ctrlPressed)
        val collectionShortcut = when (input.control) {
            InputControl.LEFT_TRIGGER -> LauncherCommand.PREVIOUS_APP_COLLECTION
            InputControl.RIGHT_TRIGGER -> LauncherCommand.NEXT_APP_COLLECTION
            else -> null
        }
        val folderPickerShortcut = input.control == InputControl.BUTTON_START ||
            input.control == InputControl.KEY_F8
        if (searchShortcut || folderPickerShortcut || collectionShortcut != null) {
            if (!applicationsSearchShortcutEnabled || (collectionShortcut != null && textInputActive)) {
                return SemanticInputResult(null, consume = false, control = input.control)
            }
            val firstDown = input.phase == InputPhase.DOWN && input.repeatCount == 0
            if (firstDown) pressedAppsShortcuts += pressedControl
            return SemanticInputResult(
                when {
                    !firstDown -> null
                    searchShortcut -> LauncherCommand.TOGGLE_APPLICATIONS_SEARCH
                    else -> collectionShortcut ?: LauncherCommand.BROWSE_APP_FOLDERS
                },
                consume = true,
                control = input.control
            )
        }
        if (textInputActive && input.origin == InputOrigin.KEYBOARD && input.control.isPrintableKeyboardControl()) {
            return SemanticInputResult(null, consume = false, control = input.control)
        }
        val command = bindings.command(input.control)
            ?: return SemanticInputResult(null, consume = false, control = input.control)
        val directional = command == LauncherCommand.UP ||
            command == LauncherCommand.DOWN ||
            command == LauncherCommand.LEFT ||
            command == LauncherCommand.RIGHT
        if (input.phase == InputPhase.UP) {
            val observedDown = pressedControls.remove(pressedControl)
            if (!observedDown && directional) {
                return SemanticInputResult(command, consume = true, control = input.control)
            }
            return SemanticInputResult(null, consume = true, control = input.control)
        }
        pressedControls += pressedControl

        if (!directional && input.repeatCount > 0) {
            return SemanticInputResult(null, consume = true, control = input.control)
        }

        val duplicateAlias = command == lastCommand &&
            isThorAliasPair(lastControl, input.control, command) &&
            input.deviceId != UNKNOWN_INPUT_DEVICE_ID && input.deviceId == lastDeviceId &&
            input.eventTime - lastEventTime in 0..duplicateWindowMs
        if (duplicateAlias) return SemanticInputResult(null, consume = true, control = input.control)

        lastCommand = command
        lastControl = input.control
        lastEventTime = input.eventTime
        lastDeviceId = input.deviceId
        return SemanticInputResult(
            command, consume = true, control = input.control, isHardwareRepeat = input.repeatCount > 0
        )
    }

    private fun isThorAliasPair(
        previous: InputControl?,
        current: InputControl,
        command: LauncherCommand
    ): Boolean {
        val pair = setOf(previous, current)
        return (command == LauncherCommand.CONFIRM &&
            pair == setOf(InputControl.BUTTON_A, InputControl.DPAD_CENTER)) ||
            (command == LauncherCommand.BACK &&
                pair == setOf(InputControl.BUTTON_B, InputControl.BACK))
    }
}

/**
 * Keyboard characters belong to the native editor while it owns focus. Controller and D-pad
 * controls continue through Somn's semantic bindings even when a search editor is active.
 */
private fun InputControl.isPrintableKeyboardControl(): Boolean = when (this) {
    InputControl.KEY_W,
    InputControl.KEY_S,
    InputControl.KEY_A,
    InputControl.KEY_D,
    InputControl.LEFT_BRACKET,
    InputControl.RIGHT_BRACKET,
    InputControl.SPACE,
    InputControl.KEY_F,
    InputControl.KEY_P,
    InputControl.KEY_T -> true
    else -> false
}
