import hashlib, json, struct, unittest
from pathlib import Path
import sys
sys.path.insert(0, str(Path(__file__).resolve().parent))
from build_chinese_pinyin_index import build, HEADER, RECORD, MAGIC, VERSION, U32

ROOT = Path(__file__).resolve().parents[1]
ASSET = ROOT / "app/src/main/assets/language_packs/chinese"

class BinaryIndexTest(unittest.TestCase):
    def test_repeat_build_is_byte_identical_and_header_is_valid(self):
        source = "你\tni3\n尼\tni2\n".encode("utf-8")
        one, two = build(source), build(source)
        self.assertEqual(one, two, "binary output must be deterministic")
        magic, version, count = HEADER.unpack_from(one)[:3]
        self.assertEqual((MAGIC, VERSION, 2), (magic, version, count), "binary header mismatch")

    def test_binary_prefix_tones_and_context_source_records(self):
        raw = build("你\tni3\n好\thao3\n尼\tni2\n你好\tni3 hao3\n".encode())
        magic, version, count, offsets, metadata, records, metadata_len, records_len = HEADER.unpack_from(raw)
        self.assertEqual((MAGIC, VERSION, 4), (magic, version, count))
        positions = [U32.unpack_from(raw, offsets + 4*i)[0] for i in range(count+1)]
        rows = []
        for pos, end in zip(positions, positions[1:]):
            wl, rl = RECORD.unpack_from(raw, pos); payload=pos+RECORD.size
            rows.append((raw[payload:payload+wl].decode(), raw[payload+wl:payload+wl+rl].decode()))
            self.assertEqual(end, payload+wl+rl)
        self.assertTrue(any(reading.startswith("ni3") for _, reading in rows))
        self.assertTrue(any("hao3" in reading for _, reading in rows))
        self.assertIn(("你好", "ni3 hao3"), rows)
        self.assertEqual(records+records_len, len(raw))
        # Metadata includes precomputed letter/bigram and context posting tables.
        self.assertGreater(metadata_len, (26+676)*4)

    def test_each_hanzi_must_have_one_attested_tone_numbered_syllable(self):
        with self.assertRaises(ValueError):
            build("你好\tni3\n".encode())
        with self.assertRaises(ValueError):
            build("你好\tni3 hao3 le5\n".encode())

    def test_embedded_asset_matches_manifest_without_printing_content(self):
        data = (ASSET / "chinese_pinyin.bin").read_bytes()
        spec = json.loads((ASSET / "manifest.json").read_text(encoding="utf-8"))["files"]["chinese_pinyin.bin"]
        self.assertEqual(spec["bytes"], len(data), "binary byte count mismatch")
        self.assertEqual(spec["sha256"], hashlib.sha256(data).hexdigest(), "binary checksum mismatch")
        self.assertEqual(spec["entries"], HEADER.unpack_from(data, 0)[2], "binary prefix count mismatch")

if __name__ == "__main__": unittest.main()
