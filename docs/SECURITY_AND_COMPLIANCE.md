# Security, Privacy & Service Compliance

This document provides a candid engineering assessment of **Thursday Music `1.3`**'s third-party service integrations, Terms of Service (ToS) exposure, and prioritized security remediation backlog.

---

## 1. Security Remediation Status

### Completed in Repository Hardening
- **Backup exclusions fixed** (`backup_rules.xml`, `data_extraction_rules.xml`): Fixed filename mismatch (`automotive_artwork_secret.xml` → `automotive_artwork.xml`) and excluded `lan_sync_prefs.xml`, `innertubex_player_config.xml`, and DataStore `datastore/` from cloud backup and device transfer.
- **Self-updater HTTPS check** (`CustomDownloadManager`): Rejects non-HTTPS APK URLs before opening a network connection.
- **CI signing isolation** (`.github/workflows/android-build.yml`): Fixed broken step-level `env.KEYSTORE_BASE64` condition and restricted release signing to `push` on `main` only (never `pull_request`).
- **Automated repository hygiene** (`.github/workflows/security-and-docs-check.yml`): Checks tracked files for forbidden secrets/keystores, validates YAML syntax, and verifies internal Markdown links.
- **Local secrets hygiene:** `*.jks`, `*.keystore`, `*.p12`, `*.key`, `*.pem`, `secrets.properties`, and `app/google-services.json` are gitignored; committed `gradle.properties` leaves `FLOW_NEURO_API_KEY=` empty.

### Open High-Priority Items (Require Code / Secret / Coordinated Changes)

| Priority | Component | Issue | Recommended Fix |
| --- | --- | --- | --- |
| **Critical** | `app/build.gradle.kts:49-50` | Hardcoded `lastFmKey` and `lastFmSecret` committed in source. | Rotate the Last.fm secret, remove literals from source, and inject via `System.getenv(...)` / `local.properties` / GitHub Secrets. |
| **Critical** | `LanSyncManager.kt:74,381,939-985,1494,1577-1579` | Plaintext HTTP server; `/v1/sync` checks only `senderId` (not `pair_token`) and exports Spotify tokens; `/v1/pair/start` and `/v1/pair/unpair` lack authentication; Firebase ID token sent via `?auth=` query parameter. | Coordinated Android + Desktop update: require constant-time `pair_token` / HMAC authentication on all sync/unpair endpoints, migrate to TLS, stop transferring Spotify session cookies over plaintext HTTP, and move auth tokens to headers. |
| **Critical** | `network_security_config.xml:5` | Global `cleartextTrafficPermitted="true"`. | Switch base config to `cleartextTrafficPermitted="false"` once LAN Sync and local Listen Together use TLS or explicit scoped local config. |
| **Critical** | `DiscordTokenWebView.kt:13-77` | Extracts raw Discord user token via iframe `localStorage` bypass and exposes `@JavascriptInterface` without origin restriction. | Deprecate raw user-token extraction in favor of OAuth PKCE (`DiscordOAuthRepository`), and restrict WebView JS bridges strictly by origin. |
| **High** | `CustomDownloadManager` | No SHA-256 checksum or APK signing-certificate verification after download. | Publish SHA-256 manifests with releases and verify checksum + signing cert before launching the package installer. |
| **High** | `CipherWebView.kt`, `EjsNTransformSolver.kt`, `LoginScreen.kt`, `SpotifyLoginWebView.kt` | Broad `@JavascriptInterface` exposure, `allowFileAccessFromFileURLs`, and execution of remotely fetched JS. | Tighten WebView settings (`allowFileAccess = false` where possible), validate caller origins, and isolate solver execution. |
| **High** | `app/build.gradle.kts:159-165` | Release `signingConfig` silently falls back to debug keystore when release keystore is missing. | Fail the release build explicitly if signing keystore or env vars are absent. |
| **High** | `com.arthenica:ffmpeg-kit-audio:6.0-2` | Retired/archived upstream; risk of unpatched codec CVEs and unavailable artifacts. | Plan migration to an actively maintained fork or Media3/native alternative. |
| **Medium** | `SpotifyAuth.kt:38-39`, `PlayerConfigStore.kt:53-57` | Runtime fetches from unverified external GitHub Gist / raw URLs (one Base64-obfuscated). | Remove obfuscation, pin/verify signatures, or bundle static configs updated via releases. |
| **Medium** | `AndroidManifest.xml` (11 widget receivers), `provider_paths.xml` | Exported widget receivers without permissions; overly broad `FileProvider` `.` roots. | Restrict `FileProvider` paths to dedicated subdirectories and evaluate receiver protections. |
| **Medium** | `ExtensionManager.kt:91-97` | Hardcodes Vercel anycast IPs for `*.vercel.app` hosts, bypassing system DNS. | Rely on standard system DNS unless user explicitly opts in. |
| **Low** | `App.kt:417-420`, `PoTokenWebView.kt:260` | Debug-only `Timber.d` logs partial cookie/token prefixes. | Remove token/cookie logging entirely, even in debug builds. |

---

## 2. Music Service Integrations — ToS, Legal & Privacy Review

| Service / Integration | Usage in Code | Considerations |
| --- | --- | --- |
| **YouTube Music / InnerTube / BotGuard / EJS** | `:innertube`, `PoTokenWebView`, `CipherWebView`, `EjsNTransformSolver`, `InnerTubeXResolver` | **High ToS risk:** Unofficial API usage, client spoofing, signature solving, BotGuard PoToken minting, ad-free streaming, and offline downloads may violate YouTube's Terms of Service. |
| **Spotify** | `spotify/*`, `spotifyimport/*`, `SpotifyAuth.kt`, `SpotifyLoginWebView.kt` | **High ToS & stability risk:** Uses web session cookies (`sp_dc`/`sp_key`) and reverse-engineered TOTP rather than official Spotify Web API OAuth. |
| **Discord RPC** | `DiscordOAuthRepository.kt` (PKCE), `DiscordTokenWebView.kt` | OAuth PKCE is preferred. Raw user-token scraping/gateway self-botting violates Discord's Terms of Service and carries account-ban risk. |
| **JioSaavn & Monochrome** | `ExtraAudioSources.kt` | **High legal/ToS risk:** Undocumented API endpoints, static media-URL decryption key (`DES/ECB/PKCS5Padding`), and third-party FLAC source. Maintain caution before enabling or distributing builds with these active. |
| **Apple Music / Tidal / ArchiveTune artwork** | `:applecanvas`, `:canvas`, `:artistvideo` | **Medium ToS risk:** Unofficial/storefront metadata and motion-art endpoints without partner licensing. |
| **Shazam (Thursday Find)** | `:shazamkit`, `ShazamSignatureGenerator` | **Medium ToS & privacy:** Unofficial endpoint; transmits microphone-derived audio fingerprints (disclosed in [PRIVACY_POLICY.md](../PRIVACY_POLICY.md)). |
| **Lyrics Providers** | `:lrclib`, `:kugou`, `:betterlyrics`, `:youlyplus`, `:paxsenixlyrics`, `:simpmusic`, `:unison` | Sends active track title, artist, album, duration, or video ID to third-party/community servers (disclosed in [PRIVACY_POLICY.md](../PRIVACY_POLICY.md)). |
| **Last.fm & ListenBrainz** | `LastFMSettingsScreen.kt`, `ListenBrainzManager.kt` | Public APIs; rotate hardcoded Last.fm secret and note protocol-mandated MD5 signing. |
| **IP Geolocation & Weather** | `IpLocationRepository.kt`, `WeatherRepository.kt` | Transmits IP or GPS coordinates to `ipwho.is`, `ipapi.co`, and `api.open-meteo.com` when enabled. |
| **Listen Together Relays** | `ListenTogetherServers.kt` | Connects to third-party upstream WebSocket relay servers (`metroserverx.meowery.eu`, `devilmi-vivi-music-listen-together.hf.space`). |
| **Firebase (`gms` only)** | `ThursdayCloudAuth.kt`, `app/google-services.json` | Proprietary Google terms; excluded from default `foss` flavor. Ensure `google-services.json` matches `com.parvv.thursdaymusic.debug` for debug builds. |
| **Celebrity-named Icon Aliases** | `AndroidManifest.xml` (`BillieEilish`, `Sabrina`, `Sabrina2`, `Millie`, `Sadie`) | Review publicity/trademark rights before public distribution. |

> *This document is an engineering risk review, not legal advice.*
