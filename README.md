# Wisteria Launcher v1.4 — Vinland Illustrated Edition (Retroid Pocket 6)

## What's New in v1.4
- **Illustrated Nordic & Manga-Panel Default Theme:** Bundles all 6 custom watercolor & sepia-ink assets inside `app/src/main/assets/art/` (`vinland_bg.jpg`, `icon_switch.jpg`, `icon_t6.jpg`, `icon_petit.jpg`, `icon_android.jpg`, `icon_settings.jpg`) with warm parchment/brass chrome.
- **Rotating Vinland Saga Quotes:** Subtle italic-serif quote badge at the bottom (toggleable via **Settings → Appearance → Show Quotes**, default ON).
- **Controller Fix #1 — Left Stick + Full D-Pad:** Added `onGenericMotionEvent` (`AXIS_X`/`AXIS_Y`/`AXIS_HAT_X`/`AXIS_HAT_Y`) in `MainActivity.kt` plus WebView Gamepad API polling for smooth 4-way navigation across home tiles, folders, and Settings tabs.
- **Controller Fix #2 — `R1` Top Bar Match:** Pressing **R1** now opens/toggles the Quick Status Bar (matching its badge); **L1** switches Carousel/Row layout.
- **Controller Fix #3 — Disabled L3 / R3 Launch:** Thumbstick clicks (`KEYCODE_BUTTON_THUMBL` / `KEYCODE_BUTTON_THUMBR`) are swallowed so they never accidentally launch apps. Only **A** confirms/launches.
- **Louder, Warmer BGM:** Normalized `wisteria_bgm.wav` up to -1.7 dBFS and raised the default BGM mix (`68%`).

## Mobile-Friendly Codespace Update (`u.sh`)
```sh
unzip -o *.zip -d /tmp/w14 && sh /tmp/w14/WisteriaLauncher/u.sh
```
