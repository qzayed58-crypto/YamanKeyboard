# Offline Chinese Pinyin data

## What the pack contains

The Chinese pack is a local Pinyin-to-Hanzi character index, not a word predictor. Each candidate is exactly one Han character. Each row in `chinese_pinyin.tsv` pairs one character with one attested Mandarin Pinyin syllable and tone; duplicate character-and-reading pairs are removed. The binary YCPX index stores postings for the first Pinyin letter and first two letters so the keyboard can do local lookups without loading the entire TSV.

The pinned build contains **11,267 unique characters** and **17,327 unique character-reading records**. Some characters have multiple readings; all distinct readings retained from the sources are separate records. The character list is ordered by estimated usage frequency.

## Reading sources

- [CC-CEDICT formatted snapshot, 2026-10-31](https://github.com/scillidan/share_cc-cedict/releases/download/20261031/_CC-CEDICT-20261031-formatted.txt) provides tone-marked or tone-numbered Mandarin Pinyin and aligned simplified/traditional headwords. The importer supports both headword formats in the pinned file, aligns one Pinyin syllable to each Han character, and drops glosses and definitions. The snapshot SHA-256 is `50b5babd14bc0ba2a01eee60a06e5bc2fdd28c71da1a2aff8e8c3367e0b4cac4`; the data is under [CC BY-SA 4.0](https://creativecommons.org/licenses/by-sa/4.0/).
- [Unicode Unihan 18.0.0](https://www.unicode.org/Public/18.0.0/ucd/Unihan.zip) contributes Mandarin readings from `kMandarin`, `kHanyuPinyin`, `kXHC1983`, `kTGHZ2013`, and `kHanyuPinlu`. Pinyin from the dictionary sources is accepted only when its syllable is independently attested in the selected Unihan readings. The archive SHA-256 is `4c93ea9c1f636451729a840978f1667a53886af37ba854fdcce109721c63d43e`; it is distributed under the [Unicode License V3](https://www.unicode.org/license.txt).

Pinyin is normalized to lowercase ASCII letters, with `ü` represented by `v`, followed by a tone digit from 1 to 5. No readings are synthesized. The resulting assets contain no source text, glosses, or HSK data.

## Simplified-first character selection

The list favors simplified Chinese. A traditional-only code point is omitted when CC-CEDICT aligns it to another simplified character or Unicode's `kSimplifiedVariant` identifies a simplified counterpart. Unicode's [UAX #38 variant documentation](https://www.unicode.org/reports/tr38/) describes shared and context-dependent cases, so a variant target alone is not used as a blanket exclusion rule: explicitly attested simplified forms used across contexts are retained. Characters shared between scripts are stored once, never duplicated as separate candidate entries.

For example, the aligned CC-CEDICT forms `你|妳` and `它|牠` retain the simplified characters `你` and `它`, not the traditional alternatives `妳` and `牠`.

## Common-first ranking and coverage checks

The [Wordfreq large_zh data](https://raw.githubusercontent.com/rspeer/wordfreq/912caf64b657478d1dff1138efdc078947d54bb1/wordfreq/data/large_zh.msgpack.gz) is pinned at commit [`912caf64b657478d1dff1138efdc078947d54bb1`](https://github.com/rspeer/wordfreq/commit/912caf64b657478d1dff1138efdc078947d54bb1), SHA-256 `e079d7aaff1cfb92874850cb3ffbc7b611af939d9d671c1cbda932d968467cdd`. The importer converts each centibel bucket index to an approximate weight with `10^(-bucket/100)`, then sums each Han character's weight across the Chinese unigram entries. This is an ordering estimate, not a claim of exact character counts. Unicode `kHanyuPinlu` counts and stable CC-CEDICT source order break ties and rank characters absent from Wordfreq.

The first 20 characters in the generated order are `的 是 一 在 不 人 有 了 我 国 这 为 中 个 大 会 们 他 来 和`.

For QA only, the generated list covers **3,088 / 3,088 characters** in the recognition tables of the official [2025-11 HSK examination syllabus](https://www.chinesetest.cn/syllabus), effective 2026-07. This was checked item-by-item by Unicode code point against all seven level lists: **246, 125, 284, 441, 431, 413, and 1,148** characters for levels 1, 2, 3, 4, 5, 6, and 7–9 respectively. The seven lists are disjoint; every listed character appears in `chinese_words.txt` and has at least one Pinyin-tone record. No HSK 2025 recognition character is missing from the current pack. The pack has 8,179 other characters outside this HSK list.

The temporary comparison input was the `New HSK (2025)/HSK Hanzi` folder in [krmanik/HSK-3.0 at commit `6d52713bac89a74917a26363e1963be1c79d2265`](https://github.com/krmanik/HSK-3.0/tree/6d52713bac89a74917a26363e1963be1c79d2265/New%20HSK%20%282025%29/HSK%20Hanzi); its README identifies the official syllabus as the primary source. Its [license notice](https://github.com/krmanik/HSK-3.0/blob/6d52713bac89a74917a26363e1963be1c79d2265/License.md) lists HSK 3.0 lists under CC BY-SA 4.0 but does not explicitly identify the separate Hanzi files, so those files were used only as temporary QA input and were not copied into or redistributed with the app. The syllabus itself is not included in the app. The generated list also covers **1,000 / 1,000** of the highest-ranked characters in the Wordfreq-derived character list and **2,998 / 3,000** of its top 3,000; the two omitted forms are `妳` and `牠`, which the pinned CC-CEDICT data aligns with simplified `你` and `它`.

## License files and reproducibility

The pack ships the applicable CC BY-SA 4.0 and Unicode License V3 notices alongside the assets. Pinned source sizes and checksums, output sizes, and output checksums are recorded in `manifest.json`. The data-generation steps are reproducible with `tools/build_chinese_language_pack.py` followed by `tools/build_chinese_pinyin_index.py`. The source and data licenses are also summarized in `tools/chinese_language_pack_notice.txt`.
