# Somn UI Rework Plan

This document preserves the settled scope and sequence for the Somn UI rework. It is the implementation contract for the passes below; changes to this direction should be deliberate rather than emerging incidentally during implementation.

## Settled product constraints

- **Home is a command and guarantee, not a mandatory dashboard space.** It returns the targeted logical surface to that surface's configured anchor; when already there, it restores the anchor space's canonical landing state.
- Somn is an ordered environment of launcher-owned spaces. Each logical `PRIMARY`/`SECONDARY` surface has an independent enabled order, current space, anchor, and space-local state. Runtime display IDs remain outside persisted configuration.
- Back unwinds transient or nested UI inside the current space and is consumed at that space's root. It does not move laterally between peer spaces.
- Global space navigation is finite and initially clamped. L1/R1, keyboard brackets, direct touch navigation, and future gestures or overview must operate on the same per-surface order.
- Every space and workflow must remain complete on one display. An idle second surface may later present revocable companion information or actions, but companion presentation must never be required or commandeer active work.
- Do not add launch history, a process monitor, or dashboard filler merely to occupy Home or a second display.
- Launcher activities remain opaque and render the app-owned `SomnBackdrop`; Somn does not depend on transparent activities or live wallpaper showing through. Animated or system live-wallpaper modes remain separate future work.
- The current terminal-style interface remains available as a theme rather than being discarded.
- Theme controls semantic visual treatment. Navigation rail/list placement is a shell-layout concern, while enabled spaces, order, and anchor are user configuration.
- Applications is list-first.
- Settings contains Somn settings only, not a generic Android settings replacement.
- Only spaces backed by real behavior should be exposed. Ambient, Applications, and Settings are sufficient for the first spatial-shell pass; Files, Games, and other optional spaces follow their actual implementations.
- Tile mode, X/P, and Start/T remain deferred. Existing normalized but unbound input remains unbound.

## Pass sequence

### Pass 0 — Behavior contracts and plan (completed baseline)

- Preserved the then-current surface/page state, page-local selection, logical-focus, touch activation, application-launch targeting, and Home/Back containment contracts before visual work.
- Preserved controller and keyboard semantics: directional selection, existing page controls, A/Enter confirm, and Y/F logical focus.
- Recorded the original UI direction, pass boundaries, explicit deferrals, and validation safety notes here.
- Did not bind normalized X/P or Start/T input, add repeated Home behavior, or change launcher/task/display policy. The deliberate Pass 3 spatial-shell revision now supersedes only the fixed page/Home/Back assumptions.

### Pass 1 — UI foundation (completed)

- Split the monolithic launcher screen into shell chrome, Home, Applications, Settings, shared primitives, responsive layout, and semantic design-token files.
- Extract semantic color, typography-role, spacing/density, border, selection/focus, and backdrop/scrim placeholder tokens.
- Keep the same text, dimensions, typography metrics, responsive breakpoints, state/callback contracts, touch targets, and controller/keyboard/touch behavior.
- Add a reusable wide/narrow primitive only where it removes real repetition; do not introduce modules, dependencies, persistence, or speculative UI frameworks.
- Treat before/after visual-baseline comparison, including Thor screenshots, as part of review. Unintentional density, typography, chrome, or viewport changes are regressions.

### Pass 2 — Backdrop (completed)

- Let the user select one static image through the Storage Access Framework and retain durable URI access where the provider permits it.
- Introduce the small DataStore needed to persist the selected URI and implemented appearance settings; do not persist runtime display IDs.
- Keep every launcher activity/window opaque and render an app-owned `SomnBackdrop` behind the shell rather than relying on content behind the window.
- Compute crop independently for each display/viewport. Support an optional normalized focal point so the important region can remain useful across different aspect ratios without storing device-specific pixels.
- Apply page-specific scrims/strength so Home can expose more of the image while Applications and Settings preserve contrast for dense content, focus, and selection.
- Defer blur, animation, parallax, system-wallpaper passthrough, transparent activities, and live-wallpaper integration.

### Pass 3 — Spatial shell and Ambient

Implement this pass as two separately reviewable changes: model/behavior first, then shell presentation.

#### Pass 3A — Space model and Home contract

- Replace the fixed conceptual `PageId` deck with stable built-in space identities and one explicit composition point. Home becomes a semantic command rather than a required `HOME` identity.
- Add a simple per-logical-surface configuration containing an ordered list of enabled space IDs and an anchor ID. Store configuration by `PRIMARY`/`SECONDARY`, never by runtime display ID or enum ordinal.
- Begin with hardcoded validated defaults rather than building the configuration editor at the same time:
  - Primary: Ambient → Applications → Settings; anchor Ambient.
  - Secondary: Applications → Ambient → Settings; anchor Applications.
- Keep shared feature data shared while retaining independent space-local query, selection, and navigation state for each logical surface.
- Make previous/next/direct space navigation consume the configured order. Keep boundaries clamped and make malformed, missing, or disabled anchors choose a deterministic enabled fallback.
- Implement targeted Home behavior: move a non-anchor surface to its anchor; when already at the anchor, dismiss that space's transient or nested state; then remain idempotent. Do not reset the other surface.
- Drive native Home behavior from Android's framework-delivered Home/secondary-Home re-entry for the receiving host. Do not add global Home interception, Accessibility, a watchdog, or launcher/task-policy changes.
- Change Back from the old cross-page return-to-Home rule to local unwinding only. Back at a top-level space remains contained, except ordinary non-default app mode may retain its explicit exit behavior.
- Organize touched code incrementally into shell and feature-focused Kotlin files/packages. Do not add a page inheritance hierarchy, runtime plugin registry, Navigation Compose graph, dependency-injection framework, ViewModel per space, or new Gradle module.
- Add focused state tests for independent orders, anchors, current spaces, selections, clamped navigation, targeted Home, local Back, disabled-anchor repair, and secondary loss/focus invariants before visual changes.

#### Pass 3B — Chrome reduction and Ambient

- Add a deliberately sparse Ambient space that renders the configured backdrop or opaque fallback without inventing a metrics dashboard. Any identity copy or clock must remain subordinate to the resting visual rather than justify the space with cards.
- Replace the current permanent header, page-tab row, status row, spacers, and command footer with substantially lighter shell chrome. Keep the current space and logical-focus target unmistakable without spending multiple rows on diagnostic prose.
- Provide one responsive spatial navigator over the configured order. A bottom strip, compact rail, or narrow alternative may vary by layout, but every presentation must expose the same current space and ordering.
- Move routine status text to transient or contextual presentation rather than reserving a permanent full-width row. Move command education to an explicit help/overview treatment or concise contextual hints rather than an always-visible footer.
- Preserve opaque composition, touch reachability, controller/keyboard parity, and visible focus. Do not treat the exploratory mockups as pixel specifications.
- Capture primary and secondary baselines before the chrome change, then compare content bounds and visible Applications rows on Thor afterward.
- Do not add search, icons, Files/Games placeholders, context menus, companion panels, order editing, or new bindings in this visual step.

### Pass 4 — Applications fundamentals

- Keep Applications list-first in every layout.
- Add practical search/filtering and application icons with asynchronous loading and a small bounded cache.
- Make controller movement and viewport paging reflect the actual visible list viewport rather than a fixed assumed row count; preserve direct touch selection and scrolling.
- Keep A/Enter as launch/confirm. Multiple launcher activities must remain distinguishable rather than being silently collapsed.
- Do not add tile mode, favorites, context actions, inspector panels, X/P bindings, or Start/T bindings in this pass.

#### Pass 4A — Search and layout-independent application state

- Keep the canonical discovered catalog shared, but keep each surface's query, selected component identity, and Applications interaction target independent. Filtering is a derived projection that preserves catalog order and matches the query case-insensitively against labels and package names.
- Store selection by stable component identity rather than visible-list index. Retain that identity while it remains in the filtered projection; otherwise select the first result. A projection with no results has no launchable selection.
- Keep dataset identity, projection, selection, editor interaction, viewport state, icon state, and panel placement separate. `ApplicationsPage` remains a small feature orchestrator over ordinary search, list, and selection presentations; do not introduce docking, panel registries, page inheritance, or layout-owned feature behavior.
- Present one compact persistent search row above every Applications body state, including loading, discovery error, empty catalog, filtered results, and no results.
- Controller focus begins in the list. Up from the first result, or from an empty projection, moves to the search row; Down returns to the list. Confirm while the search row is targeted requests native editor focus and the IME rather than launching. Touching search both activates that logical surface and requests editing directly.
- While the editor owns native text focus, printable keyboard-origin controls go to text entry instead of Somn's W/S/A/D, F, Space, or bracket shortcuts. Controller and D-pad controls remain semantic.
- Back first leaves search interaction and dismisses native focus/IME while preserving the query, then clears a nonempty query, then follows the existing space-root containment policy. An ordinary primary app host may exit only after those local unwind steps are exhausted.
- Shoulder navigation preserves the query. Targeted Home always normalizes the receiving anchor; an Applications anchor clears its query and editor interaction, reconciles selection against the full catalog, and cannot replay an old IME request.
- Treat IME display ownership as a hardware gate rather than assuming Compose focus proves success. On Thor, verify touch and controller entry independently on displays 0 and 4, text delivery to the intended surface, resize behavior, Back unwinding, shoulder return without stale IME replay, and logical focus differing from Android window focus.
- Implement filtering and deterministic selection first, then icons and final row geometry, then viewport-derived paging. The temporary fixed page step must operate on the filtered projection and must not become part of the search architecture.

#### Pass 4B — Application icons and final row geometry

- Keep icon loading as shared process-lifetime feature data owned by the existing Android-effect/session layer. Do not put bitmaps, loading state, failures, or cache policy into either surface's Applications interaction state.
- Resolve and load the exact launcher activity for its component and user on a worker dispatcher. Normalize each drawable into a software bitmap, key requests by component/user/target pixels/density/package revision, and never collapse activity-specific icons into one package icon.
- Coalesce identical in-flight requests across both displays in a loader-owned scope. Use a small 4 MiB byte-bounded LRU plus bounded negative results; eviction must not recycle bitmaps that Compose may still draw.
- Invalidate affected package icons immediately from `LauncherApps.Callback`, reject completions from old package revisions, and prune deleted components after a successful catalog publication. Visual invalidation must not change query, selection, scroll, logical focus, space, or Home state.
- Reserve a fixed icon slot before loading. Use one neutral muted placeholder for loading and failure, no per-row spinner, crossfade, generated monogram, global error status, or new image-loading dependency.
- Final compact geometry uses a 24 dp icon and 32 dp minimum row; regular geometry uses a 32 dp icon and 52 dp minimum row. Keep these as explicit density tokens so intrinsic drawable size cannot change row height, and preserve roughly six complete rows in Thor's compact Secondary viewport.
- Keep distinct launcher activities distinguishable in selection details and regular metadata without widening this pass into inspector behavior. Preserve direct row touch, stable identity selection, search, and the temporary fixed page step unchanged.
- Validate simultaneous Primary/Secondary requests, loading placeholders, success and failure fallback, package replacement/invalidation, memory-pressure cache clearing, both Thor panel geometries, OFF→ON restoration, and unchanged native Home ownership before beginning viewport-derived paging.

#### Pass 4C — Viewport-derived Applications navigation

- Replace the temporary fixed page step with the number of fully visible application rows in the logically targeted surface's real `LazyColumn` viewport. Clipped edge rows do not enlarge the stride; if the viewport intersects rows but none is complete, use one.
- Keep `LazyListState` and scroll position local to each Compose renderer. A small process-session registry may retain only the latest neutral viewport observation per logical surface; neither `LauncherState` nor `ApplicationsState` stores Compose objects, pixels, row counts, or layout state.
- Identify an observation by the exact ordered component keys in the current filtered projection. Reject stale measurements after query/catalog changes, same-sized reorder, layout invalidation, host replacement, or OFF→ON restoration rather than falling back to an assumed row count.
- Give each renderer an owner identity so a disposed Activity, Presentation, or obsolete Secondary host cannot publish or clear a replacement renderer's viewport. Primary and Secondary observations remain independent even when controller input is received by one Android window while Somn's logical focus targets the other.
- Consume page commands as no-ops while Search is targeted, results/selection/measurement are unavailable, the projection identity differs, or touch scrolling is in progress. Preserve existing Up/Down, text-entry priority, touch scrolling/selection, Home, Back, shoulder, launch, and icon behavior.
- Keep a fully visible selected row in place, reveal only the clipped amount for an edge-partial row, and scroll directly to an offscreen selected identity. Do not continuously fight ordinary touch scrolling merely because the selected row is no longer visible.
- Invalidate pre-resize observations for IME, rotation, responsive layout, and projection changes. Verify filtered and unfiltered page movement, boundaries, no-results/Search containment, selection visibility, logical cross-display targeting, Primary-only rotation, Secondary OFF→ON, and stale host handoff before closing Applications fundamentals.

### Pass 5 — Inspector, context, and favorites

- Add selection details and contextual commands after list navigation/search/icons are stable: a side inspector when space allows and a controller-safe narrow treatment otherwise.
- Preserve **A/Enter = launch**. Use the existing semantic **Select/Context** command to open context actions instead of turning it into another confirm binding.
- Initial context actions are **Open here**, **Open on Primary**, **Open on Secondary**, **Favorite/Unfavorite**, and **Android App Info**, with unavailable display targets visibly disabled.
- Add favorite/unfavorite and the minimal ordering/presentation needed for favorites without changing Applications away from list-first.
- Make every action available on the source display first. A later companion presentation may project established details/actions onto an opted-in idle surface without becoming their only home.
- Keep destructive or unavailable actions explicit and focus-safe. Tile mode and new X/P or Start/T bindings remain deferred.

### Pass 6 — Settings

- Keep Settings limited to Somn-owned behavior and appearance; it is not a generic Android settings replacement.
- Reorganize only settings backed by real Somn behavior, such as implemented secondary-surface behavior, visible spaces, per-surface order and anchor, input behavior, theme choice, shell-layout choice, or backdrop appearance.
- Build on the small DataStore introduced for backdrop/appearance in Pass 2 rather than introducing a second persistence path or claiming persistence begins here.
- Persist stable space IDs for logical `PRIMARY`/`SECONDARY` profiles and repair disabled, unknown, duplicate, empty, or missing-anchor configurations deterministically. Never persist a display ID.
- Keep the configuration surface intentionally small: order and anchor first; do not introduce a preference matrix for every possible automatic cross-display reaction.
- Retain debuggable-only Diagnostics as an action rather than mixing probe output into ordinary settings.

### Pass 7 — Theme experiment

- Preserve the current terminal-style/TUI presentation as a selectable theme.
- Prototype an alternate visual treatment over the same semantic tokens, components, focus states, and behavior contracts.
- If comparing a bottom strip, vertical list, or XMB-like rail, model that separately as a shell-layout presentation over the same ordered spaces. A theme may style that presentation but must not change its semantics.
- Compare themes for readability, density, touch/controller clarity, and dual-display consistency before choosing defaults.
- Do not use theme work to smuggle in space ordering, Home behavior, new bindings, tile mode, or feature-specific data.

### Pass 8 — Interaction review

- Review controller, keyboard, touch, logical focus, accessibility, selection visibility, responsive layout, rotation, and dual-display behavior as one system.
- Verify configured anchors, targeted and repeated Home, local Back, clamped space movement, A launch versus Select context, search focus/exit, viewport paging, overlays/inspectors, favorites, Settings controls, and theme/backdrop contrast.
- Verify every workflow with the secondary display unavailable or OFF. Then verify that any implemented assist-when-idle presentation does not displace active work and collapses without losing capability.
- Revisit deferred tile mode, X/P, and Start/T only as explicit product decisions after the implemented interaction model is stable; they remain deferred by default.
- Resolve interaction regressions and document any intentional contract change before beginning unrelated feature work.

## Validation rhythm

- Establish a visual baseline before each visual pass and compare the result at the same viewport, density, orientation, and representative state. Use Thor primary/secondary before/after screenshots for review where applicable.
- Keep each pass behavior-preserving except for the behavior explicitly named by that pass. Record intentional visual and behavior differences rather than folding them into unrelated work.
- During implementation, run focused tests or compilation after coherent edits. At pass completion run `:app:testDebugUnitTest`, `:app:assembleDebug`, `:app:assembleRelease`, `:app:assembleDebugAndroidTest`, and `git diff --check`.
- At interaction/display checkpoints, smoke-test narrow, wide, and short-wide layouts; runtime rotation; both Somn surfaces; each configured anchor; and empty, loading, error, and populated application states where practical.
- Recheck controller, keyboard, and touch parity; logical-focus switching; space-local selection; targeted Home/local Back containment; launch targeting; scroll/viewport retention; readable selection/focus; and touch reachability.
- Use a focused regression loop after review findings: reproduce against the baseline, make the smallest scoped correction, rerun build checks, and repeat the affected device comparison.

### Connected-test safety

`connectedDebugAndroidTest` has an auto-uninstall hazard: the Android Gradle test flow may uninstall the target/test packages after execution. Do not run it casually on a device where Somn is the selected Home launcher, because removing the active launcher can disrupt Home routing. Prefer building `assembleDebugAndroidTest` during routine validation and run connected tests only in a controlled device session with a recovery launcher available.

## Pass 1 implementation note

- Split shell chrome, Home, Applications, Settings, responsive layout, shared primitives, and semantic design tokens into focused files.
- Preserved the existing state/callback contracts, text, touch targets, list behavior, focus indication, responsive breakpoints, and visual values.
- The backdrop tokens are placeholders only; the screen still renders the same opaque solid canvas.
- Verified with `:app:testDebugUnitTest`, `:app:assembleDebug`, `:app:assembleRelease`, `:app:assembleDebugAndroidTest`, and `git diff --check`.
- Installed with `adb install -r` on Thor `74e327cc`. Primary and secondary screenshots matched the pre-refactor panel bounds, shell geometry, typography density, and visible application-row count after correcting inherited Material text metrics.
- Physical-controller validation confirmed Applications D-pad navigation, L1/R1 page changes, and Y logical-focus transfer. Captures confirmed independent primary/secondary pages and selections, with primary `FOCUSED` and secondary `READY`.
- Somn remained the resolved default HOME, both display tasks remained present, and read-only `dual_screen_display_mode` remained `0`.
- Deferred exactly as planned: wallpaper/backdrop selection, persistence/DataStore, new Home metrics, search, icons, context panels, favorites, tile mode, new bindings, and repeated Home.

## Pass 2 implementation note

- Added one static-image picker through `OpenDocument`, with separate Activity Result registrations on `MainActivity` and the shared secondary Activity host. Presentation fallback requests route through its owning `MainActivity`; no Presentation is treated as an Activity Result registry owner.
- Added one application-context Preferences DataStore for only the backdrop content URI and normalized focal X/Y values. Focal values default to `0.5, 0.5` and are clamped to `0..1`; runtime display IDs, pages, selections, and logical focus are not persisted. URI changes persist first, then release a different previous persistable read grant; failed persistence retains the previous grant and attempts to release any newly acquired grant.
- Added app-owned `SomnBackdrop` rendering beneath the existing shell. Standard `ImageDecoder` work runs on `Dispatchers.IO`, targets a viewport-derived size capped at 3072 px/6 MP, and uses a 24 MB LRU cache. Missing, revoked, or undecodable URIs leave the opaque solid fallback visible.
- Each Compose viewport applies its own `ContentScale.Crop` and normalized focal alignment. Only when that specific viewport has successfully decoded and rendered an image does Home use the lightest page scrim, Applications a stronger scrim, and Settings the strongest scrim plus mostly opaque panels. With no rendered image—including missing, stale, revoked, or undecodable URIs—no scrim is drawn and panels remain fully opaque, preserving the exact Pass 1 solid-fallback appearance independently per display.
- Added Settings actions for choose, clear, four 0.1 focal adjustments, and focal reset. The shared ordered action model drives state bounds, UI rows, and activation; diagnostics remains appended only in debuggable builds. Existing A/Enter activation is reused, with no new Select, X/P, Start/T, or repeated-Home binding.
- Settings keeps the validated two-pane wide layout. Thor review exposed that placing the full wrap-content Shell State panel above Actions could consume the narrow secondary viewport despite the weighted Actions container, and a first compact treatment still left too little room for multiple actions. Narrow Settings now uses one concise, ellipsized state line and gives all remaining height to Actions; only its existing action `LazyColumn` scrolls, and controller selection continues to animate the selected row into view. Focal action copy describes crop bias because an axis changes visibly only when `ContentScale.Crop` crops that axis.
- Final Thor hardware retest confirmed narrow Settings controller auto-scroll: D-pad traversal kept the selected `OPEN DIAGNOSTICS` row visible at the bottom of the scrolled Actions viewport. Activating `CLEAR BACKDROP` switched both native Home surfaces to the opaque solid fallback, removed `backdrop_uri` from DataStore while retaining the focal point, and logged release of the persisted document URI permission. Primary and secondary remained separate true Home tasks and no explicit workspace appeared.
- Persistent launcher Activity themes now explicitly use an opaque canvas background with wallpaper display disabled, and the Presentation window has an explicit opaque background. The short-lived routing-only `LauncherEntryActivity` retains its existing transparent theme.
- Added focused unit coverage for preference mapping/defaulting/clamping, URI-grant release planning, focal crop positioning, bounded decode sizing, and Settings action ordering/resolution.
- Verified `:app:testDebugUnitTest`, `:app:assembleDebug`, `:app:assembleRelease`, and `:app:assembleDebugAndroidTest` in one successful Gradle invocation. `git diff --check` was also run successfully. No `connectedDebugAndroidTest` run was performed; Thor validation used non-destructive package replacement, read-only inspection, screenshots, and manual controller/display checks.
- Provider limitation: when a document provider refuses persistable read access, the selected image can work under its transient grant but may fall back to the solid canvas after that grant ends. Choosing or clearing a backdrop does not change display/task policy or shell page, selection, and focus state.

## Pass 3A implementation note

- Replaced `PageId` with stable built-in `SpaceId` identities and an explicit `LauncherScreen` composition host. The existing Home content temporarily renders Ambient so this behavior-only pass retains the Pass 2 geometry.
- Added non-persisted, per-logical-surface order and anchor configuration. Defaults are Primary Ambient → Applications → Settings and Secondary Applications → Ambient → Settings; pure stable-ID normalization drops unknown/duplicate entries, repairs empty orders, and chooses the first enabled space for a missing or disabled anchor.
- Previous/next and direct touch navigation use each surface's order and clamp at its boundaries. Shared catalog data remains process-wide while current space and built-in selections remain surface-local.
- Framework-delivered Home targets only the receiving surface, moves it to its anchor, and explicitly performs a currently no-op landing normalization when already anchored. Primary handles both a genuinely fresh Home host and `onNewIntent`; an Activity-scoped `ViewModel` distinguishes fresh creation from configuration recreation even though the Home Activity uses `stateNotNeeded`. Secondary handles unambiguous single-top re-entry without treating Android's indistinguishable cold-boot/panel-wake creation as a user Home command, so automatic creation does not reset preserved space or steal logical focus. No global Home interception, task-policy change, or persistence was added.
- Secondary re-entry refreshes topology and revalidates current display power before Home can act. OFF, unavailable, or absent secondary targets retain their hidden space state and Primary logical focus. Omitted spaces are also removed from Ambient and Settings shortcut actions rather than leaving visible dead destinations.
- Back now remains local and is consumed at each built-in space root. Android-system Back still targets/focuses its receiving host, semantic Back still follows logical focus, and ordinary non-default primary app mode retains its explicit exit result.
- Focused unit coverage includes default/custom orders, anchors, malformed configuration repair, independent selections/current spaces, clamped movement, targeted/repeated Home, local Back, and existing secondary focus/loss invariants. Pass 3B chrome reduction and sparse Ambient redesign remain pending.
- Thor review captured untouched Pass 2 baselines, installed non-destructively, and confirmed the distinct Primary and Secondary orders visually. Display-targeted shoulder input moved only the logically focused surface; display-targeted Home returned Primary Applications → Ambient and Secondary Ambient → Applications without changing the other surface. Repeated Home remained stable, and controller Back at Primary Applications was consumed without lateral movement.
- Hardware review exposed that a freshly created Primary Home could land on Ambient while retaining Secondary logical focus until a second Home action. Fresh Primary Home creation now applies the same targeted Home contract as re-entry, while configuration recreation retains its Activity-scoped lifecycle marker and remains exempt. A package-replacement/Recents reproduction confirmed one successful Home action created native Primary Home at Ambient with Primary logical focus.
- Final inspected Primary and Secondary activities remained genuine `type=home` tasks, no explicit workspace appeared, Somn remained the selected Home, and read-only `dual_screen_display_mode` remained `0`.
- A later final `adb install -r` unexpectedly cleared Android's selected-Home choice and opened the system resolver; no command changed the default. The user manually reselected Somn with **Always** before final read-only verification.
- The exact final debug APK then installed successfully with package replacement, retained Somn as selected Home, and produced no Activity/ViewModel startup crash. One display-targeted Home event per panel created native Primary and Secondary `type=home` tasks with Primary at Ambient, Secondary at Applications, their distinct configured orders visible, and zero explicit-workspace records.
- A user-driven lower-panel OFF → ON cycle completed without writing the OEM setting. Mode `0 → 1` was observed as Somn `ON → OFF` even while Android initially continued to report display 4 as logically ON; the native secondary task remained parked and no fallback appeared. Mode `1 → 0` produced `OFF → ON`, restored that same native secondary Home task visibly at Applications, preserved Primary Ambient/focus, and produced no crash.

## Pass 3B implementation note

- Replaced the permanent header/tab/status/footer stack with one 48 dp bottom spatial navigator. It preserves each surface's configured order, direct touch targets, a highlighted current space, and explicit surface/logical-focus state.
- Routine status now appears only on the logically focused surface as a bounded small overlay and expires after 3.5 seconds instead of reserving a full-width row. Repeated identical events still retrigger it, expired events do not replay after recreation, and the opaque overlay consumes touches rather than activating obscured controls. Applications retains its inline loading, empty, and retryable error presentations.
- Reduced Ambient to the app-owned backdrop or opaque fallback plus restrained Somn identity, clock, and date; removed its diagnostics, metrics, cards, shortcut panel, and obsolete invisible Up/Down/Confirm selection. Direct touch and previous/next space navigation remain in the shared navigator.
- Ordered-space navigation and bindings, app and Settings functionality, display/task policy, and persistence were unchanged; only Ambient's obsolete invisible selection/Confirm behavior was removed with its shortcut panel. Final gates passed `:app:testDebugUnitTest`, `:app:assembleDebug`, `:app:assembleRelease`, `:app:assembleDebugAndroidTest`, and `git diff --check`; no connected test was run.
- Pass 3A baselines were preserved under `/tmp/opencode/somn-pass3b-baseline/`. On Thor, the settled Secondary Applications viewport increased from about four fully visible rows to seven full rows plus part of row eight while retaining its selection pane and 48 dp navigator.
- Exact-device captures confirmed sparse Primary and Secondary Ambient presentations, distinct configured orders, visible logical-focus treatment, and opaque fallback composition. Repeated identical Home-at-anchor status retriggered after fading and appeared only on the logically focused Secondary surface.
- Direct touch moved Secondary Applications → Ambient through the navigator, L1 returned Ambient → Applications in Secondary order, and the Settings target remained directly touch-reachable. Somn remained selected Home with native Primary/Secondary `type=home` tasks, OEM mode `0`, no explicit workspace, and no crash.
- Final targeted checks confirmed Confirm on Ambient remained a no-op rather than activating an invisible legacy shortcut. With Applications row 2 selected, showing a two-line status and tapping over the obscured row 1 left row 2 selected, confirming the transient overlay consumes touch instead of passing it through.

## Pass 4A implementation note

- Added independent per-surface Applications state for query, selected component identity, SEARCH/LIST interaction target, and consumable revisioned IME requests. Filtering is a pure case-insensitive label/package projection over the canonical catalog and preserves catalog order and distinct launcher activities.
- Selection is no longer stored as a catalog or filtered-list index. Query and catalog changes retain the selected component while visible, otherwise choose the first projected result, and produce no selection for no results. Touch rows now carry component identity; the temporary fixed left/right page step operates only on the filtered projection.
- Added one compact persistent search row above loading, error, empty, populated, and no-results bodies. The editor/focus behavior is isolated in `ApplicationSearch.kt`; list, selection/details, projection, and responsive pane placement remain independently rearrangeable without a panel framework.
- Up from the first result or an empty projection targets Search without opening the IME; Down returns to List; Confirm or direct touch requests native focus and the IME. Printable keyboard-origin controls pass to the editor while it owns focus, while controller and D-pad controls retain semantic routing.
- Back leaves Search and tears down the native input connection while preserving the query, then clears the query, then is consumed at the Applications root. Shoulder navigation preserves query and interaction target but clears pending IME work, so returning cannot replay the keyboard. Targeted Home on Secondary's Applications anchor clears its query/editor without mutating Primary.
- Thor exposed two focus/IME issues during review. A focus callback initially mistook recomposition's current-focus report for a new touch and re-entered Search after Back; touch activation now comes from a non-consuming pointer-down handler instead. FUTO's display-4 IME also ignored polite hide/clear requests while the text field retained its input connection; the editor is now enabled only while Search is targeted, making Back reliably release focus and hide the IME.
- A clean cross-display probe confirmed another platform boundary: controller input received by Primary can move Somn's logical Secondary target to Search, but unpinned FUTO kept Android's current IME client on display 0 and ignored Secondary's show request. Somn retains the best-effort request because pinned keyboard layouts may deliberately render on one panel while editing another; remote Confirm also shows a transient “touch SEARCH here if it stays hidden” fallback instead of failing silently.
- Untouched Pass 3B baselines were recaptured under `/tmp/opencode/somn-pass4-baseline/`; Pass 4A evidence is under `/tmp/opencode/somn-pass4-hardware/`. Secondary retains six full application rows after adding the 48 dp search target, versus seven plus part of an eighth before search.
- Hardware checks confirmed touch text entry and controller Up → Confirm entry on displays 0 and 4, correct per-display IME ownership and `adjustResize`, keyboard text delivery including shortcut letters, independent simultaneous surface queries, deterministic no-results/disabled Open, three-stage Back, shoulder query retention without IME replay, and targeted Secondary Home normalization. Somn remained the resolved default Home, native Primary/Secondary `type=home` tasks remained, read-only OEM mode remained `0`, and no explicit workspace appeared.
- Final gates passed `:app:testDebugUnitTest`, `:app:assembleDebug`, `:app:assembleRelease`, `:app:assembleDebugAndroidTest`, and `git diff --check`. No connected test was run.

## Pass 4B implementation note

- Added one process-scoped exact-activity icon loader shared by every host. It resolves the requested component/user through `LauncherApps`, rasterizes into normalized software bitmaps off the main thread, coalesces identical work across displays, and uses a 4 MiB byte-bounded LRU plus bounded negative results.
- Package callbacks now filter non-current users before immediately invalidating only the affected package/user epoch. Owner-side completion publishes and removes work even when every Compose waiter disappears; stale or cleared work cannot repopulate the cache. Terminal catalog attempts acknowledge callback waves so failures cannot strand placeholders, while successful catalogs also prune removed components.
- Compose reserves a fixed muted placeholder and resets it immediately for the affected request or global memory-clear epoch. Compact rows use 24 dp icons with a 32 dp minimum; regular rows use 32 dp icons with a 52 dp minimum. Selection metadata exposes concise component identity, and distinct launcher activities remain separate.
- Pure tests cover key identity, geometry policy, byte/failure bounds, LRU order, all-waiter cancellation, owner-side publication, key-local invalidation, callback-wave coalescing, clearing active work, pre-cancelled owner scopes, and stale-completion rejection.
- Thor retained seven complete Primary rows plus part of an eighth and six complete Secondary rows plus part of a seventh. Hardware checks covered simultaneous display rendering, display-4 search/IME resize, icon-slot touch selection, `RUNNING_LOW` placeholder/reload behavior, OFF→ON restoration, and a same-APK `adb install -r` replacement of AM2R. Evidence is under `/tmp/opencode/somn-pass4b-hardware/`; the Pass 4A comparison baseline is under `/tmp/opencode/somn-pass4b-baseline/`.
- Final gates passed `:app:testDebugUnitTest`, `:app:assembleDebug`, `:app:assembleRelease`, `:app:assembleDebugAndroidTest`, and `git diff --check`. The final APK was installed only with `adb install -r`; Somn remained default Home, OEM mode remained `0`, one native Somn Home task remained per panel after wake/unlock, and no connected test ran.

## Pass 4C implementation note

- Replaced the temporary fixed page step with each targeted surface's measured fully visible rows. Exact ordered component keys, measurement generations, and process-issued owner leases reject stale projection, layout, topology, and overlapping-host observations without a fallback count.
- `LazyListState` remains renderer-local. Host lifecycle epochs and synchronous topology invalidation fence stopped hosts and Secondary OFF→ON, while fresh keyed layout evidence is required before publication.
- Android host DOWN/UP/CANCEL owns the physical-touch gate. DOWN invalidates immediately, release forces idle republication, fling remains blocked by `LazyListState.isScrollInProgress`, and touch epochs cancel pending reveal work. Manual scrolling can leave the selected row offscreen without snapback.
- Thor exposed that Android can swallow the first directional DOWN after entering touch mode and deliver only UP. The semantic mapper now recovers only orphan directional UP events; normal DOWN/UP still moves once, action-button UP never activates, and native text-entry priority is unchanged.
- Hardware confirmed Primary row 1 → row 8 from seven complete rows, Secondary row 1 → row 7 from six, page no-op during an active drag, free offscreen touch scrolling, Primary-received input targeting Secondary row 7 → row 13 with Secondary geometry, and normal paging after a user-driven Secondary OFF→ON cycle. Evidence is under `/tmp/opencode/somn-pass4c-hardware/`; the fixed-step comparison is under `/tmp/opencode/somn-pass4c-baseline/`.
- Final gates passed `:app:testDebugUnitTest`, `:app:assembleDebug`, `:app:assembleRelease`, `:app:assembleDebugAndroidTest`, and `git diff --check`. The reviewed APK was installed only with `adb install -r`; no connected test ran.
