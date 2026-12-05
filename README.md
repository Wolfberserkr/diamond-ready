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

Without the four secrets below, the release APK is signed with the CI runner's debug key. GitHub runners are
fresh machines, so that key (and the APK's signature) is different on **every** build: every update would need
an uninstall first, which wipes the sign-in, the Health Connect grant, the cache and the home-screen widget.
So CI never publishes `android-latest` without the keystore; it publishes a `preview` pre-release instead (a new
signature each run, so each preview needs an uninstall first), and a build with only some of the
four secrets set fails with "partial release signing secrets" (naming the missing ones).

One-time setup by the owner (keep `huginn.jks` and its passwords somewhere safe, outside the repo; losing them
means one more uninstall):

1. Generate the keystore (asks for a password and a name; any name works):
   ```
   keytool -genkeypair -v -keystore huginn.jks -alias huginn -keyalg RSA -keysize 2048 -validity 10000
   ```
2. Base64-encode it on one line (the output is the value of `HUGINN_KEYSTORE_BASE64`):
   ```
   base64 -w0 huginn.jks
   ```
3. In the GitHub repo, Settings > Secrets and variables > Actions > New repository secret, add all four:
   - `HUGINN_KEYSTORE_BASE64` - the output of step 2
   - `HUGINN_KEYSTORE_PASSWORD` - the keystore password from step 1
   - `HUGINN_KEY_ALIAS` - `huginn` (the `-alias` above)
   - `HUGINN_KEY_PASSWORD` - the key password; keytool's default PKCS12 keystore uses the keystore password
     for the key too, so it is the same password unless keytool asked for a separate one
4. Re-run the Android workflow on `main` (or push). Uninstall any debug-signed Huginn once, then install the
   new `android-latest`; from then on updates install over the previous version.

## Fonts

Barlow Condensed (Medium, Bold) is bundled in `app/src/main/res/font`, licensed under the SIL Open Font
License 1.1; the license text is in `licenses/OFL-BarlowCondensed.txt`.

The Supabase anon key (public by design) is committed as `huginn.supabaseAnonKey` in `gradle.properties`; override it with `-Phuginn.supabaseAnonKey=...`.
