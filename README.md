# ClariStatus 🎬✨

[![License: GPL v3](https://img.shields.io/badge/License-GPLv3-blue.svg)](https://www.gnu.org/licenses/gpl-3.0)
[![Android](https://img.shields.io/badge/Platform-Android%208.0%2B-green.svg)](https://developer.android.com)
[![Kotlin](https://img.shields.io/badge/Language-Kotlin%20%7C%20Jetpack%20Compose-purple.svg)](https://kotlinlang.org)
[![Companion](https://img.shields.io/badge/PC%20Companion-Electron%20%7C%20Baileys-brightgreen.svg)](https://github.com/WhiskeySockets/Baileys)

**ClariStatus** is a 100% free, private, and open-source video compressor and WhatsApp Status optimizer for Android paired with an optional Desktop Companion. It bypasses WhatsApp's aggressive status degradation, delivering crisp **1080p Full HD (1152 × 1920 @ 3.2 Mbps)** and **720p HD (768 × 1280 @ 2.2 Mbps)** status videos with **zero ads, zero subscriptions, zero coin paywalls, and zero external cloud servers**.

---

## 🔍 The Problem with WhatsApp Status

Whenever you upload a video directly through WhatsApp for Android's Status tab:
* WhatsApp forces the video down to **508 × 848 (SD)** at **~1.5 Mbps**, causing severe pixelation, color banding, and blurriness.
* Commercial apps charge recurring subscriptions or lock quality behind artificial **coin systems** and intrusive ads.
* **ClariStatus** solves this completely offline on your own hardware—delivering full-clarity status videos for **free, forever**.

---

## 🚀 Two Quality Pathways

ClariStatus provides two workflows tailored to your setup:

```mermaid
graph TD
    A["🎬 Original High-Res Video"] --> B["ClariStatus Android App"]
    B --> C{"Select Quality & Framing"}
    C -->|"≤ 30s Clips (1080p FHD)"| D["Transcode to 1152 × 1920 @ 3.2 Mbps (H.264 High / Rec.709)"]
    C -->|"30s–60s Clips (720p HD)"| E["Transcode to 768 × 1280 @ 2.2 Mbps"]
    D --> F["💻 Tap 'Send via PC Companion' (LAN / Hotspot)"]
    F --> G["WhatsApp Web Multi-Device Socket"]
    G --> H["🌟 WhatsApp CDN Full 1080p FHD Status!"]
    E --> I["📱 Tap '720p' (Phone Direct 2-Step)"]
    I --> J["Send to Own Chat in HD → Forward to Status"]
    J --> K["✨ Crystal Clear 720p HD Status!"]
```

### 1. 1080p Full HD (`1152 × 1920 @ 3.2 Mbps`) — *Via PC Companion*
* **Why it works:** WhatsApp Web / Multi-Device desktop sockets upload directly to WhatsApp's CDN without Android's aggressive status downscaler.
* Transcodes via hardware `MediaCodec` / Media3 Transformer to the calibrated canvas: **1152 × 1920**, **H.264 High Profile**, **Rec.709 SDR**, **1.0s I-Frame interval**, **30 FPS**, and **3.2 Mbps** (keeping 30s clips around ~12.5–13.5 MB, safely under WhatsApp's 16 MB re-encode trigger).
* Transfers directly over local Wi-Fi or Mobile Hotspot to your PC Companion desktop app.

### 2. 720p HD (`768 × 1280 @ 2.2 Mbps`) — *Via Phone Direct (2-Step)*
* **100% On-The-Go:** No PC required.
* Compresses to status-optimized **768 × 1280 @ 2.2 Mbps** (max 2.5 Mbps).
* Send to your own chat with WhatsApp's **HD** toggle enabled, then forward to **My Status** to preserve crisp 720p clarity.

---

## ✨ Key Features

### 📱 Android App (`android/`)
* **💎 Pure Status Quality**: Outputs calibrated 1080p FHD (`1152 × 1920`) and 720p HD (`768 × 1280`) with `moov` faststart and Rec.709 color preservation.
* **📐 Landscape Framing & Fullscreen Rotation**:
  * **Fit**: Letterboxes landscape videos (`16:9`, `4:3`, etc.) cleanly inside the `9:16` canvas with 0% crop.
  * **Crop**: Center-crops to fill the `9:16` vertical screen.
  * **Rotate (Fullscreen 90° / 270°)**: Rotates landscape video into full-screen `1152 × 1920` portrait orientation with an interactive **90° / 270° flip toggle** and real-time trimmer preview.
* **📱 5-Second "Rotate Your Phone" Intro Template**:
  * Optional offline-bundled 5.000s animated bumper (`res/raw/rotation_animation.mp4`, H.264 High Profile @ 30fps) prepended to **Part 1** when Rotate mode is active.
  * Automatically budgets **Part 1** to `5.0s intro + 25.0s video = 30.0s` so the combined status never exceeds WhatsApp's 30-second limit.
* **✂️ Auto Story Splitter & Precision Trimmer**:
  * Interactive visual range slider to trim the exact section you want.
  * Automatically slices long videos into consecutive 30s or 60s story parts.
* **📡 Zero-Config LAN & Mobile Hotspot Auto-Discovery**:
  * Multi-interface UDP broadcast (`port 3001`) + parallel HTTP subnet sweep (`port 3000`) automatically locates your PC Companion on both home Wi-Fi and Mobile Hotspot (`192.168.43.x`).
  * Built-in Mobile Hotspot troubleshooting guide inside the send dialog to bypass router AP/Client Isolation.
* **⚡ Hardware Accelerated & 100% Offline**: Uses AndroidX Media3 Transformer and native `MediaCodec` inside a foreground service.

### 💻 PC Companion (`pc-companion/`)
* **🖥️ Obsidian Desktop GUI**: Frameless Electron app with live QR pairing, linked WhatsApp status pill, and system tray minimization.
* **📊 Real-Time Transfer Progress**: Live streaming progress bar, MB counter, and audio chime + Windows desktop notifications when statuses are delivered.
* **📡 UDP Discovery Beacon**: Broadcasts local presence on `port 3001` and listens for incoming 1080p uploads on `port 3000`.
* **🔒 Private & Local**: Runs strictly on your local network using `@whiskeysockets/baileys`. Session credentials stay in `%APPDATA%/ClariStatusCompanion/auth_info`.

---

## 📁 Repository Structure

```text
├── android/                                 # Android App (Kotlin + Jetpack Compose + Media3)
│   ├── app/src/main/
│   │   ├── res/raw/rotation_animation.mp4   # Offline 5.000s "Rotate Your Phone" H.264 intro
│   │   └── java/com/claristatus/app/
│   │       ├── data/model/                  # ProcessingMode, LandscapeFramingMode, VideoMetadata
│   │       ├── domain/                      # TargetConfigResolver, Media3VideoTranscoder,
│   │       │                                # VideoSplitter, CompanionClient
│   │       ├── service/                     # CompressionService (Foreground Media Processing)
│   │       ├── ui/                          # MainViewModel, Theme, Compose UI Components
│   │       └── MainActivity.kt
│   └── build.gradle.kts
│
├── pc-companion/                            # Desktop Companion (Electron + Express + Baileys)
│   ├── main.js                              # Electron window, tray, IPC & notifications
│   ├── server.js                            # Express HTTP server (:3000) & Baileys WhatsApp socket
│   ├── discovery.js                         # UDP LAN discovery beacon (:3001)
│   ├── preload.cjs                          # Secure Electron preload bridge
│   ├── send-hd.js                           # Standalone CLI upload utility
│   ├── ui/                                  # Obsidian dark-mode Electron frontend
│   ├── assets/                              # App & tray icons
│   ├── package.json
│   └── README.md                            # PC Companion quick-start guide
│
├── LICENSE                                  # GNU General Public License v3.0 (GPL-3.0)
└── README.md
```

---

## 🛠️ Getting Started

### 1. Build and Install the Android App
**Prerequisites:** Android Studio or Android SDK (API 26+ minSdk, JDK 17).

```bash
# Clone the repository
git clone https://github.com/banishwor/claristatus.git
cd claristatus/android

# Run unit tests
./gradlew testDebugUnitTest

# Build Debug or Release APK
./gradlew assembleDebug
# or: ./gradlew assembleRelease

# Install onto a connected Android device via ADB
adb install -r app/build/outputs/apk/debug/app-debug.apk
```

### 2. Run the PC Companion (For 1080p Uploads)
**Prerequisites:** Node.js 18+ (or download the portable Windows `.exe` from Releases).

```bash
cd pc-companion

# Install dependencies
npm install

# Launch the Electron Desktop GUI (starts HTTP :3000 + UDP :3001)
npm start

# (Optional) Build portable Windows executable
npm run dist
```

#### Pairing & Uploading
1. Launch the PC Companion and scan the QR code in WhatsApp (**Linked Devices** $\rightarrow$ **Link a Device**).
2. Ensure your phone and PC are on the **same Wi-Fi network** (or connect your PC to your phone's **Mobile Hotspot** if your home router enables AP/Client Isolation).
3. In **ClariStatus** on Android, select a video, choose your framing/quality, and compress.
4. Tap **Send via PC Companion** — the app auto-scans your Wi-Fi/Hotspot, detects your PC, and delivers the 1080p video directly to your WhatsApp Status.

---

## 🔬 Video Encoding Specifications

| Parameter | 1080p FHD (PC Companion) | 720p HD (Phone 2-Step) | Direct WhatsApp Upload (Default) |
| :--- | :--- | :--- | :--- |
| **Resolution** | **1152 × 1920** (Portrait 9:16) | **768 × 1280** | 508 × 848 (Forced Downscale) |
| **Video Bitrate** | **3.2 Mbps** (Max 3.5 Mbps) | **2.2 Mbps** (Max 2.5 Mbps) | ~1.5 Mbps |
| **Codec / Profile** | H.264 High Profile, Rec.709 SDR | H.264 High Profile, Rec.709 SDR | H.264 Baseline / Main |
| **GOP / Keyframe** | **1.0 second** (30 fps) | **1.0 second** (30 fps) | Variable |
| **Audio** | AAC-LC @ 128 kbps, 44.1 kHz | AAC-LC @ 128 kbps, 44.1 kHz | AAC-LC @ 64–96 kbps |
| **Faststart** | `moov` atom at file beginning | `moov` atom at file beginning | Normal |
| **Result** | **Full HD Clarity** | **Crisp HD** | **Blurry & Pixelated** |

---

## 🔧 Troubleshooting Connection Issues

If the Android app reports `failed to connect to /<PC-IP>:3000`:
1. **Verify PC Companion is Running**: Make sure `ClariStatus Companion` (or `npm start`) is open and shows `ONLINE & READY`.
2. **Router Client Isolation / Band Steering (Most Common)**: Home Wi-Fi routers often isolate devices across 2.4 GHz / 5 GHz bands or block peer-to-peer LAN traffic.
   * **Instant Fix**: Turn on your phone's **Mobile Hotspot**, connect your PC to the hotspot, and tap **Scan Again 🔄** in the ClariStatus send dialog.
3. **Windows Firewall**: On Private Wi-Fi, allow incoming TCP `3000` and UDP `3001` if prompted by Windows Defender Firewall.
4. **VPN / Mobile Data**: Disable active VPNs on either device during local transfer.

---

## 📜 License

This project is licensed under the **GNU General Public License v3.0 (GPL-3.0)**.

```text
ClariStatus - WhatsApp Status HD & Full HD Video Compressor
Copyright (C) 2026

This program is free software: you can redistribute it and/or modify
it under the terms of the GNU General Public License as published by
the Free Software Foundation, either version 3 of the License, or
(at your option) any later version.
```

Under GPL-3.0, you are free to use, modify, and distribute this software, provided derivative works remain open-source under GPL-3.0.
