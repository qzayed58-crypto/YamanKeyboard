# Japanese suggestion data: attribution and licenses

This optional offline suggestion pack contains selected Japanese surface forms and their source-attested readings. Readings are normalized to Hiragana; frequency ranks guide ordering; a bounded set of common inflections is generated from JMdict part-of-speech tags. Glosses, definitions, examples, and source sentences are not distributed in the pack. The output has been modified through selection, normalization, ranking, and form generation. Excluded local blocklist entries are not copied into the pack or this document.

## JMdict_e

This application uses data from the JMdict project, compiled and maintained by James William Breen and the Electronic Dictionary Research and Development Group (EDRDG). JMdict is distributed under the Creative Commons Attribution-ShareAlike 4.0 International license (CC BY-SA 4.0), subject to EDRDG's General Dictionary Licence Statement. JMdict and EDRDG-derived data remain the property of EDRDG; no claim of copyright over that underlying material is made here.

- Official JMdict project: https://www.edrdg.org/wiki/index.php/JMdict-EDICT_Dictionary_Project
- JMdict_e archive: https://www.edrdg.org/pub/Nihongo/JMdict_e.gz
- EDRDG licence statement: https://www.edrdg.org/edrdg/licence.html
- CC BY-SA 4.0 legal code: https://creativecommons.org/licenses/by-sa/4.0/legalcode
- The complete CC BY-SA 4.0 license text is bundled as `LICENSE-CC-BY-SA-4.0.txt`; the JMdict-specific notice is `LICENSE-JMDICT.txt`.

Suggested credit: “This application uses JMdict data, the property of the Electronic Dictionary Research and Development Group (EDRDG), used in conformance with the Group's license. See https://www.edrdg.org/edrdg/licence.html.”

## Wordfreq Japanese frequency data

Frequency ordering uses the Japanese `large_ja` data from Wordfreq by Robyn Speer. Only frequency data is used; the Wordfreq software is not included. The data files may be redistributed under CC BY-SA 4.0. The upstream Apache 2.0 software license and complete upstream attribution notes are bundled as `LICENSE-WORDFREQ-APACHE-2.0.txt` and `NOTICE-WORDFREQ.md`.

- Wordfreq project: https://github.com/rspeer/wordfreq
- Pinned data file: https://raw.githubusercontent.com/rspeer/wordfreq/912caf64b657478d1dff1138efdc078947d54bb1/wordfreq/data/large_ja.msgpack.gz
- Pinned revision: `912caf64b657478d1dff1138efdc078947d54bb1`
- Wordfreq notice and licenses: https://github.com/rspeer/wordfreq/blob/912caf64b657478d1dff1138efdc078947d54bb1/NOTICE.md and https://github.com/rspeer/wordfreq/blob/912caf64b657478d1dff1138efdc078947d54bb1/LICENSE.txt

## NINJAL educational/basic-vocabulary lists

Selected educational-list membership is drawn from the National Institute for Japanese Language and Linguistics (NINJAL), “Database of Basic Vocabulary in Education” and “Database of Basic Vocabulary in Japanese Language Education.” NINJAL data is provided under CC BY 4.0. These resources are educational/basic-vocabulary lists, not a complete school-subject thesaurus; pack topic counts use broad metadata and gloss heuristics and may overlap.

- Official database page and files: https://mmsrv.ninjal.ac.jp/brfvep/en/index.html
- 2009A: https://mmsrv.ninjal.ac.jp/brfvep/kyoikukihongoi_2009A.csv
- 2009B: https://mmsrv.ninjal.ac.jp/brfvep/kyoikukihongoi_2009B.csv
- Japanese-language-education comparison: https://mmsrv.ninjal.ac.jp/brfvep/rokusyutaisyo.csv
- CC BY 4.0 legal code: https://creativecommons.org/licenses/by/4.0/legalcode
- The full CC BY 4.0 legal text is bundled as `LICENSE-CC-BY-4.0.txt`.

Suggested credit: “Selected data from NINJAL's Database of Basic Vocabulary in Education and Database of Basic Vocabulary in Japanese Language Education, CC BY 4.0; adapted and filtered for offline Japanese suggestions.”

## Updates and redistribution

The pinned source versions, hashes, and byte counts are recorded in the generated `manifest.json`. Maintainers review the upstream pages monthly and before a language-pack refresh; any updated source is re-pinned only after checking its license and notices, regenerating the pack, and running the language-pack, privacy, index, and app tests. The offline app does not contact these sources or upload personal Japanese choices. See `JAPANESE_LANGUAGE_PACK_UPDATE.md` in the project tools/data folder for the refresh procedure.
