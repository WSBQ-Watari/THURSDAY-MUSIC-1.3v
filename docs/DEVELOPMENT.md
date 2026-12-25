# Development Guide

Detailed local setup, flavor builds, formatting, testing, and native library workflows for **Thursday Music**.

---

## 1. Toolchain Requirements

| Tool | Version / Requirement |
| --- | --- |
| JDK | **21** (`Temurin` / `Microsoft OpenJDK` / Android Studio JBR 21) |
| Android SDK | `compileSdk 37`, `targetSdk 36`, `minSdk 26` |
| Android NDK | `28.2.13676358` |
| Gradle | Wrapper `9.9.3` (`./gradlew` or `.\gradlew.bat`) |
| Rust *(optional)* | Only required if modifying `rust/` crates (prebuilt `.so` files are already committed) |

---

## 2. Setting Up Environment Variables

### Windows PowerShell

```powershell
$env:JAVA_HOME = "C:\path\to\jdk-21"
$env:ANDROID_HOME = "$env:LOCALAPPDATA\Android\Sdk"
Copy-Item local.properties.template local.properties
# Edit local.properties: sdk.dir=C:\\Users\\<you>\\AppData\\Local\\Android\\Sdk
```

### macOS / Linux

```bash
export JAVA_HOME=/path/to/jdk-21
export ANDROID_HOME=/path/to/android/sdk
cp local.properties.template local.properties
# Edit local.properties: sdk.dir=/path/to/android/sdk
```

> **Tip for `FLOW_NEURO_API_KEY` or personal Gradle flags:** Place personal keys in `~/.gradle/gradle.properties` instead of modifying the committed root `gradle.properties`.

---

## 3. Common Gradle Commands

### Build Variants

```bash
# Default FOSS debug APK (recommended for local development)
./gradlew assembleUniversalFossDebug

# GMS debug APK (Cast, Firebase if app/google-services.json exists)
./gradlew assembleUniversalGmsDebug

# Architecture-specific debug APK (faster install/build)
./gradlew assembleArm64FossDebug

# Signed GMS release APK (requires keystore + env vars)
./gradlew assembleUniversalGmsRelease
```

### Tests

```bash
# CI test suite
./gradlew :core:testDebugUnitTest :lyrics:testDebugUnitTest :app:testUniversalGmsDebugUnitTest

# Individual library module tests
./gradlew :domain:test :metadata:test :dsp-core:test :canvas:test :unison:test
./gradlew :usbaudio:testDebugUnitTest :audio-dsp:testDebugUnitTest :playback:testFossDebugUnitTest :innertube:testDebugUnitTest :lrclib:testDebugUnitTest
```

### Code Formatting (Spotless / `ktfmt`)

Spotless is configured in `build.gradle.kts` with **`ktfmt().googleStyle()`**:

```bash
./gradlew spotlessCheck   # verify formatting
./gradlew spotlessApply   # auto-format .kt and .kts files
```

### Optional: Vivo OriginOS Atomic Island Build

`app/build.gradle.kts` supports `-PvivoIslandPackage=<pkg>` to override `applicationId` and skip Firebase plugins and debug suffixes. Use only for personal local testing; do not distribute impersonating builds.

---

## 4. Rebuilding Rust Native Crates (Optional)

Prebuilt `.so` binaries for `arm64-v8a`, `armeabi-v7a`, `x86`, and `x86_64` are already committed under:

- `audio-dsp/src/main/jniLibs/` (`libecho_dsp.so`)
- `usbaudio/src/main/jniLibs/` (`libusbaudio_driver.so`)
- `app/src/main/jniLibs/` (`libecho_metadata.so`)

Note that `rust/build_android.sh` currently hardcodes the macOS `darwin-x86_64` NDK host toolchain path. If rebuilding on Linux or Windows, replace `darwin-x86_64` with `linux-x86_64` or `windows-x86_64` (or use `cargo-ndk`).

---

## 5. Git Hooks

An optional pre-commit hook lives at `.githooks/pre-commit` (verifies formatting of staged `.kt`/`.kts` files without clobbering partial hunks). Enable it with:

```bash
git config core.hooksPath .githooks
```
