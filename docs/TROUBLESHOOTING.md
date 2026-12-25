# Troubleshooting

## Build & Setup Issues

### `java: command not found` or wrong JDK version
This project requires **JDK 21**. Verify with `java -version`, or point `JAVA_HOME` at your JDK 21 installation (for example, Android Studio's bundled `jbr/` directory or `C:\Users\<you>\AppData\Local\Programs\jdk-21`).

### `SDK location not found`
Copy `local.properties.template` to `local.properties` and set `sdk.dir` to your Android SDK path. On Windows, escape backslashes (`C:\\Users\\<you>\\AppData\\Local\\Android\\Sdk`).

### Firebase / `google-services.json` mismatch
- The default `foss` flavor does **not** use `google-services.json`.
- For `gms` builds, `app/google-services.json` must include package `com.parvv.thursdaymusic` (and `com.parvv.thursdaymusic.debug` for debug builds). A mismatch causes Google Services plugin errors during `gms` builds.
- Delete or omit `app/google-services.json` to skip Firebase plugins automatically.

### Release APK built with debug signature
`app/build.gradle.kts` currently falls back to the debug keystore if neither `keystore.jks` nor `app/keystore/release.keystore` is found, and reads `STORE_PASSWORD`, `KEY_ALIAS`, and `KEY_PASSWORD` from **environment variables** (not `gradle.properties`). Always verify release APK signing certificates with `apksigner verify --print-certs`.

### Spotless / formatting check fails
Run `./gradlew spotlessApply` and inspect the diff before committing. Note that `.editorconfig` and Spotless both follow `ktfmt` Google style (not `ktlint`).

### Slow JitPack dependency resolution
`NewPipeExtractor`, `PipePipeExtractor`, `innertubex-android`, and `nanojson` are fetched from JitPack. Increase HTTP timeouts via `gradle.properties` (`systemProp.org.gradle.internal.http.connectionTimeout=180000`) if builds time out on slow networks.

---

## Runtime Issues

### Thursday Connect (LAN Sync) cannot find the desktop app
1. Confirm both devices are on the same Wi-Fi network (not guest/isolated VLAN) and VPNs are off.
2. Disable mobile data temporarily if discovery picks the wrong interface.
3. On campus/public Wi-Fi with AP/client isolation, connect via USB and forward ports:
   ```bash
   adb forward tcp:45870 tcp:45870
   adb reverse tcp:45871 tcp:45871
   ```
See [THURSDAY_CONNECT.md](THURSDAY_CONNECT.md) for more details.

### Lyrics fail to load or appear out of sync
Check **Settings → Content** to ensure at least one lyrics provider is enabled (`LrcLib`, `Kugou`, `BetterLyrics`, `Unison`, `SimpMusic`, `YouLyPlus`, `Paxsenix`). External community lyrics instances occasionally rate-limit or go offline.

### Android Auto browse or playback issues
Ensure **Unknown sources** is enabled in Android Auto developer settings if the APK was sideloaded outside Google Play.

---

## GitHub Actions / CI Issues

### `Update Contributors` fails with `Contributor markers not found in README.md`
`README.md` must preserve both `<!-- readme: contributors -start -->` and `<!-- readme: contributors -end -->` markers.

### `release-build` job skipped on `main`
Release signing requires repository secrets `KEYSTORE_BASE64`, `KEY_ALIAS`, `KEY_PASSWORD`, and `STORE_PASSWORD` under **Settings → Secrets and variables → Actions**. Without them, CI safely skips signing and runs the `FOSS` debug build job.

### Dependency update PRs
Dependency updates are managed by `.github/dependabot.yml` (the conflicting `renovate.json` config has been removed).
