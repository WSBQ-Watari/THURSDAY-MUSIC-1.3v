# Frequently Asked Questions (FAQ)

### Where is the Windows Desktop source code?
This repository contains only the **Android** application and its Android-targeted Rust native crates. The companion Windows desktop client is distributed separately at [desktop-thursdaymusic.vercel.app](https://desktop-thursdaymusic.vercel.app).

### What is the difference between `foss` and `gms` builds?
- **`foss` (default):** Excludes Google Play Services, Google Cast, Firebase Analytics/Crashlytics/Auth/Realtime Database, Play Services Location, and `REQUEST_INSTALL_PACKAGES`. Builds out of the box without `google-services.json`.
- **`gms`:** Adds Google Cast, Location Services for weather context, and optional Firebase integration when `app/google-services.json` is provided.

*(Note: `play-services-cronet` currently leaks into `foss` as an `implementation` dependency; decoupling it is tracked in [ROADMAP.md](../ROADMAP.md).)*

### How is Thursday Music related to Echo Music?
Thursday Music is built on the GPL-3.0 open-source lineage of **Echo Music** (`EchoMusicApp/Echo-Music`), along with modules and inspiration from Vivi Music, Metrolist, ArchiveTune, Kyant0/backdrop, and others. All upstream copyright notices and attribution are preserved in [AUTHORS.md](../AUTHORS.md) and [THIRD_PARTY_NOTICES.md](../THIRD_PARTY_NOTICES.md).

### Why do some internal files, packages, and screenshots still say "Echo Music"?
Legacy namespaces (`echo.music.iad1tya`, `com.music.echo`), Gradle project name (`echomusic`), Room schema paths, and `Screenshots/Home.png` remain from the upstream import. They are intentionally being unified incrementally without breaking Room migrations or git history (tracked in [ROADMAP.md](../ROADMAP.md)).

### Is this project official or affiliated with YouTube Music, Spotify, Discord, or Shazam?
No. Thursday Music is an independent open-source project and is not affiliated with, endorsed by, or sponsored by Google/YouTube, Spotify, Discord, Apple, Tidal, JioSaavn, or Shazam. Review [docs/SECURITY_AND_COMPLIANCE.md](SECURITY_AND_COMPLIANCE.md) for Terms of Service considerations.

### Does Thursday Music collect personal data?
Thursday Music does not operate a centralized user-tracking backend or sell personal data. However, optional `gms` Firebase integration and enabled third-party features (YouTube Music, Spotify, Discord, lyrics APIs, Shazam, IP/weather services, AI providers, Listen Together relays) do transmit data directly to those providers. See [PRIVACY_POLICY.md](../PRIVACY_POLICY.md) for exact details.

### Are all features listed in `strings.xml` finished?
No. The [README](../README.md) separates **Implemented**, **Experimental / Beta**, and **Planned / Stubbed** features based on verified code wiring. For example, Thursday Brain ("neural map") and Flow Neuroengine are not yet wired in Kotlin.

### Can I change the license?
No, not unilaterally. The repository inherits **GPL-3.0** obligations from Echo Music, Vivi Music, and Metrolist. Changing the license would require explicit permission from all copyright holders of GPL-3.0 code in the repository.

### How can I contribute?
Start with [CONTRIBUTING.md](../CONTRIBUTING.md), pick an open item from [ROADMAP.md](../ROADMAP.md) or GitHub Issues, and submit a focused pull request.
