# Somn Launcher Roadmap

This document tracks near-term implementation work and developing product ideas. `app/ProductGoals` remains the high-level project brief; this file is the working roadmap. The settled UI direction and pass sequence are recorded in [UI_REWORK_PLAN.md](UI_REWORK_PLAN.md). The authoritative AYN Thor secondary-Home and Launcher3 investigation is summarized in [THOR_SECONDARY_HOME_FINDINGS.md](THOR_SECONDARY_HOME_FINDINGS.md).

## Current state

The first vertical slice can:

- Discover current-user launchable applications.
- Navigate with touch, keyboard, analog stick, and D-pad.
- Maintain independent primary and secondary selections.
- Switch logical focus without transferring Android window focus.
- Render a shared Compose interface on the Thor's secondary display.
- Launch activities onto a requested display.
- Isolate secondary launch tests from the launcher's task.
- Expose the original display/input diagnostics screen from Settings in debuggable builds only.
- Render an independent finite Home → Applications → Settings page deck on each surface.
- Offer responsive narrow/wide/short-wide application layouts and touch page tabs.

Somn is registered as `HOME` and is currently user-selected on the Thor. Primary `MainActivity` is a single-task Home root, while dedicated-affinity, single-top `SecondaryHomeActivity` is the native `SECONDARY_HOME`. Exact Android 13 framework inspection found stock secondary-Home resolution with `config_useSystemProvidedLauncherForSecondary=false`; physical Home and a cold reboot both confirmed that Android automatically gives Somn true Home tasks on displays 0 and 4. `MainActivity` therefore does not launch a delayed explicit lower workspace. A separate single-task `SecondaryWorkspaceActivity` remains only for lower-display `LAUNCHER`/icon-entry compatibility. All hosts share one Compose/session state. `Presentation` remains ordinary non-HOME fallback only.

`SecondaryDisplayCoordinator` is now the process authority for deterministic one-secondary-display discovery, generic/Thor power classification, observers, and identity-based native/explicit/Presentation host records. `LauncherState` consumes its derived summary and no longer owns role counters or mutable host-presence flags. Candidate routing is separate from actual host display identity, leaving a policy boundary for future multi-display work without implementing it now.

Secondary state now has only physical `UNAVAILABLE`/`OFF`/`ON` truth and logical `PRIMARY`/`SECONDARY` focus. The temporary manual ACTIVE/IDLE preference and idle surface were removed. X/P and Start/T are normalized for future use but intentionally unbound; Diagnostics is a Settings action only when the application is debuggable.

Pass 2 stabilization is implemented and validated on Thor: Android key normalization is separated from fixed command bindings, while each input host owns its duplicate history; touch intents transactionally update eligible logical focus; and the process session observes current-user package callbacks. Catalog refreshes are debounced when idle, immediately invalidate active generations, remain asynchronous and selection-preserving by component, keep known-good results usable, and are retryable after failure. Controller/touch routing, per-display Home/Back behavior, and live package-removal refresh were verified on-device.

### Permanent package identity migration

Somn now uses `com.voidalone.somnlauncher` as both its Android application ID and Kotlin namespace. The Thor migration is complete: the new package was installed side-by-side, explicitly selected as HOME with user approval, validated across both displays, and the legacy app/test packages were removed with user approval. Existing legacy app data did not migrate.

## Product model: pages and physical surfaces

Somn should support ordinary single-screen phones, controller handhelds, and dual-screen devices through the same conceptual model.

### Logical pages

A **page** is a launcher workspace or module view, not an Android `Activity` and not a physical display. Candidate pages include:

- Home
- Applications
- Search
- Feed or system information
- Widgets
- Files
- Settings
- Optional ROM and Steam pages

On a single-screen device, directional gestures or semantic navigation commands move between pages. This can resemble Smart Launcher's directional screens without copying its exact layout. Touch swipes, controller commands, and keyboard commands should invoke the same semantic page-navigation operations.

The page arrangement does not have to be a simple linear carousel. It may eventually be represented as a small directional graph—for example, Apps below Home, Search to the left, and Widgets to the right. The initial implementation should remain simpler until the desired navigation map is clear.

### Physical surfaces

A **surface** is a place where Somn can render a page:

- Primary display
- Secondary display, when available
- Potentially another external display in the future

Page state should be independent from display IDs. Android display IDs are runtime details and may change.

On a single-screen device, only the primary surface exists. Future dual-screen configuration may support:

- **Companion page:** Pin Apps, Search, system information, or another page beside the primary workspace.
- **Redundant Home:** Render the Home page on both displays.
- **Mirrored state:** Show the same page and synchronized selection on both displays.
- **Independent workspace:** Give each display its own current page, navigation history, and selection.
- **Context panel:** Show details or commands related to the primary selection.
- **Hidden:** Leave the secondary surface unused or reveal the OEM/default secondary home.

“Redundant Home” and “mirrored state” are potentially different. Redundant Home might allow each display to select different Home items, while mirroring implies synchronized state. This should become an explicit setting rather than an accidental implementation detail.

### Logical focus

Only one Somn surface receives controller commands at a time, represented by explicit logical focus. Switching logical focus does not require Android to move window focus while Somn owns both surfaces.

Touching a surface should normally activate that surface logically. Hiding or losing a secondary surface must return logical focus to primary so input cannot target an invisible page.

When a third-party application owns Android focus, Somn cannot assume it will continue receiving controller input.

## Product direction: integrated local and self-hosted libraries

Somn is intended to feel like a cohesive appliance console, not a launcher that opens a collection of unrelated frontend apps. Local content and self-hosted services should be first-class data sources behind small, purpose-built Somn pages.

Examples:

- **ROMs:** Present local games, emulator associations, RomM metadata, collections, and explicit downloads through one compact library.
- **Music:** Present local music and a Jellyfin-compatible remote library through one player, with playback queues, caching, and explicit offline downloads.
- **Secondary views:** Use the second surface for artwork, metadata, queue state, download progress, or contextual commands without requiring a separate application.

Each integration should deliberately expose fewer features than the upstream service. The goal is the small, polished workflow appropriate to a controller-driven pocket computer—not a generic administration client.

Implementation guidance:

- Keep features integrated into the Somn shell and design language.
- Start features as ordinary packages and extract Gradle library modules only when dependencies or code boundaries justify it.
- Separate reusable domain/data code from Somn-specific presentation so a standalone wrapper could be built later if genuinely useful.
- Treat local and remote content as peers where practical.
- Keep server connectivity optional and preserve useful offline behavior.
- Request dangerous permissions only when their feature is used.
- Store service credentials securely and never require a Somn cloud account.
- Make downloads explicit, observable, cancellable, and manageable.
- Use foreground/background services only for real ongoing work such as playback or requested transfers.

## Orientation and responsive layout

Somn must support portrait and landscape orientation. This applies independently to every physical display: two displays may have different dimensions, aspect ratios, or current rotations.

Layouts should respond to available width and height rather than branching only on `portrait` versus `landscape`.

Initial layout classes can be simple:

- **Narrow:** Single primary column; details become an overlay or separate pane.
- **Wide:** Application list plus detail/command pane.
- **Short-wide:** Compact handheld landscape layout with reduced vertical chrome.

Important requirements:

- Preserve current page, selection, and logical focus across rotation and Activity recreation.
- Query display-specific metrics for secondary surfaces rather than reusing primary metrics.
- Keep controls reachable by touch and controller in every layout.
- Avoid hard-coded Thor dimensions even though the Thor is the primary validation device.
- Test runtime rotation, startup in each orientation, and rotation while the secondary surface is visible.
- Prefer responsive Compose primitives and explicit layout state over maintaining unrelated portrait and landscape screens.

## Next TODOs

### Milestone 2A — Launcher ownership and behavior

- [x] Register Somn as an Android `HOME` candidate without selecting Somn as the default.
- [x] Test cold start, physical Home-button behavior, Back behavior, and returning from applications; a cold reboot and physical Home both recreated native Somn Home on displays 0 and 4.
- [x] Investigate Android `SECONDARY_HOME` and AYN-specific secondary-home behavior: without a Somn candidate, Android uses Launcher3's secondary home beneath Somn's Presentation.
- [x] Determine what owns display 4 when Somn is the selected default launcher: the stock Android 13 `SECONDARY_HOME` resolver selects Somn natively because `config_useSystemProvidedLauncherForSecondary=false`.
- [x] Implement a real Somn `SECONDARY_HOME` activity with shared launcher session state.
- [x] Retire the Presentation path whenever Somn owns primary Home; rely on native secondary Home and preserve Presentation only for ordinary app mode.
- [x] Make an OFF, unavailable, or absent secondary surface force logical focus to primary.
- [x] Keep physical state separate from logical focus: Y/F changes focus only while the secondary display is ON and a Somn surface is present.
- [x] Route ordinary launcher-icon starts by runtime launch display, with a transparent entry activity and no launcher-default changes.
- [x] Centralize Back policy: nested surfaces return Home; primary Home and both secondary roots consume Back; ordinary non-default app mode may exit at its Home root.
- [x] Distinguish controller-B/Escape semantic Back from Android host Back: semantic Back follows Somn logical focus, while dispatch-key `KEYCODE_BACK`, dispatcher, and predictive Back follow and focus the eligible physical host surface.
- [x] Give primary Home, native secondary Home, explicit workspace, and Diagnostics distinct reusable task identities; reject malformed secondary-Home starts on display 0.
- [x] Physically confirm Back containment and that Home is framework-routed to Somn rather than consumed by app-local input handling.
- [x] Derive secondary physical usability through one coordinator: generic devices use public `Display.state`; recognized AYN Thor devices additionally observe read-only `dual_screen_display_mode` because logical display state does not reliably expose physical blanking.
- [x] Stabilize lifecycle ownership: identity-token host registration survives overlapping recreation, native precedence retires all same-display explicit instances, stale unregister/dismiss callbacks cannot clear replacements, and native loss records deferred restoration.
- [x] Centralize secondary topology/listener lifetime in the process coordinator and keep runtime display IDs out of persisted/user state.
- [x] Restore ordinary-app Presentation fallback on safe focused OFF/UNAVAILABLE→ON transitions without covering an external task.
- [x] Recompute primary Home/app-fallback Back role from the latest intent and current default-Home resolution instead of latching it.
- [ ] Test launching several real applications on display 0 and display 4.
- [ ] Record applications that reject, ignore, or behave poorly on a secondary display.
- [ ] Keep the secondary launcher surface visible when launching onto primary, if Android permits it safely.
- [ ] Dismiss or replace the secondary launcher surface when launching an application onto secondary.
- [ ] Test screen sleep/wake, lower-screen enable/disable, and process recreation.
- [x] Manually verify lower-panel OFF→ON restoration preserves secondary page/selection without stealing logical focus. Somn observes power state only; it does not control panel power.
- [x] Inspect Thor's exact Android 13 secondary-Home policy: it uses stock resolution and does not force the configured Launcher3 package while `config_useSystemProvidedLauncherForSecondary=false`.
- [ ] Decide whether Somn should offer an optional AccessibilityService for global chords or coexist with Thor Back Button Hero/Mjolnir. Keep it explicitly opt-in.
- [ ] Treat physical Home interception as optional future work; the containment pass intentionally adds no AccessibilityService, global Home interception, watchdog, or default-changing behavior.
- [ ] If Somn implements global input, distinguish Somn logical focus from the Thor's OEM controller-focus route and avoid pretending an app-local state change reroutes system input.

### Milestone 2B — Page and surface foundation

- [x] Introduce a small `PageId`/page-state model without a plugin framework.
- [x] Separate current page from physical display assignment.
- [x] Give primary and secondary surfaces explicit page and page-local selection state.
- [x] Implement a minimal page switcher with useful Home, Applications, and Settings pages.
- [x] Start with a finite, clamped Home → Applications → Settings deck; wrapping/rolling pages remain an open future policy.
- [x] Map shoulders, keyboard brackets, and touch tabs to shared semantic previous/next/direct page operations.
- [ ] Add horizontal swipe after a direction-lock gesture can be proven not to steal vertical app-list scrolls or clicks.
- [ ] Add configurable secondary modes incrementally, starting with companion page and redundant Home.
- [ ] Preserve page state when a secondary display appears, disappears, or rotates.
- [x] Add a semantic Context/Commands action mapped to the Thor square button (`KEYCODE_BUTTON_SELECT`); the command-panel UI remains intentionally pending.
- [ ] Use the context action for selection-specific operations rather than making it another confirm button.

### Milestone 2C — Responsive shell and visual language

- [ ] Define spacing, typography, color, border, selection, and command-hint tokens.
- [ ] Build reusable Somn panel, list-row, status-bar, module-navigation, and command-bar components.
- [x] Implement initial narrow, wide, and short-wide Compose layouts without a fixed-width application side pane.
- [ ] Add application icons with asynchronous loading and a small cache.
- [ ] Keep animation restrained and tied to navigation or state changes.
- [ ] Test touch targets without turning the interface into oversized Material card soup.

### Milestone 3 — Core product functionality

#### Applications

- [ ] Search and filtering.
- [ ] Favorites and user-defined ordering.
- [ ] Sorting and practical grouping.
- [x] Listen for current-user package install, removal, change, availability, and label/enablement refresh signals.
- [ ] Handle multiple launcher activities from one package clearly.
- [ ] Consider work profiles and additional users after current-user behavior is stable.

#### Home

- [ ] Favorites and shortcuts.
- [ ] Time, battery, network, and storage information.
- [ ] Recent or resumed applications where Android permits useful access.
- [ ] Wallpaper integration.

#### Settings

- [ ] Secondary-display mode and pinned page.
- [ ] Input bindings and repeat behavior.
- [ ] Light/dark appearance and primary/secondary theme colors.
- [ ] Module/page visibility.
- [ ] Orientation preferences where Android permits them.

#### Files

- [ ] Storage Access Framework navigation.
- [ ] Open files with associated applications.
- [ ] Basic copy, move, rename, and delete operations.
- [ ] Design controller-safe confirmation and error flows.

#### ROM library

- [ ] Local ROM discovery and user-selected library locations.
- [ ] Emulator associations and display-targeted launching.
- [ ] RomM server profiles, authentication, and library browsing.
- [ ] Unified local/remote availability state.
- [ ] Explicit download queue, progress, cancellation, and storage selection.
- [ ] Compact metadata and artwork views, including a useful secondary-display presentation.

#### Music

- [ ] Local music library and playback queue.
- [ ] Android media session and foreground playback service.
- [ ] Jellyfin-compatible server profiles, authentication, browsing, and streaming.
- [ ] Unified local/remote availability state.
- [ ] Explicit offline downloads and cache management.
- [ ] Secondary now-playing, queue, and artwork views.

### Milestone 4 — Additional optional integrations

- [ ] Steam library or compatible launcher/streaming integration.
- [ ] Ensure every optional integration can be disabled completely.

## Persistence and engineering work

- [ ] Add DataStore when there are settings worth persisting.
- [ ] Persist favorites, bindings, page arrangement, secondary mode, and theme choices.
- [ ] Restore useful state after process death without restoring invalid display IDs.
- [x] Replace ad-hoc package refresh with a process-scoped `LauncherApps.Callback`, debounced generation authority, and retryable discovery.
- [x] Add unit tests for semantic input normalization/deduplication, touch/controller continuation, selection, page navigation, and focus invariants.
- [ ] Add targeted device tests for display assignment and task isolation where practical.
- [x] Keep Diagnostics available only from Settings in debuggable builds; retain structured logging.
- [ ] Avoid new Gradle modules until code size or dependency boundaries provide a concrete reason.

## Near-term design questions

- What is the initial directional page map on a single display?
- Should page navigation wrap at boundaries?
- Does redundant Home synchronize selection, or only page content?
- Does showing the secondary tray also focus it, or are visibility and focus always separate commands?
- When an application runs on primary, should secondary remain an interactive touch tray, a passive context panel, or configurable between both?
- Should each physical surface remember its last page when the secondary display disconnects and returns?
- How should portrait Home differ from short-wide handheld Home without feeling like two unrelated launchers?
- Which module owns system-wide search, and should search appear as a page, overlay, or both?

## Recommended immediate implementation (historical; superseded)

The next implementation pass should focus on Milestones 2A and the smallest part of 2B:

1. Add opt-in `HOME` support and investigate secondary-home ownership on the Thor.
2. Fix secondary visibility/focus invariants.
3. Test real application launches and secondary persistence.
4. Introduce Home, Applications, and Settings as logical pages.
5. Add basic directional page navigation that works on one or two displays.
6. Validate portrait and landscape before adding deeper modules.

This original recommendation is retained as history and is superseded by the completed launcher ownership, shell, and Pass 1 lifecycle/display stabilization work above. The remaining unchecked Milestone 2A validation items are the current guide.

## Explicit hardware checkpoint (historical; completed)

This checkpoint was completed in the observations log. Somn is selected as primary Home; native and explicit secondary paths now coexist under coordinator policy. The text is retained only to document the earlier safety boundary.
