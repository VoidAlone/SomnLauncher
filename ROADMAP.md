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
- Render independent Ambient, Applications, and Settings spaces in a per-surface order with per-surface Home anchors. Home is a targeted command, and one compact bottom navigator presents each surface's order, current space, and logical-focus state.
- Offer responsive narrow/wide/short-wide application layouts and direct touch space navigation while reserving only one compact shell-chrome row.

Somn is registered as `HOME` and is currently user-selected on the Thor. Primary `MainActivity` is a single-task Home root, while dedicated-affinity, single-top `SecondaryHomeActivity` is the native `SECONDARY_HOME`. Exact Android 13 framework inspection found stock secondary-Home resolution with `config_useSystemProvidedLauncherForSecondary=false`; physical Home and a cold reboot both confirmed that Android automatically gives Somn true Home tasks on displays 0 and 4. `MainActivity` therefore does not launch a delayed explicit lower workspace. A separate single-task `SecondaryWorkspaceActivity` remains only for lower-display `LAUNCHER`/icon-entry compatibility. All hosts share one Compose/session state. `Presentation` remains ordinary non-HOME fallback only.

`SecondaryDisplayCoordinator` is now the process authority for deterministic one-secondary-display discovery, generic/Thor power classification, observers, and identity-based native/explicit/Presentation host records. `LauncherState` consumes its derived summary and no longer owns role counters or mutable host-presence flags. Candidate routing is separate from actual host display identity, leaving a policy boundary for future multi-display work without implementing it now.

Secondary state now has only physical `UNAVAILABLE`/`OFF`/`ON` truth and logical `PRIMARY`/`SECONDARY` focus. The temporary manual ACTIVE/IDLE preference and idle surface were removed. X/P and Start/T are normalized for future use but intentionally unbound; Diagnostics is a Settings action only when the application is debuggable.

Pass 2 stabilization is implemented and validated on Thor: Android key normalization is separated from fixed command bindings, while each input host owns its duplicate history; touch intents transactionally update eligible logical focus; and the process session observes current-user package callbacks. Catalog refreshes are debounced when idle, immediately invalidate active generations, remain asynchronous and selection-preserving by component, keep known-good results usable, and are retryable after failure. Controller/touch routing, per-display Home/Back behavior, and live package-removal refresh were verified on-device.

### Permanent package identity migration

Somn now uses `com.voidalone.somnlauncher` as both its Android application ID and Kotlin namespace. The Thor migration is complete: the new package was installed side-by-side, explicitly selected as HOME with user approval, validated across both displays, and the legacy app/test packages were removed with user approval. Existing legacy app data did not migrate.

## Product model: spaces, anchors, and physical surfaces

Somn should support ordinary single-screen phones, controller handhelds, and dual-screen devices through the same conceptual model.

### Logical spaces

A **space** is a launcher-owned peer environment, not an Android `Activity`, Android task workspace, or physical display. Candidate spaces include:

- Ambient
- Applications
- Files
- Settings/System
- Optional ROM/Games, Music, and Steam libraries

Search, inspectors, context commands, and other feature-local views do not automatically become peer spaces. They remain inside or over the space that owns them unless a later product decision establishes an independent top-level role.

Each logical surface has an ordered, bounded list of enabled stable space IDs, one current space, and one configured Home anchor. Shoulder buttons, keyboard commands, touch navigation, a persistent or summonable navigator, and a future overview must all project the same order. Alternative visual layouts may render that topology differently without changing its meaning.

Home is a semantic return command rather than a mandatory `HOME` space. From another space it returns only the targeted logical surface to its anchor. At the anchor it dismisses transient or nested state and restores the anchor's canonical landing presentation; further Home actions are harmless. Back unwinds only local depth and is consumed at a space root rather than moving laterally.

The first implementation remains deliberately simple and clamped rather than wrapping. Users may eventually reorder enabled spaces and choose an anchor per logical surface. Configuration stores stable identities by `PRIMARY`/`SECONDARY`, never list positions, enum ordinals, or Android display IDs.

### Physical surfaces

A **surface** is a place where Somn can render a space:

- Primary display
- Secondary display, when available
- Potentially another external display in the future

Each surface is fundamentally autonomous and complete. It retains its own order, anchor, current space, feature-local state, and history. Showing the same space independently on two displays is allowed and does not imply synchronized query, selection, or scroll state.

An available idle surface may temporarily become a **companion presentation** for the focused surface. It may show relevant identity, actions, preview, artwork, queue, or operation progress, but:

- Every workflow and action remains available on one display.
- Companion presentation does not mutate the borrowed surface's underlying navigation state or anchor.
- Automatic assistance never commandeers focused, touched, navigated, or otherwise active work.
- Turning a display OFF removes convenience, not capability or essential state.
- Explicit linked two-screen experiences are exceptional and define a coherent single-screen collapse.

The initial spatial-shell pass implements independent surfaces only. Context actions are designed locally first; companion projection follows later from established behavior rather than driving the first abstraction.

### Logical focus

Only one Somn surface receives controller commands at a time, represented by explicit logical focus. Switching logical focus does not require Android to move window focus while Somn owns both surfaces. Passive companion updates do not transfer focus.

Touching an autonomous surface should normally activate that surface logically. A future interactive companion may transfer focus only through explicit touch or semantic input; merely rendering information does not. Hiding or losing a secondary surface must return logical focus to primary so input cannot target an invisible space.

When a third-party application owns Android focus, Somn cannot assume it will continue receiving controller input.

## Product direction: integrated local and self-hosted libraries

Somn is intended to feel like a cohesive appliance console, not a launcher that opens a collection of unrelated frontend apps. Local content and self-hosted services should be first-class data sources behind small, purpose-built Somn spaces.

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

- Preserve current space, space-local selection, and logical focus across rotation and Activity recreation.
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
- [x] Centralize the fixed-deck Back policy: nested surfaces return Home; primary Home and both secondary roots consume Back; ordinary non-default app mode may exit at its Home root. Pass 3 deliberately supersedes the app-local cross-space behavior while retaining host containment.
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

### Milestone 2B — Space and surface foundation

- [x] Introduce a small `PageId`/page-state model without a plugin framework as the first finite-deck implementation.
- [x] Separate the current page from physical display assignment.
- [x] Give primary and secondary surfaces explicit page and page-local selection state.
- [x] Implement a minimal clamped Home → Applications → Settings switcher and map shoulders, keyboard brackets, and touch tabs to shared semantic operations.
- [x] Replace the fixed conceptual deck with stable built-in `SpaceId` values and one explicit Compose host; Home becomes a command rather than a required space ID.
- [x] Add independent ordered space configuration and Home anchor for logical `PRIMARY`/`SECONDARY`, with deterministic repair for missing, disabled, unknown, duplicate, or empty configuration.
- [x] Preserve shared feature data while giving each logical surface independent current space and space-local selection/query/navigation state.
- [x] Implement targeted Home-to-anchor and anchor-normalization behavior without resetting the other surface.
- [x] Replace cross-space Back-to-Home with local Back unwinding; consume Back at a space root while preserving the explicit ordinary-app exit case.
- [x] Validate per-surface order, targeted/repeated Home, fresh Primary Home focus, and local Back on Thor without changing native Home ownership or OEM panel mode.
- [x] Add a sparse Ambient space without metrics-dashboard filler.
- [x] Replace permanent header/tab/status/footer rows with compact spatial chrome and transient/contextual status presentation.
- [ ] Add horizontal swipe only after direction locking can be proven not to steal vertical lists, clicks, carousels, previews, or sliders.
- [ ] Preserve space state when a secondary display appears, disappears, or rotates.
- [x] Add a semantic Context/Commands action mapped to the Thor square button (`KEYCODE_BUTTON_SELECT`); the command-panel UI remains intentionally pending.
- [ ] Use the context action for selection-specific operations rather than making it another confirm button.
- [ ] Design context actions for one-screen completeness before projecting them onto an opted-in idle companion surface.

### Milestone 2C — Responsive shell and visual language

- [x] Define initial semantic spacing, typography, color, border, selection/focus, backdrop, and command-hint tokens.
- [x] Split shell chrome, Home, Applications, Settings, shared primitives, and responsive layout into focused files without changing behavior.
- [x] Implement initial narrow, wide, and short-wide Compose layouts without a fixed-width application side pane.
- [ ] Introduce a Compose `SomnTheme`/semantic design-system access layer as multiple selectable themes become real; do not mix theme with shell-layout or navigation policy.
- [x] Compare content bounds and visible application rows before and after the spatial-shell chrome reduction; Thor Secondary Applications increased from about four full rows to seven plus part of an eighth.
- [x] Add normalized application icons with asynchronous exact-activity loading, in-flight coalescing, package-local invalidation, and a bounded process cache.
- [ ] Keep animation restrained and tied to navigation or state changes.
- [ ] Test touch targets without turning the interface into oversized Material card soup.

### Milestone 3 — Core product functionality

#### Applications

- [x] Search and filtering with independent per-surface queries, stable component-identity selection, and controller/touch/native-editor behavior.
- [x] Keep Applications as one continuous list: Up/Down centers the controller selection, and Left/Right jumps to the adjacent viewport on the targeted surface, with touch/fling gating and stale-host/layout fencing.
- [ ] Favorites and user-defined ordering.
- [ ] Sorting and practical grouping.
- [ ] Add an explicit opt-in multi-select mode for bulk **Add to folder**. Keep normal Open and Options single-app; defer bulk uninstall.
- [x] Listen for current-user package install, removal, change, availability, and label/enablement refresh signals.
- [x] Keep multiple launcher activities distinct by component identity and expose concise component details/disambiguation in Applications presentation.
- [ ] Consider work profiles and additional users after current-user behavior is stable.

#### Ambient and spatial shell

- [x] Let Ambient remain deliberately sparse; backdrop, restrained identity, or a clock are sufficient without dashboard cards.
- [x] Support custom static backdrops and Android-managed static/live wallpaper across the native Home displays. The system and wallpaper service determine what each display receives.
- [ ] Evaluate procedural or Somn-rendered animated backdrops separately.
- [ ] Add persisted per-surface enabled order and Home anchor after the hardcoded spatial model is validated on hardware.
- [x] Add a compact direct navigator over the configured ordered spaces.
- [ ] Add a later zoomed-out overview as another presentation of the same ordered spaces.
- [ ] Keep recents, launch history, system notifications, and Android task switching outside Ambient unless a concrete launcher-owned workflow emerges.

#### Settings

- [ ] Per-surface enabled spaces, order, and Home anchor.
- [ ] Independent versus assist-when-idle secondary behavior after companion presentation exists.
- [ ] Input bindings and repeat behavior.
- [ ] Light/dark appearance and primary/secondary theme colors.
- [ ] Space visibility and tightly scoped shell-layout choices.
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

- [x] Add one application-context Preferences DataStore for implemented appearance state, beginning with backdrop URI and focal point.
- [ ] Extend the existing preferences path to stable per-logical-surface space order and anchor after the spatial model is validated.
- [ ] Persist favorites, bindings, assist policy, theme, and shell-layout choices only as those features become real.
- [ ] Restore useful state after process death without restoring invalid display IDs.
- [x] Replace ad-hoc package refresh with a process-scoped `LauncherApps.Callback`, debounced generation authority, and retryable discovery.
- [x] Add unit tests for semantic input normalization/deduplication, touch/controller continuation, selection, fixed-deck navigation, and focus invariants.
- [x] Add unit tests for independent space orders/anchors, targeted Home, local Back, clamped movement, and malformed persisted-configuration repair.
- [ ] Add targeted device tests for display assignment and task isolation where practical.
- [x] Keep Diagnostics available only from Settings in debuggable builds; retain structured logging.
- [ ] Avoid new Gradle modules until code size or dependency boundaries provide a concrete reason.

## Near-term design questions

- What is the smallest spatial navigator that remains obvious on both wide primary and narrow secondary viewports without rebuilding the old chrome stack?
- Which parts of an anchor space count as transient/nested state for the second Home press, and which useful query/selection state should survive?
- Should touching a future interactive companion transfer logical focus immediately, or first pin/convert it into an autonomous view?
- What explicit idle condition permits assist-when-idle without making a surface feel commandeered?
- Should each logical surface restore its last current space after process death, or always begin at its configured anchor?
- How should an Ambient presentation respond to input without becoming a hidden extra navigation layer?
- Which space owns shell-wide search, and should search appear as a space, overlay, or both?

## Design icebox observations

These are deliberately undecided observations to revisit when their surrounding behavior is stable. They are not requirements for the current Applications pass.

- Make corner shape a semantic theme token so later themes can choose square or rounded panels, rows, fields, buttons, and focus treatments without scattered component-specific shapes.
- Explore replacing the large `PRIMARY`/`SECONDARY` navigator segment with a compact surface-target pill or lamp. It should illuminate only for the logically focused surface and eventually use a selectable semantic color without weakening touch targeting or input clarity.
- Reconsider whether the Applications selection pane must remain persistent. It could later become contextual/summonable, show a larger application icon or other permissible app-provided artwork, or make room for special selection behavior. Automatic app screenshots are not assumed: normal public launcher APIs expose icons and metadata, not general Play-style screenshots or privileged recents snapshots.
- Treat orientation as surface-local hardware behavior. Thor's Primary panel rotates while the Secondary panel remains fixed, so responsive layouts and state restoration must not assume both surfaces share an orientation or rotate together.
- Explore visually merging the surface-target indicator with Ambient so a sparse Home does not reserve a large empty content region. Keep logical surface focus and current-space identity separate in the state model even if one presentation communicates both.

## Recommended immediate implementation

The next implementation pass is Applications fundamentals as defined in [UI_REWORK_PLAN.md](UI_REWORK_PLAN.md):

1. Add per-surface search state, filtered projections, and stable component-identity selection without coupling those behaviors to one panel arrangement.
2. Add the compact persistent search presentation and deterministic controller, keyboard, touch, Home, and Back behavior.
3. Validate native editor focus, IME ownership, resize behavior, and text delivery independently on both Thor displays.
4. Add normalized application icons with asynchronous loading, in-flight coalescing, package invalidation, and a small bounded cache after search geometry is settled.
5. [Complete] Replace fixed application page steps with continuous-list viewport jumps and centered controller row movement.
6. [Complete] Validate both native Home surfaces, logical focus, controller/keyboard/touch parity, OFF→ON fencing, and viewport retention before adding inspector/context/favorites behavior.
7. Add persisted order/anchor editing later through the existing DataStore and Settings path.

Context menus, companion projection, Files/Games implementations, new bindings, and speculative plugin or Gradle-module architecture remain outside this pass.

## Original recommended implementation (historical; superseded)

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
