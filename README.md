<div align="center">
  <img src="assets/thursday-music-logo.png" alt="Thursday Music" width="96" height="96" />

  <h1>Thursday Music</h1>

  <p>A modern, open-source Android music player built for ad-free playback, multi-provider synchronized lyrics, offline listening, and local Wi-Fi continuity with desktop.</p>

  <p>
    <a href="LICENSE"><img src="https://img.shields.io/badge/license-GPL--3.0-111111?style=flat-square" alt="License: GPL-3.0" /></a>
    <img src="https://img.shields.io/badge/platform-Android%208.0%2B%20(API%2026)-111111?style=flat-square" alt="Android 8.0+ (API 26)" />
    <img src="https://img.shields.io/badge/version-1.3%20(173)-111111?style=flat-square" alt="Version 1.3 (173)" />
    <img src="https://img.shields.io/badge/kotlin-2.3.10-111111?style=flat-square" alt="Kotlin 2.3.10" />
  </p>

  <p>
    <a href="https://thursdaymusic.vercel.app">Website</a> ·
    <a href="https://desktop-thursdaymusic.vercel.app">Desktop Client</a> ·
    <a href="docs/README.md">Documentation</a> ·
    <a href="ROADMAP.md">Roadmap</a> ·
    <a href="CONTRIBUTING.md">Contributing</a>
  </p>
</div>

---

## Overview

Thursday Music is a GPL-3.0 Android client built on the open-source lineage of [Echo Music](https://github.com/EchoMusicApp/Echo-Music), with contributions and modules derived from projects across the Android music community (see [AUTHORS.md](AUTHORS.md) and [THIRD_PARTY_NOTICES.md](THIRD_PARTY_NOTICES.md)).

This repository focuses on a cohesive, minimal listening experience under the Thursday Music brand: dual `foss` and `gms` build flavors, multi-provider synced lyrics, offline downloads, native Rust DSP and USB DAC audio drivers, a local recommendation engine, and peer-to-peer continuity with the companion Windows desktop client over local Wi-Fi.

> **Repository scope:** This repository contains the **Android** application and its Android-targeted Rust native crates only. No Windows desktop source code lives here; the separate desktop client is linked at [desktop-thursdaymusic.vercel.app](https://desktop-thursdaymusic.vercel.app).

---

## Screenshots

<p align="center">
  <img src="assets/banner.png" alt="Thursday Music showcase banner" width="100%" />
</p>

| Home | Search | Library |
| :---: | :---: | :---: |
| <img src="Screenshots/Home.png" alt="Home screen" width="240" /> | <img src="Screenshots/search%20page.png" alt="Search screen" width="240" /> | <img src="Screenshots/library.png" alt="Library screen" width="240" /> |

| Player (Apple-inspired) | Player (Material You) | Synced Lyrics |
| :---: | :---: | :---: |
| <img src="Screenshots/Apple%20inspired%20music%20page.png" alt="Apple-inspired player" width="240" /> | <img src="Screenshots/Material%20you%20music%20page.png" alt="Material You player" width="240" /> | <img src="Screenshots/lyrics.png" alt="Synced lyrics screen" width="240" /> |

<sub><em>Note:</em> These screenshots are inherited from the current UI asset set (`Screenshots/Home.png` still shows the upstream "Echo Music" header). Recapturing updated Thursday Music screenshots is tracked on the <a href="ROADMAP.md">roadmap</a>.</sub>

---

## Features

Only capabilities verified directly in the source tree are listed below, grouped by actual maturity.

### Implemented

| Area | Details |
| --- | --- |
| **Streaming & Playback** | Audio and video playback via `:innertube`, `innertubex-android`, Media3 (ExoPlayer), QuickJS-based JS solver assets, background playback, Android Auto browse/playback, and queue/export support. |
| **Offline Mode & Caching** | Track, album, and playlist downloads via `ExoDownloadService` and `DownloadUtil`, plus automatic caching for frequently played songs. |
| **Synchronized Lyrics** | 9 registered providers in `:lyrics` (`YouLyPlus`, `Paxsenix`, `BetterLyrics`, `Unison`, `SimpMusic`, `LrcLib`, `Kugou`, `YouTubeSubtitle`, `YouTubeMusic`) with word-by-word sync and optional AI translation (OpenRouter, DeepL, Mistral, AIMLAPI). |
| **Audio Engine & USB DAC** | Native Rust DSP (`:audio-dsp` / `:dsp-core`: parametric EQ, stereo widener, spatial reverb, automix ducking), equal-power crossfade, and bit-perfect USB DAC output (`:usbaudio`, `libusbaudio_driver.so`). |
| **Thursday Find** | Ambient audio recognition using a pure-Kotlin Shazam signature generator (`VibraSignature` / `ShazamSignatureGenerator`) and `:shazamkit`, plus Quick Settings tile and widget. |
| **Local Taste Engine & AI Playlists** | Account-free local recommendation engine backed by Room (`song_play_stats`, `recommendation_exclusions`, `taste_profile`), optional Last.fm taste enrichment, AI playlist generation/modification, and Music Flow vertical swipe discovery. |
| **Thursday Connect (LAN Sync)** | Local Wi-Fi mDNS discovery, 6-digit pairing, playback handoff, remote control, and playlist/podcast/account sync with the companion desktop client (`docs/THURSDAY_CONNECT.md`). |
| **Thursday Wrapped** | Multi-slide listening recap, history store, and shareable cards (`ui/screens/wrapped/`). |
| **Library, Cloud & Integrations** | Local media playback, Spotify playlist import/integration, Navidrome and Jellyfin cloud sources, Last.fm and ListenBrainz scrobbling, Discord Rich Presence (OAuth PKCE and experimental token flow), SponsorBlock, Listen Together, and 11 home-screen widgets. |
| **Build Flavors** | Default `foss` flavor (no Google Play Services, no Cast, no Firebase, no `REQUEST_INSTALL_PACKAGES`) and `gms` flavor (Cast, Firebase Analytics/Crashlytics/Auth/RTDB, Play Services Location). |

### Experimental / Beta

- **Discord Experimental settings** (`DiscordExperimental.kt`) and raw user-token WebView flow (see [Security & Compliance](docs/SECURITY_AND_COMPLIANCE.md) for ToS and risk notes).
- **Spotify playback/session bridge** (uses reverse-engineered web session flows; subject to upstream changes).
- **Extra audio sources** (`ExtraAudioSources.kt`, JioSaavn/Monochrome adapters — see [Security & Compliance](docs/SECURITY_AND_COMPLIANCE.md)).
- **Android Auto autoplay & ColorOS/Oplus / Vivo Atomic Island integrations** (`-PvivoIslandPackage=<pkg>`).

### Planned / Stubbed (Not Fully Wired)

- **Thursday Brain ("neural map"):** Beta UI strings and an informational dialog exist in `QueueMenu.kt`, but the neural map engine/import/export UI is not yet wired in Kotlin.
- **Flow Neuroengine backend:** `FLOW_NEURO_BASE_URL` / `FLOW_NEURO_API_KEY` build config fields exist but are currently unused in Kotlin.
- **Puter AI provider:** Placeholder branch returning empty results in `AiRecommendationHelper.kt`.
- **Smart audio analysis modules:** `CrossmixPlanner` is wired, while `BeatTracker`, `LoopMix`, `VersionAudioAligner`, and `NativeAnalysisLibrary` (`libecho_analysis.so`, not built) are not wired into production playback.
- **QuickJS Spine modules (`data/sources/module/`):** Present with unit tests, not yet integrated into active callers.
- **`:echomusiccanvas`:** Stub provider returning `null`.

---

## Downloads & Platforms

| Platform | Status | Source |
| --- | --- | --- |
| **Android (8.0+ / API 26)** | Maintained in this repo | Official site: [thursdaymusic.vercel.app](https://thursdaymusic.vercel.app) · Build locally or download CI artifacts from **Actions** |
| **Windows (Desktop)** | Separate companion client (not in this repo) | [desktop-thursdaymusic.vercel.app](https://desktop-thursdaymusic.vercel.app) |

No GitHub Releases have been published yet in this repository. Do not install APKs from untrusted mirrors; when official releases are published, verify their SHA-256 checksums.

---

## Installation (Android)

1. Download a signed release APK from [thursdaymusic.vercel.app](https://thursdaymusic.vercel.app) or build one from source below.
2. Enable **Install unknown apps** for your browser or file manager if prompted.
3. Install the APK (`com.parvv.thursdaymusic`).
4. *(Optional)* To use **Thursday Connect** on Wi-Fi networks with client isolation, connect via USB and forward ports:
   ```bash
   adb forward tcp:45870 tcp:45870
   adb reverse tcp:45871 tcp:45871
   ```
   See [docs/THURSDAY_CONNECT.md](docs/THURSDAY_CONNECT.md) for the full pairing and troubleshooting guide.

---

## Technology Stack

- **Language & Build:** Kotlin `2.3.10`, Java/JVM `21`, Gradle `9.9.3`, Android Gradle Plugin `9.0.0`, KSP `2.3.13`, Spotless (`ktfmt` Google style)
- **UI:** Jetpack Compose (`1.10.2`), Material 3 (`1.5.0-alpha18`), MaterialKolor, Haze, Lottie, Coil `3.3.0`, vendored `Kyant0/backdrop`
- **Media & Audio:** AndroidX Media3 (`1.7.1`), prebuilt Rust native libraries (`echo_dsp`, `usbaudio_driver`, `echo_metadata`), `ffmpeg-kit-audio` *(retired upstream — replacement tracked on roadmap)*
- **Data & DI:** Room (`2.8.5`, schema v48), DataStore Preferences, Hilt (`2.60.1`), Protobuf Lite (`4.36.2`), WorkManager (`2.12.0`)
- **Networking & Extraction:** Ktor (`3.6.1`), OkHttp, Retrofit (`3.0.0`), NewPipeExtractor, PipePipeExtractor, `innertubex-android`, QuickJS (`quickjs-kt-android`)
- **Testing:** JUnit 4, Robolectric (`4.14.1`), `kotlinx-coroutines-test` (78 unit test files across 12 modules)

---

## Architecture Overview

The project consists of **22 Gradle modules** and a **3-crate Rust workspace** compiled to prebuilt `.so` libraries across `arm64-v8a`, `armeabi-v7a`, `x86`, and `x86_64`.

```mermaid
flowchart TD
    app[":app (Compose UI, Services, DI, Flavors)"]
    playback[":playback (Media3, Crossfade, Cast)"]
    core[":core (Room v48, DataStore, Repos)"]
    domain[":domain (Pure Kotlin Models & Use Cases)"]
    dsp[":audio-dsp & :dsp-core (Rust echo_dsp)"]
    usb[":usbaudio (Rust usbaudio_driver)"]
    meta[":metadata (Rust echo_metadata)"]
    yt[":innertube & :shazamkit"]
    lyrics[":lyrics + 6 Providers + :unison"]
    visual[":canvas, :applecanvas, :echomusiccanvas, :artistvideo"]

    app --> playback
    app --> core
    app --> lyrics
    app --> yt
    app --> visual
    playback --> core
    playback --> dsp
    playback --> usb
    core --> domain
    core --> yt
    core --> meta
    lyrics --> core
    lyrics --> yt
    lyrics --> meta
```

See [docs/ARCHITECTURE.md](docs/ARCHITECTURE.md) for the complete module breakdown, flavor matrix, native build details, and architectural decisions.

---

## Development & Build

### Prerequisites

- **JDK 21**
- **Android SDK** (`compileSdk 37`, `targetSdk 36`, `minSdk 26`)
- **Android NDK `28.2.13676358`**
- **Git**

### Quick Start

```bash
git clone https://github.com/WSBQ-Watari/THURSDAY-MUSIC-1.3v.git
cd THURSDAY-MUSIC-1.3v
cp local.properties.template local.properties
# Edit local.properties and set sdk.dir=/path/to/your/android/sdk
```

Build the default **FOSS** debug APK (no Firebase or signing keys required):

```bash
./gradlew assembleUniversalFossDebug
```

*(On Windows PowerShell, use `.\gradlew.bat`.)*

Run unit tests and formatting check:

```bash
./gradlew :core:testDebugUnitTest :lyrics:testDebugUnitTest :app:testUniversalGmsDebugUnitTest
./gradlew spotlessCheck
```

For full setup instructions (including `gms`, Firebase, signing env vars, and Rust crate rebuilds), see [SETUP.md](SETUP.md) and [docs/DEVELOPMENT.md](docs/DEVELOPMENT.md).

---

## Roadmap

Key priorities (full details in [ROADMAP.md](ROADMAP.md)):

- Rotate/externalize hardcoded Last.fm credentials and complete LAN Sync TLS/token authentication (coordinated with Desktop).
- Replace retired `arthenica:ffmpeg-kit-audio:6.0-2` and remove unused C++ / duplicate assets.
- Tighten Android Auto Backup exclusions and narrow cleartext networking.
- Recapture Thursday Music branded screenshots and unify remaining internal Echo Music identifiers.
- Wire or remove incomplete Beta/stubbed modules (Thursday Brain, smart analysis, Spine modules).
- Publish verified, checksummed Android releases once signing CI secrets are configured.

---

## Contributing

Contributions are welcome. Please read [CONTRIBUTING.md](CONTRIBUTING.md) and follow our [Code of Conduct](CODE_OF_CONDUCT.md) before opening a pull request or issue.

### Contributors

<!-- readme: contributors -start -->
<table>
<tr><td align="center"><a href="https://github.com/WSBQ-Watari"><img src="https://avatars.githubusercontent.com/u/192480761?v=4" alt="WSBQ-Watari" width="60" height="60" /></a></td></tr>
</table>
<!-- readme: contributors -end -->

---

## Security & Privacy

- Please report vulnerabilities privately following [SECURITY.md](SECURITY.md) — **do not open public issues for security bugs.**
- Review [PRIVACY_POLICY.md](PRIVACY_POLICY.md) for what data stays local and what metadata is sent to third-party services (YouTube Music, Spotify, lyrics APIs, Shazam, Last.fm/ListenBrainz, weather/IP services, optional AI providers, and Firebase in `gms` builds).
- See [docs/SECURITY_AND_COMPLIANCE.md](docs/SECURITY_AND_COMPLIANCE.md) for a candid breakdown of third-party Terms of Service considerations and active security remediation items.

---

## License & Acknowledgements

Thursday Music is licensed under the **GNU General Public License v3.0** — see [LICENSE](LICENSE).

This project builds upon and preserves attribution to upstream open-source projects including **Echo Music** (`EchoMusicApp/Echo-Music`), **Vivi Music**, **Metrolist**, **ArchiveTune**, **Kyant0/backdrop** (Apache-2.0), and others. Full credits and license inventory live in [AUTHORS.md](AUTHORS.md) and [THIRD_PARTY_NOTICES.md](THIRD_PARTY_NOTICES.md).

---

## Developer

- **Developer:** Parvv (`WSBQ-Watari`)
- **Official Site:** [thursdaymusic.vercel.app](https://thursdaymusic.vercel.app)
- **Desktop Client:** [desktop-thursdaymusic.vercel.app](https://desktop-thursdaymusic.vercel.app)
- **Portfolio:** [parvv.vercel.app](https://parvv.vercel.app)
- **Instagram:** [@thursday.ai](https://instagram.com/thursday.ai)
- **GitHub:** [github.com/WSBQ-Watari](https://github.com/WSBQ-Watari)
