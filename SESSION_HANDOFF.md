# Somn Launcher — session handoff (Dec 18, 2026)

**Branch:** `ui/shell-polish-a`. The latest debug build is installed on the Thor; `./gradlew :app:testDebugUnitTest :app:assembleDebug` passed. `NOTES.md` has user-owned local edits and was not committed. See `PROTOTYPE_NOTES.md` for implementation history.

## Where we landed

- Daily driver: **Soft + immersive**, grid up top and compact list below. Each display can set drawer layout, selection panel, picker position, and idle **App item fill** (Theme default / Subtle / None). Item fill is separate from drawer tint and wallpaper dimming.
- **D-pad navigation:** List Up/Down centering and Left/Right viewport jumps now move selection and scroll together. The grid moves to the midpoint, glides rows under the cursor until scroll space runs out, then glides the cursor toward the edge. Left/Right glides within the row, does not wrap, and does not start vertical scroll. Touch scrolling remains unchanged. The user liked the result on Thor. `78f423b` is the snap checkpoint; `88d457f` adds the glides.
- **Folders/search (`8f5f9b0`):** Shared folders, per-display browsing. Bottom strip styles are Labels, Adaptive dots, Semantic dots, and Compact tabs. Built-in glyphs are inferred from familiar names; others use a folder glyph. L2/R2 cycles folders; Start/F8 opens the picker; long-press/right-click opens Rename/Delete. Search says **All Apps** and has a clear ×. Clearing from a folder search restores the folder and its selection; All Apps clear doesn't request the keyboard. The user liked the × but wants to revisit the broader folder/search behavior later.
- **App icon packs:** **Settings → Appearance → App icons** cycles System icons and installed compatible packs for **both displays**. Exact `appfilter.xml` component matches replace stock icons; missing entries fall back. Switching refreshes the shared icon cache without resetting browsing. The installed **Crayon** pack (`com.jndapp.cartoon.crayon.iconpack`) was the first Thor test; the user reported a smooth transition. No masks, dynamic icons, or per-app overrides yet.
- Android wallpaper already shows through on both native Home displays (live on top and static below in a Thor trial). **Gesture delivery is still unresolved.** Keep the translucency the user likes. The press-only ripple was not visible to the user and is parked.

## Next pass

1. **Wallpaper touch check:** Try the same live wallpaper with a drag on empty Home/Ambient, with Somn's static backdrop off and on. Identify whether the backdrop changes gesture delivery before touching drawer input or changing tint.
2. **Small appearance/QoL changes:** Consider a Top/Bottom display label in per-display settings. Keep Soft and Terminal as presets; try a corner-style override before outer gaps or a couple of color roles. Gaps affect viewport geometry, and drawer tint/opacity is separate from wallpaper dimming.
3. **Park the bigger folder decisions:** Picker row icons, custom folder glyphs, and changes to folder/search semantics can wait. If grid motion needs more work, extract the pure glide planner first rather than refactoring both viewport implementations together.

**Workflow:** Keep API use lean: focused reads, avoid fanning out into agents or parsing logs/screenshots by default, and lean on the user for Thor feel checks. Use screenshots when they answer a specific visual question. Make one small visual or behavioral change at a time.
