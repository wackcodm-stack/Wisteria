# Wisteria Launcher (Retroid Pocket 6)

A cozy, lavender-dusk standalone Android Home launcher built specifically for the **Retroid Pocket 6** (16:9, 1080p, 120Hz OLED).

## What's Inside
- **Hardware-accelerated 120Hz WebView** (`MainActivity.kt`) locked to `sensorLandscape` with sticky immersive fullscreen.
- **Real Home Launcher** (`CATEGORY_HOME`, `CATEGORY_DEFAULT`, `LAUNCHER`) with `QUERY_ALL_PACKAGES` to see all installed Android apps & emulators.
- **Native Bridge (`WisteriaNative`)**:
  - Live RP6 battery %, charging bolt, and system clock.
  - Persistent `SharedPreferences` storage for layouts, volume, rain ambience, custom games, and app mappings (survives reboots).
  - Auto-matching hints + in-app **Assign App** picker inside Settings (zero manual package-name hunting!).
  - Optional ROM / deep-link URI field per tile (with graceful fallback to launching the app directly).
  - Full Gamepad / D-pad / A-B / L-R forwarding directly into Wisteria.
- **Cozy Sound Pack** synthesized via Web Audio API **plus** baked-in 16-bit stereo `.wav` files in `app/src/main/assets/sounds/`.

## Option A — Build the APK with Zero Android Studio (GitHub Actions)
1. Create a new empty repository on [GitHub](https://github.com/new) (e.g. `WisteriaLauncher`).
2. Extract `WisteriaLauncher-Android.zip` and upload all files inside (including the hidden `.github/workflows/build-apk.yml` folder) to your repository.
3. Open the **Actions** tab → click **Build Wisteria Debug APK** (or click **Run workflow**).
4. Once it finishes (~2 minutes), download **`Wisteria-debug-apk`** from the **Artifacts** section, unzip it, and install `Wisteria-debug.apk` on your RP6!

## Option B — Build Locally with Android Studio
1. Open the extracted `WisteriaLauncher` folder in Android Studio.
2. Let Gradle sync, then choose **Build → Build Bundle(s) / APK(s) → Build APK(s)**.
3. Install `app/build/outputs/apk/debug/app-debug.apk` onto your RP6 via ADB or file manager.

## Setting Up on Your Retroid Pocket 6
1. Install `Wisteria-debug.apk` and open **Wisteria**.
2. Tap the **Settings** tile → **App Mapping (RP6)** → tap **Assign App** for:
   - **Nintendo Switch** (e.g. Peanuts Native)
   - **T6 Requiem** (Black Ops II Android Port)
   - **Petit Planet**
3. To make Wisteria your default Home screen: open **Android Settings** (button inside Wisteria Settings) → **Apps → Default apps → Home app → Wisteria**.
