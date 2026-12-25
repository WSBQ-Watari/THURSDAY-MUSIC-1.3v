# Security Policy

## Supported Versions

Security fixes are maintained on the current release line only:

| Version | Supported |
| --- | --- |
| 1.3.x | Yes |
| < 1.3 | No |

---

## Reporting a Vulnerability

Please do **not** open a public GitHub issue for security vulnerabilities.

Instead, report issues privately via:

1. **GitHub Private Vulnerability Reporting** (Security → Advisories → *Report a vulnerability*, once enabled on the repository), or
2. **Direct contact:** [parvv.vercel.app](https://parvv.vercel.app)

Please include:

- A clear description of the vulnerability and affected file/component
- Steps to reproduce (or a proof of concept)
- Potential impact and affected flavor (`foss`, `gms`, or both)
- Any suggested fix or mitigation

Avoid including live user tokens, personal cookies, or third-party account credentials in your report.

---

## Known Security & Hardening Items

Thursday Music documents known architectural and security limitations transparently while remediation is underway. See [docs/SECURITY_AND_COMPLIANCE.md](docs/SECURITY_AND_COMPLIANCE.md) for the full technical breakdown, including:

- Hardcoded Last.fm credentials in `app/build.gradle.kts` (rotation and externalization pending)
- LAN Sync (`LanSyncManager.kt`) plaintext HTTP and `/v1/sync` authentication hardening (requires coordinated Android + Desktop update)
- Global cleartext traffic enabled in `network_security_config.xml`
- Android Auto Backup exclusion gaps for DataStore and SharedPreferences
- Self-updater HTTPS enforcement added; cryptographic APK checksum/signature verification planned
- Discord raw user-token WebView flow and third-party music service ToS considerations

---

## Sensitive Files (Never Commit)

- `*.jks`, `*.keystore`, `*.p12`, `*.key`, `*.pem` — signing keys and certificates
- `app/google-services.json` — Firebase project configuration
- `local.properties` — local SDK path and optional OAuth/API keys
- `secrets.properties` — local secret overrides
- Personal API keys in `gradle.properties` (store personal keys in `~/.gradle/gradle.properties` instead)

*(Note: `app/src/main/assets/po_token.html` is a static client-side BotGuard helper harness tracked in git; it does not contain static user credentials.)*

---

## Privacy Summary

Thursday Music stores library, playlist, and preference data primarily on-device, but several features communicate with external services:

- **Default `foss` builds** exclude Firebase Analytics, Firebase Crashlytics, Firebase Auth, Firebase Realtime Database, Google Cast, and Play Services Location.
- **`gms` builds** (when configured with Firebase) collect app analytics, crash diagnostics, and optional cloud auth/sync data.
- **Third-party integrations** (YouTube Music, Spotify, Discord, lyrics providers, Shazam recognition, Last.fm/ListenBrainz, IP/weather services, Listen Together relays, and user-configured AI providers) receive metadata required for those features.

See [PRIVACY_POLICY.md](PRIVACY_POLICY.md) for complete, accurate disclosures.

---

## Developer Guidelines

- Never commit secrets, signing passwords, or OAuth tokens.
- Prefer `System.getenv(...)` or local, gitignored properties for credentials.
- Use HTTPS for external network calls and avoid logging tokens, cookies, or session IDs.
- Verify dependency integrity and review Pull Requests carefully before merging.

---

## User Guidelines

- Only install APKs from [thursdaymusic.vercel.app](https://thursdaymusic.vercel.app), verified GitHub Releases, or builds you compile yourself.
- Review runtime permissions (microphone for Thursday Find, location for optional weather context, storage/media for local playback).
- Keep the app updated to receive security patches.
