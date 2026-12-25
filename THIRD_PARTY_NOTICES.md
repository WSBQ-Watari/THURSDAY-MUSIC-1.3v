# Third-Party Notices

This document records upstream projects, vendored source files, native crates, and major dependencies used by **Thursday Music** (`1.3`, `versionCode 173`).

> **Verification note:** Entries marked *Verified* were confirmed directly from headers or manifests in this repository. Entries marked *Verify* indicate a likely license based on the upstream project that has not yet been confirmed directly from an embedded license file in this tree. No license terms have been altered or fabricated.

---

## 1. Upstream Codebases & Adapted Source

| Project / Author | Location in Repo | License | Status |
| --- | --- | --- | --- |
| **Echo Music** (`EchoMusicApp/Echo-Music`, `iad1tya`) | Primary codebase across modules | GPL-3.0 | Verified (file headers & root `LICENSE`) |
| **Vivi Music** (`vivizzz007/vivi-music`) | UI components, floating nav/mini-player, history/summary screens, Spotify auth/import | GPL-3.0 | Verified (file headers) |
| **Metrolist** (`MetrolistGroup`) | `widget/*`, `LastFMSettingsScreen.kt`, `Fix403.kt`, `YTPlayerUtils.kt`, `PlayerConfigStore.kt` | GPL-3.0 | Verified (file headers) |
| **Chartreux Westia** (`github.com/koiverse`) | `spotify/*`, `spotifyimport/*` | GPL-3.0 (project license) | Verified (`EchoMusic (2026) © Chartreux Westia` headers) |
| **Kyant0/backdrop** v2.0.0 | `app/src/main/kotlin/com/music/echo/ui/component/backdrop/` (29 files) | Apache-2.0 | Verified (source header; full Apache-2.0 text should be added) |
| **FloatingTabBar** | `app/src/main/kotlin/com/music/echo/ui/component/floatingtabbar/FloatingTabBar.kt` | Apache-2.0 | Verified header; copyright holder to **Verify** |
| **ArchiveTune** | Inspiration cited in `innertube/.../NetworkConfig.kt`; artwork endpoint | Unknown / **Verify** | **Verify** upstream license & code overlap |
| **BitChord / zemer-cipher** | Referenced in `InnerTubeXResolver.kt` | Unknown / **Verify** | **Verify** upstream license & provenance |
| **Mochy Music** | Adapted JioSaavn & Monochrome logic in `ExtraAudioSources.kt` | Unknown / **Verify** | **Verify** upstream copyright & license |
| **YouLyPlus** (`ibratabian17/YouLyPlus`) | `youlyplus/src/main/kotlin/com/music/youlyplus/YouLyPlus.kt` | Unknown / **Verify** | **Verify** upstream license |
| **KizzyRPC** | Referenced in `strings.xml` for Discord RPC | Unknown / **Verify** | **Verify** which files derive from KizzyRPC |

---

## 2. Vendored Assets & Native Third-Party Sources

| Path | Upstream Component | License | Status |
| --- | --- | --- | --- |
| `app/src/main/assets/solver/yt.solver.core.js` | `yt-dlp/ejs` | Unlicense | Verified (SPDX header in file) |
| `app/src/main/assets/solver/astring.js` | `davidbonnet/astring` (minified) | MIT (likely) | **Verify** exact version & license header |
| `app/src/main/assets/solver/meriyah.js` | `meriyah/meriyah` (minified) | ISC (likely) | **Verify** exact version & license header |
| `app/src/main/assets/po_token.html` | BgUtils v3.2.0 pattern | MIT (likely) | **Verify** upstream license |

*(Unbuilt `app/src/main/cpp/vibrafp/` and its `fftw-3.3.10.tar.gz` archive were removed from the repository; audio recognition uses pure-Kotlin `ShazamSignatureGenerator`.)*

---

## 3. Rust Workspace Crates (`rust/Cargo.lock`)

Workspace crates (`echo_dsp`, `echo_usbaudio` / `libusbaudio_driver.so`, `echo_metadata`) depend directly on:

- `jni` (`0.21.1`) — MIT / Apache-2.0 (typical Rust dual license; **Verify** via `cargo-license`)
- `libc` (`0.2.191`) — MIT / Apache-2.0 (**Verify**)
- `regex` (`1.13.2`) — MIT / Apache-2.0 (**Verify**)

Transitive crates in `rust/Cargo.lock` include `aho-corasick`, `bytes`, `cesu8`, `cfg-if`, `combine`, `jni-sys*`, `log`, `memchr`, `proc-macro2`, `quote`, `regex-*`, `same-file`, `syn`, `thiserror*`, `unicode-ident`, `walkdir`, `winapi-util`, and `windows-*`. Run `cargo license` (when Cargo is installed) to generate exact SPDX texts before publishing binary releases.

---

## 4. Major Gradle Dependencies

| Category | Libraries | Typical License | Notes |
| --- | --- | --- | --- |
| **AndroidX / Jetpack** | Compose, Material 3, Media3, Room, DataStore, WorkManager, Lifecycle, Core, AppCompat, WebKit, Palette | Apache-2.0 | Standard Google AndroidX libraries |
| **Kotlin & JetBrains** | Kotlin stdlib, Coroutines, Serialization, KSP | Apache-2.0 | Standard |
| **Networking & Parsing** | Ktor, OkHttp, Retrofit, Gson, Protobuf Lite, Brotli, `nanojson` | Apache-2.0 / BSD | **Verify** `TeamNewPipe:nanojson` commit pin license |
| **DI & Utilities** | Hilt / Dagger, Guava, Apache Commons Lang3, Timber | Apache-2.0 | Standard |
| **UI & Media** | Coil, Lottie, Haze, MaterialKolor, Shimmer, Reorderable, uCrop, Konfetti, SmoothCorner, TinyPinyin, Kuromoji | Apache-2.0 / MIT / BSD | **Verify** exact per-version notices (`ucrop`, `tinypinyin`, `kuromoji-ipadic`, `smoothCorner`, `quickjs-kt-android`, `lyrics-core`) |
| **Extractors** | `NewPipeExtractor` (`v0.26.1`), `PipePipeExtractor` (`f8982ca9e7`), `innertubex-android` (`v0.7.0`) | GPL-3.0 (likely) | **Verify** exact license of pinned commits/releases |
| **FFmpeg Kit** | `com.arthenica:ffmpeg-kit-audio:6.0-2` | LGPL-3.0 / GPL-3.0 (depends on codecs) | **Retired upstream** — verify bundled codecs & plan replacement |
| **Google Play Services / Firebase** | Firebase BOM (`35.2.0`), Cast Framework (`22.3.1`), Play Services Location (`21.4.0`), Play Services Cronet (`18.0.1`) | Proprietary Google Terms | **`gms` flavor only** (except `play-services-cronet`, currently leaking into `foss` — tracked in [ROADMAP.md](ROADMAP.md)) |

---

## 5. GPL-3.0 & Trademark Considerations

- **Project license:** GNU General Public License v3.0 ([LICENSE](LICENSE)). Any distribution of APKs built from this repository must comply with GPL-3.0 source availability and attribution obligations (and `gms` builds include proprietary Google Play Services libraries — review GPL compatibility before publishing prebuilt `gms` APKs publicly).
- **Alternate launcher icon aliases:** `app/src/main/AndroidManifest.xml` contains celebrity-named `activity-alias` entries (`BillieEilish`, `Sabrina`, `Sabrina2`, `Millie`, `Sadie`). Review trademark and publicity rights before public distribution.
