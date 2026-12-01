# French and Spanish language packs

## Final pack artifacts

French was built first, followed by Spanish. Each pack starts with 7,500 frequency-ranked, compatible Hunspell dictionary headwords. The builder preserves all Hunspell flag records for those headwords, includes valid inflected forms, ranks forms with pinned Wordfreq data, and applies a hard ceiling of 100,000 total entries per language. All 7,500 base headwords are retained in each pack.

| Language | Base headwords | Additional forms | Total entries | Standalone suggestion list | Download ZIP | ZIP SHA-256 |
|---|---:|---:|---:|---|---|---|
| French | 7,500 | 65,625 | 73,125 | `tools/data/fr_suggestion_words.txt` (812,337 bytes) | `packs/french-language-pack.zip` (685,490 bytes) | `ef7768d5d45d853f336a41bf2369f74321316111180c0343dd0ee9f454b93963` |
| Spanish | 7,500 | 92,500 | 100,000 | `tools/data/es_suggestion_words.txt` (1,168,788 bytes) | `packs/spanish-language-pack.zip` (969,762 bytes) | `42efecf6cacd8d63109178db57fc536aa7e4cc42c2be1dbc121e27e3907286dd` |

The separate review lists of selected base headwords are `tools/data/fr_base_lemmas.txt` and `tools/data/es_base_lemmas.txt` (7,500 entries each). The downloadable ZIPs contain the ranked suggestion list, memory-mapped lookup indexes, a manifest with byte counts and SHA-256 digests, source notices, the source README, and applicable license texts. Archive contents, manifest counts, hashes, NFC normalization, uniqueness, runtime word filters, and representative inflections were checked after generation.

The archive ceiling is 12,000,000 bytes and the expanded installation ceiling is 40,000,000 bytes. The word-list limit is 100,000 entries. The compact French and Spanish archives are 685,490 and 969,762 bytes, respectively.

## Source data and licenses

- Wordfreq repository: [rspeer/wordfreq](https://github.com/rspeer/wordfreq), pinned at `912caf64b657478d1dff1138efdc078947d54bb1`. French and Spanish frequency tables and the source notice are pinned by URL, byte length, and SHA-256 in `tools/data/romance-language-source-lock.json`. Wordfreq identifies its data as redistributable under [CC BY-SA 4.0](https://creativecommons.org/licenses/by-sa/4.0/legalcode.txt).
- Hunspell dictionaries: [LibreOffice/dictionaries](https://github.com/LibreOffice/dictionaries), pinned at `79195b017e6d70151337856c59e7d13d311d6630`. French uses `fr.aff`/`fr.dic`; Spanish unions the 23 regional pairs in `es/`. Each of the 48 Hunspell input files is pinned with its immutable raw URL, size, and SHA-256 in the source lock.
- The French dictionary README attributes the dictionary to Grammalecte and specifies MPL 2.0. The Spanish RLA-ES README specifies a tri-license; the pack selects MPL 1.1. The archives include both relevant Mozilla Public License texts, the Wordfreq notice, CC BY-SA 4.0 text, and source READMEs.

## Reproducibility and runtime behavior

`tools/build_romance_language_packs.py` downloads only inputs needed for the requested language and verifies each lock entry. It selects 7,500 compatible headwords by pinned Wordfreq frequency, keeps all source flag records for those headwords, expands the morphology with Hunspell `unmunch`, normalizes to NFC, applies the existing whole-word and fragment blocklists plus the keyboard's runtime-compatible word filter, then retains all base headwords and at most 92,500 additional forms (100,000 total). Output order and ZIP metadata are deterministic. The Wordfreq decoder skips its first MsgPack metadata element before reading frequency bins. Hunspell tools and pinned Python dependencies are build-time-only and are not shipped in the keyboard.

The app installs each language into its own private directory. It does not list a language as installed or allow activation until the archive, manifest, checksums, word file, and binary indexes validate. Downloading leaves the language inactive. Turning it off preserves both the installed pack and learned contexts; deleting the download is a separate action. Background updates are attempted only for packs already installed.

No APK was published and the releases-only repository was not changed during this preparation. Release URLs point to the future pack locations; the release workflow can publish them only when deliberately run on the release path.
