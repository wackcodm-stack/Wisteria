# Wisteria Launcher v1.1 (Retroid Pocket 6)

A cozy, lavender-dusk standalone Android Home launcher built specifically for the **Retroid Pocket 6** (16:9, 1080p, 120Hz OLED).

## What's New in v1.1
- **Ultra-clean home screen:** Bottom control hints bar is now hidden by default (toggle back on anytime inside **Settings → Show Control Hints**).
- **Smooth touch swipe + snap-lock:** Drag horizontally across tiles in either **Horizontal Row** or **Compact Carousel** mode with velocity/distance snapping and gentle kalimba feedback.
- **Cozy background music loop (`wisteria_bgm.wav`):** Warm rainy-evening Fmaj7 / Dm7 / Bbmaj7 / C9 Rhodes & music-box loop with dedicated **Background Music** toggle and **Music Volume** slider in Settings.
- **Custom Folders + `Android` games folder:** Auto-detects installed Android games (`isGame` via `CATEGORY_GAME` / `FLAG_IS_GAME` + game hints) into a matching lavender-periwinkle **Android** folder tile. Create your own custom folders and add/remove apps inside Settings.
- **Balanced spacing:** Extra vertical breathing room above the floating tile label pill on both 20:9 phones and 16:9 RP6 OLED displays.
- **Verified GitHub Actions workflow:** Uses direct `sdkmanager` + Gradle `8.9`, uploading `Wisteria-debug`.

## Quick Update in Your GitHub Repo
1. Extract `WisteriaLauncher-Android-v1.1.zip`.
2. Replace the updated files in your GitHub repo (especially `app/src/main/assets/`, `app/src/main/kotlin/com/sam/wisteria/MainActivity.kt`, `app/build.gradle.kts`, and `.github/workflows/build-apk.yml`).
3. Commit/push to `main` — GitHub Actions will build **`Wisteria-debug`** automatically (~2 min).
