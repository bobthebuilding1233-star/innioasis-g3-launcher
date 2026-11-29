# G3 iOS Studio — Lightweight Android 8.1.0 Launcher

Designed for the **Innioasis G3 MP3 Player (Android 8.1.0 / API 27, 4-inch touchscreen, 2GB RAM)** with zero external dependencies and zero Google Play Services requirements.

## Implemented Features
- **Apple iOS-Style UI & Liquid Glass Lock Screen:** Tall condensed translucent lock screen clock with "Tap to Unlock", frosted glass dock, and light/dark wallpaper support.
- **Icon Color Customization:** Switch between Default, Dark, Liquid Glass, and Tinted icon modes, plus per-app custom color overrides via long-press.
- **Dynamic App Drawer & Search:** Automatically discovers all installed apps via `PackageManager` (deduplicated by package name, refreshed on resume and package install/uninstall), with alphabetical sorting and live search.
- **Adjustable Widgets:** Toggleable Clock, Now Playing media controls (`AudioManager` media key dispatch), and Battery + Free Storage readout.
- **Unified Settings Menu:** Access all launcher customizations, custom wallpaper import, and shortcuts to your real Android 8.1.0 system settings (Wi-Fi, Bluetooth, Display, Sound, Battery, Storage, and Default Home App) from one **Settings** button.
- **Non-Destructive:** Does not modify, uninstall, or replace any existing apps, data, or system files.
- **Dock safety:** The dock is limited to four pinned apps, preventing invisible overflow on the G3's small display.
- **Customizer stability:** Fixed a duplicate-view insertion bug that could crash the icon tint settings screen.

## How to Build a Signed Debug APK (`app-debug.apk`)
1. Open the `innioasis-g3-launcher` folder in **Android Studio** (with Android SDK Platform 27 installed).
2. Run **Build > Build Bundle(s) / APK(s) > Build APK(s)** (or run `gradle assembleDebug` in the project root).
3. The signed debug APK is generated at `app/build/outputs/apk/debug/app-debug.apk`.
4. Transfer `app-debug.apk` to your Innioasis G3 and install it.
5. Open **Settings > Default Home App (Switch Launcher)** inside the launcher (or Android **Settings > Apps & notifications > Default apps > Home app**) to switch between the stock launcher and **G3 UI Studio** at any time.

## Option 2: Free Cloud Build via GitHub Actions (No PC Setup)
1. Create a free repository on GitHub (public or private).
2. Upload the contents of the `innioasis-g3-launcher` folder (including the hidden `.github` folder) to the repository root.
3. Open the **Actions** tab in your GitHub repository—the **Build Innioasis G3 APK** workflow will run automatically (~2 minutes).
4. Once it finishes, click the completed run and download **`innioasis-g3-launcher-apk`** at the bottom to get your signed `app-debug.apk`.

The workflow installs Android API 27 for compatibility with Android 8.1 and the Android build-tools version required by the Gradle plugin.
