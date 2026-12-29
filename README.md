<div align="center">

<img src="docs/screenshots/readme-icon.png" width="132" alt="Plume app icon">

# Plume · 羽记

**A local-first personal knowledge base for Android, iOS, Windows and HarmonyOS.**
**Write in Markdown, connect pages with citations and wiki links, watch your notes become a network.**

[English](README.md) · [简体中文](README.zh-CN.md)

[![Kotlin](https://img.shields.io/badge/Kotlin-2.4.21-7F52FF?logo=kotlin&logoColor=white)](https://kotlinlang.org)
[![Compose Multiplatform](https://img.shields.io/badge/Compose%20Multiplatform-1.12.2-4285F4)](https://www.jetbrains.com/compose-multiplatform/)
[![Platforms](https://img.shields.io/badge/platforms-Android%20%7C%20iOS%20%7C%20Windows%20%7C%20HarmonyOS-2E9E8F)](#platforms)
[![Desktop tests](https://img.shields.io/badge/desktop%20tests-208%20passing-3DA639)](docs/features/windows-desktop-shell.md)
[![License](https://img.shields.io/badge/license-TBD-lightgrey)](#license)

</div>

![Plume on Windows and HarmonyOS](docs/screenshots/readme-gallery.png)

## Why Plume

Plume started from two things that kept getting in the way of daily note-taking.

The first is [Karpathy's llmwiki](https://github.com/lucasastorian/llmwiki): notes should not pile up as
loose scraps. The moment one note cites another, or one page footnotes a source, the whole collection should
start behaving like a wiki — with citations, back-references, a graph of what depends on what, and a health
check that tells you which pages are orphaned or which sources nobody cited.

The second is the reality of a personal knowledge base: hundreds of notes across phones, a laptop and a
tablet, each one a piece of knowledge that only becomes useful when it is linked to the others. Keeping that
network organized by hand does not scale.

Plume is the answer to both. Every page and every note can footnote a source or link to another page; the
app resolves those links into a live citation graph you can rotate in 3D, filter by topic network or tag, and
audit with a one-tap lint. Everything is stored locally first, and the same Compose UI runs on all four
platforms.

## Features

| | |
| --- | --- |
| 📝 **Notes** | Markdown editing and preview, tags, topic networks, relative timestamps. |
| 🔗 **Wiki** | Footnote citations (`[^1]: source.pdf, p.3`), wiki links, back-references, source / annotation search. |
| 🕸 **Knowledge network** | Pages, sources and citation edges resolved into a graph, plus a rotatable 3D cube view. |
| 🩺 **Health check** | Lint for missing frontmatter, dangling citations, orphan pages, uncited sources. |
| 🎨 **Design system** | Palette taken from the app icon, Canvas-drawn icons (no icon dependency), light / dark themes. |
| 🖥 **Windows shell** | Native menu bar, shortcuts, system tray, single instance, `.md` association, drag & drop, DPI / multi-monitor aware. |
| 🖼 **Images** | Insert local images through a platform `ImageStore` (desktop file dialog, Android picker, HarmonyOS system photo picker). |
| 📱 **HarmonyOS** | Share Kit, Account Kit and system bar colour, bridged from Kotlin to ArkTS. |
| ☁️ **Cloud sync** | Self-hosted Node.js cloud (`server/`) + browser PWA (`web/`) + sync in the Compose app's settings. Notes, wiki pages, sources and topics sync per account with last-write-wins. |

## Platforms

| Platform | Status | Highlights |
| --- | --- | --- |
| **Windows 10 / 11** | ✅ | Portable `Plume.exe` (bundled JRE), tray + close-to-tray, `.md` association, single instance. |
| **HarmonyOS** | ✅ | Real-device verified: 3D graph, system photo picker, share sheet, side-swipe back. |
| **Android** | ✅ | API 26+, verified on an API 36 emulator. |
| **iOS** | 🚧 | Framework and Xcode shell ready; first verification needs macOS + Xcode. |

## Tech stack

| Component | Version | Notes |
| --- | --- | --- |
| Kotlin Multiplatform | 2.4.21 | Shared UI and business logic |
| Compose Multiplatform | 1.12.2 | Material 3 UI on every platform |
| SQLDelight | 2.4.1 | Shared schema for Android / iOS / desktop |
| AGP / Gradle | 9.5.1 / 9.6.1 | AGP 9 needs separate library + app modules |
| HarmonyOS fork | Kotlin 2.2.21-1.3.0 / CMP 1.9.2-1.3.0 | Separate Gradle build sharing `commonMain` |

## Quick start

```bash
# Android debug APK  -> androidApp/build/outputs/apk/debug/
gradlew.bat :androidApp:assembleDebug

# Run on this machine (480x820 window, native menu bar on Windows)
gradlew.bat :composeApp:run

# Shared tests (JVM target)
gradlew.bat :composeApp:desktopTest
```

On macOS / Linux use `./gradlew` instead of `gradlew.bat`. iOS: open `iosApp/iosApp.xcodeproj` in Xcode
(the build phase calls `:composeApp:embedAndSignAppleFrameworkForXcode`). HarmonyOS uses a separate build:

```bash
cd harmony && ./gradlew.bat :shared:publishDebugBinariesToHarmonyApp
cd ../harmonyApp && hvigorw.bat assembleHap --mode module -p product=default -p buildMode=debug
```

## Desktop app

A portable build is produced by `createDistributable` below into `dist/Plume-win-x64`
(double-click `Plume.exe`; no installer and no separate JRE needed). It is not committed because of its 169 MB size:

```bash
WIX_PATH="<any existing directory>" ./gradlew.bat :composeApp:createDistributable \
  -Pcompose.desktop.application.downloadWix=false
# output: composeApp/build/compose/binaries/main/app/Plume/Plume.exe
```

- **Three-pane workspace**: navigation rail, list, detail — all three dividers are draggable and their
  widths are remembered (`Ctrl+I` toggles the inspector).
- **Tabs**: every opened note or wiki page stays in the tab strip (`Ctrl+W` closes the active one).
- **Windows**: `Ctrl+Shift+N` opens a second window on the same library; the native menu bar lives on the main window, every window keeps its own tabs and shortcuts.
- **Data**: `%APPDATA%\ASD\Plume` (an older `~/.plume` directory is migrated on first start).
- **Close button**: ask / minimize to tray / quit, remembered per user.
- **`.md` association**: `scripts\associate-windows.cmd /status | /dry-run | /y`, rollback with
  `scripts\unassociate-windows.cmd`. The installer declares the association through jpackage;
  Windows may still keep a previous default app until you pick Plume once in *Open with*.

## Cloud sync

The repository ships its own cloud service and two clients that talk to it:

| Part | Where | Run it |
| --- | --- | --- |
| Cloud service (Node.js ≥ 22.5, zero npm dependencies, SQLite via `node:sqlite`) | `server/` | `cd server && npm start` (default `http://127.0.0.1:8787`) |
| Browser PWA (installable, offline-first IndexedDB) | `web/` | served by the cloud service at `/` |
| Compose app sync (Settings → 云同步) | `composeApp/src/*Main/kotlin/com/asd/plume/cloud/` | build and run the app, register or sign in with a server URL |

```bash
# tests
cd server && node --test test/
cd web && node --test test/
gradlew.bat :composeApp:desktopTest          # includes platform E2E against a real local server
```

Accounts are private to one server; synced record kinds are notes, wiki pages, source documents and topics
(files/images are not synced). A newer `updatedAt` wins, deletions travel as tombstones, and the protocol is
specified in [docs/cloud-sync-protocol.md](docs/cloud-sync-protocol.md); user-facing behaviour and limits are
in [docs/features/cloud-sync.md](docs/features/cloud-sync.md).

## Project layout

```
composeApp/                 KMP shared module (UI + logic -> AAR / framework / JVM library)
  src/commonMain/kotlin/    App, navigation, domain, wiki, markdown, image, ui/*
  src/sqliteMain/           SQLDelight schema and repositories
  src/{android,ios,desktop}Main/
androidApp/                 Android app shell (manifest + packaging only)
iosApp/                     Xcode shell project
harmony/                    HarmonyOS Gradle build (fork versions, shared commonMain)
harmonyApp/                 DevEco Studio project (ArkTS page + NAPI bridge)
server/                     Plume Cloud service (Node.js, SQLite, static hosting of web/)
web/                        Browser PWA client synced with the same account
docs/                       architecture, feature docs, branding
scripts/  dist/             Windows helper scripts and portable build
```

## Documentation

- [Architecture](docs/architecture.md) · [Feature index](docs/features/README.md) · [Branding](docs/branding/README.md)
- Deep dives worth reading: [llm-wiki port](docs/features/llm-wiki.md) ·
  [network picker](docs/features/wiki-network-picker.md) · [Markdown editor](docs/features/markdown-editor.md) ·
  [design system](docs/features/ui-design-system.md) · [3D orbit view](docs/features/wiki-orbit-3d.md) ·
  [Windows desktop](docs/features/windows-desktop.md) · [Windows shell](docs/features/windows-desktop-shell.md) ·
  [cloud sync](docs/features/cloud-sync.md) · [cloud sync protocol](docs/cloud-sync-protocol.md)

## Roadmap

- Full-text search and a tag management page
- Image management: iOS / HarmonyOS pickers done, orphan image cleanup pending
- Smarter sync merges (edit history / per-field merge) and optional AI assistance on top of the citation graph
- iOS first verification on macOS

## Contributing

Issues and pull requests are welcome. The project is about to be open sourced; meanwhile please keep the
[documentation conventions](docs/features/README.md) in mind: every feature has one document with behaviour,
code design, data flow, boundaries and verification.

## License

License not chosen yet; it will be announced together with the open-source release. Until then please treat
the code as "all rights reserved".
