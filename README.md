# Huginn

Native Kotlin Android app: readiness score, RPG stats, checklist and a home-screen widget.
See `docs/superpowers/specs/2026-12-04-huginn-design.md` for the design.

## Layout

- `:core` - pure Kotlin/JVM logic (bands, models, controllers). Tests: `./gradlew :core:test`.
- `:app` - Android UI (Compose, Glance widget, WorkManager, Health Connect).

`:app` is only included when an Android SDK is detected (`ANDROID_HOME` / `ANDROID_SDK_ROOT`, or `sdk.dir`
in `local.properties`). Without an SDK only `:core` is configured, so core tests run anywhere. The Android
Gradle Plugin version lives in `gradle.properties` (`agpVersion`) for the same reason.

## Install

1. On the phone, open the repo's Releases page and download `huginn.apk` from the `android-latest` release
   (refreshed on every push to `main`). Per-branch builds are the `huginn-apk` artifact of the Actions run.
2. Open the APK and allow "install unknown apps" for your browser when prompted.

## Release signing

Without secrets the APK is debug-signed (installable, but an update over a differently signed build needs an
uninstall first). For a stable signature, create a keystore and add four repository secrets
(Settings > Secrets and variables > Actions):

```
keytool -genkeypair -v -keystore huginn.jks -alias huginn -keyalg RSA -keysize 2048 -validity 10000
base64 -w0 huginn.jks   # value for HUGINN_KEYSTORE_BASE64
```

- `HUGINN_KEYSTORE_BASE64` - base64 of the keystore
- `HUGINN_KEYSTORE_PASSWORD` - keystore password
- `HUGINN_KEY_ALIAS` - key alias (`huginn` above)
- `HUGINN_KEY_PASSWORD` - key password

## Fonts

Barlow Condensed (Medium, Bold) is bundled in `app/src/main/res/font`, licensed under the SIL Open Font
License 1.1; the license text is in `licenses/OFL-BarlowCondensed.txt`.

The Supabase anon key (public by design) is committed as `huginn.supabaseAnonKey` in `gradle.properties`; override it with `-Phuginn.supabaseAnonKey=...`.
