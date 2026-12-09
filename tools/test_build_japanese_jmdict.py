from __future__ import annotations

import gzip
import json
import unittest

import msgpack

from tools.build_japanese_inflections import build_inflections
from tools.build_japanese_language_pack import READINGS_FILE, WORD_FILE, build_payloads
from tools.japanese_jmdict import parse_jmdict_pairs


JM_DICT_FIXTURE = '''<?xml version="1.0" encoding="UTF-8"?>
<!DOCTYPE JMdict [
<!ENTITY n "noun (common) (futsuumeishi)">
<!ENTITY v1 "Ichidan verb">
<!ENTITY adj-i "adjective (keiyoushi)">
<!ENTITY geol "geology">
<!ENTITY col "colloquial">
<!ENTITY id "idiomatic expression">
<!ENTITY pro "proverb">
]>
<JMdict>
  <entry>
    <ent_seq>1</ent_seq>
    <k_ele><keb>食べる</keb><ke_pri>ichi1</ke_pri></k_ele>
    <r_ele><reb>タベル</reb><re_pri>ichi1</re_pri><re_restr>食べる</re_restr></r_ele>
    <sense><pos>&v1;</pos><gloss xml:lang="eng">to eat</gloss></sense>
  </entry>
  <entry>
    <ent_seq>2</ent_seq>
    <k_ele><keb>地学</keb></k_ele>
    <r_ele><reb>チガク</reb><re_restr>地学</re_restr></r_ele>
    <sense><pos>&n;</pos><field>&geol;</field><gloss>earth science</gloss></sense>
  </entry>
  <entry>
    <ent_seq>3</ent_seq>
    <k_ele><keb>高い</keb><ke_pri>ichi1</ke_pri></k_ele>
    <r_ele><reb>タカイ</reb><re_pri>ichi1</re_pri></r_ele>
    <sense><pos>&adj-i;</pos><misc>&col;</misc><gloss>high</gloss></sense>
  </entry>
  <entry>
    <ent_seq>4</ent_seq>
    <k_ele><keb>慣用句</keb></k_ele>
    <r_ele><reb>カンヨウク</reb></r_ele>
    <sense><pos>&n;</pos><misc>&id;</misc><gloss>idiom</gloss></sense>
  </entry>
  <entry>
    <ent_seq>5</ent_seq>
    <k_ele><keb>橋</keb></k_ele>
    <r_ele><reb>ハシ</reb><re_restr>橋</re_restr></r_ele>
    <sense><pos>&n;</pos><gloss>bridge</gloss></sense>
  </entry>
</JMdict>
'''.encode("utf-8")


def wordfreq_fixture(*buckets: list[str]) -> bytes:
    packed = [{"format": "cB", "language": "ja", "version": 1}, *buckets]
    return gzip.compress(msgpack.packb(packed, use_bin_type=True), mtime=0)


class JmdictXmlTests(unittest.TestCase):
    def test_internal_dtd_entities_scopes_fields_and_phrase_exclusions(self):
        pairs = parse_jmdict_pairs(JM_DICT_FIXTURE, include_noncommon=True)
        by_pair = {(pair.reading, pair.word): pair for pair in pairs}
        self.assertIn(("たべる", "食べる"), by_pair)
        self.assertEqual({"v1"}, set(by_pair[("たべる", "食べる")].pos_tags))
        self.assertIn(("ちがく", "地学"), by_pair)
        self.assertIn("geol", by_pair[("ちがく", "地学")].fields)
        self.assertEqual(("earth science",), by_pair[("ちがく", "地学")].glosses)
        self.assertTrue(by_pair[("たかい", "高い")].colloquial_only)
        self.assertNotIn(("かんようく", "慣用句"), by_pair)
        self.assertIn(("はし", "橋"), by_pair)

    def test_ninjal_membership_rescues_unranked_noncommon_surface(self):
        ninjal = {"rokusyutaisyo.csv": "見出し,表記\nちがく,地学\n".encode("cp932")}
        payloads = build_payloads(
            JM_DICT_FIXTURE,
            b"fixture attribution\n",
            b"fixture license\n",
            wordfreq_fixture(["食べる", "たべる", "高い", "たかい"]),
            ninjal_sources=ninjal,
            blocked_words=set(),
            verify_source=False,
            minimum_pairs=0,
        )
        words = payloads[WORD_FILE].decode().splitlines()
        readings = payloads[READINGS_FILE].decode().splitlines()
        self.assertIn("地学", words)
        self.assertIn("ちがく\t地学", readings)
        self.assertNotIn("慣用句", "\n".join(words))

    def test_topical_science_fallback_adds_unranked_attested_word_and_reports_it(self):
        payloads = build_payloads(
            JM_DICT_FIXTURE,
            b"fixture attribution\n",
            b"fixture license\n",
            wordfreq_fixture(["食べる", "高い"]),
            blocked_words=set(),
            verify_source=False,
            minimum_pairs=0,
            target_words=3,
        )
        words = payloads[WORD_FILE].decode().splitlines()
        readings = payloads[READINGS_FILE].decode().splitlines()
        manifest = json.loads(payloads["manifest.json"])

        self.assertEqual(3, len(words))
        self.assertIn("地学", words)
        self.assertIn("ちがく\t地学", readings)
        self.assertEqual(1, manifest["selection"]["selected_topical_fallback_only_surface_forms"])
        self.assertEqual(1, manifest["selection"]["selected_unranked_source_fallback_surface_forms"])
        self.assertEqual(1, manifest["selection"]["coverage"]["science"]["selected"])

    def test_common_reading_does_not_promote_noncommon_kanji_surface(self):
        source = JM_DICT_FIXTURE.decode("utf-8").replace(
            "</JMdict>",
            """  <entry><k_ele><keb>珍字</keb></k_ele>
            <r_ele><reb>ネコ</reb><re_pri>ichi1</re_pri></r_ele>
            <sense><pos>&n;</pos><gloss>rare spelling</gloss></sense></entry>
            <entry><r_ele><reb>ネコ</reb><re_pri>ichi1</re_pri><re_nokanji/></r_ele>
            <sense><pos>&n;</pos><gloss>cat</gloss></sense></entry>
            </JMdict>""",
        ).encode("utf-8")
        payloads = build_payloads(
            source,
            b"fixture attribution\n",
            b"fixture license\n",
            wordfreq_fixture(["ねこ"]),
            blocked_words=set(),
            verify_source=False,
            minimum_pairs=0,
            target_words=None,
        )
        words = payloads[WORD_FILE].decode().splitlines()
        readings = payloads[READINGS_FILE].decode().splitlines()

        self.assertNotIn("ねこ", words)
        self.assertFalse(any(line.endswith("\tねこ") for line in readings))
        self.assertNotIn("珍字", words)
        self.assertFalse(any(line.endswith("\t珍字") for line in readings))
        self.assertEqual(1, json.loads(payloads["manifest.json"])["selection"]["excluded_candidate_surfaces_without_kanji"])

    def test_inflections_read_pos_from_official_xml(self):
        tsv, stats = build_inflections(
            "たべる\t食べる\n".encode(),
            JM_DICT_FIXTURE,
            blocked_words=set(),
            verify_source=False,
        )
        forms = set(map(tuple, (line.split("\t") for line in tsv.decode().splitlines())))
        self.assertIn(("たべない", "食べない"), forms)
        self.assertIn(("たべました", "食べました"), forms)
        self.assertEqual("JMdict_e-xml", stats["source_format"])
        self.assertEqual(0, stats["missing_pos_pairs"])


if __name__ == "__main__":
    unittest.main()
