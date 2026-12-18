## Somn Launcher

### Dec 16, 2026

#### 1. Soft visual polish

- [x] Keep the small outer gap. Clean up stacked outlines and rounded joins, especially where the search field meets the Apps frame. Keep a strong outline for the focused app.
- [x] Make grid icons larger without enlarging the tiles; try a more compact label treatment so long names don't wrap onto an orphan letter.
- [x] Lighten the visual weight of the shell navbar. Replace the separate display activity pill only once the bar can show both the selected space and which display has controller focus.

#### 2. Apps folder picker layout

- [x] Offer a side rail or bottom dot/icon strip over the same folder state. Keep the folder picker accessible when there isn't room for either.
- [x] Consider L2/R2 for cycling folders. Verify the Thor input mapping and behavior before showing button hints.
- [x] Cycling folders -> TCH:Swipe L/R, KB:Ctrl+\[/\], CTR: L2/R2, MOS:Scroll 

#### 3. Settings and appearance controls

- [x] Group Settings into Appearance, Drawer, and Display; move debug information into Diagnostics rather than mixing it with normal settings.
- [ ] Explore in-app palette editing and static background color. Keep wallpaper dimming separate from panel opacity so it's clear which control changes what.

- [ ] ISSUE: Realized that our static background interferes with the actual background or something. ie, I can't spin my live wallpaper

- [ ] Configurable grid density / list density?

#### 4. Extras

- [ ] Keep Home sparse and ambient for now. Investigate Android widget hosting as a separate pass, not part of the visual cleanup.
- [ ] Icon support

### Control Mapping

-- populate this later

**App Drawer**

|    | CTR| TCH| KBM| MOS|
| -- | -- | -- | -- | -- | 

## Somn Live Wallpaper

- Hypnagogic themed clock
- Thumbprint lines to indicate time?
- Glitchy white background, with pillars for hours, dots for minutes? 
