# Romance language-pack format

`tools/build_romance_language_packs.py` builds French (`fr_FR`) first and Spanish second (the union of all 23 regional Hunspell pairs listed in `tools/data/romance-language-source-lock.json`). It verifies pinned source byte counts and SHA-256 values, selects 7,500 compatible dictionary headwords ranked by pinned Wordfreq frequency, preserves all Hunspell flag records for those headwords, expands their forms with `unmunch`, normalizes to NFC, and removes duplicates or words rejected by the existing keyboard filters. All base headwords are retained; additional forms are ordered by Wordfreq frequency (descending, lexical tie-break) and each language stops at 100,000 total entries.

The compact French suggestion list contains 73,125 forms (812,337 UTF-8 bytes) and the Spanish list contains 100,000 forms (1,168,788 bytes). Their ZIP archives are `packs/french-language-pack.zip` (685,490 bytes; SHA-256 `ef7768d5d45d853f336a41bf2369f74321316111180c0343dd0ee9f454b93963`) and `packs/spanish-language-pack.zip` (969,762 bytes; SHA-256 `42efecf6cacd8d63109178db57fc536aa7e4cc42c2be1dbc121e27e3907286dd`). Both use fixed timestamps, sorted member names, and deflate level 9. Separate review lists of the 7,500 base headwords are stored at `tools/data/fr_base_lemmas.txt` and `tools/data/es_base_lemmas.txt`.

## Files in each archive

- `suggestion_words.txt`: one UTF-8 NFC word per line in frequency order. IDs are zero-based line IDs.
- `suggestion_index.bin`: little-endian `YKSPX1\0` (7-byte magic), then `uint32 version=1`, `uint32 word_count`, `uint32 offset_count` (`word_count + 1`), `uint64` UTF-8 byte offsets for each line and the final end offset, then `uint32 bucket_count`. Each bucket stores `uint8 key_byte_length`, the normalized first-three-character UTF-8 key, `uint32 id_count`, and `id_count` `uint32` IDs. IDs retain frequency order and refer to `suggestion_words.txt`; the index does not duplicate word strings.
- `prefix_heads.bin`: little-endian `YKPH1\0` (6-byte magic), then `uint32 key_count` and sorted records. Each record stores `uint8 key_byte_length`, the normalized one- or two-character UTF-8 key, `uint32 id_count`, and `id_count` `uint32` IDs in frequency order. There is no empty-prefix record; empty-prefix suggestions read the first words directly from the word list.
- `manifest.json`: language identifier and each data file's byte length, SHA-256, and entry count, plus source-lock and format descriptions.
- Source README files, notices, MPL 1.1 and MPL 2.0 texts, and CC BY-SA 4.0 text are included for attribution and redistribution.

The runtime keeps the word and index files memory-mapped and stores prefix-to-ID offsets rather than building an additional prefix-to-word map. Index loading validates magic, version, counts, UTF-8 keys, sorted IDs, offsets, line boundaries, file hashes, and archive membership before installation. Lookup normalizes prefixes with Unicode NFD, case-folding, and removal of `Mn`, `Mc`, and `Me` marks, matching the keyboard's non-Arabic suggestion normalization.

The app limits each archive to 12,000,000 bytes, the expanded installation to 40,000,000 bytes, and the suggestion list to 100,000 entries. The builder, installer, and index reader enforce the same word-count ceiling.
