# MCSR Directions

A standalone Minecraft Java Edition travel helper. Enter a target X/Z and briefly press F3+C in Minecraft to show the distance, target yaw, and direction to turn. Press F3+C again to refresh.

## Run

Install Java 17 or newer and open `release/McsrDirections-1.1.0.jar`, or run `java -jar release/McsrDirections-1.1.0.jar`. Older builds are in `release/older versions`.

1. Select the target dimension (Nether is the default) and enter X and Z.
2. Briefly press F3+C in Minecraft. Do not hold it: holding the keys can trigger Minecraft's debug crash.
3. Press F3+C again after moving or turning. Location shows the Overworld target and Nether shows the equivalent; distance is measured in your current dimension.

Drag the title bar to move the borderless window. The gear opens or closes settings. The Basic tab has window size, always-on-top, translucency, and an optional debug display (off by default). Select Custom, close settings, and drag the bottom-right corner to resize; the custom size is saved. If the window becomes hard to use, focus it and press Ctrl + Shift + Home to restore the default size and center it. The Hotkeys tab lets you click a shortcut and press a replacement. Defaults are Ctrl + Numpad 9 to toggle the target dimension and Ctrl + R to clear the target and current snapshot. Settings, target coordinates, the most recent F3+C snapshot, and window position persist between launches and new versions. Reset clears the saved target and snapshot. If a saved window position is no longer on a connected screen, the window opens centered. Hotkeys work globally on Windows and require Windows PowerShell; if registration fails, choose another shortcut or use the on-screen controls. Num Lock must be on for the default numpad shortcut. Shortcuts support Ctrl, Alt, and Shift combined with a letter, number, numpad digit, or F1–F12.

The coordinate conversion is exactly 8:1; fractional coordinates are kept. Nether portal placement is not predicted. The target is horizontal (X/Z); altitude and pitch are not used. Negative coordinates are red. The arrow shows the direction and degrees to turn: a continuous green-to-yellow-to-red gradient from 0° to 180°, matching Ninjabrain Bot’s dark-lavender theme. Unsupported dimensions do not produce travel guidance. Clipboard access requires a graphical desktop session. The app does not predict strongholds or track movement continuously.

## Build and versioning

With a JDK installed, run `./build.ps1`. To build a new release, for example, run `./build.ps1 -Version 1.1.1`; after a successful build, the previous release JAR moves into `release/older versions`. Update the default version in `build.ps1` and the version in the window title and README for the new release. Increment the last number for ordinary changes, the middle number for new features, and the first number only when requested by the project owner. Feature releases reset the last number to zero.

Inspired by [Ninjabrain Bot](https://github.com/Ninjabrain1/Ninjabrain-Bot), particularly its clipboard-based travel guidance and settings. This project is independently implemented.

In Settings > Clipboard, choose between polling every 100 ms (the default) and Windows clipboard notifications. The panel shows which method is active. If the listener cannot register or stops, the app falls back to 100 ms polling.

## Player coordinates from Minecraft chat

Enable **Show debug information** in Settings to display the controls bar, then click **Detect Prism** and choose the instance whose Minecraft log should be followed. You can hide the bar again after connecting. If Prism is installed in a non-standard location, choose Browse and select its `minecraft/logs/latest.log` file. The app reads new client `[CHAT] <player> x... y... z...` lines only; existing chat history is not replayed. Each player gets a row and new coordinates replace their previous ones. The window grows as rows are added, including with a custom window size; it scrolls if there is not enough screen space. At most six players are kept; a seventh replaces the player whose coordinates were updated least recently.

The Target dimension selector applies to manual and player-chat coordinates. Lava, Bastion, and Fortress use fixed dimensions as described below. By default, each F3+C snapshot selects the player’s current Overworld or Nether dimension. Turn off “Use correct type (automatic dimension)” in Settings to choose manually. Chat logs do not identify the dimension of coordinates, so check that the selected dimension matches the target coordinates. Player rows and the selected log are remembered across launches; Reset clears all rows and the manual target. The separate manual target is hidden by default; enable “Show manual target input” in Settings to use it. Hiding it preserves the saved manual coordinates. Only chat messages that appear in the client log can be detected.

## Lava, Bastion, and Fortress locations

Settings > Locations has a separate toggle for each type, enabled by default. When an enabled type is announced in client chat (for example `Lava North West (-x -z)`), the next coordinate message from any player within two seconds is saved in that type’s row instead of a player row. A new announcement replaces any pending one. If the two seconds expire, coordinates update the player row normally. Disabled announcements cancel an earlier pending announcement but do not capture a location.

Each type is shown with its icon and keeps one location, saved across restarts. Bastion and Fortress coordinates always refer to the Nether. Their Overworld location is hidden, and distance and angle are shown only when your latest F3+C snapshot is from the Nether. Lava coordinates always refer to the Overworld; its Overworld and equivalent Nether positions and travel guidance are shown in either dimension. Previously saved location values are interpreted using these same fixed rules. Hiding a type retains its saved location; Reset clears all saved locations and pending announcements. The supplied direction text is not displayed.

In Settings > Columns, automatic sizing is on by default. Turn it off to adjust each column’s preferred width with live sliders. Columns always grow to fit their current contents; if the display cannot fit the result, the table can scroll horizontally. “Fit window to columns” is on by default and shrinks or expands the window to match. Dragging its width turns this option off, so your manual window size remains in control.

The window fits its height to visible content by default. In Settings > Basic you can disable “Fit window height to content”; dragging the bottom-right handle vertically also disables it and saves a manual height. Re-enable the setting to resume automatic height fitting.

In Settings > Profile, set your Minecraft IGN (default: `2Mx`). Matching player names are shown in gold. “Show my location” is on by default; turning it off immediately removes your own player row and ignores future ordinary coordinates from your IGN until re-enabled. Structure announcements and captures still work.

## License

Copyright © 2026 2Mx. MCSR Directions is licensed under the [GNU General Public License, version 3 only](LICENSE). See [COPYRIGHT](COPYRIGHT) for the project notice.

In Settings > Hotkeys, assign a shortcut to Show / hide window (unassigned by default). The app continues reading F3+C and chat while hidden. It requests that Windows show the window without activating it, although focus behavior can vary with display mode and other software. Use the Clear button to unassign the shortcut.
