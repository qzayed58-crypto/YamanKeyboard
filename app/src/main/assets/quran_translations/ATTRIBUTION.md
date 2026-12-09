# Qur’an translation assets and attribution

The CSV files in this directory are downloaded from the official QuranEnc corpus endpoints listed below and are bundled **unchanged**. Each original CSV retains its `Translation Info` header, translation ID, source URL, source update/version, and the instruction not to remove that information. The app parses the CSV fields for display without trimming or rewriting translation or footnote text.

## Republish terms

QuranEnc’s [official terms](https://quranenc.com/en/home/about/conditions) state: “Contents of the translations can be downloaded and re-published, with the following terms and conditions.” They require:

1. No modification, addition, or deletion of the content.
2. Clearly referring to the publisher and the source (`QuranEnc.com`).
3. Mentioning the version number when re-publishing the translation.
4. Keeping the transcript information inside the document.
5. Notifying the source (`QuranEnc.com`) of any note on the translation.
6. Updating the translation according to the latest version issued from the source (`QuranEnc.com`).
7. Not including inappropriate advertisements when displaying translations of the meanings of the Noble Quran.

QuranEnc’s [project goals](https://quranenc.com/en/home/about) describe its electronic versions as intended for smart devices, applications, and systems. These bundled assets use only the QuranEnc versions below; this permission is not applied to outside editions or PDFs. The app displays the selected translation’s source and version above the Qur’an results, while Arabic-only mode does not show a foreign-language translation.

## Bundled QuranEnc corpora

| Keyboard language | QuranEnc record / translator | Version shown | Original CSV filename | Official source |
| --- | --- | --- | --- | --- |
| English | `english_saheeh` — Saheeh International, issued by Noor International Center | `1.1.2` (`v1.1.2-csv.1`) | `english_saheeh_v1.1.2-csv.1.csv` | https://quranenc.com/en/browse/english_saheeh |
| Turkish | `turkish_shahin` — Dr. Ali Ozek and others | `1.0.0` (`v1.0.0-csv.1`) | `turkish_shahin_v1.0.0-csv.1.csv` | https://quranenc.com/en/browse/turkish_shahin |
| Indonesian | `indonesian_affairs` — Ministry of Religious Affairs | `1.0.1` (`v1.0.1-csv.1`) | `indonesian_affairs_v1.0.1-csv.1.csv` | https://quranenc.com/en/browse/indonesian_affairs |
| Simplified Chinese | `chinese_makin` — Muhammad Ma Jian | `1.0.2` (`v1.0.2-csv.1`) | `chinese_makin_v1.0.2-csv.1.csv` | https://quranenc.com/en/browse/chinese_makin |
| Japanese | `japanese_saeedsato` — Saeed Sato, under Rowwad Translation Center supervision | `1.0.13` (`v1.0.13-csv.1`) | `japanese_saeedsato_v1.0.13-csv.1.csv` | https://quranenc.com/en/browse/japanese_saeedsato |
| French | `french_rashid` — Rachid Maach | `1.0.3` (`v1.0.3-csv.1`) | `french_rashid_v1.0.3-csv.1.csv` | https://quranenc.com/fr/browse/french_rashid |
| Spanish | `spanish_garcia` — Muhammad Isa García | `1.0.2` (`v1.0.2-csv.1`) | `spanish_garcia_v1.0.2-csv.1.csv` | https://quranenc.com/es/browse/spanish_garcia |

The official current list has no Korean entry with a downloadable full corpus/version, so no Korean translation asset is included. The Korean keyboard therefore displays the Arabic Qur’an text without substituting another language’s translation.

## Source file SHA-256 checksums

These checksums identify the downloaded source files and help verify that their original bytes were not altered:

```text
fb83ef2eee252db31448edeb38aef69327c9ff7b0591e5fd6bb7e6f526ad54c7  chinese_makin_v1.0.2-csv.1.csv
6029cb17db0365e93856f2fec15561db64f3609dba90e28c72358ce71cacbc5e  english_saheeh_v1.1.2-csv.1.csv
1ac7ffc1711fa1fa4fc77bb690bd4d682bfd119b0f5d30724125e62196e0aff7  french_rashid_v1.0.3-csv.1.csv
2128f33fe41e683af4abe78090f0e35b5283514260896c7f1ba9eefe0b31a80d  indonesian_affairs_v1.0.1-csv.1.csv
84dff07649273d3316ea802f7da83f4e29be749267f91e2c0c909e16261804e2  japanese_saeedsato_v1.0.13-csv.1.csv
c44b0eb1da043301b77891bc3b53a6da4a8e2ba5bf365a384423ec4b0a933da5  spanish_garcia_v1.0.2-csv.1.csv
76fadcffdd6de4a3b1dfaca11070cc67986645e7e78a1dc465702f0b3ebe5efe  turkish_shahin_v1.0.0-csv.1.csv
```

Before preparing any future public release, check QuranEnc for newer corpus versions, replace a source CSV only with its current official counterpart, retain its complete metadata header, update the displayed version and this manifest, and rerun the full unit/build checks. This task itself does not publish or upload a release.
