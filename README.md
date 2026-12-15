# SUI Launcher

<p align="center">
    <img src="docs/icon.png" width="192" alt="SUI Launcher icon">
</p>
<p align="center">
    <img src="https://img.shields.io/github/license/atailh4n/SUILauncher?style=flat-square" alt="GitHub License">
    <img src="https://img.shields.io/github/last-commit/atailh4n/SUILauncher?display_timestamp=author&style=flat-square" alt="GitHub last commit">
    <img src="https://img.shields.io/badge/Min%20SDK-26-3DDC84?style=flat-square&logo=android&logoColor=white" alt="Min SDK">
    <img src="https://img.shields.io/badge/Target%20SDK-37-3DDC84?style=flat-square&logo=android&logoColor=white" alt="Target SDK">
    <img src="https://img.shields.io/badge/Kotlin-2.2.10-7F52FF?style=flat-square&logo=kotlin&logoColor=white" alt="Kotlin">
</p>

A minimal Android launcher written in pure Kotlin. Paper, ink, nothing else.

## Screenshots

<p align="center">
  <img src="docs/demo.gif" width="300" alt="SUI Launcher in action: home, drawer, folder, jump grid, search and settings">
</p>

<p align="center">
  <picture>
    <source media="(prefers-color-scheme: dark)" srcset="docs/screens/dark/home.png">
    <img src="docs/screens/light/home.png" width="200" alt="Home">
  </picture>
  <picture>
    <source media="(prefers-color-scheme: dark)" srcset="docs/screens/dark/drawer.png">
    <img src="docs/screens/light/drawer.png" width="200" alt="App drawer">
  </picture>
  <picture>
    <source media="(prefers-color-scheme: dark)" srcset="docs/screens/dark/folder.png">
    <img src="docs/screens/light/folder.png" width="200" alt="Folder">
  </picture>
</p>

<p align="center">
  <picture>
    <source media="(prefers-color-scheme: dark)" srcset="docs/screens/dark/search.png">
    <img src="docs/screens/light/search.png" width="200" alt="Live search">
  </picture>
  <picture>
    <source media="(prefers-color-scheme: dark)" srcset="docs/screens/dark/grid.png">
    <img src="docs/screens/light/grid.png" width="200" alt="Jump-to-letter grid">
  </picture>
  <picture>
    <source media="(prefers-color-scheme: dark)" srcset="docs/screens/dark/settings.png">
    <img src="docs/screens/light/settings.png" width="200" alt="Settings">
  </picture>
</p>

## Lightweight by design

- **Pure Android framework APIs** - no AndroidX, no Jetpack Compose, no RecyclerView. The core launcher has no third-party runtime dependencies.
- **One custom `View`**: `LauncherView` draws every screen (home, drawer, folders, search, jump grid, settings, action sheets) onto a single `Canvas`.
- **Zero-allocation draw path**: `Paint`, `RectF`, `Matrix` and `FontMetrics` objects are created once and reused every frame.
- Interior panes are plain Kotlin classes that own only their local scroll/drag state.

### Measured memory (Samsung Galaxy A70, Android 11, release build, stock ROM, long run after system restart)

| Component                  | PSS                                            |
|----------------------------|------------------------------------------------|
| Java heap                  | ~3.1 MB                                        |
| Native heap                | ~8.4 MB                                        |
| Code (shared framework)    | ~2.7 MB                                        |
| Graphics (GPU/EGL buffers) | ~32.4 MB (~28 MB is just buffer of the screen) |
| **Total process PSS**      | **~61.4 MB**                                   |

The launcher's Java and native heap footprint is approximately **11.5 MB**.
Most of the remaining PSS comes from graphics allocations and
system/framework memory attributed to the process.

## Features

- Home screen with clock, date and pinned apps (up to 5)
- App drawer with alphabetical sections, folder rows, fling scrolling and an alphabet scrubber
- Folders: create, rename, delete, move apps in and out
- Jump-to-letter grid overlay
- Live search
- Wallpaper and accent color settings (two accents)

## Build

Requirements: JDK 17 and an Android SDK with compileSdk 37.

```bash
./gradlew :app:assembleDebug # or Release.
```

The APK is written to:

```
app/build/outputs/apk/debug/app-debug.apk
```

Install and launch with:

```bash
adb install app/build/outputs/apk/debug/app-debug.apk && # Install on the device
adb shell monkey -p com.ataik.suilauncher 1 && # Launch
adb shell cmd package set-home-activity com.ataik.suilauncher/.MainActivity # Make default launcher
```

## Architecture

The launcher is a single custom `View` plus small, single-purpose collaborators.
That keeps the draw path predictable and makes every screen easy to find.

| File                                                                                            | Responsibility                                                                                                          |
|-------------------------------------------------------------------------------------------------|-------------------------------------------------------------------------------------------------------------------------|
| `MainActivity`                                                                                  | Activity lifecycle, window chrome, IME wiring, system intents. Implements `LauncherEnvironment`.                        |
| `LauncherView`                                                                                  | `Mode` state machine, transitions, inset handling, clock tick, draw/touch routing. Implements `LauncherHost`.           |
| `LauncherHost.kt`                                                                               | `LauncherHost` (what panes may ask the coordinator) and `LauncherEnvironment` (what the coordinator asks the platform). |
| `HomePane`, `DrawerPane`, `FolderPane`, `SearchPane`, `GridPane`, `SettingsPane`, `ActionSheet` | One screen or overlay each; owns only its local scroll/drag/press state.                                                |
| `PaneSupport`                                                                                   | Shared pane services: app list, icons, haptics and the one global long-press state.                                     |
| `UiTheme`                                                                                       | Paints, typefaces, text fitting and shared drawing primitives.                                                          |
| `LauncherMetrics`                                                                               | All layout coordinates and hitboxes for the current window size.                                                        |
| `AppRepository`, `AppEntry`                                                                     | Installed-app index, package callbacks and launchable-app model.                                                        |
| `Prefs`                                                                                         | Tiny newline-based persistence for pins, folders and appearance.                                                        |
| `Strings`                                                                                       | Localized, upper-cased labels for the mono type.                                                                        |
| `WindowChrome`, `Insets.kt`                                                                     | Version-specific window styling and safe-area calculation.                                                              |
| `SearchInputController`                                                                         | The invisible `EditText` shared by search and folder rename.                                                            |
| `IconLoader`                                                                                    | On-demand, five-entry icon cache with a worker thread.                                                                  |

### Adding or changing a screen

1. Add a value to `Mode` if the screen is a new destination.
2. Build a pane with `PaneSupport`; keep drawing and touch handling inside it.
3. Ask the coordinator for navigation through `LauncherHost`; never cast the
   context to `MainActivity`.
4. Route the pane from `LauncherView.onDraw` and `onTouchEvent`.
5. Recompute any layout constants in `LauncherMetrics`, not in `onDraw`.

### Conventions

- The draw path must not allocate: reuse paints, rectangles and matrices from
  `UiTheme`/`PaneSupport`.
- App identity in preferences is always `ComponentName.storageKey()`; use
  `AppEntry.key` instead of rebuilding it.
- Text fitting is cached per paint. Use `UiTheme.fit`, `measureAtBase` or
  `ellipsize` instead of calling `TextUtils` directly.
- Package and prefs callbacks arrive on the main thread; the app index is built
  on a private worker.

## Get the app

- This is free software. Make it fit your needs, share it, support it and pay it forward (contribute the repo).

## Copyright

This project uses GNU General Public License v3.0 (GPLv3). See [LICENSE.txt](LICENSE.txt) for details.

---

Made with love.\
© 2026 Ata İlhan Köktürk
