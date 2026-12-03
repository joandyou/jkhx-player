# JKHX Player 🎬📖

[![Android](https://img.shields.io/badge/Platform-Android%208.0%2B%20(API%2026%2B)-green.svg)](https://android.com)
[![iOS](https://img.shields.io/badge/Platform-iOS%2015.0%2B%20(KMP%20%2B%20MPVKit)-blue.svg)](https://developer.apple.com/ios/)
[![Kotlin](https://img.shields.io/badge/Kotlin-2.0.0-purple.svg)](https://kotlinlang.org)
[![Compose](https://img.shields.io/badge/UI-Compose%20Multiplatform%20%7C%20Material%203-blue.svg)](https://developer.android.com/jetpack/compose)
[![Playback](https://img.shields.io/badge/Playback-Media3%20ExoPlayer%20%7C%20MPVKit%20MoltenVK-red.svg)](https://mpv.io)
[![QuickJS-NG](https://img.shields.io/badge/Runtime-QuickJS--NG%20NDK-orange.svg)](https://github.com/quickjs-ng/quickjs)
[![Stremio](https://img.shields.io/badge/Addon%20Protocol-Stremio%20%2F%20Nuvio%20v3-cyan.svg)](https://stremio.com)
[![License](https://img.shields.io/badge/License-Apache%202.0-lightgrey.svg)](LICENSE)

🌐 **Language / Ngôn ngữ:** [Tiếng Việt](README.md) | **English**

---

**JKHX Player** is a modern, modular, open-source cross-platform media player for **Android** and **iOS**. It pairs **AndroidX Media3 (ExoPlayer)** on Android and **MPVKit (libmpv + MoltenVK + VideoToolbox)** on iOS with **Jetpack Compose / Compose Multiplatform (Material 3 & Liquid Glass)**, full **Stremio / Nuvio Addon v3** compatibility, and an isolated **QuickJS-NG C99** plugin sandbox.

---

## 🌟 Key Features

### 1. High-Performance Playback (ExoPlayer Native + Hybrid Fallback)
* **Multi-Format Streaming:** Seamless playback across standard streaming protocols: HLS (`.m3u8`), MP4, MKV, and DASH.
* **Hybrid Player Engine:** Hardware-accelerated native playback via AndroidX Media3 ExoPlayer; automatic fallback to an integrated headless/fullscreen WebView Player for protected web embedded streams.
* **Intuitive Gesture Controls:** Swipe the left edge for brightness, swipe the right edge for volume, and swipe horizontally for high-precision seeking with clean HUD indicators.
* **Picture-in-Picture (PiP):** Continue watching your favorite streams in a compact overlay window while multitasking across other apps.

### 2. Full Compatibility with Stremio & Nuvio Addon v3 Protocol
* **Open Protocol Support:** Connect any Stremio Addon easily via its remote `manifest.json` URL.
* **Content Discovery (Catalogs):** Browse movies, series, and live streaming TV channels served from the decentralized addon ecosystem.
* **Stream Aggregator:** Automatically parses and organizes streaming links from installed addons, presenting badges for resolution (4K, 1080p, 720p), audio standards (Dolby Digital, 5.1 Surround, HDR), and translation sources.
* **Addon Subtitle Integration:** Synchronize external subtitle tracks directly from addons into the native playback engine.

### 3. Isolated Sandbox Plugin Architecture (QuickJS-NG Engine)
* **Zero Bloat in Core:** The application core contains zero hardcoded vendor scrapers or proprietary third-party parsers.
* **Memory Safety & High Speed:** Addons and scraper plugins execute as standard ES Modules within an isolated QuickJS-NG C++/JNI sandbox, ensuring near-instant parsing and robust memory safety.
* **Dynamic Extensibility:** Add custom remote repositories effortlessly through JSON manifests.

### 4. Open Subtitles Ecosystem & Gemini AI Translation
* **Online Subtitle Repositories:** Direct native integration with **OpenSubtitles.com**, **SubDL.com**, and **Subsource.net**.
* **AI-Powered Translation (Google Gemini AI):** Real-time translation of foreign subtitles into accurate localized text while preserving 100% of the original timecodes.
* **Text-to-Speech (TTS Engine):** Automatic narration of subtitle tracks using on-device Google TTS or Cloud Gemini TTS, paired with **Audio Ducking** that smoothly lowers video volume during speech.
* **Customizable Typography:** Fine-tune subtitle size, text colors, font weight, background opacity, and millisecond-level time offset tuning.

### 5. Automated In-App Updater
* **Update Detection:** Directly queries the GitHub Releases API for new published versions.
* **One-Click Upgrade:** Downloads the APK package in-app with a visual progress bar and triggers the system package installer securely via `FileProvider`.

### 6. Cloud Synchronization & Multi-Format Reader
* **Google Drive Sync:** Privately sync watch history, bookmarks, repositories, and Stremio addons across Android and iOS devices using Google Drive `appDataFolder` (including iOS OAuth 2.0 PKCE via `ASWebAuthenticationSession`).
* **Comic & Novel Reader:** Vertical Webtoon comic reader and customizable text novel reader with font sizing, dark/sepia/light themes, and automatic progress tracking.

### 7. iOS Edition (Kotlin Multiplatform + MPVKit)
* **MPVKit Native (MoltenVK + VideoToolbox):** Smooth hardware-accelerated playback for HLS, MP4, MKV, HDR, and Torrent streams via **TorrServer** / **Stremio Server**, backed by a **LocalHttpProxyServer** (`127.0.0.1`) for custom HTTP headers and HLS Data URI rewriting.
* **Liquid Glass UI & TTS Gateway:** Translucent floating glass navigation, real-time `libmpv` subtitle position/style customization, and OpenAI-compatible **TTS Gateway** neural voiceover playback via `AVAudioPlayer` with Audio Ducking.

---

## 🏗️ System Architecture

Built following **Clean Architecture** principles and split into decoupled Gradle modules:

```
jkhx-player/
├── android/
│   ├── app/                # Android Jetpack Compose UI (HomeScreen, PlayerScreen, SettingsScreen...)
│   ├── shared/             # Kotlin Multiplatform Shared Core & Compose Multiplatform UI for iOS
│   ├── core/
│   │   ├── player/         # Media3 ExoPlayer, Subtitle Parser, TTS & Audio Ducking (Android)
│   │   ├── network/        # HTTP Client (OkHttp/Darwin Ktor), Stremio/Addon v3, TorrServer & TMDB
│   │   ├── database/       # Room KMP SQLite Database (Watch History, Favorites, Progress)
│   │   └── model/          # Shared domain models (DTOs, Entities, Stremio data structures)
│   └── plugin/
│       ├── api/            # Standard interface contract between Core and JavaScript Plugins
│       ├── runtime/        # QuickJS-NG C99 (Android NDK JNI & iOS C-Interop) + Headless Sniffer
│       └── manager/        # Plugin lifecycle, remote installation, and manifest manager
├── iosApp/                 # Xcode Swift Host (MPVKit, LocalProxy, WKWebView Sniffer, AVAudioPlayer, PKCE)
└── plugins/
    └── template/           # Reference open-source plugin implementation
```

---

## 📥 Download & Install (APK & IPA)

Pre-built Android **APK** and unsigned iOS **IPA** releases can be downloaded directly from GitHub:

👉 **[Download Latest JKHX Player Release](https://github.com/joandyou/jkhx-player/releases/latest)**

* **Android:** Requires Android 8.0 Oreo (API 26) or higher.
* **iOS:** Requires iOS 15.0 or higher. Sideload the unsigned `.ipa` via **TrollStore**, **AltStore**, **SideStore**, or **Sideloadly**.

---

## 🛠️ Building from Source

### Prerequisites:
* **Operating System:** Linux, macOS, or Windows (WSL2).
* **JDK:** Java Development Kit 17 (OpenJDK 17).
* **Android SDK:** Compile SDK 35, Build-tools 35.0.0.
* **Android NDK:** Version `26.1.10909125` (required for compiling the QuickJS-NG native library).
* **CMake:** Version `3.22.1` or higher.

### Build Commands:
```bash
# 1. Clone the repository
git clone https://github.com/joandyou/jkhx-player.git
cd jkhx-player/android

# 2. Assemble Release APK
JAVA_HOME=/path/to/jdk-17 ./gradlew assembleRelease

# 3. Output APK will be located at:
# app/build/outputs/apk/release/app-release.apk
```

### iOS Build Commands (macOS / Xcode 16+):
```bash
# Build KMP framework + iOS app into an unsigned .ipa:
IOS_CONFIGURATION=Release ./scripts/build-ios-ipa.sh

# Output IPA will be located at:
# build/ios-ipa/jkhx-player-<version>-unsigned-release.ipa
```

---

## 🧩 Plugin Development

Interested in creating custom data source plugins for JKHX Player?
Explore the documentation and templates:
* [Plugin Architecture Guide](plugins/README.md)
* [Reference Plugin Implementation](plugins/template/plugin.js)
* [Plugin API Specification](docs/plugin-api.md)

---

## ⚖️ Disclaimer

* **JKHX Player** is developed solely for technology research, Android Native architecture exploration, and QuickJS sandboxing experiments.
* The codebase represents a **Clean Media Player** with no pre-bundled, hosted, or distributed copyrighted audio/video content.
* Users bear full responsibility for any plugins, Stremio addons, or content streams configured within the application.

---

## 📄 License

This project is licensed under the [Apache License 2.0](LICENSE).

