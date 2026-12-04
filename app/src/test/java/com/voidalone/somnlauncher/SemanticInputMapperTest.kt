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
        deviceId: Int = 7
    ) = NormalizedKeyInput(control, phase, repeat, time, origin, deviceId)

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
    fun directionalRepeatsRemainIntentionalButActionRepeatsDoNotActivate() {
        val mapper = SemanticInputMapper()

        assertEquals(LauncherCommand.DOWN, mapper.process(input(InputControl.DPAD_DOWN, repeat = 3)).command)
        val confirmRepeat = mapper.process(input(InputControl.BUTTON_A, repeat = 1))
        assertNull(confirmRepeat.command)
        assertTrue(confirmRepeat.consume)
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
    fun xPStartAndTAreNormalizedButUnboundAndPassThrough() {
        val mapper = SemanticInputMapper()
        listOf(
            InputControl.BUTTON_X,
            InputControl.KEY_P,
            InputControl.BUTTON_START,
            InputControl.KEY_T
        ).forEach { control ->
            assertNull(LauncherCommandBindings().command(control))
            assertFalse(mapper.process(input(control)).consume)
            assertFalse(mapper.process(input(control, phase = InputPhase.UP)).consume)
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
            InputControl.KEY_T to null
        )
        val bindings = LauncherCommandBindings()

        assertEquals(expected, InputControl.entries.associateWith(bindings::command))
    }
}
