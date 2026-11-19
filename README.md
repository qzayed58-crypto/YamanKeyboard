# Yaman Keyboard

Native Android IME (Kotlin). Personal-use keyboard, built phase by phase.

## Automatic builds

The **Android CI** GitHub Actions workflow runs tests and builds a debug APK on every push and pull request. You can also start it manually from **Actions -> Android CI -> Run workflow**. Download the `yaman-keyboard-debug` artifact from a successful run to install the APK.

The project has no Gradle wrapper JAR; CI installs Gradle 8.9. Android Studio users can open this folder and let Android Studio generate a wrapper.

## Android app updates

A GitHub push automatically builds a new APK; it does **not** install that APK on users' phones. The CI debug APK is not signed with a persistent key, so it is not suitable for reliable in-place updates. For store-based automatic updates, the app must be signed and published through Google Play (or another app store that supports managed updates). For direct APK distribution, a persistent release-signing key is required, and Android normally asks the user to approve installation of each update.

The Gradle release build can use repository secrets named `KEYSTORE_BASE64`, `KEYSTORE_PASSWORD`, `KEY_ALIAS`, and `KEY_PASSWORD`. Keep the signing key backed up securely; future update APKs must use the same key.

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
