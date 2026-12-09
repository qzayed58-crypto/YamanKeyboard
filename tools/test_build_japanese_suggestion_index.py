import hashlib
import struct
import unittest

from tools.build_japanese_suggestion_index import MAGIC, VERSION, build, romanize


class JapaneseSuggestionIndexBinaryTests(unittest.TestCase):
    def test_binary_is_deterministic_and_preserves_source_order_in_both_indexes(self):
        source = "あいう\t語A\nあいえ\t語B\nかきく\t語C\nあいお\t語D\nまつ\t松\n".encode()
        one, two = build(source), build(source)
        self.assertEqual(one, two)
        self.assertEqual(hashlib.sha256(one).hexdigest(), hashlib.sha256(two).hexdigest())
        magic, version, count, payload_size, kana_bucket_count, romaji_bucket_count = struct.unpack_from("<8sIIIII", one)
        self.assertEqual((MAGIC, VERSION, 5, payload_size, 10, 13),
                         (magic, version, count, payload_size, kana_bucket_count, romaji_bucket_count))
        pos, end, readings, latin = 28, 28 + payload_size, [], []
        while pos < end:
            rlen, wlen, llen = struct.unpack_from("<HHH", one, pos)
            pos += 6
            readings.append(one[pos:pos + rlen].decode())
            pos += rlen + wlen
            latin.append(one[pos:pos + llen].decode("ascii"))
            pos += llen
        self.assertEqual(["あいう", "あいえ", "かきく", "あいお", "まつ"], readings)
        self.assertEqual(["aiu", "aie", "kakiku", "aio", "matsu"], latin)
        def decode_group(position, bucket_count):
            decoded = {}
            for _ in range(bucket_count):
                key_len, n = struct.unpack_from("<HI", one, position)
                position += 6
                key = one[position:position + key_len].decode()
                position += key_len
                ids, previous = [], 0
                while len(ids) < n:
                    delta, shift = 0, 0
                    while True:
                        byte = one[position]
                        position += 1
                        delta |= (byte & 0x7f) << shift
                        if byte < 0x80:
                            break
                        shift += 7
                    previous += delta
                    ids.append(previous)
                decoded[key] = ids
            return decoded, position
        kana, pos = decode_group(end, kana_bucket_count)
        romaji, pos = decode_group(pos, romaji_bucket_count)
        self.assertEqual(len(one), pos)
        self.assertEqual([0, 1, 3], kana["あい"])
        self.assertEqual([0], kana["あいう"])
        self.assertEqual([2], romaji["kak"])
        self.assertEqual([4], romaji["mats"])
        self.assertEqual(hashlib.sha256(build(source)).digest(), hashlib.sha256(one).digest())

    def test_romanization_uses_incremental_hepburn_spelling_and_handles_boundaries(self):
        self.assertEqual("nihon", romanize("にほん"))
        self.assertEqual("shinjuku", romanize("しんじゅく"))
        self.assertEqual("gakkou", romanize("がっこう"))
        self.assertEqual("shin'ai", romanize("しんあい"))
        self.assertEqual("koohii", romanize("こーひー"))

    def test_rejects_malformed_rows(self):
        with self.assertRaises(ValueError):
            build(b"bad\trow\textra\n")

    def test_rejects_surfaces_without_kanji(self):
        with self.assertRaisesRegex(ValueError, "at least one kanji"):
            build("あいう\tひらがな\n".encode())
        with self.assertRaisesRegex(ValueError, "at least one kanji"):
            build("あいう\t漢字\n".encode(), "ひらがな\tひらがな\n".encode())


if __name__ == "__main__":
    unittest.main()
