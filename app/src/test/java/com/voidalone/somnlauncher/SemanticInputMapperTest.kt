package com.voidalone.somnlauncher

import android.view.InputDevice
import android.view.KeyEvent
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SemanticInputMapperTest {
    private fun input(
        control: InputControl,
        phase: InputPhase = InputPhase.DOWN,
        repeat: Int = 0,
        time: Long = 100,
        origin: InputOrigin = InputOrigin.GAMEPAD,
        deviceId: Int = 7,
        ctrlPressed: Boolean = false
    ) = NormalizedKeyInput(control, phase, repeat, time, origin, deviceId, ctrlPressed)

    @Test
    fun boundButtonDownDispatchesAndUpIsConsumedWithoutDispatch() {
        val mapper = SemanticInputMapper()

        val down = mapper.process(input(InputControl.BUTTON_A))
        val up = mapper.process(input(InputControl.BUTTON_A, phase = InputPhase.UP, time = 110))

        assertEquals(LauncherCommand.CONFIRM, down.command)
        assertTrue(down.consume)
        assertNull(up.command)
        assertTrue(up.consume)
    }

    @Test
    fun optionsKeyboardShortcutsOnlyDispatchInAppsWithoutAnActiveEditor() {
        val mapper = SemanticInputMapper()
        val menu = input(InputControl.KEY_MENU, origin = InputOrigin.KEYBOARD)
        val f10 = input(InputControl.KEY_F10, origin = InputOrigin.KEYBOARD)
        val shiftF10 = f10.copy(shiftOnly = true)

        assertFalse(mapper.process(menu).consume)
        assertFalse(mapper.process(f10, applicationsSearchShortcutEnabled = true).consume)
        for (shortcut in listOf(menu, shiftF10)) {
            assertFalse(mapper.process(
                shortcut, textInputActive = true, applicationsSearchShortcutEnabled = true
            ).consume)
            assertEquals(LauncherCommand.CONTEXT_COMMANDS, mapper.process(
                shortcut, applicationsSearchShortcutEnabled = true
            ).command)
            val repeat = mapper.process(shortcut.copy(repeatCount = 1))
            assertTrue(repeat.consume)
            assertNull(repeat.command)
            val up = mapper.process(shortcut.copy(phase = InputPhase.UP, shiftOnly = false))
            assertTrue(up.consume)
            assertNull(up.command)
        }
    }

    @Test
    fun directionalRepeatsRemainIntentionalButActionRepeatsDoNotActivate() {
        val mapper = SemanticInputMapper()

        assertEquals(LauncherCommand.DOWN, mapper.process(input(InputControl.DPAD_DOWN, repeat = 3)).command)
        val confirmRepeat = mapper.process(input(InputControl.BUTTON_A, repeat = 1))
        assertNull(confirmRepeat.command)
        assertTrue(confirmRepeat.consume)
    }

    @Test
    fun hardwareRepeatSuppressionIsScopedToHorizontalAppsNavigation() {
        val mapper = SemanticInputMapper()
        val first = mapper.process(input(InputControl.DPAD_RIGHT))
        val rightRepeat = mapper.process(input(InputControl.DPAD_RIGHT, repeat = 1))
        val leftRepeat = mapper.process(input(InputControl.DPAD_LEFT, repeat = 1))
        val downRepeat = mapper.process(input(InputControl.DPAD_DOWN, repeat = 1))

        assertFalse(first.suppressesRepeatIn(SpaceId.APPLICATIONS))
        assertTrue(rightRepeat.suppressesRepeatIn(SpaceId.APPLICATIONS))
        assertTrue(leftRepeat.suppressesRepeatIn(SpaceId.APPLICATIONS))
        assertTrue(rightRepeat.suppressesRepeatIn(SpaceId.APPLICATIONS, AppsDrawerLayout.RAIL_LIST))
        assertFalse(rightRepeat.suppressesRepeatIn(SpaceId.APPLICATIONS, AppsDrawerLayout.RAIL_GRID))
        assertFalse(leftRepeat.suppressesRepeatIn(SpaceId.APPLICATIONS, AppsDrawerLayout.RAIL_GRID))
        assertFalse(rightRepeat.suppressesRepeatIn(SpaceId.SETTINGS))
        assertFalse(downRepeat.suppressesRepeatIn(SpaceId.APPLICATIONS))
    }

    @Test
    fun orphanDirectionalUpRecoversTouchModeSwallowedDownWithoutDoublingNormalPress() {
        val mapper = SemanticInputMapper()

        val orphanUp = mapper.process(
            input(InputControl.DPAD_RIGHT, phase = InputPhase.UP, time = 100)
        )
        assertEquals(LauncherCommand.RIGHT, orphanUp.command)
        assertTrue(orphanUp.consume)
        assertFalse(orphanUp.suppressesRepeatIn(SpaceId.APPLICATIONS))

        val down = mapper.process(input(InputControl.DPAD_RIGHT, time = 200))
        val matchingUp = mapper.process(
            input(InputControl.DPAD_RIGHT, phase = InputPhase.UP, time = 210)
        )
        assertEquals(LauncherCommand.RIGHT, down.command)
        assertNull(matchingUp.command)
        assertTrue(matchingUp.consume)

        val orphanConfirmUp = mapper.process(
            input(InputControl.BUTTON_A, phase = InputPhase.UP, time = 300)
        )
        assertNull(orphanConfirmUp.command)
        assertTrue(orphanConfirmUp.consume)
    }

    @Test
    fun sameDeviceThorConfirmAndBackAliasesAreSuppressedInsideWindow() {
        val mapper = SemanticInputMapper()

        assertEquals(LauncherCommand.CONFIRM, mapper.process(input(InputControl.BUTTON_A, time = 100)).command)
        assertNull(mapper.process(input(InputControl.DPAD_CENTER, time = 180, origin = InputOrigin.DPAD)).command)
        assertEquals(
            LauncherCommand.BACK,
            mapper.process(input(InputControl.BUTTON_B, time = 500, deviceId = -1)).command
        )
        assertNull(
            mapper.process(input(InputControl.BACK, time = 620, origin = InputOrigin.KEYBOARD, deviceId = -1)).command
        )
        assertEquals(LauncherCommand.CONFIRM, mapper.process(input(InputControl.DPAD_CENTER, time = 900)).command)
    }

    @Test
    fun sameAliasPairFromDifferentDevicesIsNotSuppressed() {
        val mapper = SemanticInputMapper()

        assertEquals(
            LauncherCommand.CONFIRM,
            mapper.process(input(InputControl.BUTTON_A, time = 100, deviceId = 7)).command
        )
        assertEquals(
            LauncherCommand.CONFIRM,
            mapper.process(input(InputControl.DPAD_CENTER, time = 120, deviceId = 8)).command
        )
        assertEquals(
            LauncherCommand.BACK,
            mapper.process(input(InputControl.BUTTON_B, time = 300, deviceId = 7)).command
        )
        assertEquals(
            LauncherCommand.BACK,
            mapper.process(input(InputControl.BACK, time = 320, deviceId = 8)).command
        )
    }

    @Test
    fun keyboardControlsSharingACommandAreNeverTreatedAsThorAliases() {
        val mapper = SemanticInputMapper()

        assertEquals(LauncherCommand.CONFIRM, mapper.process(input(InputControl.BUTTON_A, time = 100)).command)
        assertEquals(LauncherCommand.CONFIRM, mapper.process(input(InputControl.ENTER, time = 120)).command)
        assertEquals(LauncherCommand.CONFIRM, mapper.process(input(InputControl.SPACE, time = 140)).command)
        assertEquals(LauncherCommand.BACK, mapper.process(input(InputControl.BUTTON_B, time = 300)).command)
        assertEquals(LauncherCommand.BACK, mapper.process(input(InputControl.ESCAPE, time = 320)).command)
    }

    @Test
    fun separateHostMappersHaveIndependentDuplicateHistory() {
        val mainHost = SemanticInputMapper()
        val secondaryHost = SemanticInputMapper()

        assertEquals(LauncherCommand.CONFIRM, mainHost.process(input(InputControl.BUTTON_A, time = 100)).command)
        assertEquals(
            LauncherCommand.CONFIRM,
            secondaryHost.process(input(InputControl.DPAD_CENTER, time = 120)).command
        )
    }

    @Test
    fun unknownDeviceIdsAreNotConflated() {
        val mapper = SemanticInputMapper()

        assertEquals(
            LauncherCommand.CONFIRM,
            mapper.process(input(InputControl.BUTTON_A, time = 100, deviceId = UNKNOWN_INPUT_DEVICE_ID)).command
        )
        assertEquals(
            LauncherCommand.CONFIRM,
            mapper.process(input(InputControl.DPAD_CENTER, time = 120, deviceId = UNKNOWN_INPUT_DEVICE_ID)).command
        )
    }

    @Test
    fun normalizedSystemBackAndSemanticBackControlsKeepDistinctOrigins() {
        val systemBack = semanticInputDispatchDecision(
            SemanticInputMapper().process(input(InputControl.BACK))
        )!!
        val controllerBack = semanticInputDispatchDecision(
            SemanticInputMapper().process(input(InputControl.BUTTON_B))
        )!!
        val escapeBack = semanticInputDispatchDecision(
            SemanticInputMapper().process(input(InputControl.ESCAPE, origin = InputOrigin.KEYBOARD))
        )!!

        assertEquals(LauncherCommand.BACK, systemBack.command)
        assertEquals(BackOrigin.ANDROID_SYSTEM, systemBack.backOrigin)
        assertEquals(BackOrigin.SEMANTIC_INPUT, controllerBack.backOrigin)
        assertEquals(BackOrigin.SEMANTIC_INPUT, escapeBack.backOrigin)
    }

    @Test
    fun normalizationKeepsIdentityAndSourceSeparateFromBindings() {
        val gamepad = AndroidKeyNormalizer.normalize(
            RawKeyInput(KeyEvent.KEYCODE_BUTTON_A, KeyEvent.ACTION_DOWN, 0, 10, InputDevice.SOURCE_GAMEPAD, 12)
        )!!
        val keyboard = AndroidKeyNormalizer.normalize(
            RawKeyInput(KeyEvent.KEYCODE_ENTER, KeyEvent.ACTION_DOWN, 0, 11, InputDevice.SOURCE_KEYBOARD)
        )!!

        assertEquals(InputControl.BUTTON_A, gamepad.control)
        assertEquals(InputOrigin.GAMEPAD, gamepad.origin)
        assertEquals(12, gamepad.deviceId)
        assertEquals(InputControl.ENTER, keyboard.control)
        assertEquals(InputOrigin.KEYBOARD, keyboard.origin)
        assertEquals(LauncherCommand.CONFIRM, LauncherCommandBindings().command(gamepad.control))
        assertEquals(LauncherCommand.CONFIRM, LauncherCommandBindings().command(keyboard.control))
    }

    @Test
    fun unboundKeysAndUnsupportedActionsPassThrough() {
        assertNull(
            AndroidKeyNormalizer.normalize(
                RawKeyInput(KeyEvent.KEYCODE_VOLUME_UP, KeyEvent.ACTION_DOWN, 0, 10)
            )
        )
        assertNull(
            AndroidKeyNormalizer.normalize(
                RawKeyInput(KeyEvent.KEYCODE_BUTTON_A, KeyEvent.ACTION_MULTIPLE, 0, 10)
            )
        )
        assertFalse(SemanticInputMapper().process(null).consume)
    }

    @Test
    fun activeTextInputGivesPrintableKeyboardBindingsToEditor() {
        val mapper = SemanticInputMapper()
        val printableControls = listOf(
            InputControl.KEY_W,
            InputControl.KEY_S,
            InputControl.KEY_A,
            InputControl.KEY_D,
            InputControl.LEFT_BRACKET,
            InputControl.RIGHT_BRACKET,
            InputControl.SPACE,
            InputControl.KEY_F,
            InputControl.KEY_P,
            InputControl.KEY_T
        )

        printableControls.forEach { control ->
            val down = mapper.process(
                input(control, origin = InputOrigin.KEYBOARD),
                textInputActive = true
            )
            val up = mapper.process(
                input(control, phase = InputPhase.UP, origin = InputOrigin.KEYBOARD),
                textInputActive = true
            )
            assertNull(control.name, down.command)
            assertFalse(control.name, down.consume)
            assertNull(control.name, up.command)
            assertFalse(control.name, up.consume)
        }
    }

    @Test
    fun activeTextInputKeepsControllerAndNonPrintableKeyboardControlsSemantic() {
        val mapper = SemanticInputMapper()

        assertEquals(
            LauncherCommand.LEFT,
            mapper.process(
                input(InputControl.DPAD_LEFT, origin = InputOrigin.DPAD),
                textInputActive = true
            ).command
        )
        assertEquals(
            LauncherCommand.CONFIRM,
            mapper.process(
                input(InputControl.BUTTON_A, origin = InputOrigin.GAMEPAD),
                textInputActive = true
            ).command
        )
        assertEquals(
            LauncherCommand.CONFIRM,
            mapper.process(
                input(InputControl.ENTER, origin = InputOrigin.KEYBOARD),
                textInputActive = true
            ).command
        )
        assertEquals(
            LauncherCommand.BACK,
            mapper.process(
                input(InputControl.ESCAPE, origin = InputOrigin.KEYBOARD),
                textInputActive = true
            ).command
        )
    }

    @Test
    fun inactiveTextInputPreservesPrintableKeyboardBindings() {
        assertEquals(
            LauncherCommand.UP,
            SemanticInputMapper().process(
                input(InputControl.KEY_W, origin = InputOrigin.KEYBOARD),
                textInputActive = false
            ).command
        )
    }

    @Test
    fun xAndStartOutsideAppsAndUnboundPTPassThrough() {
        val mapper = SemanticInputMapper()
        listOf(
            InputControl.BUTTON_X,
            InputControl.KEY_P,
            InputControl.BUTTON_START,
            InputControl.KEY_F8,
            InputControl.KEY_T
        ).forEach { control ->
            assertNull(LauncherCommandBindings().command(control))
            assertFalse(mapper.process(input(control)).consume)
            assertFalse(mapper.process(input(control, phase = InputPhase.UP)).consume)
        }
    }

    @Test
    fun startAndF8OpenAppsFolderPickerOnceEvenWithEditorActive() {
        val mapper = SemanticInputMapper()
        val shortcuts = listOf(input(InputControl.BUTTON_START), input(InputControl.KEY_F8, origin = InputOrigin.KEYBOARD))
        for (shortcut in shortcuts) {
            assertEquals(
                LauncherCommand.BROWSE_APP_FOLDERS,
                mapper.process(shortcut, textInputActive = true, applicationsSearchShortcutEnabled = true).command
            )
            assertNull(mapper.process(shortcut.copy(repeatCount = 1), applicationsSearchShortcutEnabled = true).command)
            assertTrue(mapper.process(shortcut.copy(phase = InputPhase.UP)).consume)
        }
    }

    @Test
    fun discreteTriggersCycleOnlyOnInitialDownInAppsWithoutAnEditor() {
        val mapper = SemanticInputMapper()
        for ((keyCode, command) in listOf(
            KeyEvent.KEYCODE_BUTTON_L2 to LauncherCommand.PREVIOUS_APP_COLLECTION,
            KeyEvent.KEYCODE_BUTTON_R2 to LauncherCommand.NEXT_APP_COLLECTION
        )) {
            val down = RawKeyInput(keyCode, KeyEvent.ACTION_DOWN, 0, 100, InputDevice.SOURCE_GAMEPAD, 7)
            val input = AndroidKeyNormalizer.normalize(down)
            assertFalse(mapper.process(input).consume)
            assertFalse(mapper.process(
                input, textInputActive = true, applicationsSearchShortcutEnabled = true
            ).consume)
            assertNull(mapper.process(
                AndroidKeyNormalizer.normalize(down.copy(repeatCount = 1)),
                applicationsSearchShortcutEnabled = true
            ).command)
            val press = mapper.process(input, applicationsSearchShortcutEnabled = true)
            assertEquals(command, press.command)
            assertTrue(press.consume)
            val repeat = mapper.process(AndroidKeyNormalizer.normalize(down.copy(repeatCount = 2)))
            assertNull(repeat.command)
            assertTrue(repeat.consume)
            val release = mapper.process(AndroidKeyNormalizer.normalize(down.copy(action = KeyEvent.ACTION_UP)))
            assertNull(release.command)
            assertTrue(release.consume)
        }
    }

    @Test
    fun appsSearchShortcutsOverrideEditorPassThroughWithoutStealingPlainF() {
        val mapper = SemanticInputMapper()
        val plainF = input(InputControl.KEY_F, origin = InputOrigin.KEYBOARD)
        val ctrlF = plainF.copy(ctrlPressed = true)
        assertFalse(mapper.process(ctrlF).consume)
        assertFalse(mapper.process(plainF, textInputActive = true, applicationsSearchShortcutEnabled = true).consume)
        assertEquals(
            LauncherCommand.TOGGLE_LOGICAL_FOCUS,
            mapper.process(plainF, applicationsSearchShortcutEnabled = true).command
        )
        for (shortcut in listOf(input(InputControl.BUTTON_X), ctrlF)) {
            val press = mapper.process(shortcut, textInputActive = true, applicationsSearchShortcutEnabled = true)
            assertEquals(LauncherCommand.TOGGLE_APPLICATIONS_SEARCH, press.command)
            assertTrue(press.consume)
            val repeat = mapper.process(shortcut.copy(repeatCount = 1), applicationsSearchShortcutEnabled = true)
            assertNull(repeat.command)
            assertTrue(repeat.consume)
            // Scope and Ctrl state may have changed before the key is released.
            val release = mapper.process(shortcut.copy(phase = InputPhase.UP, ctrlPressed = false))
            assertNull(release.command)
            assertTrue(release.consume)
        }
    }

    @Test
    fun currentMappingsPreserveAllRemainingBindings() {
        val expected = mapOf(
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
            InputControl.LEFT_TRIGGER to null,
            InputControl.RIGHT_TRIGGER to null,
            InputControl.BUTTON_A to LauncherCommand.CONFIRM,
            InputControl.DPAD_CENTER to LauncherCommand.CONFIRM,
            InputControl.ENTER to LauncherCommand.CONFIRM,
            InputControl.SPACE to LauncherCommand.CONFIRM,
            InputControl.BUTTON_B to LauncherCommand.BACK,
            InputControl.BACK to LauncherCommand.BACK,
            InputControl.ESCAPE to LauncherCommand.BACK,
            InputControl.BUTTON_Y to LauncherCommand.TOGGLE_LOGICAL_FOCUS,
            InputControl.KEY_F to LauncherCommand.TOGGLE_LOGICAL_FOCUS,
            InputControl.BUTTON_X to null,
            InputControl.KEY_P to null,
            InputControl.BUTTON_SELECT to LauncherCommand.CONTEXT_COMMANDS,
            InputControl.BUTTON_START to null,
            InputControl.KEY_T to null,
            InputControl.KEY_MENU to null,
            InputControl.KEY_F8 to null,
            InputControl.KEY_F10 to null
        )
        val bindings = LauncherCommandBindings()

        assertEquals(expected, InputControl.entries.associateWith(bindings::command))
    }
}
