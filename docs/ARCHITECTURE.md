# Architecture Overview

Thursday Music (`1.3`, `versionCode 173`) is a multi-module Android application targeting **JVM 21**, **`compileSdk 37`**, **`targetSdk 36`**, and **`minSdk 26`**, backed by a **3-crate Rust workspace** compiled to prebuilt Android `.so` binaries across four ABIs (`arm64-v8a`, `armeabi-v7a`, `x86`, `x86_64`).

---

## 1. Gradle Module Layout (22 Modules)

Defined in `settings.gradle.kts` (legacy `rootProject.name = "echomusic"`):

| Layer | Module | Type / Namespace | Responsibility |
| --- | --- | --- | --- |
| **App Shell & UI** | `:app` | Android app (`echo.music.iad1tya`; `applicationId = com.parvv.thursdaymusic`) | Compose UI, navigation, services (`MusicService`, `ExoDownloadService`, `MusicRecognitionService`), DI, widgets, LAN sync, Wrapped, `foss`/`gms` flavors. |
| **Playback** | `:playback` | Android lib (`com.music.echo.playback`, `foss`/`gms`) | Media3 helpers, crossfade engine, queue filters, Cast hook. |
| **Core & Data** | `:core` | Android lib (`com.music.echo.core`) | Room database (schema v48 under `core/schemas/echo.music.iad1tya.db.InternalDatabase/`), DataStore Preferences, repositories, domain mappers. |
| **Domain** | `:domain` | Pure Kotlin JVM | Core models, repository interfaces, use cases (`GetQuickPicksUseCase`, `ResolveLocalMixUseCase`). |
| **Metadata** | `:metadata` | Pure Kotlin JVM | Metadata cleaning + JNI wrapper (`NativeMetadataCleaner` → `libecho_metadata.so`). |
| **Audio DSP** | `:dsp-core` | Pure Kotlin JVM | DSP models/parsers + JNI bridge (`NativeDspBridge` → `libecho_dsp.so`). |
| | `:audio-dsp` | Android lib (`echo.music.dsp.audio`) | Media3 `AudioProcessor` wrappers (EQ, stereo widener, spatial reverb, automix ducking) + prebuilt `libecho_dsp.so`. |
| **USB DAC Audio** | `:usbaudio` | Android lib (`echo.music.usbaudio`) | Bit-perfect USB DAC driver, descriptor parser, volume controller + prebuilt `libusbaudio_driver.so`. |
| **Streaming Source** | `:innertube` | Android lib (`com.music.innertube`) | YouTube Music InnerTube client, Brotli, NewPipeExtractor, PipePipeExtractor, HTML entity decoding. |
| **Lyrics Orchestration** | `:lyrics` | Android lib (`com.music.echo.lyrics`) | `LyricsProviderRegistry` (9 providers) + AI translation services (OpenRouter, DeepL, Mistral, AIMLAPI). |
| **Lyrics Providers** | `:lrclib`, `:kugou`, `:betterlyrics`, `:youlyplus`, `:paxsenixlyrics`, `:simpmusic` | Android libs (`com.music.*`) | Provider-specific HTTP clients and models. |
| | `:unison` | Pure Kotlin JVM | Unison lyrics API client. |
| **Audio Recognition** | `:shazamkit` | Android lib (`com.music.shazamkit`) | Shazam recognition HTTP client (paired with pure-Kotlin `ShazamSignatureGenerator` in `:app`). |
| **Canvas & Motion Art** | `:canvas`, `:applecanvas`, `:echomusiccanvas`, `:artistvideo` | JVM / Android libs | Apple Music motion art / Tidal Canvas (`:echomusiccanvas` is currently a stub returning `null`). |

---

## 2. Build Flavor Matrix

Two dimensions are declared in `app/build.gradle.kts`:

- **Variant:**
  - `foss` *(default)*: `CAST_AVAILABLE = false`, removes `REQUEST_INSTALL_PACKAGES`, omits Firebase, Google Cast, and Play Services Location.
  - `gms`: `CAST_AVAILABLE = true`, includes Firebase BOM (`35.2.0`), Cast Framework (`22.3.1`), Play Services Location (`21.4.0`), and applies Google Services/Crashlytics plugins when `app/google-services.json` exists.
- **ABI:** `universal`, `arm64` (`arm64-v8a`), `armeabi` (`armeabi-v7a`), `x86`, `x86_64`.

> **Known leakage:** `com.google.android.gms:play-services-cronet:18.0.1` is currently declared under `implementation` instead of `gmsImplementation` in `app/build.gradle.kts` (while `useCronet = false` in `MusicService.kt`). Decoupling this is tracked in [ROADMAP.md](../ROADMAP.md).

---

## 3. Native Code & Prebuilt Libraries

### Active Rust Workspace (`rust/Cargo.toml`)
| Crate | Library Output | Installed Location (`4 ABIs`) | Kotlin Loader |
| --- | --- | --- | --- |
| `rust/echo_dsp` | `libecho_dsp.so` | `audio-dsp/src/main/jniLibs/` | `dsp-core/.../NativeDspBridge.kt` |
| `rust/echo_usbaudio` | `libusbaudio_driver.so` | `usbaudio/src/main/jniLibs/` | `usbaudio/.../UsbAudioDriver.kt` |
| `rust/echo_metadata` | `libecho_metadata.so` | `app/src/main/jniLibs/` | `metadata/.../NativeMetadataCleaner.kt` |

### Inactive Native References
- `NativeAnalysisLibrary.kt` — references `libecho_analysis.so`, which does not exist in `rust/` or `jniLibs/`.

*(The unbuilt `usbaudio/src/main/cpp/` and `app/src/main/cpp/vibrafp/` trees, including `fftw-3.3.10.tar.gz`, were removed during repository cleanup because Rust builds `libusbaudio_driver.so` and pure-Kotlin `ShazamSignatureGenerator` handles Thursday Find.)*

---

## 4. Data & Persistence

- **Room (`:core`):** Schema version **48** at `core/schemas/echo.music.iad1tya.db.InternalDatabase/` (stale legacy schema folders removed).
- **DataStore Preferences:** `settings` (`core/.../DataStore.kt`), storing preferences, themes, and integration credentials (excluded from Android Auto Backup via `backup_rules.xml` / `data_extraction_rules.xml`).
- **SharedPreferences:** Feature-specific prefs including `lan_sync_prefs`, `automotive_artwork`, `innertubex_player_config`, `echomusic_settings`, `echo_eq_prefs`, and updater/widget prefs.

---

## 5. Key Architectural Decisions (ADRs)

1. **Dual `foss`/`gms` flavors with `foss` as default:** Keeps the default developer and CI fork-PR build working without Firebase credentials or proprietary Cast SDKs, while preserving full `gms` capabilities for opt-in builds.
2. **Prebuilt Rust `.so` libraries checked into `jniLibs/`:** Avoids requiring every Android contributor or CI job to install a Rust cross-compilation toolchain, at the cost of repo size (~9.2 MB) and reduced reproducibility (tracked on [ROADMAP.md](../ROADMAP.md)).
3. **Pure-Kotlin Shazam signature generation:** Avoids shipping/compiling FFTW and native `vibrafp` C++ for Thursday Find.
4. **Peer-to-peer LAN Sync (Thursday Connect):** Uses mDNS + local HTTP + 6-digit pairing to connect Android and Windows Desktop without operating a centralized cloud relay. (Transport security hardening — TLS + mandatory `pair_token` validation — is tracked as a priority coordinated update.)
5. **Preserve legacy package names during stabilization:** 474 Kotlin files under `app/src/main/kotlin/com/music/echo/` declare `package echo.music.iad1tya.*`. Renaming packages is intentionally deferred from branding/documentation work to avoid Room migration breakage and unreadable diffs.
