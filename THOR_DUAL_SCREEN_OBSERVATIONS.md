# AYN Thor Dual-Screen Observations

This document records behavior observed on physical AYN Thor hardware while developing Somn Launcher. It distinguishes confirmed device behavior from probe limitations and working hypotheses.

All `com.example.somnlauncher` identities below are legacy values retained as captured pre-migration device evidence. The current package is `com.voidalone.somnlauncher`.

On 2026-12-02 the current package was installed side-by-side, explicitly selected as HOME with user approval, and validated on both displays. After approval, the legacy app and test packages were removed. Android continued resolving HOME to `com.voidalone.somnlauncher/.MainActivity`; one current primary Home and one current native secondary Home remained, and the OEM panel mode was not changed.

## Test environment

- Device: AYN Thor (`kalama`)
- ADB serial: `74e327cc`
- Android: 13 / API 33
- Device build: `eng.Thor.20260206.163241`
- Probe package: `com.example.somnlauncher`
- Probe log tag: `SomnDiagnostics`
- Initial test date: 2026-11-30

## Display topology

Android exposes both panels as independent logical displays in display group 0.

### Display 0 — Built-in Screen

- Android display ID: `0`
- Physical mode: 1080 x 1920
- Observed landscape viewport: 1920 x 1080
- Supported refresh rates: approximately 60 Hz and 120 Hz
- Display type: internal
- Layer stack: 0
- Touch viewport: internal

### Display 4 — Screen-2

- Android display ID: `4`
- Physical mode: 1080 x 1240
- Observed landscape viewport: 1240 x 1080
- Supported refresh rates: approximately 60 Hz and 120 Hz
- Display type: internal
- Layer stack: 4
- Includes `FLAG_PRESENTATION`
- Touch viewport is described by the input system as external, despite the display itself being an internal panel

Both displays support independent windows and activity stacks. During testing, Argosy remained active on display 0 while Somn activities were active on display 4.

Display IDs should not be treated as permanently stable identifiers. Production code should discover displays and classify them from current properties rather than hard-coding display 4.

## Touch input

The two touch controllers are independently associated with their physical displays.

| Input device | Android mapping |
| --- | --- |
| `fts_ts` (device 7 during testing) | Internal touchscreen mapped to display 0 |
| `fts_ts_3` (device 6 during testing) | External-classified touchscreen mapped to display 4 |

Touch events received by an activity on display 4 came from `fts_ts_3` and were correctly delivered to the display-4 window.

Input device numeric IDs may change after reboot or reconnection and must not be persisted as identifiers.

## Controller input

The connected controller appeared as `Xbox Wireless Controller`. Android reported no associated display for it.

Observed routing behavior:

- While `MainActivity` was on display 0 and a `Presentation` was visible on display 4, controller events continued to arrive at the display-0 activity.
- After a real activity was launched on display 4 and received Android focus, controller events arrived at a display-4 window.
- Therefore controller routing follows Android window/display focus rather than a fixed physical-display association.

The controller produces overlapping raw representations:

- D-pad directions produce both joystick hat-axis motion (`HAT_X` / `HAT_Y`) and D-pad key events.
- A produces both `KEYCODE_BUTTON_A` and `KEYCODE_DPAD_CENTER`.
- B can produce both `KEYCODE_BUTTON_B` and `KEYCODE_BACK`.
- Triggers produce analog axis values and button events.

Somn should normalize raw events into semantic commands and avoid acting twice on equivalent events. Compose controls appeared to activate once for tested A presses, but application-level command handling should not depend on that incidental behavior.

The D-pad hat motion must still be passed to Android's default generic-motion handler. Android synthesizes the D-pad `KeyEvent`s after that handoff. Returning `true` directly from `dispatchGenericMotionEvent` swallowed the hat event and disabled the physical D-pad, while the analog stick continued to work. Somn therefore observes digital navigation through synthesized key events but does not consume the precursor hat motion itself.

On Android 13, the probe could not retrieve an event's display ID through the attempted public/reflection path. The updated probe instead records the display ID of the window that received the event (`receiverDisplay`).

## Secondary-display Presentation

A standard Android `Presentation` can be shown successfully on display 4.

Confirmed behavior:

- Showing and dismissing the presentation works.
- Display 4 advertises `FLAG_PRESENTATION`.
- Showing the presentation does not transfer controller input away from the primary activity on display 0.

This is promising for Somn's secondary launcher surface: the primary activity can retain Android focus, receive controller commands, and route those commands to primary or secondary launcher state according to Somn's explicit logical focus.

The first presentation attempt failed because of a probe bug: a constructor parameter was shadowed by Android's nullable `Presentation.display` property during `onCreate`. This was fixed by retaining the target `Display` explicitly. It was not a Thor or OEM limitation.

## Targeted activity launching

`ActivityOptions.setLaunchDisplayId(4)` successfully launched `DisplayTestActivity` on display 4.

The probe recorded:

```text
requestedDisplayId=4 actualDisplayId=4
```

This confirms that an ordinary application can request activity placement on the Thor's secondary display without privileged access, at least for the tested in-app activity.

### Task/back-stack behavior

The initial test activity shared the launcher's task and affinity. Launching it on display 4 caused Android to move or reparent the associated task/back stack to display 4. Returning from the test activity resumed `MainActivity` on display 4, and repeated tests produced duplicate `MainActivity` records in that task.

This is currently attributed to the probe's task configuration, not to an inability to launch cleanly on the second display.

Follow-up validation on 2026-11-30 resolved the in-app task-isolation issue:

- `DisplayTestActivity` was given affinity `com.example.somnlauncher.displaytest` and started with `FLAG_ACTIVITY_NEW_TASK | FLAG_ACTIVITY_CLEAR_TOP`.
- Logcat reported `requestedDisplayId=4 actualDisplayId=4`.
- `dumpsys activity` showed the test alone in its own task on display 4, while the original Somn launcher/diagnostics task remained associated with display 0 rather than being reparented.
- The launcher's secondary `Presentation` must be dismissed before/while launching onto display 4; otherwise its overlay window can visually cover the correctly placed activity. Somn now does this automatically.
- Third-party launch behavior remains to be tested manually.

## Architectural implications

Current evidence supports this model:

1. Keep the main launcher activity anchored to its current display.
2. Render Somn's secondary launcher UI with a `Presentation` or equivalent display-scoped surface.
3. Receive controller input centrally while Somn owns focus.
4. Translate raw input into semantic commands.
5. Maintain primary/secondary logical focus explicitly in launcher state.
6. Update either display from that shared state without transferring Android window focus within the launcher.
7. Launch third-party applications as separate tasks using `ActivityOptions.setLaunchDisplayId()`.
8. Accept that controller routing may move to a launched third-party activity when Android gives that activity focus.

## Known constraints

- Somn cannot globally intercept controller input while an unrelated application owns focus.
- OEM behavior may differ for third-party packages, unusual activity launch modes, screen power transitions, or apps that disallow secondary-display launching.
- Display and input device numeric IDs may change.
- A successful launch request does not guarantee every third-party application will behave correctly on the secondary display.
- Physical testing remains necessary; ADB state alone cannot describe visual glitches, timing, or user-perceived focus behavior completely.

## Next tests

- Launch several third-party applications on each display and record success, fallback, and task behavior.
- Exercise touch on both panels while a presentation is active.
- Verify logical-focus navigation updates the intended surface without Android focus transfer.
- Test display sleep/wake, lid or hinge transitions, rotation, and 60/120 Hz changes.
- Observe behavior when one panel is disabled or unavailable.
- Test keyboard routing independently from controller routing.
- Determine whether a presentation survives launcher pause/resume and external activity launches reliably.
- Record OEM-specific failures and relevant system log messages.

## Launcher vertical-slice validation (2026-11-30)

- A Compose `Presentation` rendered the shared application browser correctly on logical display 4 / physical 1240x1080 panel.
- Touch on display 4 activated the launcher's Diagnostics action and opened `DiagnosticsActivity` on the display-0 Somn task.
- With `MainActivity` retaining Android focus, injected Y then D-pad Down commands changed logical focus to `SECONDARY` and advanced only the secondary selection. The display-4 screenshot showed `SECONDARY • ACTIVE` and the new selected app.
- Without broad package visibility, `LauncherApps` returned only four current-user launchable apps. Declaring `QUERY_ALL_PACKAGES` increased discovery to 58 launchable activities, excluding Somn itself. Launcher apps are an intended use case for this permission, although distribution through an app store may require a policy declaration.
- The final debug build installed non-destructively and launched explicitly on display 0. No arbitrary third-party app was launched during automated checks.

## Default-HOME validation (2026-11-30)

After the user selected Somn as the Android Home application:

- Somn's `MainActivity` became the display-0 home task as expected.
- Because Somn did not yet advertise `android.intent.category.SECONDARY_HOME`, Android repeatedly started `com.android.launcher3/.secondarydisplay.SecondaryDisplayLauncher` as the display-4 home activity.
- The device has multiple installed `SECONDARY_HOME` candidates, including Launcher3, Argosy, and several third-party launchers. Android selected Launcher3 as the fallback in this test.
- Somn's display-4 `Presentation` remained a window layered over that separate secondary-home task rather than becoming the actual display-4 home owner.

This explains the confusing secondary toggle: dismissing Somn's `Presentation` correctly marked the Somn secondary surface hidden and returned logical focus to primary, but the physical panel remained on and exposed Android's fallback secondary home beneath it. A true launcher implementation should provide a Somn `SECONDARY_HOME` activity rather than treating a `Presentation` as the permanent secondary home.

### Application launch behavior as Home

Somn requested Clock on display 4 and Android created a Clock task on display 4; `dumpsys activity` confirmed the requested placement. However, the task could remain stopped, sleeping, or visually obscured by the secondary keyguard and Somn presentation/system secondary-home layers. The user therefore observed Clock as active without it visibly taking over the lower panel.

This is now considered a secondary-home/window-ownership problem rather than a failure of `ActivityOptions.setLaunchDisplayId(4)`. The next implementation should:

- Add a real Somn `SECONDARY_HOME` activity.
- Share launcher page/surface state between primary and secondary home activities.
- Avoid placing a persistent Presentation over applications launched onto display 4.
- Re-test display-4 app launching from the actual display-4 home activity.
- Define X as a Somn secondary mode/content toggle rather than pretending it powers off or removes Android's physical secondary home.

### Thor hardware key map

The built-in controller uses `/system/usr/keylayout/Vendor_2020_Product_0112.kl`. Relevant mappings include `BUTTON_SELECT`, `BUTTON_START`, `BUTTON_MODE`, `HOME`, `BACK`, `APP_SWITCH`, and `F12`.

A raw `getevent` capture confirmed that the physical square-marked button emits `BTN_SELECT`, which Android maps to `KEYCODE_BUTTON_SELECT`. It is available to Somn as an ordinary gamepad key rather than a globally intercepted system key. The proposed launcher meaning is **Context / Commands**: open actions for the selected item, such as launch on a chosen display, favorite, details, or app info. This preserves A as the primary action and gives Select its traditional secondary-action role.

## Native SECONDARY_HOME implementation pass (2026-11-30)

- Somn now advertises exported `SecondaryHomeActivity` for `MAIN` + `DEFAULT` + `SECONDARY_HOME`. It is excluded from recents and the ordinary launcher list and renders the shared Compose secondary surface directly.
- `MainActivity` and `SecondaryHomeActivity` use one process-scoped `LauncherSession`, including one app discovery scan, shared `LauncherState`, independent primary/secondary page state, and shared display-targeted launch logic.
- When package-manager Home resolution points to Somn, `MainActivity` does not create a `Presentation`. The Presentation remains an ordinary-app fallback only.
- Secondary behavior is now the explicit `ACTIVE_IDLE` policy. `ACTIVE` renders its assigned page; `IDLE` keeps the secondary Home activity and shows only real clock/date/status. Entering IDLE returns logical focus to primary, Y cannot select secondary while IDLE, X toggles the behavior, and touch reactivates it.
- The square button is mapped semantically to `CONTEXT_COMMANDS`, not confirm. It currently reports that the command panel is pending rather than presenting fake actions.

### Device findings after install

- The initial `adb install -r` succeeded and package-manager HOME resolution initially remained `com.example.somnlauncher/.MainActivity`.
- Package queries list `com.example.somnlauncher/.SecondaryHomeActivity` as a `SECONDARY_HOME` candidate.
- Starting the resolved Home intent placed Somn `MainActivity` on display 0. Logs reported `nativeHomeExpected=true` and `fallbackPresent=false`, confirming the persistent Presentation path was suppressed.
- The device was sleeping behind secure keyguard and retained old display-4 Clock/Launcher3 tasks, so Android did not naturally rebuild the secondary Home task during this automated pass. An explicit, non-default-changing start of Somn's declared secondary component placed `SecondaryHomeActivity` on display 4 while Main remained on display 0; it was obscured/stopped by keyguard and therefore was not a valid visual test of automatic system ownership.
- No arbitrary third-party application was launched. The existing isolated `DisplayTestActivity` remains the safe placement probe, but secure keyguard prevented exercising its in-app Diagnostics action in this pass.
- A targeted instrumentation test subsequently exercised that same isolated `DisplayTestActivity` path: Logcat reported `requestedDisplayId=4 actualDisplayId=4`, and the test passed. Because secure keyguard and the stale Launcher3 home remained, this confirms placement but not visual layering above a native Somn home.
- Running `connectedDebugAndroidTest` reinstalled/force-stopped the target package and package-manager HOME resolution afterward showed the Android resolver rather than Somn. No ADB command was used to select or change the default. The user must reselect Somn before automatic secondary-home ownership can be tested.

### Next manual tests

1. Unlock the device, press Home, and confirm Android creates Somn `SecondaryHomeActivity` as a **home** task on display 4 without an ADB component start.
2. Exercise X ACTIVE/IDLE, idle-surface touch reactivation, Y focus blocking while idle, D-pad/hat behavior, and independent pages on both panels.
3. Run Diagnostics' `DisplayTestActivity` launch onto display 4 and verify it forms a task above the Somn secondary Home with no Presentation window, then Back returns to the same ACTIVE/IDLE state.
4. Launch a selected app on primary and confirm secondary Home state remains coherent; defer arbitrary third-party secondary launches to an explicit user-driven test.

## OEM-pinned Home and explicit workspace fallback (follow-up)

Further unlocked physical inspection established that the previous “wait for native Home” assumption is false on Thor:

- Somn remains the selected primary HOME and its `SECONDARY_HOME` activity is exported, resolvable, and resizeable.
- Thor nevertheless launches the secondary intent with `pkg=com.android.launcher3` and keeps Launcher3's `SecondaryDisplayLauncher` in the display-4 home root. Somn's eligible activity is never selected automatically. This is OEM/framework policy, not a manifest eligibility problem.

Somn now distinguishes three surface roles:

1. **Native secondary Home:** Android launches `SecondaryHomeActivity` with the `SECONDARY_HOME` category on compliant systems.
2. **Explicit Somn workspace:** after a 900 ms native-home grace period, Somn primary Home starts the same activity with `NEW_TASK` and `ActivityOptions.launchDisplayId` when no Somn secondary activity exists. On Thor this is a standard display-4 task above OEM Launcher3 Home.
3. **Presentation fallback:** used only when Somn is running as an ordinary non-default app. It is never created while Somn resolves as primary HOME.

Presence is activity lifetime, not visibility: `SecondaryHomeActivity` stays present in shared state while stopped beneath a display-4 app and clears only on destruction. Main performs at most one delayed check per primary create, Home `onNewIntent`, or meaningful resume after stop; resume-triggered checks additionally require primary window focus. It does not react immediately to secondary destruction, so it will not repeatedly cover a currently running external app; restoration waits for the next primary Home/start event.

### Follow-up device validation

- Final `adb install -r` succeeded on `74e327cc`; HOME resolution remained `com.example.somnlauncher/.MainActivity` before and after install and after the direct instrumented test. No default-selection command was used.
- A resolved primary Home start produced a display-0 `type=home` Somn task and logged `somnPrimaryHome=true ... fallbackPresent=false`. Because the device remained behind secure keyguard, the delayed automatic check correctly deferred while Main was not STARTED.
- A direct instrumentation invocation—without `connectedDebugAndroidTest` and without reinstalling the target app—started the explicit workspace and then isolated `DisplayTestActivity`. The test asserted both activities were on display 4 and passed; Logcat reported `requestedDisplayId=4 actualDisplayId=4`.
- Read-only stack inspection after reconstructing the intended stack showed `MainActivity` in display-0 task 1077, `type=home`, and `SecondaryHomeActivity` in display-4 task 1078, `type=standard`, affinity `com.example.somnlauncher.secondaryhome`. Launcher3 remained the display-4 `type=home` task beneath it, as expected.
- The explicit workspace launch logged role `EXPLICIT_WORKSPACE`, action `com.example.somnlauncher.action.EXPLICIT_SECONDARY_WORKSPACE`, and display 4. No arbitrary third-party app was launched and no Presentation was used.

Remaining physical checks are ACTIVE/IDLE controls while unlocked, Back from `DisplayTestActivity` to the workspace, and observing the automatic delayed fallback after an unlocked primary Home event rather than an explicit validation start.

## Launcher3 pinning and global-focus controls (2026-12-01)

Framework resource inspection on the Thor returned:

- `config_secondaryHomePackage=com.android.launcher3`
- `config_useSystemProvidedLauncherForSecondary=true`

Android's secondary-home resolution code sets the configured package whenever the latter flag is true. Consequently, package-manager preferred activities and Somn's valid `SECONDARY_HOME` filter cannot replace Launcher3 through ordinary application APIs. Mjolnir does not remove this system Home task: its own documentation describes it as a layer above the default launcher, and its source launches selected top/bottom packages as display-targeted ordinary activities. Its AccessibilityService intercepts Home gestures and restores those activities while the OEM Home may remain underneath.

Actually changing the display-4 Home owner requires firmware/framework control: a custom firmware build, a privileged and permitted resource overlay, or root-level modification of the relevant framework resources. Disabling the Launcher3 package alone is not a sound workaround because the framework still explicitly targets that package and Launcher3/Quickstep may also provide system Recents; the result can be a missing secondary Home or broken system navigation.

There are two distinct focus concepts:

1. Somn logical focus selects which Somn surface receives launcher commands.
2. Thor controller focus determines which display receives gamepad input system-wide.

A normal activity can only observe controller chords while its window owns input. An optional AccessibilityService can observe supported hardware keys globally, but changing the Thor's system controller route also relies on OEM-specific privileged behavior. Thor Back Button Hero already provides assignable global Back/Home chords and a **Set controller focus** toggle. Its implementation uses Android Accessibility for chord recognition and AYN's factory privileged `PServerBinder` service for the same property/setting/key-event sequence as AYN's own tool. This is the least invasive current route to a true global top/bottom controller-focus chord.

## Focused containment and display-aware entry pass (2026-12-01)

- Ordinary `MAIN` + `LAUNCHER` now resolves to a transparent, no-history `LauncherEntryActivity`, not `MainActivity`. The entry classifies the Activity's runtime launch display: valid non-default displays route to Somn's explicit workspace on that same display; default, invalid, or unavailable display information conservatively routes to `MainActivity` on display 0. Every decision is logged as `event=launcher_entry_route`.
- `MainActivity` retains only `MAIN` + `HOME` + `DEFAULT`, preserving true primary Home behavior and avoiding even a transient PRIMARY composition when Launcher3 starts Somn's icon on the lower display.
- Native and OEM-fallback secondary roles are separate hosts. `SecondaryHomeActivity` uses the standards-compatible `singleTop` launch mode and its own affinity; `SecondaryWorkspaceActivity` has a dedicated affinity and `singleTask` solely so repeated Thor icon/fallback requests bring the same ordinary display-targeted workspace task forward. Both inherit one secondary host implementation and render the same process-scoped state/UI; no UI was forked.
- Controller B, `KEYCODE_BACK`, Escape, Android dispatcher Back, and AndroidX predictive-Back handling reach one state policy with explicit origins. Controller B/Escape follow logical focus. `KEYCODE_BACK` and dispatcher/predictive Back focus the eligible receiving surface and navigate that surface. Back at primary Home, native secondary Home, explicit secondary workspace, or Presentation root is consumed. Only `MainActivity` started in ordinary non-default app mode may finish at its Home root.
- This is containment, not global interception. There is no relaunch watchdog, AccessibilityService, Home-key interception, launcher-default mutation, Launcher3 disablement, or destructive action. Physical Home interception remains optional future work.

### Device validation

- `./gradlew :app:testDebugUnitTest :app:assembleDebug` and `:app:assembleDebugAndroidTest` succeeded. The connected suite was deliberately not run because its install/force-stop behavior previously disturbed Home resolution.
- `adb install -r` succeeded on `74e327cc`. HOME resolved to `com.example.somnlauncher/.MainActivity` before and after install; no default-selection command was issued. The ordinary launcher component changed from the old `MainActivity` to `LauncherEntryActivity` as intended.
- A simulated lower-panel icon launch (`am start --display 4` of the LAUNCHER entry) logged `sourceDisplayId=4 ... target=SECONDARY` and launched `SecondaryWorkspaceActivity` in display-4 standard task **1089**, affinity `com.example.somnlauncher.secondaryworkspace`. Launcher3 remained the separate display-4 Home below it.
- Starting the already-resolved Home intent on display 0 produced Somn `MainActivity` in display-0 Home task **1090**. Repeating the display-4 icon launch delivered `onNewIntent` to the same task **1089** rather than creating a duplicate. The stack contained no `MainActivity` on display 4 and no primary UI was composed there.
- The device remained behind its secondary keyguard/sleep state, so no ADB Back key was injected. Physical/system/predictive Back containment still needs an unlocked manual check; policy behavior is covered by JVM tests.

## Unlocked Home routing and task-identity correction (2026-12-01)

- Unlocked physical testing confirmed Back containment: Back from Clock returns to Somn, and Back at the Somn secondary root remains in Somn.
- Physical Home also remains visually in Somn, but Somn does **not** consume the Home key. ActivityTaskManager logs show uid 0 issuing ordinary framework `HOME` starts for `MainActivity` and, in some runs, `SECONDARY_HOME` starts explicitly targeting `com.example.somnlauncher/.SecondaryHomeActivity`. This is legitimate Android Home routing while the lower Somn workspace remains present, not app-local/global interception.
- The current live overlay lookup reports `config_useSystemProvidedLauncherForSecondary=false`, while `config_secondaryHomePackage` remains `com.android.launcher3`. The earlier recorded lookup returned `true`. The cause of that runtime/configuration difference is unknown and is intentionally not inferred. Somn therefore supports native secondary Home whenever Android starts it and retains the explicit workspace fallback for states where Launcher3 is chosen.
- The pre-fix display-0 Home task 1092 contained a root `SecondaryHomeActivity` and seven `MainActivity` records. Causes were task identity, not swallowed key events: primary Home used default launch mode, native secondary Home had lost its separate affinity, and Diagnostics used the caller affinity.
- `MainActivity` is now `singleTask`, `clearTaskOnLaunch`, and `stateNotNeeded`; three consecutive resolved-HOME starts produced one `MainActivity` in display-0 Home task **1101**, each repeat reusing the root. No destructive task clear was issued.
- `SecondaryHomeActivity` now has affinity `com.example.somnlauncher.secondaryhome` and standards-compatible `singleTop`. Every secondary host validates a live, non-primary display before registering state. A safe malformed display-0 `SECONDARY_HOME` simulation logged `event=secondary_activity_rejected ... displayId=0`, finished immediately, and left zero secondary-Home records in the primary task.
- Native-vs-explicit policy is deterministic: a valid native secondary Home is preferred. If it appears after the explicit host, Somn finishes the explicit host once; future fallback/icon requests are skipped while native presence is registered. This is lifecycle coordination, not a relaunch loop or watchdog.
- Diagnostics now has affinity `com.example.somnlauncher.diagnostics`, `singleTask`, and recents exclusion. Start/Diagnostics uses `NEW_TASK | CLEAR_TOP | SINGLE_TOP` plus display-0 `ActivityOptions`. A focused instrumented check observed the live secondary workspace in display-4 task **1099** and Diagnostics in separate display-0 task **1100**; both remained live and distinct during the assertion.
- Final non-destructive stack reconstruction showed exactly one `MainActivity` in display-0 Home task **1101** and one explicit `SecondaryWorkspaceActivity` in isolated display-4 task **1104**. No `SecondaryHomeActivity` remained on display 0. The old contaminated task 1092 no longer appeared after package replacement and natural Home recreation; it was not manually cleared.

### Back origin and logical routing correction

- Thor controller B remains normalized as `KEYCODE_BUTTON_B` semantic Back and follows logical focus. A standalone Thor nav `KEYCODE_BACK` is receiver-scoped Android-system Back. Host/device-scoped B/Back pair suppression prevents one physical controller press from activating both routes.
- Android `OnBackPressedDispatcher` and predictive-Back callbacks remain host-local: primary callbacks unwind primary and secondary callbacks unwind secondary regardless of Somn logical focus.
- A remotely targeted semantic Back can never finish the receiving Activity. Ordinary primary app fallback exits only when Back actually targets that same primary receiver at its Home root. Structured `event=back_handled` logs record origin, receiver surface, target surface, host role, outcome, and whether the receiver was finished.

## Secondary panel power-state observation

- Historical model note: the hardware observations in this section remain valid, but the manual requested/effective ACTIVE/IDLE layer and X behavior were removed on 2026-12-02. Current shell state uses only physical `UNAVAILABLE`/`OFF`/`ON`, actual surface presence, and logical `PRIMARY`/`SECONDARY` focus.
- Initial implementation assumed public `Display.state` represented physical lower-panel blanking. Physical testing disproved that assumption: Thor can keep logical display 4 enabled/effectively ON while its lower panel is physically blanked. Public state remains the generic baseline but is insufficient by itself on this device.
- Requested behavior and effective behavior are separate. Requested ACTIVE remains ACTIVE across panel power loss, while effective behavior becomes IDLE until the display reports ON. Requested IDLE remains IDLE throughout. Power transitions never clear secondary page or selection state and never automatically move logical focus back to secondary.
- OFF/UNAVAILABLE forces logical focus primary, blocks Y focus and secondary app launches, makes X report that the display is off without changing the request, suppresses Presentation/workspace creation, and prevents native/explicit host creation on a known-OFF display. A host already alive when the display turns OFF is not finished by Somn; Android may stop it naturally.
- `onDisplayChanged` updates this state. An OFF→ON transition may schedule one existing safety-checked restoration only while primary Main is started and focused. Presence checks still prevent covering an existing/stopped secondary host, and there is no polling loop or watchdog.
- An earlier read-only validation happened to show both physical display devices as OFF, but that observation did not establish a reliable logical API signal and is superseded by the confirmed OEM-mode behavior below.
- Somn does not power panels on or off and uses no privileged or accessibility API for this behavior.

### AYN Thor read-only compatibility signal

- On manufacturer `AYN`, model `AYN Thor`, device `kalama`, Somn observes `Settings.System.dual_screen_display_mode`: `0` means both panels active, `1` means top-only/lower physically blanked, and `2` means bottom-only/lower enabled. Mode 1 overrides the secondary physical state to OFF; modes 0 and 2 leave the generic public-state result enabled. Missing, malformed, or unknown values fall back to public `Display.state` and produce a warning log rather than guessing.
- The OEM logic is isolated in process-scoped `SecondaryDisplayCoordinator`; runtime display discovery and IDs remain generic. One `ContentObserver` is registered when the process's lazy `LauncherSession` is created and lives until process death. It is registered only on a recognized Thor and never writes the setting or requests `WRITE_SETTINGS`.
- Observer changes update `LauncherState` immediately. Mode 1 forces effective IDLE/primary focus while preserving requested mode and secondary page/selection. Returning to mode 0 or 2 restores effective behavior without focus theft. Main receives one transition callback and uses the existing started/focused/presence checks before any restoration request; unsafe transitions wait for normal Home/start.
- Structured logs include `event=secondary_oem_mode` with raw/parsed mode, public state, derived state, and whether the value is known, plus `event=secondary_oem_mode_changed` for observer transitions.
- Final read-only validation found `dual_screen_display_mode=1`, identity `AYN / AYN Thor / kalama`, and logged `recognizedAynThor=true`, `observerRegistered=true`, `raw=1`, and derived OFF with requested ACTIVE/effective IDLE. After `adb install -r`, resolved primary Home created only display-0 Home task **1119**; no secondary Somn task was restored. No setting or panel state was changed.

## Pass 1 coordinator/lifecycle stabilization (2026-12-01)

- The earlier split ownership—Activity display listeners/writes, `LauncherState` role counts, and one weak explicit-host reference—is superseded. One process `SecondaryDisplayCoordinator` now discovers the deterministic candidate, classifies generic/Thor power, owns listener/observer lifetime, and registers each actual host by identity token, role, display, and lifecycle presence.
- Candidate display and actual host display are distinct. A valid stale host on a replaced display remains an identity record until destruction but cannot rewrite candidate routing or make the current candidate appear hosted. This is intentionally a one-secondary UI policy, not a general multi-display host framework.
- Native Home precedence is same-display and instance-safe: every live explicit workspace on that display is finished. Overlapping old/new instances remain registered independently, so destruction of an old instance cannot clear its replacement. Native loss marks deferred restoration; only a later focused primary policy check may request the fallback.
- The ordinary non-HOME Presentation now safely returns after OFF/UNAVAILABLE→ON only when Main is started/focused, requested mode is ACTIVE, and no candidate Activity/Presentation exists. Dismiss callbacks are identity-checked so an old callback cannot clear a replacement. Presentation Dialog cancellation is disabled and root Back remains contained.
- Live non-destructive validation after install read `dual_screen_display_mode=0`, but public display 4 was OFF; the exact-device adapter therefore logged `publicState=OFF derivedState=OFF`. Somn did not infer ON from the OEM mode, did not launch onto display 4, and did not change power. HOME remained Somn, and repeated resolved-HOME starts produced one live Main record in one display-0 Home task.

## Shell control cleanup (2026-12-02)

- The manual ACTIVE/IDLE preference was removed. Physical panel truth remains `UNAVAILABLE`/`OFF`/`ON`; logical controller focus remains independently `PRIMARY`/`SECONDARY`, with ineligible secondary states forcing primary focus.
- X/P and Start/T are reserved and unbound. Diagnostics moved to a Settings-only action in debuggable builds.
- The coordinator's identity-based host records and existing restoration gates are unchanged except that a safe OFF/UNAVAILABLE→ON transition no longer consults a removed requested mode. Restoration still requires a started, focused primary and no existing candidate surface; there is still no polling loop, Argosy watchdog, or global Home interception.
- On-device captures showed the simplified `PRIMARY • FOCUSED` / `SECONDARY ○ READY` model with one visible Somn task on each display. Debug Settings exposed Diagnostics; injected X/P/Start/T produced no Somn action.
- Repeated physical lower-panel OFF→ON cycles logged OEM mode `0→1→0`, public state remaining ON, and derived state `ON→OFF→ON`. Because the explicit workspace remained registered, ON restoration correctly logged `reason=unsafe` rather than launching a duplicate; the existing surface returned visibly with page/selection preserved and logical focus still primary. Final mode was `0`, Somn remained default HOME, and Somn never wrote the OEM setting.
- The connected instrumentation suite passed, but Gradle's connected-test cleanup uninstalled the target app and temporarily removed Somn as a HOME candidate. The debug APK was reinstalled and the previously approved default HOME was restored. This is a test-runner lifecycle hazard, not a shell/task-policy result.
