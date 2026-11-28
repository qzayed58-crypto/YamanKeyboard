# Chinese vocabulary data sources

## CC-CEDICT headwords and Pinyin

The Chinese lexical and pronunciation data is derived from a pinned CC-CEDICT snapshot, dated 2026-10-31 and distributed by the GitHub project [scillidan/share_cc-cedict](https://github.com/scillidan/share_cc-cedict). Its README states that its data comes from CC-CEDICT and is licensed under [CC BY-SA 4.0](https://creativecommons.org/licenses/by-sa/4.0/).

- **Pinned source file:** [`_CC-CEDICT-20261031-formatted.txt`](https://github.com/scillidan/share_cc-cedict/releases/download/20261031/_CC-CEDICT-20261031-formatted.txt)
- **SHA-256:** `50b5babd14bc0ba2a01eee60a06e5bc2fdd28c71da1a2aff8e8c3367e0b4cac4`
- **Size:** 17,756,698 bytes; 125,331 lines including the header.

The source provides simplified and traditional headwords and tone-numbered Mandarin Pinyin. The generated keyboard data retains only attested Chinese headwords and their Pinyin lookup strings; English glosses and definitions are not included. Both headword variants are retained when distinct.

## Frequency ranking

Common-first ordering uses the Chinese frequency buckets in [`large_zh.msgpack.gz`](https://raw.githubusercontent.com/rspeer/wordfreq/912caf64b657478d1dff1138efdc078947d54bb1/wordfreq/data/large_zh.msgpack.gz) from the pinned [Wordfreq revision `912caf64b657478d1dff1138efdc078947d54bb1`](https://github.com/rspeer/wordfreq/commit/912caf64b657478d1dff1138efdc078947d54bb1).

- **SHA-256:** `e079d7aaff1cfb92874850cb3ffbc7b611af939d9d671c1cbda932d968467cdd`
- **Compressed size:** 1,773,909 bytes.

Wordfreq's project documentation states that its data files are redistributable under CC BY-SA 4.0 and describes the data sources and attribution requirements: [Wordfreq README](https://github.com/rspeer/wordfreq#license).

## Licensing and freshness note

The currently published CC-CEDICT download page states CC BY-SA 4.0 and showed a newer 2026-11-27 release, but it also says automated or scripted access is prohibited. A separate mirror's 2026-11-28 release labels its transformed dictionary CC BY-SA 3.0, so that release is not used. This project instead pins the latest inspected GitHub raw CC-CEDICT mirror that expressly identifies its data as CC BY-SA 4.0. This snapshot is one month older than the then-current upstream release; the vocabulary remains broad, and the pinned asset is reproducible and checksum-verified.
