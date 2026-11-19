# Yaman Keyboard

Native Android IME (Kotlin). Personal-use keyboard, built phase by phase.

## Automatic builds

The **Android CI** GitHub Actions workflow runs tests and builds a debug APK on every push and pull request. On pushes to `main` (or manual runs on `main`), it also builds a signed release and publishes only `YamanKeyboard-latest.apk` to the public `qzayed58-crypto/YamanKeyboard-Releases` repository. The source remains in the private repository. The debug artifact is for testing, not for distribution or in-place updating of release installs.

The project has no Gradle wrapper JAR; CI installs Gradle 8.9. Android Studio users can open this folder and let Android Studio generate a wrapper.

## Android app updates

The app checks the public APK on launch, periodically in the background when connected, and when the user taps **التحقق من التحديثات**. If a newer signed version is found, it downloads the APK, displays its status, and offers **تحديث الآن** in the app and, if notification permission is enabled, in a notification. The Android installer requires user confirmation. Background timing is controlled by Android and cannot be guaranteed to run immediately when the connection returns. Android may ask the user to allow this app to install packages from this source.

The release workflow uses the private repository secrets `KEYSTORE_BASE64`, `KEYSTORE_PASSWORD`, `KEY_ALIAS`, `KEY_PASSWORD`, and `RELEASE_DEPLOY_KEY`. The deploy key grants write access only to the public APK repository. The signing secret must be preserved: future release APKs must use the same signing key, otherwise Android will not install them as updates. GitHub secret values cannot be recovered after deletion. A secure independent backup of the signing keystore and its passwords should be maintained. CI assigns an increasing version code from the workflow run number.

## Status

| Phase | Scope | State |
|---|---|---|
| 1 | IME service, Arabic/English/symbols, long-press, shift/caps, auto-cap, IME actions, companion app, CI | **Written, not yet compiled or run on a device** |
| 2 | Clipboard (100, FIFO, pins, search, 3-dot menu, immediate paste) | Not started |
| 3 | Indonesian, emoji, toolbar, themes | Not started |
| 4 | Voice, translation | Not started |
| 5 | AI assistant, knowledge base | Not started |
| 6 | Suggestions, shortcuts, GIF/stickers | Not started |

## Preview

`preview/yaman-preview.html` is a browser preview of the planned features (not the keyboard): one screen with a text field and the keyboard, settings tiles, a key-height handle and a toolbar you can reorder. See `docs/UPDATES.md` for everything it contains and what is already ported to Android.

## Known Phase 1 limits

- Single-touch only; no gesture typing; no suggestions.
- Preferences use SharedPreferences for now; DataStore/Room arrive with later phases.
- Android 10+ only lets the foreground app or the active keyboard read the clipboard, so the Phase 2 clipboard captures copies while the keyboard is active, not in the background.
