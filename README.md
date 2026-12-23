# shire:3 Launcher v1.5 (Retroid Pocket 6)

## What's New in v1.5
- **Renamed to `shire:3`** (keeps `com.sam.wisteria` package ID so it upgrades smoothly over v1.4 and keeps all saved settings/audio).
- **Animated Startup Intro (`~2.2s`, skippable):** Warm fjord parchment reveal with sketched cat-ear `:3` emblem and `shire:3` calligraphy.
- **Deeper Nordic Minor-Key BGM (`wisteria_bgm.wav`):** Dm9 / Bbmaj7 / Gm9 / A7sus4 cello drone, plucked harp/lute arpeggios, soft wind hush, and hopeful resolution.
- **Nintendo Switch is now a Folder:** Keeps its custom Nordic Switch art, auto-seeds Peanuts Native if installed, and includes easy `+ Apps` management.
- **Native Android App Icons inside Folders ONLY:** Serves cached real launcher icons via `https://wisteria.local/appicon/<pkg>` inside folders while keeping all 5 custom Nordic parchment icons untouched on the home row!
- **Easy Custom Logo / Icon Picker:** Pick custom images for any home tile, folder, or in-folder app (`filesDir/custom_icons/`).
- **Centered Glassy Start/Play Menu:** Vertical glass-blur carousel menu with sketched `:3` cat doodle (`Apps`, `New Folder`, `Sort`, `Search`, `Manage Themes`, `Edit Grid`, `Settings`).
- **Remapped Controller Bindings:** **Start/Play** → Quick Menu, **R1/Select** → Top Pill, **Y** → Tile Info & Edit, **X** → Switch-style Close Running App prompt, **L1** → Layout toggle, **L3/R3** disabled.

## Mobile-Friendly Codespace Update (`u.sh`)
```sh
unzip -o *.zip -d /tmp/w15 && sh /tmp/w15/WisteriaLauncher/u.sh
```
