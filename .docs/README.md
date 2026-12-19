# Somn Launcher — current status

**Checkpoint: Dec 18, 2026 (`ui/shell-polish-a`).** Somn is in daily-driver polish on the AYN Thor. Native dual-screen Home and the Apps drawer are in place; the next open question is wallpaper gestures, not wallpaper rendering.

## What's working

| Area | Current behavior |
| --- | --- |
| Android Home | Package: `com.voidalone.somnlauncher`. When Somn is selected as the default launcher, Android hosts native Home on both Thor displays. Lower-display icon entry has a separate compatibility workspace; Presentation is for ordinary app mode, not native Home. Somn observes lower-panel power and returns logical focus to Top when Bottom is unavailable; it doesn't control panel power. |
| Shell | Ambient, Apps, and Settings are independent on each display. Home returns the targeted surface to its anchor (Ambient on Top, Apps on Bottom). Space order and anchors are built-in, not editable. B/Esc follows logical focus; Android Back unwinds the receiving surface. |
| Apps | Current-user app catalog refreshes on package changes. Per-display list/grid layouts, collection, query, and selection; app options include App info and explicit Top/Bottom launch targets. Actual launch placement still depends on Android and the app. |
| Controller | List Up/Down centers the selection; Left/Right jumps roughly half a viewport. Grid Up/Down glides rows under the cursor once it reaches the midpoint, then moves the cursor toward the edge when scroll space runs out. Left/Right stays within the row without wrapping. Touch scrolling is unchanged. |
| Folders and search | Manual folders are saved and shared; browsing is per display. Create, rename, delete, add, and remove are implemented. Folders can appear in a picker, side rail, or bottom strip (Labels, Adaptive dots, Semantic dots, or Compact tabs). Long-press or right-click a folder to rename or delete it. Search covers All Apps even when started from a folder; clearing that search restores the folder and its previous selection. Clearing from All Apps doesn't request the keyboard. |
| Appearance and Settings | Terminal and Soft, immersive mode, drawer layout, selection panel, folder-picker placement, strip style, and idle item fill are per-display choices. **Soft + immersive, grid on Top and compact list on Bottom** is the tested daily-driver setup, not the factory default. Settings groups these under Appearance, Drawer, and Display; Diagnostics is debug-only. |
| Icons | **Settings → Appearance → App icons** selects system icons or a compatible installed pack for both displays. Exact component matches override stock icons; unmatched apps keep theirs. The Crayon pack worked smoothly in the Thor trial. |
| Wallpaper | Android wallpaper shows through both native Home windows; one Thor trial had live wallpaper on Top and static on Bottom. Somn also supports a custom static backdrop. Whether the live wallpaper receives drag gestures, and whether Somn's backdrop affects that, is unresolved. |

**Controls:** Use **Settings → Controls** for current bindings. L1/R1 changes spaces, Y/F changes logical display focus, L2/R2 cycles Apps folders, Start/F8 opens the picker, and X/Ctrl+F opens Apps search.

**Verification:** At the Dec 18 checkpoint, `./gradlew :app:testDebugUnitTest :app:assembleDebug` passed and a debug build was installed on Thor. Device observations describe the tested configuration, not a guarantee across Android devices or apps. See the [roadmap](ROADMAP.md) for remaining checks.

## Working together

- Keep tool and API use lean: start with focused reads, and don't fan out to agents or dig through logs and screenshots by default. Use them when they answer a specific question.
- Make one small visual or behavioral change at a time. Verify what we can in code, then ask the user for a specific Thor feel check when the answer depends on real hardware (controller motion, touch, layout, or wallpaper gestures).
- Say what passed locally and what's still waiting on a hands-on check. A passing build doesn't tell us how it feels on the device.

## Where to look

- [Roadmap](ROADMAP.md) — next pass, verification gaps, and parked ideas.
- [Project brief](../app/ProductGoals) — what Somn is trying to become.
- [Thor hardware reference](hardware/THOR_SECONDARY_HOME_FINDINGS.md) — native Home, panel power, input routing, and troubleshooting.
- Older plans and experiment logs are available in Git history, not maintained as parallel docs.
