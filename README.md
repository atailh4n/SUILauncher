# SUI Launcher

<p align="center">
  <img src="docs/icon.png" width="192" alt="SUI Launcher icon">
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

- **Pure Android framework APIs** - no AndroidX (only at ads flavor, AdMob SDK requires), no Jetpack Compose, no RecyclerView. The core launcher has no third-party runtime dependencies; only the optional `ads` flavor adds the AdMob SDK.
- **One custom `View`**: `LauncherView` draws every screen (home, drawer, folders, search, jump grid, settings, action sheets) onto a single `Canvas`.
- **Zero-allocation draw path**: `Paint`, `RectF`, `Matrix` and `FontMetrics` objects are created once and reused every frame.
- Interior panes are plain Kotlin classes that own only their local scroll/drag state.

### Measured memory (Samsung Galaxy A70, Android 11, release build)

| Component                  | PSS                                          |
|----------------------------|----------------------------------------------|
| Java heap                  | ~2.9 MB                                      |
| Native heap                | ~14.9 MB                                     |
| Code (shared framework)    | ~2.7 MB                                      |
| Graphics (GPU/EGL buffers) | ~37 MB (28 MB~ is just buffer of the screen) |
| **Total process PSS**      | **~63 MB**                                   |

The launcher's own heap is only ~18 MB; the rest is GPU surface buffers and shared
framework pages. The whole UI consists of **7 `View` instances** - there is no view
hierarchy to inflate, measure or lay out.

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
./gradlew :app:assembleNoadsDebug # or Release.
```

The APK is written to:

```
app/build/outputs/apk/noads/debug/app-noads-debug.apk
```

Install and launch with:

```bash
adb install app/build/outputs/apk/noads/debug/app-noads-debug.apk && # Install on the device
adb shell monkey -p com.ataik.suilauncher.noads 1 && # Launch
adb shell cmd package set-home-activity com.ataik.suilauncher.noads/.MainActivity # Make default launcher
```

Two product flavors exist: `ads` and `noads`. AdMob IDs are read from
`local.properties` (`admob.appId`, `admob.bannerUnitId`) and never committed;
missing values fall back to Google's test IDs.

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
| `Ads`                                                                                           | Flavor-specific banner; the `noads` twin is a no-op.                                                                    |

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

- The **noads** flavor is completely free if you build it from source.
- Prefer not to build it yourself? The **ads** version is free to use and comes with minimal advertising: just one banner ad every 6 hours, which automatically disappears after 5 seconds.
- Want an ad-free experience without building from source? You can purchase the **noads** version with a one-time payment.

## Copyright

This project uses GNU General Public License v3.0 (GPLv3). See [LICENSE.txt](LICENSE.txt) for details.

---

Made with love.\
© 2026 Ata İlhan Köktürk
