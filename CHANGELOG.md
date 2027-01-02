# Changelog

All notable changes to **Thursday Music** are documented in this file.

The format follows [Keep a Changelog](https://keepachangelog.com/en/1.1.0/). Only verifiable changes from the current codebase (`1.3`, `versionCode 173`) and repository history are listed; prior upstream Echo Music history is not reproduced here.

---

## [Unreleased]

---

## [1.3.4] (`versionCode 178`)

Built on top of `v1.3.3` (`versionCode 177`, `50ac4d1` — LastWave audio/lyrics/automix upgrades, Shazam fix, updater, haptics, and liquid glass UI).

### Audio & DJ Mix
- Added `DjTransitionAudioProcessor` (3-band DJ isolator EQ, zipper-free resonant HPF/LPF sweep, BPM-synced stereo ping-pong feedback echo with damping, soft clipping, and live lock-free audio energy tap via `AudioEnergyMonitor`).
- Added `CamelotWheel` harmonic key matching (`1A..12B`) with compatibility scoring and ±2-semitone shift calculation plus smooth post-handoff tempo/pitch glide back to natural playback parameters.
- Wired real RBJ `LPQ` / `HPQ` filters in `BiquadFilter`, all 8 `CrossmixStyle` modes (including `TAPE_STOP`), `CrossmixLength` beat durations, `CrossmixStunts`, `STATE_BUFFERING` wait handling, DSP leak cleanup (`releasePlayerProcessors`), and corrected skip recording (`recordSkip`).
- Decoupled plain Crossfade from Automix toggle in `PlayerSettings.kt` and surfaced style, Camelot keys, and harmonic score in the Automix debug overlay.

### Visuals, Liquid Glass & Theme
- Added unified `CanvasArtworkResolver` (Apple Music -> Spotify -> Tidal with shared `OkHttpClient`, RAM/disk TTL caches, negative caching, and `ArtworkMotionPolicy`), shared `ArtworkPaletteCache` (128-entry LRU), and lifecycle/bitrate-aware canvas playback in `CanvasArtworkPlayer` and `ArtistVideo`.
- Added `LivingArtworkEffect.kt` featuring an AGSL fluid mesh shader (`LIVING_MESH_AGSL`) with subtle hue rotation, dual sweeping volumetric spotlights, beat-reactive bloom, anti-banding grain, API < 33 radial fallback, and `LivingCoverArt` (Ken Burns drift, beat pulse, orbiting colored studio spotlights, chromatic prism sweep, and 12 palette-tinted bokeh micro-particles).
- Upgraded `GlassEffect.kt` with stronger refraction, tighter crystalline surface opacity, top-down depth gradient, inner specular crescent, and directional Fresnel chromatic bevel border.
- Fixed Dynamic Theme so pausing, stopping, clearing playback, or relaunching the app holds the **last played song's dynamic theme color** (persisted via `LastDynamicThemeColorKey`) instead of reverting to the default theme.

### Recommendations & Updates
- Added `RecommendationScorer` (21-day exponential recency decay, Bayesian completion affinity, continuous Last.fm `match`, Camelot/BPM flow bonus, title normalization dedup, `interleaveCandidates`, MMR-style diversity reranking, and `RecommendationReason`), normalized genre blending in `GenresRepository`, bounded parallel YT lookups and cold-start fallback in `RecommendationEngine`, and corrected play-time sorting in `AiRecommendationHelper` / `SongPlayStatsRepositoryTest`.
- Replaced the no-op `checkForUpdate()` / `fetchChangelogForVersion()` stubs in `echomusicupdater.kt` with HTTPS-only live update checking (`https://thursdaymusic.vercel.app/version.json` with GitHub Releases API fallback, redirect HTTPS validation, and bounded timeouts), added once-per-version notification tracking (`last_notified_version`), enhanced `UpdateNotificationHelper`, scheduled background checks every 12h via `UpdateCheckWorker`, and added `docs/version.json.example`.
- Added playful time-, day-, and weather-aware music nudge notifications (`MoodNotificationCatalog` in `:core` + `MoodNotificationWorker` scheduled via WorkManager with quiet hours 00:00–07:59, max 2/day, 6h cooldown, no forced location permission, Open-Meteo weather using 2-decimal rounded coarse coordinates when already granted, Hinglish for Indian users, localized copy for `es`/`pt`/`fr`/`de`/`id`/`ja`, English fallback), plus notification toggles in `UpdateSettings.kt` and unit tests (`MoodNotificationCatalogTest`).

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
