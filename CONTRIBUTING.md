# Contributing to Thursday Music

Thank you for your interest in contributing to **Thursday Music**. Contributions — bug reports, documentation updates, tests, security fixes, and feature PRs — are welcome.

By participating in this project, you agree to abide by the [Code of Conduct](CODE_OF_CONDUCT.md).

---

## Development Setup

### Prerequisites

- **JDK 21**
- **Android Studio** (latest stable recommended) or command-line SDK tools
- **Android SDK** (`compileSdk 37`, `targetSdk 36`, `minSdk 26`)
- **Android NDK `28.2.13676358`**
- **Git**

### Fork and Clone

```bash
git clone https://github.com/<your-username>/THURSDAY-MUSIC-1.3v.git
cd THURSDAY-MUSIC-1.3v
git remote add upstream https://github.com/WSBQ-Watari/THURSDAY-MUSIC-1.3v.git
cp local.properties.template local.properties
# Edit local.properties and set sdk.dir=/path/to/your/android/sdk
```

### Build Flavors

The project has two variant flavors and five ABI flavors (`universal`, `arm64`, `armeabi`, `x86`, `x86_64`):

- **`foss` (default):** No Google Play Services, no Cast, no Firebase, no `REQUEST_INSTALL_PACKAGES`. Builds out of the box without `google-services.json`.
- **`gms`:** Includes Google Cast, Firebase (Analytics, Crashlytics, Auth, Realtime Database), and Play Services Location. Optional `app/google-services.json` is gitignored and enables Firebase plugins when present.

```bash
# Default FOSS debug APK
./gradlew assembleUniversalFossDebug

# GMS debug APK
./gradlew assembleUniversalGmsDebug
```

See [SETUP.md](SETUP.md) and [docs/DEVELOPMENT.md](docs/DEVELOPMENT.md) for platform-specific details (including Windows PowerShell and Rust native crates).

---

## Repository Conventions

- **Formatting:** Spotless runs `ktfmt().googleStyle()` across `.kt` and `.kts` files (configured in `build.gradle.kts`). Run `./gradlew spotlessApply` before committing or `./gradlew spotlessCheck` to verify.
- **Database schemas:** Room schemas live in `core/schemas/` (currently version **48** under `echo.music.iad1tya.db.InternalDatabase`). Always add a tested migration when changing entities.
- **Packages & naming:** Legacy packages (`echo.music.iad1tya.*`, `com.music.echo.*`) still exist from upstream Echo Music. Do **not** perform broad package renames inside unrelated feature/bugfix PRs.
- **Upstream attribution:** Preserve existing copyright headers and GPL-3.0 / Apache-2.0 notices when editing or porting code. Update [THIRD_PARTY_NOTICES.md](THIRD_PARTY_NOTICES.md) and [AUTHORS.md](AUTHORS.md) when adding vendored code or new major libraries.
- **Secrets:** Never commit `*.jks`, `*.keystore`, `app/google-services.json`, `local.properties`, `secrets.properties`, API keys, or OAuth credentials. Keep `FLOW_NEURO_API_KEY=` empty in any committed `gradle.properties` change (store personal keys in `~/.gradle/gradle.properties`).

---

## Testing & Verification

Before opening a pull request, run the relevant checks:

```bash
# Core, lyrics, and app unit tests (matches CI)
./gradlew :core:testDebugUnitTest :lyrics:testDebugUnitTest :app:testUniversalGmsDebugUnitTest

# Module-specific tests (examples)
./gradlew :usbaudio:testDebugUnitTest :audio-dsp:testDebugUnitTest :playback:testDebugUnitTest :domain:test :metadata:test

# Formatting verification
./gradlew spotlessCheck
```

---

## Submitting Changes

### Issues

- Check existing issues before creating a duplicate.
- Use the **Bug Report** or **Feature Request** issue template under `.github/ISSUE_TEMPLATE/`.
- Never post API keys, OAuth tokens, cookies, or personal logs in public issues.
- **Security vulnerabilities:** Follow [SECURITY.md](SECURITY.md) instead of opening a public issue.

### Pull Requests

1. Create a branch from `main` (e.g., `fix/lyrics-timeout`, `feat/usbaudio-volume`, `docs/setup-guide`).
2. Keep each PR focused on a single concern.
3. Add or update unit tests for behavioral changes.
4. Include before/after screenshots or a short screen recording for UI changes.
5. Complete the checklist in [.github/PULL_REQUEST_TEMPLATE.md](.github/PULL_REQUEST_TEMPLATE.md).
6. Use clear, concise commit messages (Conventional Commits style preferred, e.g., `fix: ...`, `feat: ...`, `docs: ...`).

---

## License

By contributing to Thursday Music, you agree that your contributions will be licensed under the [GNU General Public License v3.0](LICENSE).
