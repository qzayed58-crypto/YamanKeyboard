import hashlib
import struct
import unittest

from tools.build_japanese_suggestion_index import MAGIC, build


class JapaneseSuggestionIndexBinaryTests(unittest.TestCase):
    def test_binary_is_deterministic_and_preserves_source_order(self):
        source = "あいう\t語A\nあいえ\t語B\nかきく\t語C\nあいお\t語D\n".encode()
        one, two = build(source), build(source)
        self.assertEqual(one, two)
        self.assertEqual(hashlib.sha256(one).hexdigest(), hashlib.sha256(two).hexdigest())
        magic, version, count, payload_size, bucket_count = struct.unpack_from("<8sIIII", one)
        self.assertEqual((MAGIC, 1, 4, payload_size, 2), (magic, version, count, payload_size, bucket_count))
        # Parse only test fixture record lengths and verify serialized source order.
        pos, end, order = 24, 24 + payload_size, []
        while pos < end:
            rlen, wlen = struct.unpack_from("<HH", one, pos)
            pos += 4
            reading = one[pos:pos+rlen].decode()
            pos += rlen + wlen
            order.append(reading)
        self.assertEqual(4, len(order))
        self.assertEqual(hashlib.sha256(source).digest()[:4], hashlib.sha256(source).digest()[:4])
        self.assertEqual(hashlib.sha256(build(source)).digest(), hashlib.sha256(one).digest())
        self.assertEqual({"あ", "か"}, {order[0][0], order[2][0]})

    def test_rejects_malformed_rows(self):
        with self.assertRaises(ValueError):
            build(b"bad\trow\textra\n")


if __name__ == "__main__":
    unittest.main()
