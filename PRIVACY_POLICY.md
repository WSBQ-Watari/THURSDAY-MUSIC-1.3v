# Privacy Policy — Thursday Music

**Last updated:** 2026-12-25

This Privacy Policy describes how **Thursday Music** ("the App") handles information when you use the Android application maintained by **Parvv** (`WSBQ-Watari`).

Thursday Music is open-source software built primarily for local playback and direct client-side integrations. It does **not** operate a centralized Thursday Music user-tracking backend or sell personal data.

---

## 1. Data Stored Locally on Your Device

The following data is stored on your device (Room database, DataStore Preferences, and SharedPreferences):

- Local library, playlists, playback queue, listening history, and Thursday Wrapped statistics
- App preferences, theme settings, EQ profiles, and cached media/downloads
- Session credentials and API keys you choose to enter or sign in with (YouTube Music cookies/visitor data, Spotify session cookies/tokens, Discord OAuth or user tokens, Navidrome/Jellyfin server credentials, and user-supplied AI/translation API keys)
- LAN pairing metadata (`lan_sync_prefs`) when using Thursday Connect

You can clear all local data at any time by clearing app storage in Android settings or uninstalling the App.

---

## 2. External Services & Data Transmitted

Depending on which **build flavor** (`foss` vs `gms`) and **features** you enable, the App communicates directly with the following third-party services:

### Build-Flavor Telemetry (`gms` builds with Firebase only)
- **Firebase Analytics & Crashlytics (`gms` only):** Usage events, device/OS metadata, and crash stack traces when Firebase is configured (`app/google-services.json`). Excluded from default `foss` builds.
- **Firebase Authentication & Realtime Database (`gms` only):** Used if optional Thursday cloud auth/sync features are active.

### Streaming & Account Integrations
- **YouTube Music / Google (InnerTube, BotGuard, Piped/RYD/SponsorBlock):** Streams audio/video, fetches metadata, and uses your Google/YouTube Music session if you sign in. SponsorBlock and Return YouTube Dislike receive video IDs when enabled.
- **Spotify (optional):** If connected, accesses your playlists/library using web session cookies or tokens.
- **JioSaavn / Monochrome (optional extra audio sources):** Sends track search queries when extra audio sources are enabled.
- **Navidrome / Jellyfin (optional):** Connects only to the self-hosted server URL you configure.
- **Apple Music / iTunes / Tidal / artwork helpers:** Fetches album/artist artwork, canvas videos, and metadata.

### Recognition, Lyrics & Scrobbling
- **Shazam (Thursday Find):** When you trigger audio recognition, sends a generated audio fingerprint derived from your microphone input to Shazam endpoints. Raw microphone audio is not stored permanently by the App.
- **Lyrics Providers:** Sends the active song title, artist, album, duration, or video ID to enabled providers (`lrclib.net`, `kugou.com`, `lyrics.paxsenix.org`, `lyrics-api.boidu.dev`, `api-lyrics.simpmusic.org`, `vivi-yt-music-server.onrender.com`, `unison.boidu.dev`, and configured `YouLyPlus` instances).
- **Last.fm & ListenBrainz (optional):** Sends scrobble/now-playing metadata and taste queries when configured.
- **Discord Rich Presence (optional):** Connects to Discord's gateway/API to publish listening status when enabled.

### AI, Weather & Real-Time Features
- **AI Translation & Playlist Providers (optional):** Sends lyrics lines or playlist prompts to whichever provider you configure (e.g., OpenRouter, OpenAI, Anthropic, Gemini, Mistral, DeepL, Groq, or a custom endpoint) using your API key.
- **Location & Weather Context (optional):** If enabled, uses Android location permissions or IP geolocation (`ipwho.is`, `ipapi.co`) and weather APIs (`api.open-meteo.com`) to supply mood/weather context.
- **Listen Together (optional):** Connects to third-party WebSocket relay servers when you join or host a shared session.
- **Thursday Connect (LAN Sync):** Communicates peer-to-peer over your local Wi-Fi network (or USB ADB forwarding). Currently, paired sync payloads may include connected account/playlist data over local HTTP — see [docs/SECURITY_AND_COMPLIANCE.md](docs/SECURITY_AND_COMPLIANCE.md) for current caveats.

### Updates & Remote Config
- **GitHub / AutoEq / static config endpoints:** Fetches update metadata, headphone EQ presets, and player solver/config metadata where enabled.

---

## 3. Permissions Used

The App requests only permissions required for enabled features, such as Internet/network state, foreground media/playback services, notifications, optional `RECORD_AUDIO` (Thursday Find), optional location (weather AI context), local media/storage access, and `REQUEST_INSTALL_PACKAGES` (`gms`/self-updater builds only — removed in `foss`).

---

## 4. Data Sharing & Sale

Thursday Music does **not** sell, rent, or trade your personal data to advertisers or data brokers. Third-party services you choose to use process data under their own privacy policies:

- Google / YouTube / Firebase: [policies.google.com/privacy](https://policies.google.com/privacy)
- Spotify: [spotify.com/legal/privacy-policy](https://www.spotify.com/legal/privacy-policy/)
- Discord: [discord.com/privacy](https://discord.com/privacy)
- Last.fm: [last.fm/legal/privacy](https://www.last.fm/legal/privacy)

---

## 5. Children's Privacy

Thursday Music is not directed to children under 13 and does not knowingly collect personal information from children under 13.

---

## 6. Changes & Contact

Updates to this policy will be reflected in this file with a revised "Last updated" date.

- **Website:** [thursdaymusic.vercel.app](https://thursdaymusic.vercel.app)
- **Developer:** [parvv.vercel.app](https://parvv.vercel.app)
- **GitHub:** [github.com/WSBQ-Watari](https://github.com/WSBQ-Watari)
