# Roadmap

This roadmap tracks verified priorities derived from the current **Thursday Music `1.3`** codebase audit. Items are organized honestly by status — no speculative dates or unverified metrics are promised.

---

## Shipped (Present in `1.3`)

- Dual `foss` (default) and `gms` Android build flavors (`compileSdk 37`, `minSdk 26`, JVM 21)
- Multi-provider streaming and offline downloads (Media3, InnerTube, `innertubex-android`, QuickJS solver)
- 9 synchronized lyrics providers with optional AI translation
- Native Rust DSP (`echo_dsp`), metadata cleaner (`echo_metadata`), and USB DAC output (`usbaudio_driver`)
- Thursday Find (ambient audio recognition via pure-Kotlin Shazam signature generation + `:shazamkit`)
- Local Taste Engine (Room v48) and Music Flow vertical discovery
- Thursday Connect (LAN Sync) with the companion desktop client
- Thursday Wrapped story recap and share cards
- Navidrome / Jellyfin cloud sources, Spotify import, Last.fm / ListenBrainz scrobbling, Discord RPC, 11 widgets

---

## Near-Term Priorities (Security, Reliability & Cleanup)

### Security & Privacy
- [ ] **Rotate & externalize Last.fm secret** currently hardcoded in `app/build.gradle.kts` (inject via CI secrets / `local.properties`).
- [ ] **Harden Thursday Connect (LAN Sync)** with mandatory `pair_token` constant-time verification on `/v1/sync`, TLS/encrypted transport, and removal of plaintext Spotify session token sync — coordinated with the Windows desktop client.
- [ ] **Restrict `network_security_config.xml`** to disable global cleartext HTTP once LAN Sync / local Listen Together use TLS or explicit scoped exceptions.
- [ ] **Add APK SHA-256 checksum and signing-certificate verification** to `CustomDownloadManager` / updater metadata.
- [ ] **Harden WebViews** (`CipherWebView`, `EjsNTransformSolver`, `LoginScreen`, `DiscordTokenWebView`) and evaluate deprecating raw Discord user-token extraction in favor of OAuth PKCE only.
- [ ] **Restrict `provider_paths.xml`** and review exported widget receiver permissions.
- [ ] **Remove silent debug-keystore fallback** in `app/build.gradle.kts` release `signingConfig` (fail fast when release signing is incomplete).
- [ ] **Align `google-services.json` debug package name** (`com.parvv.thursdaymusic.debug`) and configure release signing secrets in GitHub Actions.

### Dependencies & Technical Debt
- [ ] **Replace retired `com.arthenica:ffmpeg-kit-audio:6.0-2`** (archived upstream; CVE & build availability risk).
- [ ] **Resolve `play-services-cronet` leak in `foss` flavor** (currently `implementation` in `app/build.gradle.kts` while `useCronet = false`).
- [ ] **Consolidate dependency versions** into `gradle/libs.versions.toml` and scope `maven.aliyun.com` (or remove if unnecessary).
- [x] **Choose one dependency update bot** (kept Dependabot; removed conflicting `renovate.json`).
- [x] **Remove dead/duplicate native & stray artifacts:** removed `app/src/main/cpp/vibrafp/` (incl. `fftw-3.3.10.tar.gz`), `usbaudio/src/main/cpp/`, `app/reply_next.json`, `app/yt_video_next.json`, `app/server.json`, `scripts/fetch_bmc_funding.py`, and legacy Room schema folders (`core/schemas/com.music.echo...`, `iad1tya.echo.music...`).
- [ ] **Deduplicate Android launcher icon XML aliases** carefully (note: `ic_launcher_monochrome` and `ic_launcher_static` are still referenced by `AndroidManifest.xml` / adaptive icon XMLs).
- [ ] **Make `rust/build_android.sh` cross-platform** (Windows/Linux/macOS host toolchains instead of hardcoded `darwin-x86_64`).
- [ ] **Enable stricter Lint checks** gradually (`abortOnError` / `checkDependencies`).

---

## Medium-Term (Brand, UX & Testing)

- [ ] **Recapture fresh on-device screenshots** across all screens (`Screenshots/Home.png` header has been updated to Thursday Music branding as an interim fix).
- [ ] **Unify remaining internal Echo Music naming** carefully (`settings.gradle.kts`, Fastlane, prefs keys with migration, string resource IDs) while preserving upstream attribution.
- [ ] **Resolve incomplete / stubbed modules:** decide whether to finish or remove Thursday Brain (`R.string.echo_brain_*`), Flow Neuroengine build config fields, Puter AI stub, `:echomusiccanvas`, `StandbyCrossfadeScheduler`, `ChunkingDataSource`, QuickJS Spine modules, and `smart/` analysis modules (`NativeAnalysisLibrary`).
- [ ] **Expand unit test coverage** to remaining untested modules (`:applecanvas`, `:artistvideo`, `:betterlyrics`, `:echomusiccanvas`, `:kugou`, `:paxsenixlyrics`, `:shazamkit`, `:simpmusic`, `:youlyplus`) and add Compose UI / instrumentation tests.
- [ ] **Stabilize alpha UI dependencies** when Material 3 `1.5.x` and Adaptive `1.4.x` reach stable releases.
- [ ] **Publish verified, checksummed Android GitHub Releases** for `foss` and signed `gms` builds.

---

## Long-Term / Exploratory

- Evaluate moving package namespaces from legacy `echo.music.iad1tya` / `com.music.echo` in a coordinated refactor (preserving git blame and Room migration continuity).
- Evaluate reproducible F-Droid-friendly builds for the `foss` flavor (including building Rust crates from source in CI).
- Document cross-repo protocol versioning between Thursday Music Android and the separate Thursday Music Desktop client.
