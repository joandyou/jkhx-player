# JKHX Player 🎬📖

[![Android](https://img.shields.io/badge/Platform-Android%208.0%2B%20(API%2026%2B)-green.svg)](https://android.com)
[![iOS](https://img.shields.io/badge/Platform-iOS%2015.0%2B%20(KMP%20%2B%20MPVKit)-blue.svg)](https://developer.apple.com/ios/)
[![Kotlin](https://img.shields.io/badge/Kotlin-2.1.10-purple.svg)](https://kotlinlang.org)
[![Compose](https://img.shields.io/badge/UI-Compose%20Multiplatform%201.7.3%20%7C%20Material%203-blue.svg)](https://developer.android.com/jetpack/compose)
[![Playback](https://img.shields.io/badge/Playback-Media3%20ExoPlayer%20%7C%20libmpv%20%2F%20MPVKit-red.svg)](https://mpv.io)
[![QuickJS-NG](https://img.shields.io/badge/Runtime-QuickJS--NG%20NDK-orange.svg)](https://github.com/quickjs-ng/quickjs)
[![Stremio](https://img.shields.io/badge/Addon%20Protocol-Stremio%20v3-cyan.svg)](https://stremio.com)
[![Release](https://img.shields.io/badge/Release-v2.0.4-orange.svg)](https://github.com/joandyou/jkhx-player/releases/latest)
[![License](https://img.shields.io/badge/License-Apache%202.0-lightgrey.svg)](LICENSE)

🌐 **Ngôn ngữ / Language:** **Tiếng Việt** | [English](README_EN.md)

---

**JKHX Player** là ứng dụng trình phát đa phương tiện mã nguồn mở (Modular Media Player) đa nền tảng dành cho **Android (Mobile & Android TV)** và **iOS**. Ứng dụng kết hợp **AndroidX Media3 (ExoPlayer)** & **libmpv (`mpv-android`)** trên Android và **MPVKit (libmpv + MoltenVK + VideoToolbox)** trên iOS, giao diện **Jetpack Compose / Compose Multiplatform (Material 3)**, hỗ trợ giao thức **Stremio Addon v3**, thư viện nội bộ/từ xa (**WebDAV / SMB / SFTP**), cùng hệ thống plugin độc lập chạy trong sandbox **QuickJS-NG C99**.

---

## 🌟 Tính Năng Chính

### 1. Trình Phát Đa Engine (ExoPlayer + libmpv / MPVKit + WebView Fallback)
* **Đa định dạng & giải mã phần cứng:** Hỗ trợ HLS (`.m3u8`), MP4, MKV, DASH, WebM với Hardware Acceleration và tự động fallback khi luồng gặp lỗi.
* **Hybrid Player:** Ưu tiên phát native qua ExoPlayer / libmpv; tự động chuyển sang WebView / `WKWebView` cho các luồng nhúng đặc thù, kèm Local HTTP Proxy loopback trên iOS.
* **Điều khiển & tiện ích xem:** Vuốt chỉnh độ sáng/âm lượng/tua thời gian, hiển thị tốc độ mạng & bộ đệm trực tiếp, hỗ trợ **Picture-in-Picture (PiP)** trên Android và điều hướng D-Pad trên Android TV.
* **Phát P2P Torrent ổn định:** Tự động kéo dài thời gian chờ và kết nối lại thông minh theo tiến độ tải thực tế cho luồng qua Stremio Server / TorrServer.

### 2. Tích Hợp Stremio Addon v3 & Quản Lý P2P
* **Hỗ trợ giao thức mở:** Thêm Addon qua URL `manifest.json` hoặc `stremio://`, tự động nạp danh mục và luồng phát.
* **Bộ gom luồng phát (`StreamAggregator`):** Tổng hợp và gắn nhãn độ phân giải (4K, 1080p, 720p), codec, âm thanh, seeders, dung lượng và ngôn ngữ.
* **Hỗ trợ TorrServer & Stremio Server:** Kiểm tra xác thực HTTP Basic Auth đầy đủ; có **công tắc Bật/Tắt phát trực tuyến Torrent** giữ nguyên URL đã lưu và cảnh báo khi chọn luồng P2P lúc đang tắt.

### 3. Kiến Trúc Plugin Sandbox Độc Lập (QuickJS-NG)
* **Tách bạch hoàn toàn:** Mã nguồn Core Player không chứa logic cào dữ liệu, domain hay danh sách nguồn cố định của bên thứ ba.
* **An toàn & cập nhật linh hoạt:** Thực thi ES Modules độc lập trong sandbox **QuickJS-NG C99** (Android NDK JNI & iOS C-Interop), dễ dàng thêm kho nguồn qua `manifest.json` và nhận thông báo nền im lặng khi có bản cập nhật plugin mới.

### 4. Thư Viện Nội Bộ & Máy Chủ Từ Xa (WebDAV / SMB / SFTP)
* **Kết nối trực tiếp:** Duyệt và phát video trực tiếp từ **WebDAV**, **SMB2/3** (NAS, Windows/macOS share) và **SFTP** (VPS/Seedbox) qua DataSource gốc của ExoPlayer.
* **Quét thư mục thông minh:** Tự động phân loại phim lẻ / phim bộ (Series/Season), ghép phụ đề rời (`.srt`/`.ass`) và ảnh bìa (`poster.jpg`/`cover.jpg`).

### 5. Hệ Thống Phụ Đề Mở, Dịch AI & Thuyết Minh (TTS)
* **Kho phụ đề trực tuyến:** Tích hợp **OpenSubtitles.com**, **SubDL.com**, **Subsource.net** và Stremio Subtitle Addon, tự động chuẩn hóa mã ngôn ngữ ISO 639-2.
* **Dịch phụ đề bằng Google Gemini AI:** Dịch phụ đề sang Tiếng Việt theo ngữ cảnh và giữ nguyên timecode.
* **Thuyết minh AI (TTS Gateway):** Hỗ trợ luồng **Opus (WebM)** / fallback **MP3** qua máy chủ chuẩn OpenAI `/v1/audio/speech` kèm **Audio Ducking** tự động hạ âm lượng nền.
* **Tùy biến phụ đề:** Chỉnh cỡ chữ, màu sắc, viền, vị trí và độ trễ thời gian (ms).

### 6. Đồng Bộ Đám Mây, Đọc Truyện & Hồ Sơ Diễn Viên
* **Google Drive Sync:** Đồng bộ 2 chiều lịch sử xem, yêu thích, kho nguồn và Addon lên `appDataFolder` trên cả Android và iOS (OAuth 2.0 PKCE).
* **Trình đọc Truyện tranh & Tiểu thuyết:** Hỗ trợ đọc cuộn dọc (Webtoon) và đọc chữ (cỡ chữ, nền AMOLED/Sepia/Sáng), tự động gom nhóm chương 50/100 và chuyển đổi giữa danh sách gọn / lưới ô số.
* **Hồ sơ Diễn viên (`PersonDetailScreen`):** Xem tiểu sử, danh sách phim tham gia lọc theo Phim lẻ / Phim bộ và chia sẻ nhanh liên kết TMDB/IMDb.
* **In-App Updater (Android):** Tự động kiểm tra và cập nhật file APK mới từ GitHub Releases ngay trong ứng dụng.

---

## 🏗️ Kiến Trúc Hệ Thống (Architecture)

Dự án được xây dựng theo chuẩn **Clean Architecture** với các module Gradle tách biệt:

```
jkhx-player/
├── android/
│   ├── app/                # Android UI Jetpack Compose (Mobile & TV)
│   ├── shared/             # Kotlin Multiplatform Shared Core & Compose Multiplatform UI cho iOS
│   ├── core/
│   │   ├── player/         # Media3 ExoPlayer, libmpv, Remote DataSource (WebDAV/SMB/SFTP), Subtitle, TTS
│   │   ├── network/        # HTTP Client (OkHttp / Darwin Ktor), Stremio v3, TorrServer & TMDB
│   │   ├── database/       # Room 2.7 KMP SQLite Database (Lịch sử, Yêu thích, Tiến độ, Remote Servers)
│   │   └── model/          # Models, DTOs, Stremio & TMDB dùng chung cho Android & iOS
│   └── plugin/
│       ├── api/            # Hợp đồng interface chuẩn giữa Core App và Plugin
│       ├── runtime/        # QuickJS-NG C99 (Android NDK JNI & iOS C-Interop) + Headless Sniffer
│       └── manager/        # Quản lý vòng đời, cài đặt, cache & StremioPluginWrapper
├── iosApp/                 # Xcode Swift Host (MPVKit, LocalHttpProxyServer, WKWebView, AVAudioPlayer, PKCE)
├── scripts/                # Script đóng gói iOS IPA unsigned
├── .github/workflows/      # CI/CD tự động build Android APK & iOS IPA qua GitHub Actions
└── plugins/
    └── template/           # Mẫu plugin tham khảo (Reference Implementation)
```

---

## 📥 Tải Về & Cài Đặt (APK & IPA)

Bạn có thể tải file **APK (Android)** hoặc **IPA unsigned (iOS)** mới nhất tại trang **Releases**:

👉 **[Tải JKHX Player Mới Nhất Tại Đây](https://github.com/joandyou/jkhx-player/releases/latest)**

* **Android:** Yêu cầu Android 8.0 Oreo (API 26) trở lên (hỗ trợ điện thoại, tablet và Android TV).
* **iOS:** Yêu cầu iOS 15.0 trở lên. Cài đặt file `.ipa` unsigned qua **TrollStore**, **AltStore**, **SideStore** hoặc **Sideloadly**.

---

## 🛠️ Hướng Dẫn Tự Biên Dịch Từ Mã Nguồn (Build from Source)

### Yêu cầu môi trường:
* **Hệ điều hành:** Linux, macOS hoặc Windows (WSL2).
* **JDK:** Java Development Kit 17 (OpenJDK 17).
* **Android SDK:** Compile SDK 35, Build-tools 35.0.0.
* **Android NDK:** Phiên bản `26.1.10909125` (build QuickJS-NG native library).
* **CMake:** Phiên bản `3.22.1` trở lên.

### Lệnh biên dịch Android:
```bash
# 1. Clone repository
git clone https://github.com/joandyou/jkhx-player.git
cd jkhx-player/android

# 2. Biên dịch bản Release APK
JAVA_HOME=/path/to/jdk-17 ./gradlew assembleRelease

# 3. File APK xuất xưởng sẽ nằm tại:
# app/build/outputs/apk/release/app-release.apk
```

### Lệnh biên dịch iOS (trên macOS / Xcode 16+):
```bash
# Biên dịch khung KMP + ứng dụng iOS thành file unsigned .ipa:
IOS_CONFIGURATION=Release ./scripts/build-ios-ipa.sh

# File IPA xuất xưởng sẽ nằm tại:
# build/ios-ipa/jkhx-player-<version>-unsigned-release.ipa
```

---

## 🧩 Phát Triển Plugin Cho JKHX Player

Bạn muốn viết thêm plugin nguồn dữ liệu riêng?
Hãy xem tài liệu hướng dẫn và mã nguồn mẫu tại:
* [Hướng dẫn kiến trúc Plugin](plugins/README.md)
* [Plugin Mẫu Chuẩn (Template)](plugins/template/plugin.js)
* [Tài liệu Plugin API Specification](docs/plugin-api.md)

---

## ⚖️ Tuyên Bố Miễn Trừ Trách Nhiệm (Disclaimer)

* Ứng dụng **JKHX Player** được phát triển hoàn toàn vì mục đích nghiên cứu công nghệ, học tập kỹ thuật lập trình Android/iOS đa nền tảng và giải pháp sandbox QuickJS.
* Mã nguồn của ứng dụng là một **trình phát đa phương tiện thuần túy (Clean Media Player)**, không chứa sẵn, không lưu trữ và không phân phối bất kỳ nội dung âm thanh, video hay ấn phẩm có bản quyền nào.
* Người dùng tự chịu hoàn toàn trách nhiệm đối với các tiện ích mở rộng (Plugins), Addon Stremio và nguồn dữ liệu mà mình tự cấu hình và tải vào ứng dụng.

---

## 📄 Bản Quyền (License)

Mã nguồn được phân phối dưới giấy phép [Apache License 2.0](LICENSE).
