# Changelog

All notable changes to **Thursday Music** are documented in this file.

The format follows [Keep a Changelog](https://keepachangelog.com/en/1.1.0/). Only verifiable changes from the current codebase (`1.3`, `versionCode 173`) and repository history are listed; prior upstream Echo Music history is not reproduced here.

---

## [Unreleased]

### Documentation & Repository Infrastructure
- Rebuilt `README.md` with Thursday Music branding (`assets/thursday-music-logo.png`), verified feature maturity matrix (implemented / experimental / stubbed), accurate Android-only scope, architecture diagram, and contributor markers for `Update Contributors`.
- Added `CHANGELOG.md`, `ROADMAP.md`, `AUTHORS.md`, `THIRD_PARTY_NOTICES.md`, and expanded `docs/` (`README.md`, `ARCHITECTURE.md`, `DEVELOPMENT.md`, `TROUBLESHOOTING.md`, `FAQ.md`, `SECURITY_AND_COMPLIANCE.md`, `THURSDAY_CONNECT.md`).
- Updated `CONTRIBUTING.md`, `SECURITY.md`, `PRIVACY_POLICY.md`, `SETUP.md`, `CODE_OF_CONDUCT.md`, and Fastlane metadata to align with Thursday Music and resolve factual contradictions.
- Fixed `.github/workflows/android-build.yml` release-signing `env` scoping bug, separated PR debug builds from main-branch signing, added `security-and-docs-check.yml` and draft `release.yml`, updated issue/PR templates, `FUNDING.yml`, `labeler.yml`, `stale-issues.yml`, `.editorconfig`, `.gitignore`, and `.githooks/pre-commit`.

### Security & Quality
- Updated `backup_rules.xml` and `data_extraction_rules.xml` to exclude `automotive_artwork.xml`, `lan_sync_prefs.xml`, `innertubex_player_config.xml`, and `datastore/` preferences.
- Enforced HTTPS-only APK download URLs in `CustomDownloadManager`.
- Fixed `Timber.tag(TAG).d(TAG, ...)` formatting bug in `InnerTubeXResolver.kt`, `\n\Thursday` typo in `strings.xml`, `ProxyPasswordKey` default value in `ContentSettings.kt`, and stale processor-count assertion in `DspControllerTest.kt`.
- Added unit tests for `:unison` model deserialization and validation (`UnisonModelsTest.kt`).
- Removed verified unused/conflicting artifacts: `renovate.json`, `app/reply_next.json`, `app/yt_video_next.json`, `app/server.json`, `scripts/fetch_bmc_funding.py`, unbuilt `app/src/main/cpp/vibrafp/` (incl. `fftw-3.3.10.tar.gz`), redundant `usbaudio/src/main/cpp/`, and legacy Room schema folders (`com.music.echo.db.InternalDatabase`, `iad1tya.echo.music.db.InternalDatabase`).

---

## [1.3] (`versionCode 173`) — Initial Repository Import

Initial open-source repository import (`1ce0765`) under `WSBQ-Watari/THURSDAY-MUSIC-1.3v`, derived from the upstream Echo Music (`EchoMusicApp/Echo-Music`) codebase.

### Included Features (Verified in Codebase)
- 22-module Android/Kotlin architecture (`:app` application ID `com.parvv.thursdaymusic`, `compileSdk 37`, `targetSdk 36`, `minSdk 26`, JVM 21).
- Dual `foss` (default, no GMS/Firebase) and `gms` (Cast, Firebase, Play Services Location) build flavors.
- Streaming, background playback, offline downloads, and Android Auto integration.
- 9 synchronized lyrics providers in `:lyrics` with optional AI translation providers.
- Native Rust DSP (`echo_dsp`), metadata cleaner (`echo_metadata`), and USB DAC audio driver (`usbaudio_driver`) prebuilt across 4 ABIs.
- Thursday Find (pure-Kotlin Shazam signature generation + `:shazamkit`), Thursday Connect (LAN Sync), Thursday Wrapped, Local Taste Engine, Music Flow, Navidrome/Jellyfin cloud sources, Spotify import/integration, Last.fm/ListenBrainz scrobbling, Discord RPC, SponsorBlock, Listen Together, and 11 widgets.

### Upstream Lineage Notes
See `upcomingupdate.json` for upstream Echo Music-lineage feature and bug-fix entries present at import time (including Local Taste Engine slices, Music Flow updates, Android Auto fixes, Library tabs, Crossfade options, Wrapped redesign, and Spotify/LAN sync fixes).
