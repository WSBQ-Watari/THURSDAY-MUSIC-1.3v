# Setup Instructions

This guide covers setting up the **Thursday Music** Android repository for local development.

For deeper architecture notes, Rust native crate builds, and troubleshooting, see [docs/DEVELOPMENT.md](docs/DEVELOPMENT.md) and [docs/TROUBLESHOOTING.md](docs/TROUBLESHOOTING.md).

---

## Prerequisites

- **JDK 21**
- **Android Studio** (latest stable recommended) or Android command-line SDK tools
- **Android SDK** (`compileSdk 37`, `targetSdk 36`, `minSdk 26`)
- **Android NDK `28.2.13676358`**
- **Git**

---

## 1. Clone the Repository

```bash
git clone https://github.com/WSBQ-Watari/THURSDAY-MUSIC-1.3v.git
cd THURSDAY-MUSIC-1.3v
```

---

## 2. Configure `local.properties`

Create `local.properties` from the template:

```bash
cp local.properties.template local.properties
```

Set your Android SDK path:

```properties
sdk.dir=/path/to/your/android/sdk
```

Examples:

- **Windows:** `sdk.dir=C:\\Users\\<you>\\AppData\\Local\\Android\\Sdk`
- **macOS:** `sdk.dir=/Users/<you>/Library/Android/sdk`
- **Linux:** `sdk.dir=/home/<you>/Android/sdk`

Optionally, set `GH_CLIENT_ID` / `GH_CLIENT_SECRET` in `local.properties` (or as environment variables) if testing GitHub OAuth features.

---

## 3. Configure Firebase (Optional, `gms` Flavor Only)

The default **`foss`** flavor builds without Firebase. If you want Firebase Analytics, Crashlytics, Auth, and Realtime Database in the **`gms`** flavor:

1. Create a Firebase project in the [Firebase Console](https://console.firebase.google.com/).
2. Register Android package **`com.parvv.thursdaymusic`** (and **`com.parvv.thursdaymusic.debug`** for debug builds).
3. Download `google-services.json` and place it at `app/google-services.json` (this path is gitignored).

If `app/google-services.json` is absent, `app/build.gradle.kts` automatically skips the Google Services and Crashlytics plugins.

---

## 4. Configure Release Signing (Optional)

`app/build.gradle.kts` reads release signing credentials from **environment variables** (not from `gradle.properties`):

```bash
export STORE_PASSWORD=your_store_password
export KEY_ALIAS=your_key_alias
export KEY_PASSWORD=your_key_password
```

Place your release keystore at `keystore.jks` in the project root (gitignored) or `app/keystore/release.keystore`.

> **Note:** On PowerShell, set environment variables with `$env:STORE_PASSWORD = "..."`. Never commit `keystore.jks` or any passwords.

---

## 5. Build the Project

```bash
# Default FOSS debug build (no Firebase or signing required)
./gradlew assembleUniversalFossDebug

# GMS debug build
./gradlew assembleUniversalGmsDebug

# Signed GMS release build (requires keystore + env vars above)
./gradlew assembleUniversalGmsRelease
```

On Windows PowerShell, use `.\gradlew.bat` instead of `./gradlew`.

---

## 6. Configure AI Translation (Optional)

AI-powered lyrics translation and playlist features can be configured inside the app under **Settings → AI Settings** using OpenRouter or another supported provider with your own API key.

---

## Important Files

### Never Commit (Confidential / Local)

- `local.properties` — local SDK path and optional keys
- `app/google-services.json` — Firebase configuration
- `*.jks` / `*.keystore` / `*.p12` / `*.key` / `*.pem` — signing keys and certificates
- `secrets.properties` — local secret overrides
- Personal API keys in `gradle.properties` (prefer `~/.gradle/gradle.properties` for personal properties)

### Safe Template Files (Committed)

- `local.properties.template` — template for `local.properties`
- `gradle.properties.template` — reference Gradle settings template

---

## License

Thursday Music is licensed under the [GNU General Public License v3.0](LICENSE).
