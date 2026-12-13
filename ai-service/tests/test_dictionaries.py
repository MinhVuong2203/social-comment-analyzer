import importlib.util
import json
import sys
import unittest
from pathlib import Path

BASE_DIR = Path(__file__).resolve().parent.parent
sys.path.insert(0, str(BASE_DIR))

from app.config import EMOJI_JSON_PATH, TEENCODE_JSON_PATH

TEENCODE_XLSX = BASE_DIR / "app" / "teencode.xlsx"
EMOJI_XLSX = BASE_DIR / "app" / "emoji.xlsx"


def _load_build_script():
    spec = importlib.util.spec_from_file_location("build_dictionaries", BASE_DIR / "scripts" / "build_dictionaries.py")
    module = importlib.util.module_from_spec(spec)
    spec.loader.exec_module(module)
    return module


class TestDictionariesInSyncWithExcel(unittest.TestCase):
    """app/data/*.json phải khớp app/*.xlsx. Sửa xlsx xong nhớ chạy: python scripts/build_dictionaries.py"""

    @classmethod
    def setUpClass(cls):
        cls.build = _load_build_script()

    @unittest.skipUnless(TEENCODE_XLSX.exists(), "không có app/teencode.xlsx")
    def test_teencode_json_matches_xlsx(self):
        expected, _ = self.build.make_teencode_json(TEENCODE_XLSX)
        actual = json.loads(TEENCODE_JSON_PATH.read_text(encoding="utf-8"))
        self.assertEqual(actual, expected, "teencode.json lệch xlsx -> chạy python scripts/build_dictionaries.py")

    @unittest.skipUnless(EMOJI_XLSX.exists(), "không có app/emoji.xlsx")
    def test_emoji_json_matches_xlsx(self):
        expected = self.build.make_emoji_json(EMOJI_XLSX)
        actual = json.loads(EMOJI_JSON_PATH.read_text(encoding="utf-8"))
        self.assertEqual(actual, expected, "emoji.json lệch xlsx -> chạy python scripts/build_dictionaries.py")


class TestParsingRules(unittest.TestCase):
    """Quy tắc đọc xlsx phải giống notebook (load_teencode_file / load_emoji_file)."""

    @classmethod
    def setUpClass(cls):
        cls.build = _load_build_script()

    def test_normalized_value_prefers_vietnamese_alternative_and_strips_notes(self):
        parse = self.build.parse_normalized
        self.assertEqual(parse("với ơi (nhấn)"), "với ơi")
        self.assertEqual(parse("xin chào / cười"), "xin chào")
        self.assertEqual(parse("OK / được rồi"), "được rồi")  # ưu tiên vế có dấu tiếng Việt
        self.assertEqual(parse("Facebook"), "facebook")  # hạ chữ đầu khi phần còn lại không có chữ hoa
        self.assertEqual(parse("iPhone"), "iPhone")

    def test_emoji_variation_selectors_are_ignored(self):
        self.assertEqual(self.build.emoji_base("❤️"), "❤")
        self.assertEqual(self.build.emoji_base("👍🏽"), "👍")

    def test_json_has_expected_shape(self):
        tc = json.loads(TEENCODE_JSON_PATH.read_text(encoding="utf-8"))
        self.assertTrue(all(" " not in k for k in tc["single_words"]))
        self.assertTrue(all(" " in k for k in tc["multi_words"]))
        for excluded in tc["_meta"]["excluded_keys"]:
            self.assertNotIn(excluded, tc["single_words"])
            self.assertNotIn(excluded, tc["multi_words"])
        em = json.loads(EMOJI_JSON_PATH.read_text(encoding="utf-8"))
        self.assertTrue(all(not k.isascii() for k in em["emoji"]))
        self.assertTrue(all(k.isascii() for k in em["emoticon"]))


if __name__ == "__main__":
    unittest.main()
