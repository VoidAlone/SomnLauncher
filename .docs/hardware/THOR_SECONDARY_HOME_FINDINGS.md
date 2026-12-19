# AYN Thor Secondary Home Findings

This document is the authoritative summary of Somn Launcher's investigation into
secondary-Home ownership on the AYN Thor. It consolidates the final conclusions,
the evidence behind them, the misleading intermediate observations, and the
resulting Somn architecture.

For the current launcher feature inventory, see [Somn status](../README.md).

## Executive summary

The AYN Thor does **not** force Launcher3 to own the lower display on the tested
Android 13 build.

Thor uses Android's stock multi-display Home resolver. When Somn is the selected
primary Home and exposes a valid `SECONDARY_HOME` activity, Android selects Somn
for both displays:

- `MainActivity` becomes the native Home on display 0.
- `SecondaryHomeActivity` becomes the native Home on display 4.

Launcher3 appeared to be pinned because an old Launcher3 secondary-Home task
remained in display 4's Home root after the primary default launcher changed.
Somn's temporary `Presentation` or explicit workspace sat above that old task;
when the covering surface disappeared, the stale Launcher3 task became visible
again. That looked like fresh fallback resolution, but Android was usually
revealing or resuming existing task history.

A physical Home action targeted at the lower display forced a fresh Home start
and selected Somn. A later cold reboot automatically recreated clean native Somn
Home tasks on both displays before any post-boot user input. This ruled out an
OEM package pin.

## Validated environment

- Device: AYN Thor
- Product/device: `kalama`
- Android: 13 / API 33
- Tested build: `eng.Thor.20260206.163241`
- Full observed fingerprint:
  `qti/kalama/kalama:13/TKQ1.231222.001/eng.Thor.20260206.163241:user/release-keys`
- Somn package: `com.voidalone.somnlauncher`
- Observed logical displays: 0 and 4

Display IDs are runtime identifiers. Somn discovers them and never persists
display 4 as configuration.

## Display and input observations

- The top and bottom panels expose independent windows, activity stacks, and
  touch controllers. In the observed landscape setup, Top was 1920 × 1080 and
  Bottom was 1240 × 1080. Android classified the lower touch viewport as
  external despite the built-in panel. Don't persist input device IDs or assume
  both panels rotate together.
- The tested controller had no associated display. Events followed Android
  window focus, and showing a `Presentation` did not transfer that focus.
  Somn's Y/F changes only its logical target while Somn owns input; it does not
  change system-wide controller routing.
- The hardware square button maps to `KEYCODE_BUTTON_SELECT` (Apps Options).
  Controller B can be paired with `KEYCODE_BACK`; Somn suppresses duplicates
  while keeping standalone system Back scoped to the receiving window. Pass
  precursor D-pad hat motion through Android's generic-motion handler so it
  can synthesize the key events.
- The display probe successfully requested Bottom via
  `ActivityOptions.setLaunchDisplayId()`. A shared task affinity initially moved
  the launcher task with it; isolating the probe's task fixed that. This proves
  placement for the probe, not for every app or every window/keyguard state.

## Android's secondary-Home model

Android gives each display that supports system decorations a Home task. The
default display resolves `MAIN` + `HOME`; an eligible secondary display resolves
`MAIN` + `SECONDARY_HOME`.

On this Android 13 framework, the secondary resolver behaves as follows:

1. Resolve the user's selected primary Home.
2. Unless the system-provided-secondary flag forces otherwise, query
   `SECONDARY_HOME` inside that primary Home package.
3. Prefer a matching activity from that package.
4. Reject activities whose launch mode prevents multiple display instances,
   notably `singleTask` and `singleInstance`.
5. Fall back to the configured secondary package only when the preferred path
   cannot supply an eligible activity.

In simplified pseudocode:

```text
primaryHome = resolve(HOME)

if primaryHome is selected:
    intent = secondaryHomeIntent(primaryHome.package)
    candidate = first eligible SECONDARY_HOME activity in that package

if candidate is absent or ineligible:
    intent = secondaryHomeIntent(config_secondaryHomePackage)
    candidate = resolve(intent)

start candidate as ACTIVITY_TYPE_HOME on the secondary display
```

An ordinary application start with `ActivityOptions.setLaunchDisplayId()` can
place an activity on display 4, but it does not make that activity a Home task.
The framework's internal Home-start path supplies `ACTIVITY_TYPE_HOME`.

## Exact Thor framework configuration

Read-only resource lookup on the tested device returned:

```text
config_useSystemProvidedLauncherForSecondary = false
config_secondaryHomePackage = com.android.launcher3
```

These values are complementary, not contradictory:

- `com.android.launcher3` is the configured **fallback** package.
- Because the force-system-provided flag is `false`, Launcher3 does not override
  the selected primary Home package's valid `SECONDARY_HOME`.

The device's exact `/system/framework/services.jar` was pulled read-only and its
DEX bytecode inspected. SHA-256:

```text
2d2cad9bbfc1e856440e2b99beefacdcdf927981414d8478d0327f20bdfc0903
```

Its `ActivityTaskManagerService.getSecondaryHomeIntent()` and
`RootWindowContainer.resolveSecondaryHomeActivity()` implement the stock
Android 13 algorithm described above. No AYN patch forcing Launcher3 was found.

An earlier historical probe recorded
`config_useSystemProvidedLauncherForSecondary=true`. Its cause was never
established. The final conclusion uses the repeated live lookup returning
`false`, inspection of the device's exact framework artifacts, and observed
runtime resolution before and after a cold reboot. The earlier value is not
current device policy.

Launcher3 itself is installed as a privileged system-extension package:

```text
/system_ext/priv-app/Launcher3QuickStepEX6/Launcher3QuickStepEX6.apk
```

It also supplies Quickstep/Recents functionality. Somn must not disable or
remove it merely to change secondary-Home ownership.

## Why Launcher3 originally appeared

There were two separate phases that are easy to conflate.

### 1. Legitimate fallback

Early Somn builds declared `HOME` but not `SECONDARY_HOME`. Android therefore
could not find a secondary Home in Somn's package and correctly used the
configured Launcher3 fallback.

At that point:

- Somn owned primary Home.
- Launcher3 owned the display-4 Home task.
- Somn rendered its lower UI as a `Presentation` above Launcher3.

Dismissing the Presentation exposed Launcher3. That was expected behavior, not
Launcher3 stealing Somn's task.

### 2. Stale secondary-Home task history

After Somn gained a valid `SECONDARY_HOME`, display 4 still contained Home child
tasks created under older launcher states. Read-only inspection found old tasks
for Launcher3, Argosy, and another third-party launcher in the same Home root.

Changing the primary Home or replacing Somn's APK did not always immediately
rebuild that already-populated secondary Home root. Consequently:

- Launcher3 could remain underneath Somn.
- An explicit Somn workspace could cover it without replacing ownership.
- Revealing the old task looked like Android had selected Launcher3 again.
- Unqualified package resolution could show a resolver because several
  `SECONDARY_HOME` candidates were installed.

That unqualified resolver result was not the framework's actual decision path.
The framework first restricts the query to the selected primary Home package.

The most accurate description is a secondary-display Home refresh/lifecycle
quirk. It involves Android task reuse and the Thor's persistent built-in second
display; the evidence does not justify calling it an AYN launcher policy or an
intentional OEM lock.

## Decisive validation

### Package-restricted resolution

With Somn selected as primary Home, a package-restricted query resolved:

```text
com.voidalone.somnlauncher/.SecondaryHomeActivity
```

Somn's activity is exported, resizable, and `singleTop`, satisfying the exact
framework eligibility check.

### Physical lower-display Home

After focusing the lower display and pressing physical Home, framework logs
showed UID 0 starting:

```text
MAIN
SECONDARY_HOME
package=com.voidalone.somnlauncher
component=.SecondaryHomeActivity
```

Task inspection then showed:

```text
SecondaryHomeActivity
type=home
display=4
```

Somn's ordinary explicit workspace retired itself when the native Home appeared.
Launcher3 remained only in hidden historical task state.

### Cold reboot

Thor was rebooted with Somn still selected as Home. Before any post-boot Home
press or injected input:

- `startHomeOnAllDisplays` ran from the framework.
- Display 0 contained one native Somn `MainActivity` Home task.
- Display 4 contained one native Somn `SecondaryHomeActivity` Home task.
- No Launcher3, Argosy, or third-party child remained in the new display-4 Home
  root.
- `dual_screen_display_mode` remained unchanged at `0`.

This is the strongest evidence that native Somn ownership is the normal
cold-start result on this build.

### Package replacement and panel wake

After the native-first cleanup:

- `adb install -r` preserved Somn as the selected primary Home.
- No delayed explicit workspace was created.
- When the lower panel returned from OFF to ON, Android restored
  `SecondaryHomeActivity` as native display-4 Home.
- The task remained `type=home`; `SecondaryWorkspaceActivity` did not appear.

## Somn's resulting host architecture

Somn retains three host forms, but only one is the normal secondary Home.

### Native secondary Home

`SecondaryHomeActivity`:

- Handles `MAIN` + `DEFAULT` + `SECONDARY_HOME`.
- Uses `singleTop`, not `singleTask` or `singleInstance`.
- Has a dedicated secondary-Home task affinity.
- Is created and recreated by Android, not by a Somn timer or watchdog.
- Is the normal AYN Thor path while Somn is selected as Home.

### Explicit compatibility workspace

`SecondaryWorkspaceActivity`:

- Runs as an ordinary `type=standard` task, not a Home owner.
- Exists only for the narrow case where Somn's normal launcher icon is invoked
  from a non-primary display.
- Uses a separate affinity and `singleTask` identity to avoid duplicates.
- Is skipped or retired when a native Somn secondary Home is present.

Somn no longer launches this workspace automatically after a grace period.

### Presentation fallback

The Compose `Presentation` path:

- Exists only when Somn is running as an ordinary non-default application.
- Is never used as the persistent secondary surface while Somn owns primary
  Home.
- Is dismissed before launching another activity onto the secondary display so
  it cannot visually cover that activity.

The native Home windows can show Android's wallpaper layer. This does not expose
Launcher3 or an underlying app task. The explicit lower workspace and
Presentation are not native wallpaper hosts.

## Mjolnir does not replace the secondary Home

Mjolnir was investigated because it is commonly used for dual-screen routing on
Thor. Its open-source implementation does not contain an OEM privilege or hidden
secondary-launcher replacement mechanism.

- Basic mode declares ordinary `HOME`/`SECONDARY_HOME` handling and launches
  selected applications onto each display.
- Advanced mode uses an AccessibilityService to consume the physical Home key
  and raise or launch display-targeted activities.
- Its safety-net activities prevent an empty display stack.
- It can coexist with Quickstep as the default launcher for Recents behavior.

Mjolnir is a Home-button and activity-routing layer. It neither proves that
Launcher3 is pinned nor removes the underlying Home task through a privileged
Thor API.

Somn does not need Mjolnir, Accessibility, Usage Access, root, or an overlay to
own display 4 natively.

## Panel power is a separate concern

Native Home ownership does not mean a public Android display state always
describes the physical lower panel accurately.

On the tested Thor, Somn read-only observes:

```text
Settings.System.dual_screen_display_mode
```

Observed meanings:

- `0`: both panels active
- `1`: top-only; lower panel physically blanked
- `2`: bottom mode; lower panel enabled

Somn never writes this setting and never persists a display ID. A recognized
Thor uses it only to refine the generic public `Display.state`. An unavailable
or OFF secondary display forces Somn logical focus back to primary; Android
remains responsible for native Home restoration when the panel is usable.
Repeated OFF→ON checks restored the lower surface with its page and selection
intact without moving logical focus back to it. Mode `0` or `2` does not override
an OFF report from the public display state.

## Safe diagnostic procedure

The following observations are read-only:

```bash
# Selected primary Home
adb shell cmd package resolve-activity --brief --user 0 \
  -a android.intent.action.MAIN \
  -c android.intent.category.HOME

# Somn's eligible secondary activity
adb shell cmd package resolve-activity --brief --user 0 \
  -p com.voidalone.somnlauncher \
  -a android.intent.action.MAIN \
  -c android.intent.category.SECONDARY_HOME

# Effective framework resources
adb shell cmd overlay lookup android \
  android:bool/config_useSystemProvidedLauncherForSecondary
adb shell cmd overlay lookup android \
  android:string/config_secondaryHomePackage

# Current display/task ownership
adb shell dumpsys activity activities
adb shell dumpsys window displays

# Thor panel mode; read only
adb shell settings get system dual_screen_display_mode
```

When several packages advertise `SECONDARY_HOME`, an unqualified
`resolve-activity` may return `ResolverActivity`. Do not treat that result as
proof that Android will show a chooser or ignore the primary Home package;
`RootWindowContainer` uses additional package-restricted logic.

To distinguish a native Home from an explicitly placed activity, inspect the
task type:

- `type=home`: framework-owned Home task
- `type=standard`: ordinary activity, even if its intent contains
  `SECONDARY_HOME`

## Recovery and experiment guidance

Preferred order:

1. Inspect Home resolution, framework resources, logs, and task types.
2. Confirm Somn is still the user-selected primary Home.
3. Confirm Somn's package-restricted `SECONDARY_HOME` resolves.
4. Wake and focus the lower display, then use physical Home to request a fresh
   display-4 Home start.
5. Reboot once to validate clean cold-start ownership.

Avoid these as attempted fixes:

- Disabling or uninstalling Launcher3
- Modifying framework overlays
- Writing `dual_screen_display_mode`
- Root-level task or package surgery
- Adding a relaunch watchdog
- Adding Accessibility solely to reclaim Home

Launcher3 may be required for Quickstep/Recents, and none of those interventions
was necessary on the tested firmware.

Also avoid `connectedDebugAndroidTest` during ordinary launcher validation. The
Gradle connected-test lifecycle can uninstall the target package afterward,
removing it as a Home candidate and disturbing the user-approved default.
Build the test APK with `assembleDebugAndroidTest` or plan explicit restoration.

## Firmware scope and external references

These findings apply to the tested February 2026 Android 13 Thor build. Re-run
the resource lookups, package-restricted resolution, and task-type checks after
an AYN OTA rather than assuming the policy is immutable.

Relevant AOSP references:

- [System decorations support](https://source.android.com/docs/core/display/multi_display/system-decorations)
- [`RootWindowContainer` on Android 13](https://android.googlesource.com/platform/frameworks/base/+/refs/heads/android13-release/services/core/java/com/android/server/wm/RootWindowContainer.java)
- [`ActivityTaskManagerService` on Android 13](https://android.googlesource.com/platform/frameworks/base/+/refs/heads/android13-release/services/core/java/com/android/server/wm/ActivityTaskManagerService.java)

## Troubleshooting matrix

| Observation | Likely meaning |
| --- | --- |
| Launcher3 is visible and Somn has no `SECONDARY_HOME` candidate | Legitimate configured fallback |
| Launcher3 appears in `dumpsys` but Somn is the visible `type=home` task | Harmless stale/history task |
| Somn is on display 4 as `type=standard` | Explicit placement, not native Home ownership |
| Package-restricted Somn query resolves but Launcher3 remains visible | Existing Home root may not have been freshly started |
| Unqualified secondary query returns `ResolverActivity` | Multiple installed candidates; not the framework's final package-restricted result |
| Secondary activity does not resume while the panel is OFF | Expected panel/display lifecycle behavior |
| Home chooser returns after connected tests | Test runner likely uninstalled or force-stopped the launcher |
| Recents breaks after disabling Launcher3 | Launcher3/Quickstep system integration was disturbed |

## Final conclusion

On the tested AYN Thor firmware, Launcher3 is a normal system fallback—not a
forced lower-screen owner. The repeated Launcher3 appearance came from a
legitimate early fallback followed by stale secondary-Home task history.

The correct Somn design is therefore:

- standards-compliant `HOME` and `SECONDARY_HOME` activities;
- Android-owned native Home creation on both displays;
- no automatic explicit-workspace fallback;
- no Launcher3 disablement or firmware modification;
- a narrow explicit icon-entry compatibility path;
- an ordinary-app-only Presentation fallback;
- conservative read-only Thor panel detection.

This behavior was confirmed through exact framework bytecode inspection,
package-restricted resolution, a physical lower-display Home action, clean cold
reboot, package replacement, and lower-panel OFF-to-ON restoration.
