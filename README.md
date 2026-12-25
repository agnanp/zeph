# Zeph — Minimalist Fast Launcher for Samsung Galaxy A36 (One UI 9)

Ultra-fast, 100% offline-first minimalist Android launcher targeting **Samsung One UI 9.0 / Android 17 (API 37)** (`minSdk = 34`).

## Implemented Features

- **System Home Role Integration (P0)**: Registers `CATEGORY_HOME` + `CATEGORY_DEFAULT` (`MainActivity`), resets cleanly to Home on Home/swipe-up returns, and handles Android 17 soft-keyboard & config changes without activity recreation.
- **Minimalist Thumb-Zone Home Screen (P0)**: Clean clock/date header (minute-tick receiver, zero polling), 5–7 user-pinned favorites anchored in the lower thumb-reach zone, **Pure Typographic** (default) and **Minimal Glyph** (4 MB bounded `LruCache`) visual modes, and **True-Black AMOLED (`#000000`)** with One UI Material You dynamic accents.
- **Zero-Tap Auto-Launch Fuzzy Search (P0)**: Instant keyboard-first search matching by display name, original label, initials/acronyms, word boundaries, substrings, and subsequences (< 16 ms budget) with optional automatic launch on single match.
- **Fast A–Z App Drawer & App Management (P0)**: Powered by `LauncherApps` + `UserManager` (work profiles & Samsung Secure Folder safe), live `LauncherApps.Callback` updates, edge-safe A–Z fast index, and long-press menu (Pin/Unpin, Rename, Hide, Pause Gate, Swipe-Right Action, App Info, Uninstall).
- **One UI 9 Edge-Safe Rootless Gestures (P0)**: Strict **24dp horizontal edge dead zone** on both edges to preserve Samsung Back, Edge Panel, and One Hand Operation+. Optional `ZephAccessibilityService` for double-tap lock, swipe-down Notification Shade, and two-finger Quick Settings.
- **Power & Focus Features (P1)**:
  - **Swipe-on-App Secondary Shortcuts** (paired app or `LauncherApps.getShortcuts()`).
  - **Mindful Friction ("Pause Gate")**: calm 3-second countdown with daily launch counter and Cancel button.
  - **Inline Notification Peek**: optional `ZephNotificationListenerService` showing a single muted preview line under pinned apps.
  - **Hidden Smart Glance Sheet**: swipe right on Home (or tap clock) for clock, date, battery, next alarm, and media playback controls.
- **Offline Local Backup & Restore (P2)**: Export/import settings, pinned apps, aliases, hidden apps, and Pause Gate lists as portable JSON via Storage Access Framework.

## Development with Android CLI & `apksim.dev`

### Build & Unit Tests
```bash
./gradlew :app:testDebugUnitTest :app:assembleDebug :app:assembleDebugAndroidTest
```

### Run Compose UI Instrumented Tests in `apksim` (Docker / Linux)
```bash
docker run --rm --init \
  -v "$PWD:/work" \
  --entrypoint instrument.py \
  ghcr.io/aglose/apksim:0.105.0 \
  /work/app/build/outputs/apk/debug/app-debug.apk \
  /work/app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk \
  --shards 1
```

### Release APK (R8 Minified & Resource Shrunk)
```bash
./gradlew :app:assembleRelease
```
