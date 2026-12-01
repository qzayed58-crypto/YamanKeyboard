import gzip, hashlib, io, json, tempfile, unittest
from pathlib import Path
from zipfile import ZipFile
import msgpack
from tools import build_chinese_language_pack as b

CEDICT = """##nameCC-CEDICT\n好|好|hao3|good\n行|行|xing2|to go\n行|行|hang2|profession\n學校|学校|xue2 xiao4|school\n坏|壞|nu:ai4|bad\n混合A|混合|hun4 he2|bad mixed\n""".encode()
def wf(words):
    buckets = [[""], ["学校"], ["好"], ["行"], ["學校"], ["坏"], ["壞"]]
    buckets[0] = []
    for word in words:
        while len(buckets) <= words.index(word) + 1: buckets.append([])
        buckets[words.index(word) + 1].append(word)
    raw = msgpack.packb([{"format":"cB","version":1}] + buckets, use_bin_type=True)
    return gzip.compress(raw, mtime=0)

class ChinesePackTest(unittest.TestCase):
    def test_pinyin_normalization(self):
        self.assertEqual("nue", b.normalize_pinyin("nǚe4"))
        self.assertEqual("nuai", b.normalize_pinyin("nü:ǎi4"))
        self.assertEqual("xuexiao", b.normalize_pinyin("xué xiào"))
    def test_parse_cedict_discards_tab_delimited_gloss_after_pinyin(self):
        data = "吗|嗎|ma5\t吗, 嗎<br>ma<br>- particle\n你好|你好|ni3 hao3\thello\n".encode()
        self.assertEqual([("吗", "嗎", "ma5"), ("你好", "你好", "ni3 hao3")], b.parse_cedict(data))
    def test_parse_filters_mixed_and_retains_variants_and_homophones(self):
        payload = b.build_payloads(CEDICT, wf(["学校", "好", "行", "學校", "坏", "壞"]), blocked_words={"好"}, blocked_fragments=set())
        words = payload["chinese_words.txt"].decode().splitlines()
        tsv = payload["chinese_pinyin.tsv"].decode().splitlines()
        self.assertNotIn("好", words)
        self.assertNotIn("混合A", words)
        self.assertIn("学校", words); self.assertIn("學校", words)
        self.assertIn("行\txing2", tsv); self.assertIn("行\thang2", tsv)
        self.assertIn("坏\tnu:ai4", tsv); self.assertIn("壞\tnu:ai4", tsv)
        self.assertFalse(any("good" in line or "school" in line for line in payload["chinese_pinyin.tsv"].decode().splitlines()))
    def test_source_checksum_and_manifest(self):
        self.assertEqual(b.CEDICT_BYTES, 17756698)
        self.assertEqual(len(b.CEDICT_SHA256), 64)
        with self.assertRaises(ValueError): b._checked(b"wrong", b.CEDICT_SHA256, "test", 1)
        payload = b.build_payloads(CEDICT, wf(["学校", "好", "行", "學校", "坏", "壞"]), blocked_words=set(), blocked_fragments=set())
        manifest = json.loads(payload["manifest.json"])
        self.assertEqual("2026-10-31", manifest["sources"][0]["snapshot"])
        self.assertEqual(b.sha256(payload["chinese_words.txt"]), manifest["files"]["chinese_words.txt"]["sha256"])
    def test_deterministic_archive_and_contents(self):
        with tempfile.TemporaryDirectory() as d:
            a, c = Path(d)/"a.zip", Path(d)/"c.zip"
            self.assertEqual(b.build_archive(a, cedict_data=CEDICT, wordfreq_data=wf(["学校", "好", "行", "學校", "坏", "壞"])), b.build_archive(c, cedict_data=CEDICT, wordfreq_data=wf(["学校", "好", "行", "學校", "坏", "壞"])))
            self.assertEqual(a.read_bytes(), c.read_bytes())
            with ZipFile(a) as z:
                self.assertIsNone(z.testzip())
                self.assertEqual(sorted(["LICENSE-CC-BY-SA-4.0.txt", "NOTICE.txt", "chinese_pinyin.tsv", "chinese_words.txt", "manifest.json"]), sorted(z.namelist()))
                self.assertNotIn(b"good", z.read("chinese_pinyin.tsv")); self.assertNotIn(b"school", z.read("chinese_pinyin.tsv"))
                self.assertEqual((2020,1,1,0,0,0), z.infolist()[0].date_time)
if __name__ == "__main__": unittest.main()
