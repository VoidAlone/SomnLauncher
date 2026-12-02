# Somn UI Rework Plan

This document preserves the settled scope and sequence for the Somn UI rework. It is the implementation contract for the passes below; changes to this direction should be deliberate rather than emerging incidentally during implementation.

## Settled product constraints

- **Home is Now/System, not Resume.** It should communicate current time and useful Somn/device state. It is not a recent-apps or resume surface.
- Do not add launch history or a process monitor.
- Home starts as one fixed viewport with no subtabs.
- Launcher activities remain opaque. A later pass may render an app-owned static backdrop and scrim; Somn will not depend on transparent activities or live wallpaper showing through.
- The current terminal-style interface remains available as a theme rather than being discarded.
- Applications is list-first.
- Settings contains Somn settings only, not a generic Android settings replacement.
- Tile mode, X/P, Start/T, and repeated Home behavior are deferred. Existing normalized but unbound input remains unbound.

## Pass sequence

### Pass 0 — Behavior contracts and plan

- Preserve the current surface/page state, page-local selection, logical-focus, touch activation, application-launch targeting, and Home/Back containment contracts before visual work.
- Preserve controller and keyboard semantics: directional selection, existing page controls, A/Enter confirm, and Y/F logical focus.
- Record the UI direction, pass boundaries, explicit deferrals, and validation safety notes here.
- Do not bind normalized X/P or Start/T input, add repeated Home behavior, or change launcher/task/display policy as part of the UI rework.

### Pass 1 — UI foundation

- Split the monolithic launcher screen into shell chrome, Home, Applications, Settings, shared primitives, responsive layout, and semantic design-token files.
- Extract semantic color, typography-role, spacing/density, border, selection/focus, and backdrop/scrim placeholder tokens.
- Keep the same text, dimensions, typography metrics, responsive breakpoints, state/callback contracts, touch targets, and controller/keyboard/touch behavior.
- Add a reusable wide/narrow primitive only where it removes real repetition; do not introduce modules, dependencies, persistence, or speculative UI frameworks.
- Treat before/after visual-baseline comparison, including Thor screenshots, as part of review. Unintentional density, typography, chrome, or viewport changes are regressions.

### Pass 2 — Backdrop

- Let the user select one static image through the Storage Access Framework and retain durable URI access where the provider permits it.
- Introduce the small DataStore needed to persist the selected URI and implemented appearance settings; do not persist runtime display IDs.
- Keep every launcher activity/window opaque and render an app-owned `SomnBackdrop` behind the shell rather than relying on content behind the window.
- Compute crop independently for each display/viewport. Support an optional normalized focal point so the important region can remain useful across different aspect ratios without storing device-specific pixels.
- Apply page-specific scrims/strength so Home can expose more of the image while Applications and Settings preserve contrast for dense content, focus, and selection.
- Defer blur, animation, parallax, system-wallpaper passthrough, transparent activities, and live-wallpaper integration.

### Pass 3 — Home Now/System

- Replace the shortcut-oriented Home composition with one fixed Now/System viewport; do not add Home subtabs.
- V1 trustworthy candidates are clock/date, battery and charging state, network connectivity, overall memory, storage, uptime, thermal state where supported, and secondary-panel state.
- Prefer omission or an explicit unavailable state over guessed, stale, privileged, or misleading metrics.
- Make no CPU-monitoring promise: do not add CPU usage, process lists, frequency dashboards, or a process monitor merely to fill the page.
- Do not add Resume, recents, launch history, favorites, or repeated Home behavior in this pass.

### Pass 4 — Applications fundamentals

- Keep Applications list-first in every layout.
- Add practical search/filtering and application icons with asynchronous loading and a small bounded cache.
- Make controller movement and viewport paging reflect the actual visible list viewport rather than a fixed assumed row count; preserve direct touch selection and scrolling.
- Keep A/Enter as launch/confirm. Multiple launcher activities must remain distinguishable rather than being silently collapsed.
- Do not add tile mode, favorites, context actions, inspector panels, X/P bindings, or Start/T bindings in this pass.

### Pass 5 — Inspector, context, and favorites

- Add selection details and contextual commands after list navigation/search/icons are stable: a side inspector when space allows and a controller-safe narrow treatment otherwise.
- Preserve **A/Enter = launch**. Use the existing semantic **Select/Context** command to open context actions instead of turning it into another confirm binding.
- Initial context actions are **Open here**, **Open on Primary**, **Open on Secondary**, **Favorite/Unfavorite**, and **Android App Info**, with unavailable display targets visibly disabled.
- Add favorite/unfavorite and the minimal ordering/presentation needed for favorites without changing Applications away from list-first.
- Keep destructive or unavailable actions explicit and focus-safe. Tile mode and new X/P or Start/T bindings remain deferred.

### Pass 6 — Settings

- Keep Settings limited to Somn-owned behavior and appearance; it is not a generic Android settings replacement.
- Reorganize only settings backed by real Somn behavior, such as implemented secondary-surface behavior, visible modules, input behavior, theme choice, or backdrop appearance.
- Build on the small DataStore introduced for backdrop/appearance in Pass 2 rather than introducing a second persistence path or claiming persistence begins here.
- Retain debuggable-only Diagnostics as an action rather than mixing probe output into ordinary settings.

### Pass 7 — Theme experiment

- Preserve the current terminal-style/TUI presentation as a selectable theme.
- Prototype an alternate visual treatment over the same semantic tokens, components, layouts, focus states, and behavior contracts.
- Compare themes for readability, density, touch/controller clarity, and dual-display consistency before choosing defaults.
- Do not use theme work to smuggle in page behavior, new bindings, tile mode, or feature-specific data.

### Pass 8 — Interaction review

- Review controller, keyboard, touch, logical focus, accessibility, selection visibility, responsive layout, rotation, and dual-display behavior as one system.
- Verify A launch versus Select context, search focus/exit, viewport paging, overlays/inspectors, favorites, Settings controls, and theme/backdrop contrast.
- Revisit deferred tile mode, X/P, Start/T, and repeated Home only as explicit product decisions after the implemented interaction model is stable; they remain deferred by default.
- Resolve interaction regressions and document any intentional contract change before beginning unrelated feature work.

## Validation rhythm

- Establish a visual baseline before each visual pass and compare the result at the same viewport, density, orientation, and representative state. Use Thor primary/secondary before/after screenshots for review where applicable.
- Keep each pass behavior-preserving except for the behavior explicitly named by that pass. Record intentional visual and behavior differences rather than folding them into unrelated work.
- During implementation, run focused tests or compilation after coherent edits. At pass completion run `:app:testDebugUnitTest`, `:app:assembleDebug`, `:app:assembleRelease`, `:app:assembleDebugAndroidTest`, and `git diff --check`.
- At interaction/display checkpoints, smoke-test narrow, wide, and short-wide layouts; runtime rotation; both Somn surfaces; and empty, loading, error, and populated application states where practical.
- Recheck controller, keyboard, and touch parity; logical-focus switching; page-local selection; Home/Back containment; launch targeting; scroll/viewport retention; readable selection/focus; and touch reachability.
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
