# Prototype notes

Package IDs shown in dated sections before the permanent identity migration are legacy implementation descriptions or captured observations, not current commands or component names. Likewise, dated control/model descriptions are historical when a later section explicitly supersedes them.

## Display and input diagnostics probe

- Replaced the starter screen with a compact Compose diagnostics UI in the existing `:app` module.
- Enumerates displays, observes add/remove/change callbacks, records local key/controller/motion input, tracks explicit logical primary/secondary focus, and emits structured `SomnDiagnostics` Logcat messages.
- A selected secondary display can show an unmistakable `Presentation` or receive an in-app `DisplayTestActivity` launch through `ActivityOptions.setLaunchDisplayId()`.
- Controller/keyboard shortcuts: shoulder buttons or brackets select a secondary display; Y/F changes logical focus; X/P toggles the presentation; Start/T runs the launch test. Standard D-pad/keyboard focus also reaches every action.

### Assumptions and limitations

- The probe is now preserved as `DiagnosticsActivity`; `MainActivity` is the launcher POC.
- Input capture is local to this app's activity/presentation; Android does not permit it to intercept input while unrelated apps own focus.
- Launch permission/routing and physical input display association are OEM-dependent. The UI and Logcat report the requested and actual display IDs for validation.

### Verification (2026-11-30)

- `./gradlew :app:assembleDebug` completed successfully.
- The debug APK installed successfully on AYN Thor `74e327cc`; `am start` returned `Status: ok` and Logcat showed displays 0 and 4 discovered with display 4 selected.
- Read-only `dumpsys display` confirmed built-in displays 0 and 4 and the presentation flag on display 4. Both panels were off during the check, so Presentation rendering, physical controller routing, and the targeted activity's actual placement still require an awake-device visual test.

## First launcher vertical slice

- `MainActivity` now discovers current-user launchable activities with `LauncherApps`, excludes Somn, and shows explicit loading, empty, error, selection, and launch status in a compact TUI-style browser. The manifest declares `QUERY_ALL_PACKAGES`, which is an intended permission for launcher apps but carries app-store policy requirements.
- Primary and secondary selections are independent. Logical `PRIMARY`/`SECONDARY` focus is explicit shared state, so controller commands update the active surface without Android focus transfer.
- A small semantic input mapper handles D-pad/WASD navigation, A/center/enter confirmation, B/back, Y/F logical-focus toggle, X/P secondary toggle, and Start/T diagnostics. Joystick hat motion is passed to Android so its fallback handler can synthesize D-pad key events; consuming hat motion was found to disable the physical D-pad while leaving the analog stick functional. The mapper suppresses the Thor's paired A+center and B+back events within 180 ms.
- The secondary surface is a lifecycle-owned Compose `Presentation` reading the same launcher state. It supports touch selection/actions and is dismissed while another activity owns the launcher task so it cannot cover an app launched on display 4.
- App launches use `LauncherApps.startMainActivity` with `ActivityOptions.launchDisplayId`. The secondary Presentation is removed before a secondary launch. Somn is still only a normal `LAUNCHER` activity and is not registered for `HOME`.
- `DisplayTestActivity` now has a separate task affinity and is started with `NEW_TASK | CLEAR_TOP`, matching external-app task isolation more closely.

### Controls

- D-pad or W/S: previous/next application
- Left/right, A/D, or shoulders: page by eight
- A, D-pad center, Enter, or Space: launch selection
- Controller B or Escape: semantic Back; Android/nav Back targets the receiving surface
- Y or F: switch logical focus
- X or P: show/hide the secondary surface
- Start or T: open diagnostics

### Verification (2026-11-30)

- `./gradlew :app:assembleDebug` completed successfully after the final changes.
- `adb install -r` succeeded on Thor `74e327cc`; explicit launch on display 0 returned `Status: ok`.
- Initial discovery returned only four apps because Android package visibility filtered the result. After adding `QUERY_ALL_PACKAGES`, Logcat reported 58 current-user launchable activities. Display 4 was selected and the Compose secondary Presentation rendered at 1240x1080.
- ADB key input switched logical focus to `SECONDARY` and moved only the secondary selection from Files to Music; the display-4 screenshot showed `SECONDARY • ACTIVE` and Music selected.
- Touching the display-4 Diagnostics action opened `DiagnosticsActivity`, confirming a practical secondary touch path.
- The isolated launch test logged `requestedDisplayId=4 actualDisplayId=4`. `dumpsys activity` showed `DisplayTestActivity` alone in task affinity `com.example.somnlauncher.displaytest` on display 4 while the original Somn task remained on display 0; a screenshot confirmed the test activity was visible after the Presentation was dismissed.

### Remaining limitations

- No arbitrary third-party app was launched during automated validation. User-driven primary/secondary launches and behavior of apps that reject secondary displays still need manual testing.
- Physical controller duplicate/repeat behavior is normalized in code but was not re-exercised with the actual controller after this implementation; ADB keys validated semantic focus and selection only.
- App icons, search, favorites, persistence, profile switching, and HOME registration are intentionally deferred. Discovery currently uses only `Process.myUserHandle()`.
- Display selection is intentionally simple: prefer a valid non-host display advertising `FLAG_PRESENTATION`, then the lowest display ID. Production display identity/persistence remains unresolved.

## Shell foundation pass

- Added a finite, clamped `HOME → APPLICATIONS → SETTINGS` deck modeled independently from physical surfaces. Primary starts on Home, secondary starts on Applications, and each surface retains its own page-local Home, Applications, and Settings selection. Both surfaces can still choose the same page.
- Secondary visibility and logical focus are now separate: showing a Presentation preserves logical focus, while hiding, dismissal, display loss, or activity stop returns focus to primary. Secondary cannot be logically focused while hidden.
- Home shows time, surface/display/app status, and real shortcuts. Settings reports logical focus, secondary visibility/display, and each surface's current page; its actions open Applications, toggle the secondary surface, or open Diagnostics. Persistence is explicitly not implied.
- Applications now uses constraint-based narrow and wide layouts, compact rows on short screens, a weighted detail pane instead of a fixed 270dp pane, and an explicit touch Open action in narrow layouts.
- `MainActivity` is an Android `HOME` + `DEFAULT` candidate in a second intent filter and retains its normal `LAUNCHER` filter. No ADB command selected Somn as default. On this Thor, installing a newly eligible Home candidate changed Home resolution from Argosy to Android's resolver chooser; it did not select or launch Somn automatically.
- Horizontal swipe was deliberately deferred. Touch page tabs are clear and reliable; a future swipe implementation must direction-lock before consumption so it does not steal vertical application scrolling or clicks.

### Controls

- L1/R1 or `[`/`]`: previous/next logical page, clamped at Home/Settings
- D-pad up/down or W/S: move the current page's local selection
- D-pad left/right or A/D: page the Applications list by eight (unchanged)
- Controller A, D-pad center, Enter, or Space: activate the current selection
- Controller B/Escape: semantic Back; Android/nav Back targets and focuses its eligible receiving surface
- Y/F: toggle logical focus, only when the secondary surface is visible
- X/P: show/hide the secondary surface
- Start/T: open Diagnostics
- Touch: page tabs, list/shortcut selection, Open, and Settings actions

### Verification (2026-11-30)

- `./gradlew :app:testDebugUnitTest :app:assembleDebug` passed. Four focused state tests cover deck clamping/independence, page-local selection, show-without-focus, and focus reset on secondary hide/loss.
- Final debug APK installed successfully on Thor `74e327cc`; explicit `am start --display 0` returned `Status: ok` without changing the default through ADB.
- Logcat reported secondary Presentation shown on display 4 and 58 apps discovered. `dumpsys activity` retained `MainActivity` in its display-0 task; no third-party app was launched.
- The device was behind its secure keyguard during final automated validation, so injected controller/page commands and final screenshots could not be honestly validated against the launcher windows. Page/focus transitions were validated in unit tests, but an unlocked-device visual/controller pass remains required.

### Next checkpoint and limitations

- User selects Somn in Android's Home chooser; then inspect and record Thor secondary-home ownership before considering `SECONDARY_HOME`.
- Page/surface state and settings are session-only; Activity/process recreation persistence remains pending.
- Physical-controller hat handling is unchanged: both activity and Presentation pass generic motion to `super` so Android can synthesize D-pad key events.

## Native secondary Home pass

- Added exported, recents-excluded `SecondaryHomeActivity` with `MAIN`/`DEFAULT`/`SECONDARY_HOME`. It renders Compose directly instead of using an overlay when Somn is the selected Home.
- Added application-scoped `LauncherSession`: both Home activities share one `LauncherState`, app list/scan, page state, launch implementation, and status. Primary and secondary page/selection state remain independent.
- `MainActivity` checks current HOME resolution. It suppresses its Presentation when Somn owns Home and retains the Presentation only for ordinary non-HOME app mode.
- Added an explicit `SecondaryBehaviorPolicy.ACTIVE_IDLE` and `SecondaryBehavior`. IDLE keeps the Home surface present with a minimal clock/date/status view; it is not described as hidden or powered off. IDLE forces primary logical focus, blocks Y from focusing secondary, toggles with X/P, and reactivates by touch.
- Display-targeted app launches remain `LauncherApps.startMainActivity` + `ActivityOptions.launchDisplayId` with no unconditional `MULTIPLE_TASK`. Shared logic removes a fallback Presentation before secondary launch; native secondary Home needs no overlay removal.
- `KEYCODE_BUTTON_SELECT` now maps to semantic `CONTEXT_COMMANDS`, never confirm. A real context panel remains deferred.

### Historical controls at this pass (superseded)

- L1/R1 or `[`/`]`: previous/next page; D-pad/WASD: selection/navigation; A/center/Enter/Space: confirm.
- Y/F: switch logical focus only while secondary is ACTIVE and present.
- X/P: toggle secondary ACTIVE/IDLE from either Somn Home surface; touch anywhere on the idle surface to reactivate.
- Thor square / `KEYCODE_BUTTON_SELECT`: Context/Commands semantic action (UI pending, not confirm).
- Start/T: Diagnostics. Joystick hat motion continues to `super` for Android's synthesized D-pad keys.

### Verification (2026-11-30)

- `./gradlew :app:testDebugUnitTest :app:assembleDebug` passed. Tests cover independent pages/page-local selection and ACTIVE/IDLE/presence focus invariants.
- The initial `adb install -r` succeeded on Thor `74e327cc`; HOME initially remained Somn and `SECONDARY_HOME` package query included Somn.
- Resolved Home start put `MainActivity` on display 0. Somn logged `nativeHomeExpected=true fallbackPresent=false`.
- An explicit component start (which did not select/change defaults) put `SecondaryHomeActivity` on display 4 in the same process. The secure keyguard kept activities stopped/obscured and prevented honest visual, input, automatic-secondary-home, and in-app `DisplayTestActivity` validation.
- `ANDROID_SERIAL=74e327cc ./gradlew :app:connectedDebugAndroidTest` passed both device tests. The isolated launch test logged `requestedDisplayId=4 actualDisplayId=4`; no arbitrary third-party app was launched.
- The connected-test reinstall/force-stop left HOME resolving to Android's chooser afterward. No ADB command selected or changed Home. Somn must be reselected by the user before the remaining native ownership tests.

### Known limitations

- Session state is process-only. Process death resets app data, pages, and ACTIVE/IDLE to defaults.
- This early limitation is superseded: later physical Home and cold-reboot validation proved automatic native Home creation on display 4. The explicit ADB start itself remained only standard-task placement evidence.
- Context/Commands has semantic input and honest pending status only; no context UI exists yet.

## Superseded Thor explicit-workspace fallback

- This implementation was based on an obsolete conclusion that Thor hard-selected Launcher3. Exact Android 13 framework inspection later proved stock `SECONDARY_HOME` resolution with `config_useSystemProvidedLauncherForSecondary=false`.
- `MainActivity` no longer waits 900 ms or starts an explicit workspace. Android automatically owns native Home creation on both displays.
- The activity records whether it was launched as `NATIVE_SECONDARY_HOME` or `EXPLICIT_WORKSPACE`. UI status uses those terms rather than claiming OEM Home ownership.
- Presence spans `onCreate` through `onDestroy`; stop/resume beneath an external display-4 task does not clear it. Explicit workspace support remains only for a lower-display ordinary `LAUNCHER` icon entry.
- ACTIVE/IDLE, shared page/app state, focus invariants, and display-targeted app launching are unchanged. External activities form separate tasks above the explicit workspace without a Presentation overlay.

### Verification

- `./gradlew :app:testDebugUnitTest :app:assembleDebug :app:assembleDebugAndroidTest` passed. Seven state tests cover focus, ACTIVE/IDLE, independent pages, and explicit workspace role/presence state.
- Final `adb install -r` succeeded and retained Somn as default HOME. No uninstall, connected test, or default-selection command was used afterward.
- A direct one-test instrumentation run launched explicit `SecondaryHomeActivity`, then safe isolated `DisplayTestActivity`; both were asserted on display 4 and the probe logged `requestedDisplayId=4 actualDisplayId=4`. HOME resolution still pointed to Somn afterward.
- Stack inspection showed Main as display-0 `type=home` task 1077 and explicit workspace as display-4 `type=standard` task 1078 with its dedicated affinity. OEM Launcher3 remained the display-4 home task below it.

### Limitations

- These older checks validated display-targeted explicit activity placement only; they did not establish display-4 Home ownership.
- Later physical Home and cold-reboot evidence supersedes this limitation: Android creates Somn as true Home on displays 0 and 4.
- Process death still resets session-only state. Android recreates native Home as needed; Somn does not run a background watchdog.

## Display-aware entry and Back containment pass

- Moved the ordinary launcher icon filter from `MainActivity` to transparent/no-history `LauncherEntryActivity`. Runtime default-display launches bring `MainActivity` forward; valid non-default-display launches bring/create `SecondaryWorkspaceActivity` on that same display through `ActivityOptions`. Invalid or unavailable display data falls back to primary with structured logging. Display IDs are never hard-coded.
- Split the former dual-role secondary Activity. `SecondaryHomeActivity` now has standards-compatible `singleTop` and a dedicated affinity for native `SECONDARY_HOME`; dedicated-affinity `SecondaryWorkspaceActivity` is `singleTask` for the Thor's explicit ordinary workspace. A shared `SecondarySurfaceActivity` owns their identical Compose, input, and process-session behavior, so secondary page/selection state survives repeated icon taps while the process lives.
- Added one `LauncherState.handleBack` policy used by semantic controller-B/Escape Back and receiver-scoped Android/nav/predictive Back. Applications/Settings unwind according to that origin. Launcher roots never finish or reveal Launcher3. The explicitly modeled exception is primary ordinary-app fallback mode, which may finish from Home when Somn is not acting as Home.
- Existing X ACTIVE/IDLE, Y logical focus, app launch placement, Presentation fallback, native/explicit roles, D-pad hat pass-through, and Context/Commands semantics are unchanged. The Thor B/BACK pair still passes through the existing semantic-key deduplicator.

### Verification and limitations

- JVM tests cover Back-to-Home, root containment, surface independence/no focus transfer, and pure entry routing for default, valid secondary, invalid, and unavailable display cases.
- `./gradlew :app:testDebugUnitTest :app:assembleDebug` and `:app:assembleDebugAndroidTest` passed. `adb install -r` succeeded on Thor `74e327cc`; default HOME remained `com.example.somnlauncher/.MainActivity` before/after install and validation.
- Simulating a display-4 icon tap routed to one `SecondaryWorkspaceActivity` task (task 1089) on display 4. A repeat produced `secondary_activity_new_intent` in the same task. After safely starting the resolved Home intent, `MainActivity` was the display-0 Home task (task 1090), with no Main/PRIMARY Activity record on display 4. OEM Launcher3 remained beneath the explicit workspace as expected.
- `connectedDebugAndroidTest` was not run. The Android test APK was compile-checked only, avoiding the connected-test reinstall/force-stop path known to disturb Home resolution. The sleeping/keyguard state made an injected Back check unsafe, so unlocked physical/system/predictive Back validation remains manual.
- Physical Home interception is not part of this pass. No AccessibilityService, global Home interception, continuous relaunch watchdog, default change, uninstall, or destructive device action was added. Process death still resets page/selection state; optional global/physical Home handling remains future work.

## Home and utility task-identity correction

- Unlocked testing proved physical Home is not swallowed by Somn. Android issues framework Home launches for `MainActivity` and native `SECONDARY_HOME` launches for Somn. Exact framework inspection confirms `config_useSystemProvidedLauncherForSecondary=false`; the configured Launcher3 package is not forced when that boolean is false.
- Made primary `MainActivity` a `singleTask`, clear-on-launch, state-not-needed Home root. This prevents repeated physical/resolved Home starts from stacking primary instances.
- Restored native `SecondaryHomeActivity` affinity `com.example.somnlauncher.secondaryhome` and selected standards-compatible `singleTop`, allowing separate eligible-display Home instances without joining the primary task. Secondary hosts reject and finish any invalid/default-display start before mutating secondary display/presence state.
- Native ownership wins over icon-entry compatibility. A newly registered valid native Home retires the explicit Activity once, and explicit icon launches are skipped while native presence remains. There is no polling, watchdog, or global input service.
- Isolated `DiagnosticsActivity` with affinity `com.example.somnlauncher.diagnostics`, `singleTask`, and recents exclusion. Start/T now launches it on display 0 with `NEW_TASK | CLEAR_TOP | SINGLE_TOP`, so it cannot reparent or finish the primary/native/explicit caller task; Back follows Android's underlying task naturally.

### Verification

- `./gradlew :app:testDebugUnitTest :app:assembleDebug :app:assembleDebugAndroidTest` passed. Tests now include secondary-host display validation, native-role precedence, and Diagnostics launch flags while preserving prior routing/Back coverage.
- Target and test APKs installed with `adb install -r` only. Default HOME remained `com.example.somnlauncher/.MainActivity`; no default selection, uninstall, key injection, arbitrary app launch, or task clear was used.
- Three repeated resolved-HOME starts produced one `MainActivity` record in display-0 Home task 1101. A malformed display-0 native-secondary simulation was rejected and left no `SecondaryHomeActivity` there. Final explicit workspace remained isolated in display-4 task 1104.
- The focused Diagnostics instrumentation test passed and logged `workspaceDisplayId=4 workspaceTaskId=1099 diagnosticsDisplayId=0 diagnosticsTaskId=1100`, confirming separate live tasks. The previously contaminated task 1092 disappeared through package replacement/natural task recreation rather than manual clearing.

## Semantic versus Android Back

- Controller B and Escape remain semantic commands and follow `LauncherState.logicalFocus`, even when Thor delivers them to the opposite Somn host. Dispatch-key `KEYCODE_BACK`, dispatcher Back, and predictive Back are receiver-scoped Android-system Back; they focus the eligible receiving surface before navigating it.
- Root exit is receiver-safe: primary ordinary-app fallback can finish only when Back targets that same primary host. Remote semantic Back at another surface's root is consumed and cannot finish the receiver. Thor's paired B/BACK deduplication remains host/device scoped, with controller B retaining semantic routing.
- Back handling now emits structured `event=back_handled` diagnostics with origin, receiver, target, host role, outcome, and finish decision. JVM tests cover both cross-surface semantic directions, opposite-focus system Back, and remote fallback-root safety.
- `./gradlew :app:testDebugUnitTest :app:assembleDebug` passed, and `adb install -r` succeeded on Thor `74e327cc`. HOME remained `com.example.somnlauncher/.MainActivity`; no connected tests, task commands, default changes, or input injection were used.

## Observed secondary display power state

- Historical implementation record: the physical power observations remain valid, but the requested/effective ACTIVE/IDLE model and X behavior described in this section were removed by the shell control cleanup below.
- Added `SecondaryDisplayPowerState` (`UNAVAILABLE`, `OFF`, `ON`). Public `Display.state` remains the generic classifier, accepting only `STATE_ON` as interactive. The initial assumption that this alone represented Thor physical blanking was incorrect: Thor may retain an enabled logical display while the panel is dark.
- `requestedSecondaryBehavior` is the sole mutable ACTIVE/IDLE preference. `effectiveSecondaryBehavior`, `secondaryDisplayUsable`, `secondaryInteractive`, and `secondaryLaunchEligible` are derived. OFF therefore produces effective IDLE without overwriting requested ACTIVE or page/selection state.
- Superseded lifecycle detail: Main formerly owned display-listener refreshes. Pass 1 below moves that lifetime and state publication into the process coordinator; Main now only subscribes to transitions. The OFF identity, suppression, focused restoration, and non-destruction behavior remains current.
- Y/focus and secondary launches reject OFF truthfully. X while OFF reports “Secondary display is off” and leaves the requested mode unchanged. UI distinguishes display ON/OFF/UNAVAILABLE and requested versus effective mode without claiming Somn controlled panel power.

### Verification and manual checkpoint

- `./gradlew :app:testDebugUnitTest :app:assembleDebug :app:assembleDebugAndroidTest` passed; the final focused unit rerun also passed after adding ON_SUSPEND coverage. Tests cover classification, ACTIVE→effective-IDLE while OFF, forced primary focus, ON restoration without focus theft, requested-IDLE persistence, and launch/focus ineligibility while OFF.
- The earlier `dumpsys display` OFF observation was incidental rather than a sufficient Thor signal; the read-only OEM compatibility source below now supplies physical lower-panel intent.
- Manual test: (1) with both panels on, set requested ACTIVE, focus secondary, and note its page/selection; (2) use the Thor's physical control to turn the lower panel off; (3) confirm primary shows display OFF, effective IDLE, primary focus, Y blocked, and X does not change requested ACTIVE; (4) turn the panel on and confirm effective ACTIVE/page/selection return while logical focus stays primary; (5) repeat with requested IDLE and confirm it remains IDLE. Also verify an app left above the secondary host is not covered merely by the ON transition.
- Somn only observes Android's public display state plus the documented read-only Thor compatibility setting below. It does not switch panel power, write settings, use Accessibility, or call privileged APIs.

## AYN Thor OEM physical-display adapter

- Added `SecondaryDisplayCoordinator`, owned once by process-scoped `LauncherSession`. Generic devices continue using public `Display.state`. On exact injected/runtime identity `AYN / AYN Thor / kalama`, the coordinator also reads `Settings.System.dual_screen_display_mode`: mode 1 overrides secondary to OFF; modes 0 and 2 keep the secondary enabled subject to generic state; unknown/malformed values log and fall back to public state.
- The coordinator registers one read-only `ContentObserver` for the setting when the lazy session is created and keeps it for process lifetime. No Activity registers a duplicate observer, no setting is written, and no `WRITE_SETTINGS`, Accessibility, privileged API, polling, or watchdog was added.
- Observer updates immediately enforce existing requested/effective invariants. Main receives one OFF→ON callback and only schedules restoration when started, focused, default Home, and still missing a host; otherwise normal Home/start remains the restoration point.

### Verification

- `./gradlew :app:testDebugUnitTest :app:assembleDebug :app:assembleDebugAndroidTest` passed. Pure tests cover exact identity recognition, generic mode isolation, Thor modes 0/1/2, unknown fallback, public-OFF precedence, and focus/request invariants across OEM mode transitions.
- `adb install -r` succeeded and default HOME remained `com.example.somnlauncher/.MainActivity`. Live read-only values were `dual_screen_display_mode=1`, manufacturer `AYN`, model `AYN Thor`, device `kalama`.
- Logs reported `recognizedAynThor=true observerRegistered=true`, then `raw=1 parsed=1 ... derivedState=OFF`, with requested ACTIVE/effective IDLE. Normal primary restoration created only display-0 Home task 1119; no secondary Somn task appeared. No connected test, setting write, power toggle, or secondary wake was performed.

## Pass 1 lifecycle/display stabilization (2026-12-01)

- `SecondaryDisplayCoordinator` now owns process-lifetime display discovery/listening, the read-only Thor observer, deterministic candidate selection, and identity-token records for native Home, explicit workspace, and Presentation hosts. Records include actual display and lifecycle presence; only records on the current candidate contribute to the one-secondary UI summary.
- `LauncherState` consumes `SecondaryTopologySummary` and retains UI/user state and invariants. The former role counters, mutable activity/presentation presence, and Activity-authored secondary display state were removed. Runtime hosts and display IDs remain process-only.
- Overlapping recreation instances are independent. Native registration retires every live explicit host on the same display; stale unregister and old Presentation dismiss callbacks affect only their own identity. Native rejection/destruction marks restoration pending, but does not launch anything immediately.
- Both generic display callbacks and Thor setting changes use one OFF/UNAVAILABLE→ON transition policy. Ordinary-app Presentation restoration requires requested ACTIVE plus a started, focused Main with no candidate surface. Android owns native secondary-Home restoration. Presentation Dialog cancellation is disabled; semantic/system Back remains contained by the existing launcher Back policy.
- Main's host role is recomputed from the latest intent and current default-Home resolution on create/new intent/resume and before commands, so an app-mode reuse can exit at root after Somn loses default status.

### Verification and limitations

- `:app:testDebugUnitTest`, `:app:assembleDebug`, and `:app:assembleDebugAndroidTest` passed. Focused JVM coverage includes overlapping recreation, all-explicit native retirement, stale unregister, replaced-display routing isolation, deferred native restoration, generic/Thor transition gates, Presentation callback identity, and primary role recomputation.
- Installed with `adb install -r` on Thor `74e327cc`; HOME remained `com.example.somnlauncher/.MainActivity`. Read-only mode was `dual_screen_display_mode=0`, while public display 4 state was OFF, so logs correctly derived OFF and no display-4 icon launch or secondary restoration was forced. Three resolved HOME starts left one live `MainActivity` record in one display-0 Home task.
- No panel setting/power, launcher default, permission, Accessibility, privileged API, or connected test was changed/run. Physical focused OFF→ON behavior and overlapping real Activity recreation remain covered by policy tests rather than a panel-power-changing device test.

## Pass 2 input, touch, and catalog stabilization (2026-12-02)

- Historical input checkpoint: “unchanged mappings” and IDLE references below describe this pass before the later shell control cleanup.
- Split raw Android key decoding into normalized control identities and fixed command bindings. Each Activity/Presentation input host owns its mutable duplicate history. Bound key-up events remain consumed, only directional commands repeat, and only same-device Thor A/center and B/back pairs deduplicate; unknown device IDs and keyboard aliases do not conflate. Joystick hat motion still passes to Android for D-pad synthesis. Current mappings are unchanged; persistence and a rebinding UI remain deferred.
- Added `LauncherState` touch intent entry points for select, direct page change, activation, and secondary reactivation. Eligible touches transfer logical focus before acting, while IDLE/OFF/unavailable secondary touches transactionally reject focus, page, selection, and activation changes. Controller navigation therefore continues from the touched surface/page/selection.
- `LauncherSession` now owns a process-lifetime current-user `LauncherApps.Callback`. Added/removed/changed/available/unavailable bursts debounce while idle and immediately invalidate an active catalog generation; superseded results cannot publish and roll directly into one coalesced follow-up. Successful refreshes preserve each surface's application selection by `ComponentName` when possible and clamp when an item disappears. Known-good lists remain visible and launchable through refresh/failure. Somn remains excluded.
- Replaced the one-shot discovery latch with an explicit idle/loading/ready/error authority. Concurrent callers coalesce, failures receive one modest automatic retry, and initial empty-state errors support A/confirm or touch retry through `retryAppDiscovery()` without adding a new screen.

### Verification and limitations

- `:app:testDebugUnitTest`, `:app:assembleDebug`, and `:app:assembleDebugAndroidTest` passed. Pure tests cover normalization/source/device identity, host-local exact-pair deduplication, key down/up consumption, repeats, unchanged bindings, immediate catalog invalidation/coalescing/retry, known-good refresh failures, component selection preservation/clamping, eligible primary/secondary touches, IDLE/OFF/unavailable transactional rejection, and controller continuation after touch.
- Subsequent Thor validation confirmed controller/touch routing, host-local alias handling, receiver-scoped nav Back, per-display Home focus, and package-removal catalog refresh. Current catalog scope remains `Process.myUserHandle()`; callbacks from other profiles are logged and ignored rather than claiming managed-profile support. No settings UI, persistence, permission, Accessibility, or privileged API was added.

## Permanent package identity migration (2026-12-02)

- Changed the application ID, Kotlin namespace, production/test package declarations, source paths, instrumented target assertion, and explicit secondary-workspace action prefix to `com.voidalone.somnlauncher`.
- Manifest component names remain relative to the namespace, and custom task affinities continue to derive from `${applicationId}`. No app-defined provider is declared; the merged AndroidX Startup provider authority derives from the new application ID as `com.voidalone.somnlauncher.androidx-startup`.
- The new ID is a distinct Android app. Legacy `com.example.somnlauncher` app data and default-HOME selection do not migrate.
- Device migration completed on Thor. The new package was installed side-by-side, Android's exact HOME component was set to `com.voidalone.somnlauncher/.MainActivity` after explicit user approval, and primary/secondary launcher, controller/touch, Home/Back, and panel OFF→ON behavior passed.
- After validation and explicit user approval, `com.example.somnlauncher` and `com.example.somnlauncher.test` were removed. The new package remained the resolved default HOME with one primary and one native secondary task; `dual_screen_display_mode` remained unchanged at `0`.
- Removing the legacy packages triggered the new process-scoped package callback and refreshed the launchable catalog from 59 entries to 58, providing live validation of package-removal refresh.
- `./gradlew :app:testDebugUnitTest :app:assembleDebug :app:assembleDebugAndroidTest` and `git diff --check` passed. Packaged manifests confirm target ID `com.voidalone.somnlauncher`, test ID `com.voidalone.somnlauncher.test`, runner target, fully resolved components, application-derived affinities, and the AndroidX Startup authority.

## Shell control cleanup (2026-12-02)

- Removed the temporary manual `SecondaryBehaviorPolicy`/`SecondaryBehavior` ACTIVE/IDLE model and idle-only secondary screen. Secondary eligibility is now derived from physical `UNAVAILABLE`/`OFF`/`ON` state plus actual Somn surface presence; logical controller focus remains `PRIMARY`/`SECONDARY`. OFF, unavailable, or absent surfaces force focus to primary without clearing secondary page or selection state.
- X/P and Start/T remain normalized so future binding work can identify them, but they are unbound and pass through in launcher hosts. The Diagnostics probe also no longer assigns actions or hints to those controls; its on-screen buttons remain usable.
- Diagnostics is exposed only as a Settings action when `ApplicationInfo.FLAG_DEBUGGABLE` is set. Release Settings has one action, and `openDiagnostics()` independently rejects non-debuggable launches. The component remains non-exported.
- Existing native/explicit/Presentation host ownership, safe focused ordinary-app Presentation restoration, task isolation, and Back policy were preserved. No delayed workspace check, polling, Argosy watchdog, Accessibility service, or whole-shell Home reclaim was added.

### Verification and limitations

- `./gradlew :app:testDebugUnitTest :app:assembleDebug :app:assembleRelease :app:assembleDebugAndroidTest` passed. Unit coverage verifies physical-state/focus invariants, Settings action counts by diagnostics availability, debuggable-flag detection, and X/P/Start/T pass-through.
- The debug APK installed successfully on Thor `74e327cc`. Somn remained/restored as the resolved default HOME, `dual_screen_display_mode` finished at `0`, and activity inspection showed one visible primary Home task on display 0 plus one visible explicit workspace task on display 4. Captures showed `PRIMARY • FOCUSED`, `SECONDARY ○ READY`, and no ACTIVE/IDLE UI.
- `:app:connectedDebugAndroidTest` passed on the Thor, including secondary display assignment and Diagnostics task isolation. The Gradle connected-test task then uninstalled both test and target packages during cleanup, which removed Somn as a HOME candidate and exposed the prior Argosy preference. Somn was reinstalled and the previously approved default-HOME choice was explicitly restored; future on-device runs must avoid that auto-uninstalling task or perform the same restoration afterward.
- Injected X/P/Start/T events produced no Somn command, behavior toggle, or Diagnostics launch. Display-targeted touch confirmed the debug Settings page contains `OPEN APPLICATIONS` and `OPEN DIAGNOSTICS`.
- Repeated physical lower-panel OFF→ON cycles produced OEM mode `0→1→0` and derived state `ON→OFF→ON`. The existing display-4 workspace remained registered, returned visibly with its Applications state preserved, and logical focus remained primary. Somn did not write the OEM mode.

## Native-first secondary Home cleanup (2026-12-02)

- Exact Thor Android 13 framework inspection established stock `SECONDARY_HOME` resolution with `config_useSystemProvidedLauncherForSecondary=false`. Physical Home and a cold reboot both produced framework-owned Somn Home on displays 0 and 4.
- Removed `MainActivity`'s 900 ms delayed explicit-workspace launch, generation counter, resume bookkeeping, and lifecycle/topology scheduling hooks. Android now exclusively owns native secondary-Home creation while Somn is the selected Home.
- Preserved `SecondaryWorkspaceActivity` and display-aware `LauncherEntryActivity` routing for the narrow case where the lower display invokes Somn's ordinary launcher icon. Presentation remains available only in ordinary non-HOME app mode.
- `./gradlew :app:testDebugUnitTest :app:assembleDebug` passed. No install, connected test, or other device action was performed.
- After `adb install -r`, HOME still resolved to Somn and `dual_screen_display_mode` remained `0`. Waking the lower panel restored `SecondaryHomeActivity` as native display-4 Home without creating `SecondaryWorkspaceActivity`.
- Final Pass 2 hardware validation traversed the narrow Settings Actions list by controller to its last row; the captured viewport kept `OPEN DIAGNOSTICS` selected and visible. `CLEAR BACKDROP` removed the stored URI, released its persisted permission, and rendered the solid fallback on both displays while preserving the focal point.

## Apps vertical navigation iteration

- Controller Up/Down into or within the Apps list centers the selected row using its measured height. Non-animated scrolling keeps rapid repeats responsive; the list clamps normally at either end without extra padding.
- Touch remains free-scrolling; a layout refresh alone does not bring the old selection back after touch.
- Apps Left/Right jumps to the adjacent viewport using the fully visible row boundaries, with a center selection and normal end clamping. It uses the measured fixed row geometry and exact scroll offset, with no page UI. Hardware repeats are ignored for these two commands; fast presses before a fresh viewport is published are not queued.
- Debug build and unit tests passed. Thor feedback confirmed improved Up/Down tracking and Left/Right jumps; some visual ghosting remains during vertical movement.

## Primary Ambient Android wallpaper passthrough

- Without a Somn image selected, native Primary Ambient asks Android to draw its current home wallpaper behind the launcher. The primary window and Compose backdrop let it through with the existing Ambient scrim; Apps, Settings, secondary native, and Presentation remain opaque. Somn images still override the system wallpaper, including the existing solid fallback for image decode failure.
- Devices without wallpaper support keep the solid Somn canvas. On supported devices Android supplies the default wallpaper or its own fallback if the wallpaper surface is unavailable; Somn does not read wallpaper files or require a new permission.
- Switching the primary window's pixel format at runtime failed the first Thor check: Android reported its wallpaper surface visible, but Ambient showed stale Apps pixels. The follow-up sets the wallpaper flag in a Primary-only theme and uses one alpha-capable window surface from startup. Thor retest confirmed static wallpaper only on Primary Ambient and no stale Apps overlap after returning to Ambient. A separate Thor check confirmed live wallpaper on Primary Ambient too.

## Android wallpaper on both native Home displays

- Primary and native Secondary Home now let Android wallpaper show through Ambient, Apps, and Settings using the existing page scrims and a stable alpha-capable window from startup. A selected Somn image takes precedence; decode failure or unsupported wallpaper keeps the solid Somn canvas.
- The secondary compatibility workspace and fallback Presentation stay opaque: neither owns the display's Home task or guarantees a wallpaper layer behind it. Native secondary wallpaper still depends on the OEM providing a wallpaper layer for that display; the public wallpaper support check is not per-display.
- Thor retest confirmed the top display shows the selected live wallpaper and the lower display uses SystemUI's static wallpaper service. It initially showed the built-in wallpaper, then showed a user-selected static image while the top continued playing the live wallpaper.
- Expanded behavior built and installed successfully; tested visually on the Thor.

## Apps Back and search shortcuts

- Back still leaves Search first and clears a nonempty query second. Back in the unfiltered list stays in Apps, selects the first app, and requests an absolute-top scroll even if that app was already selected after a touch scroll. An empty list has nothing to reset. Home and the other display's Apps state are unchanged; Android Back targets its receiving host, while B/Escape follow logical focus.
- X and Ctrl+F follow logical focus in Apps, open the native editor directly (including from a merely highlighted Search row), and return to results on the next press without clearing text. Held keys do not toggle repeatedly, and plain F retains its existing behavior. A remote IME request is best-effort: Android still owns window/IME routing, and Somn shows the same touch fallback hint as remote Confirm.
- Debug build and unit tests passed. Thor feedback confirmed Back-to-top and the X search shortcut.

## Apps context menu

- Square/Select or the selection's **Options** button opens an in-surface menu for that app. Controller Up/Down selects an enabled action, A confirms, and Select, Back on the menu's target surface, or an outside tap dismisses. The editor hides while the menu is up; query and Search target still unwind in their prior order. B follows logical focus; Android Back still targets its receiver, so a remote Android Back follows normal receiver handling and a focus change closes the menu.
- **Open on top**, **Open on bottom**, and **App info** carry the source app's component/user rather than the destination's selection. Bottom is disabled without an eligible workspace; launch rechecks the display and keeps the Presentation handoff. The actions do not assign logical focus; if the handoff removes the only bottom host, normal topology handling returns focus to primary. App info requests the source display via Android's `LauncherApps` API; placement is subject to Android.
- Added state cases for cross-display identity, unavailable bottom, and Back order. Debug build and unit tests passed; the menu was accepted after a Thor trial.

## Manual Apps folders

- **Options → Add to folder…** adds the selected app to an existing folder or creates a named one with the Android IME. Use Up/Down and A in the picker, A or IME Done to save a new folder, and B to go back. **Remove from this folder** is available only in that folder and removes membership, not the app. The folder remains available when empty.
- Tap **Folders** in Apps or press **Start** to pick a collection, including **All Apps**. Start is scoped to Apps and avoids changing the context button, viewport jumps, or shoulders. Rows stay in the existing continuous catalog order. Folder names and component keys are shared and saved in the existing preferences DataStore; each logical display keeps its own current collection and selection in memory. Unavailable apps stay in the saved membership but are hidden until they return.
- X/Ctrl+F and touch Search always search the full catalog. From a folder, Down or tapping a result leaves global results available for launching; X out of the editor or Back from the editor/results restores the folder and its prior selection and clears that temporary query. All Apps keeps its existing X and Back behavior. Android can require touching the editor on the target display to raise its IME.
- Debug build and unit tests passed; the folder flow worked in a Thor trial. Rename/delete, automatic folders, and favorites are deferred.

## Apps drawer layout A/B

- In Settings, activate **Apps Drawer Layout** to switch that logical surface between **Current** (default, unchanged List + Inspector/compact bar) and **Rail + List**. The latter adds a touch-scrollable collection rail with **All Apps** and manual folders beside the same list. Below 320 dp of Apps content width it uses Current's arrangement without changing the saved choice.
- Layout IDs (`current`, `rail_list`) persist separately for primary and secondary in the existing DataStore. Both use the same search, selection, and app actions. **Folders / Start** still opens the collection overlay in either layout, even with no folders. The rail has no layout-specific controller bindings.
- Selection, collection, and query survive a trip to Settings, including a temporary global search started from a folder. Back and Home still unwind search as before. Viewport measurements are refreshed for the selected layout.
- Debug build and unit tests passed, including the Settings round-trip. Layout switching worked in a Thor trial.

## Apps drawer Rail + Grid

- **Apps Drawer Layout** now cycles **Current → Rail + List → Rail + Grid → Current**, saved separately per logical display. The grid shares Search, Folders/Start, selection controls, and app actions with the lists. Below the same 320 dp threshold only the rail disappears; the grid still fits as many columns as its measured space allows.
- The grid uses its own scroll position. D-pad Left/Right moves within a row and can repeat; Up/Down moves one row and clamps to the last tile when the last row is short. X opens Search, and Down returns from Search to results. Controller moves reveal the selected tile; touch may scroll away from it. Back follows the existing unwind order and requests the absolute top when it reaches the results, even if the first tile was already selected.
- Controller grid moves wait for current geometry from the focused logical display, not the input source. A press before that display finishes measuring is ignored, not queued. Both list layouts retain their existing navigation and repeat filtering.
- Debug build and unit tests passed, including preset cycling, grid edges, logical-focus geometry, stale evidence, repeat filtering, and Back-to-top. User feedback confirmed the grid worked well in a Thor trial.

## Apps list half-screen jumps

- In Current and Rail + List, each Left/Right press moves by half the fully visible rows, rounded down with a one-row minimum. Selection and scroll move together to keep the highlight at the same height until an end clamps the scroll. If touch left the selection offscreen, the jump starts from the viewport midpoint instead. A clamped viewport that cannot move remains a no-op.
- Grid, Up/Down, and list repeat and touch/fling gating are unchanged. Debug build and unit tests passed; the current jump distance was retained after Thor feedback.

## Apps selection panel

- **Settings → Apps Selection Panel** cycles **Auto** (right inspector on wide screens, compact bar below on narrow screens), **Compact bar** (always below), and **Hidden** (results use the freed space; the inspector can be restored by cycling back). Options, including App info, remain available with the panel hidden.
- The setting is saved per logical display in the existing DataStore, independently of the drawer preset and theme. It leaves Apps selection, collection, and query intact. Only the changed display's viewport is invalidated; geometry-dependent commands wait for fresh measurements.
- Tap or primary-click a row/tile to open that exact app on the clicked surface. Touch-hold or right-click it for Options instead. Both layouts share Compose click/long-click accessibility actions and lazy-scroll gesture cancellation. A/Enter and Select still follow logical focus; Menu and Shift+F10 add Apps-only Options shortcuts when a native editor is not focused.
- Debug build and unit tests passed, including panel cycling, exact per-surface app targeting, and shortcut scope. Thor feedback confirmed that tapping to stop a fling works without an accidental launch. Physical mouse testing is still open.

## Shell appearance A/B

- **Settings → Appearance** switches **Terminal** (the original 12 dp shell inset, palette, and shapes) and **Soft** (4 dp shell inset, rounded tonal surfaces, clearer focus). The existing DataStore saves the choice independently for each logical display; unknown or unset values fall back to Terminal.
- Soft styles the navigator, Apps search/frame, list/grid selection, collection rail, and selection panels. Home and Settings use the same palette; app/folder overlays keep their structure. Soft uses stronger Home scrims and a translucent Apps results surface over wallpaper, not sampled or dynamic colors. Solid fallback and wallpaper sources still work as before.
- Android insets, drawer/panel settings, and row/tile/touch-target sizing are unchanged. The extra room can cross existing responsive breakpoints; only the affected display's Apps viewport is invalidated.
- Debug build and unit tests passed. Thor feedback confirmed that the smaller inset and rounded surfaces make the shell feel roomier.

## Immersive mode

- **Settings → Immersive Mode** is off by default and saved independently for Top and Bottom in the existing DataStore. Turning it on requests hidden Android status and navigation bars for that Somn activity window only; swipe an edge to reveal them temporarily. Turning it off restores standard bars. Somn's own navigator, drawer state, and wallpaper surfaces are unchanged.
- Native Home and ordinary Somn activity windows use their logical display's setting. The fallback Presentation can save Bottom's preference but doesn't control the display's bars. Requests are made on attach/preference changes, not on focus, IME, or transient bar visibility changes. Android/OEM policy can retain bars or provide no controllable bars on the secondary display. Other apps keep their own policy.
- Layout uses the actual space the window provides. On Android 15+ the activity shell also fits live visible insets, including the IME; changes to Apps constraints refresh the existing viewport measurements without clearing selection, collection, query, or lazy scroll state.
- Debug build and unit tests passed. Thor feedback confirmed that immersive mode looks and behaves well in initial use. Broader checks remain for restart/panel wake, IME and edge-swipe behavior, return from another app, wallpaper, and fallback hosts.

## Soft Apps grid polish

- In Soft’s Rail + Grid only, larger icons use the space freed by proportional, single-line ellipsized labels. Grid column thresholds, padding and spacing are unchanged; exact tile height can vary with font metrics and scaling.
- The results frame has a subtler outline and an idle search has none. Search focus and selected tile contrast are unchanged. Terminal and both list presets retain their prior styling.
- The debug build installed successfully. Thor before/after captures retained seven columns on the top display and showed a partial fourth row after the polish.

## Soft navigator polish

- Soft removes the permanent focus pill and idle tab fills. An opaque rail and subtle top divider separate it from wallpaper; each display keeps a selected-tab fill. Only the logically focused Soft display adds a bright selected-tab outline, and only while the second Somn surface is interactive. Soft tabs expose their selected state to accessibility.
- Terminal, tab order, touch-target minimums, and input routing are unchanged. The debug build installed successfully, and Thor feedback favored the lighter Soft navbar. Mixed themes and secondary off/on remain useful checks.

## Apps collection cycling

- A discrete L2/R2 press wraps backward/forward through All Apps and the existing folder order on the logically focused Apps surface only. It uses the same collection-selection rules as touch: a switch exits the query and returns to results; temporary global search results count as All Apps for cycling. No change with only All Apps, while an editor is active, or while app options or the folder picker is open.
- The user verified folder cycling on Thor in Xbox and Switch modes. Only initial trigger key-downs cycle; no motion handling, keyboard shortcut, or touch gesture was added.
- Visible collection rails show only tappable All Apps and folder entries; Current and width-fallback layouts retain the **Folders** results button. Start still opens the picker and L2/R2 still cycle collections.
- The debug build installed successfully; Thor feedback confirmed the reduced rail chrome and folder cycling.

## Controls reference

- **Settings → Controls** is a read-only shortcut reference on each display. Scroll by touch/mouse or move down/up with the D-pad or keyboard. **Back to Settings**, B/Esc, or Android Back closes the reference without changing the selected Settings action. Home or leaving the space clears it.
- Entries were checked against the current input and app pointer handlers. Debug build and unit tests passed, including Settings ordering and local unwind/reset. The smaller Thor viewport remains a useful manual check.

## Settings categories

- Settings now opens to **Appearance** (theme and Somn backdrop/focal point), **Drawer** (layout and selection panel), **Display** (immersive mode and its activity-window compatibility note), and **Controls**. Drawer is omitted when Apps is unavailable on that surface. The Shell State dashboard is gone; the unchanged **Diagnostics** shortcut is offered only in debuggable builds.
- Lists scroll in a single column. Each category has a visible Back button (Up to select, A/Enter to activate); B/Esc and Android Back also return to the previously selected root row. Category navigation is independent per display and clears on Home or leaving Settings. Preference defaults and storage are unchanged.
- Debug build and unit tests passed, including category ordering, selection, and unwind. After a Thor comparison, the 600 dp width cap was removed so Settings fills the available width with left-aligned rows on both displays.

## Apps folder picker position

- **Settings → Drawer → Folder picker position** saves **Auto**, **Side rail**, or **Bottom strip** separately per logical display, independently of the drawer layout and selection panel. Auto retains the preset behavior; explicit Side rail uses the same 320 dp minimum, falling back to the Folders button below it.
- Bottom strip puts the same horizontally scrollable All Apps/folder chips in a fixed footer inside the results frame, sharing its background and outline. It replaces the Folders header, highlights and reveals the active collection, and uses the rail's touch behavior. Start and L2/R2 are unchanged.
- The weighted results area keeps list/grid measurement on the lazy layouts themselves. Viewport measurements refresh for the changed display without resetting its collection, query, or selected app.
- Debug build and unit tests passed for the placement and integrated footer, including resolution, Settings ordering, and state preservation. Thor feedback favored the footer over the separate strip.

- Soft grid + Bottom strip draws a 14 dp fade at either edge only when a row is clipped there and the grid can scroll farther in that direction. Both masks share one offscreen layer; no layer is used when neither edge needs a fade. Bottom strip chips center when they fit and keep horizontal scrolling and selected-chip reveal when they overflow. The follow-up built and installed successfully, and the edge treatment was accepted in a Thor trial.

## Manual folder management

- Open the quick picker with **Start**, **F8**, or **Folders** (in the header when no rail or strip is shown), then choose **Manage folders…**. Rename uses the native editor; Delete shows a separate confirmation with Cancel selected by default.
- With a collection rail or bottom strip visible, touch and hold or right-click a named folder for its Rename/Delete menu without switching collections or clearing Search. Tap or left-click still switches collections; All Apps has no edit menu. Back from that menu or a successful edit returns to Apps without opening the picker.
- Edits use the existing DataStore folder list without a migration. Rename keeps ordering and membership and updates both displays’ active or search-return folder. Delete only removes the folder; affected displays fall back to All Apps, and a running global search keeps its query.
- Debug build and unit tests passed, including rename validation, state preservation, deletion and stale confirmation, keyboard access, and direct menu navigation. Thor feedback confirmed the edit flow and direct folder context gesture.

## Soft folder strip polish

- Soft’s bottom folder strip uses unboxed labels, with accent text and a short underline for the active collection. It keeps its existing footprint, 48 dp targets, centering, overflow reveal, and folder gestures. Terminal, the side rail, drawer surfaces, and settings are unchanged; icons are deferred.
- Patch reviewed statically; build and device verification are deferred to the parent session.
- Soft nav tabs, folder rail/strip items, and app grid/list items now use press-only ripples so Compose's native focus/hover tint doesn't compete with Somn's selection. Terminal keeps its default indication. Hardware confirmation is pending.

## App item fill

- **Settings → Drawer → App item fill** cycles **Theme default** (filled grid tiles, clear list rows as before), **Subtle** (a translucent theme tint on both), and **None** (no idle fill). Saved per display. Selected items keep their existing fill and outline; drawer tint, item geometry, and viewport identity are unchanged.
- Debug build and unit tests passed; installed on the Thor. The user liked the flatter look.

## List D-pad centering follow-up

- The user saw the list highlight jump ahead of recentering on both taps and holds; touch scrolling felt fine. For an already measured destination row, the list now requests centering in the same layout pass as the highlight change. Offscreen destinations retain the existing fallback; no scroll animation or touch changes were added.
- Debug build and unit tests passed; installed on the Thor. The user retested and reported that the jump appears fixed.
- Left/Right viewport jumps still showed the flash in the user's follow-up. Their existing landing offset now gets staged in the same layout pass as the highlight too, without changing page size or repeat behavior. The user confirmed the follow-up looked good on Thor.

## Grid D-pad centering

- No setting: Up/Down moves the highlight freely until it reaches the middle of the visible grid, then scrolls the rows under it in the direction of travel. The grid clamps at either end without extra padding. Left/Right still navigates within the row without recentering, and touch drag/fling behavior is unchanged.
- Measured destinations stage the scroll with the highlight, as in the list. Debug build and unit tests passed, and the user liked the result on Thor.

## Grid glide experiment

- `78f423b` checkpoints the verified snap behavior. The first grid-only 100 ms glide felt good at center on Thor, but the outline blinked at the handoff and end-clamped moves snapped.
- The follow-up uses one cursor treatment at rest and in motion. Grid scroll clamps to available room, and the cursor interpolates from its last drawn position to the tile's final position on the same animation clock. Far/offscreen recoveries retain the snap path. List and touch scroll behavior are unchanged.
- Debug build and unit tests passed; the Thor retest felt much smoother. Horizontal cursor movement remains immediate.
- Left/Right now uses the same 100 ms cursor glide without starting vertical scroll. It can finish an already-moving row, and it stops at either edge of the row; no wrapping or new setting. Debug build and unit tests passed; installed for a Thor feel check.

## Folder strip icon styles

- **Settings → Drawer → Folder strip style** cycles the existing **Labels**, **Adaptive dots** (active icon and name), **Semantic dots** (icons for every folder), and **Compact tabs** (icons, labels, active underline). The choice is per display and only affects the Bottom strip. Adaptive dots adds a line for the active name; other styles retain the existing footer height.
- Familiar folder names use built-in vector icons, other names use a folder icon, and All Apps has a home icon. Touch targets, accessible names, overflow reveal, folder context gestures, and controller shortcuts are retained. Custom folder icons and app icon packs are separate work.
- Debug build and unit tests passed; the user liked the result on Thor.

## Search clear and scope

- The Apps search bar labels its scope **All Apps**, including while browsing a folder. An accessible **Clear search** × appears for a nonempty query, separate from the editor's tap-to-open-keyboard region.
- Clearing a folder search restores the original folder and selection, like Back. In All Apps it clears only the text without changing edit mode or requesting the keyboard. Both actions are local to the display.
- Debug build and unit tests passed; installed on the Thor for a feel check.

## App icon packs

- **Settings → Appearance → App icons** cycles System icons and compatible installed packs, shared by both displays. Matches exact launcher components using `appfilter.xml` (compiled XML or asset); missing or broken entries keep the stock icon. Packs are read as resources, not launched.
- Pack changes refresh the shared icon cache without touching selection or drawer navigation. An unavailable saved pack falls back to System icons. Masks for unmatched apps, dynamic icons, and per-app overrides are deferred.
- Build and unit tests passed; installed on the Thor. The user tried Crayon and reported that the transition was smooth.
