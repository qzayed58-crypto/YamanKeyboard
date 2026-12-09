# Japanese language-pack refresh procedure

The bundled app data is offline. It does not fetch dictionary or frequency data while typing, and it does not send personal Japanese selections or context to the network.

## Review cadence

Review the official JMdict_e, Wordfreq, and NINJAL source pages once per month and before every language-pack refresh. The EDRDG monthly cadence is explicitly required for web-facing dictionary servers; this project uses a bundled offline dataset and treats monthly checks as a conservative maintenance practice. Update the app bundle only through a reviewed source-data refresh.

## Refresh steps

1. Check the official source URLs and current license/notice requirements: JMdict/EDRDG, Wordfreq, and the NINJAL education/basic-vocabulary database.
2. Download candidate data into a temporary workspace. Never overwrite the pinned files or repository assets until byte counts and SHA-256 values have been recorded and licenses reviewed.
3. Update the source constants and checksums in `tools/build_japanese_language_pack.py` only after confirming the new upstream files and their provenance. Update Wordfreq's pin and bring forward its full `NOTICE.md`/`LICENSE.txt` if changed. Keep NINJAL source names, encodings, and license attribution accurate.
4. Rebuild the pack from the verified local sources. Confirm at least 50,000 unique base surface forms and at least 16,000 unique non-base inflected surfaces; every base and inflected surface in the app index must contain at least one kanji, and kana-only/Latin-only surfaces must be absent. Also confirm no more than 1,000 colloquial-only base forms, no local blocklist matches, preserved source-attested homophones, and complete manifest counts/hashes.
5. Regenerate common inflections and the binary suggestion index; run all Python and Android unit tests, privacy/sync tests, and the local release build without an emulator. Measure compressed/uncompressed assets, APK size, startup/open memory and latency, and prefix-search latency with learning/context ranking. Keep Japanese learning data local and do not migrate, clear, or synchronize it when replacing static assets.
6. Update the in-app source screen and bundled notices/licenses alongside the pack. Verify all included license files and manifest hashes before creating a release. Do not publish if a source, license, privacy test, or performance gate fails.

## Current pinned source versions

The exact source hashes, bytes, URLs, and Wordfreq commit are recorded in the generated pack `manifest.json`. Use that manifest rather than copying old values into a new refresh record. The full attribution and legal texts are bundled with the Japanese assets.
