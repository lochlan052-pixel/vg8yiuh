# Coconut Client 2.0 (Fabric, Minecraft 1.21.11)

Client-side utility mod for private servers that allow cheats. 71 modules in 8 categories, all with settings.

## Build
Put the CONTENTS of this folder at the top level of your GitHub repo (build.gradle must sit next to .github and src).
Actions -> build -> Run workflow -> download the `coconut-client` artifact. Use the jar without `-sources` plus Fabric API.

## Menu (Right Shift)
Sidebar tabs: Modules, Favorites, Keybinds, Themes, HUD Editor, Statistics, Notifications, Library.
- Module windows: drag the title bar, right click the title to collapse, mouse wheel scrolls.
- Left click a module = toggle, right click = settings, middle click or the * = favorite.
- Sliders: click or drag. Right click a slider = reset it. Hover a setting for a tooltip.
- Each module has a "Reset module" row.
- Keybinds tab: click a key box, press a key (Backspace / right click clears, conflicts show in red).
- Themes tab: presets, colour sliders, gradient modes, corner radius, copy/paste theme code.
- HUD Editor: drag widgets, right click to toggle.
- Library: 5 profiles, waypoint list, 4 macro text boxes.
- Chat commands: `.help`, `.friend`, `.wp`, `.macro`, `.toggle`, `.profile`.

Config: `config/coconut.json`. Statistics stay on your computer.

## New in this build
- Block ESP tab: search any block in the game, click to add or remove it, presets (Ores, Valuables, Storage), colour per block or custom.
- StashFinder scores chunks by storage (chests, barrels, shulkers, optional hoppers/furnaces), highlights containers, beams, optional auto waypoint.
- Menu animations: fade-in/out, animated toggles and sliders, hover glow, click ripples and sparks, optional UI sounds.
- Expert Mode (ClickGUI settings) reveals advanced options on every module. Recent modules window. Export/import a whole setup as text.
- PerfMonitor HUD widget (FPS graph and ping).
