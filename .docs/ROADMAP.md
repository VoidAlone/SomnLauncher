# Somn Launcher — roadmap

[Current status](README.md) lists what's implemented. This page tracks what remains; the [project brief](../app/ProductGoals) covers the broader direction.

## Next pass

1. **Isolate live-wallpaper gestures on Thor.** Keep the same interactive wallpaper and drag on the same empty Ambient area with Somn's static backdrop off, then on. Record which panel and whether the wallpaper reacts in either case. If neither works, check that same wallpaper in another launcher as a baseline before blaming Somn's backdrop. Don't change drawer input or tint during this check; keep the existing translucency.
2. **Make per-display settings easier to identify.** Consider a small Top/Bottom label so it's obvious which preferences a screen edits. App icon packs remain shared.
3. **Try one appearance override at a time.** Keep Soft and Terminal as presets; try a corner-style override before outer gaps or color roles. Gaps and drawer density change the available viewport; drawer tint/opacity, item fill, and wallpaper dimming are separate controls.

## Device checks still worth doing

- **Launching and returning:** try several real apps on each display, record any that ignore or reject the requested target, and check what happens to the other Somn surface when opening or returning.
- **Window and lifecycle edges:** broaden sleep/wake, process recreation, rotation, IME, and immersive edge-swipe coverage. Lower-panel OFF→ON without focus theft was already verified on Thor; don't treat that as full lifecycle coverage.
- **Beyond the daily-driver layout:** check a narrower single-screen viewport and Bottom with constrained space, especially picker fallback, controls readability, and touch targets.

## Parked, not the next pass

| Area | Open decisions |
| --- | --- |
| Apps organization | Folder/search semantics, picker row icons and custom glyphs, favorites, sorting/automatic grouping, and opt-in bulk add. Keep normal Open and Options single-app. |
| Visual customization | Grid/list density, palette editing, static backdrop color, and more icon-pack features (masks, dynamic icons, per-app overrides). The press-only ripple didn't read clearly on Thor; don't spend a pass on it without a reason. |
| Shell state | Editable and persisted per-display space order and Home anchor; useful restoration after process death without saving runtime display IDs. |
| Ambient and companion surfaces | Keep Ambient sparse. Explore widget hosting or Somn-rendered backdrops separately. Companion views must not take over active work or make any workflow require two screens. |
| Somn live wallpaper | Separate concept, not a fix for gesture delivery: a hypnagogic clock with thumbprint-like lines, or a glitchy white backdrop with pillars for hours and dots for minutes. |
| Global input | Decide whether Somn needs opt-in global shortcuts at all. Keep Somn logical focus separate from Android/OEM controller routing. |
| Later product spaces | Files, local ROM and music libraries, optional RomM/Jellyfin connections, then other integrations if useful. Start with complete local workflows, not a module or plugin framework. |

If grid motion needs another pass, extract and test the pure glide planner before refactoring both viewport implementations (`78f423b` is the snap checkpoint; `88d457f` adds the glide).
