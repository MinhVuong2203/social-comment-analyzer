import sys
import unittest
from pathlib import Path

# Thêm đường dẫn ai-service vào sys.path
BASE_DIR = Path(__file__).resolve().parent.parent
sys.path.insert(0, str(BASE_DIR))

from app import preprocessing as P
from app import segmenter
from app.preprocessing import (
    clean_text,
    get_emoji_stats,
    get_teencode_stats,
    prepare_text,
)


class TestCleanText(unittest.TestCase):
    """
    Kiểm thử tầng tiền xử lý văn bản (clean_text) - bản port của pipeline trong notebook huấn luyện.
    Pipeline phải giữ nguyên hành vi lúc train; xem colab/Project1_social_comment_analyzer.ipynb (Cell 5).
    """

    def test_teencode_single_word_replacement(self):
        """Thay thế teencode từ đơn phổ biến (ko -> không, dc -> được, cx -> cũng, thik -> thích)"""
        processed = clean_text("sp này dùng cx dc nhưng ko thik lắm", "sentiment")
        for word in ("không", "được", "thích", "cũng"):
            self.assertIn(word, processed)
        self.assertNotIn(" ko ", f" {processed} ")
        self.assertNotIn(" dc ", f" {processed} ")

    def test_teencode_multi_word_replacement(self):
        """Thay thế cụm teencode nhiều từ (hết nước chấm -> hết cách)"""
        self.assertEqual(clean_text("hết nước chấm luôn", "toxicity"), "hết cách luôn")

    def test_teencode_excluded_keys_are_kept(self):
        """Các khoá gây nhiễu (TEENCODE_EXCLUDE trong notebook) không được thay thế, vd 'vl', 'dm', 'bt'"""
        for key in ("vl", "dm", "bt", "lol"):
            self.assertNotIn(key, P.TEENCODE)
            self.assertEqual(clean_text(key, "hate_speech"), key)

    def test_teencode_switch_off(self):
        """use_teencode=False giữ nguyên teencode"""
        self.assertIn("ko", clean_text("ko thích", "sentiment", use_teencode=False))

    def test_url_and_email_removal(self):
        """Loại bỏ URL (http, https, www) và email"""
        processed = clean_text("Tham khảo https://threads.net/post/123 và www.google.com hay a@b.com nha ae", "toxicity")
        for junk in ("http", "www", "threads.net", "a@b.com"):
            self.assertNotIn(junk, processed)
        self.assertIn("anh em", processed)

    def test_html_entities_and_tags(self):
        self.assertEqual(clean_text("<b>tốt</b> &amp; đẹp", "hate_speech"), "tốt & đẹp")

    def test_allcaps_is_lowercased_but_mixed_case_is_kept(self):
        processed = clean_text("TUYỆT VỜI quá, iPhone Đẹp", "toxicity")
        self.assertIn("tuyệt vời", processed)
        self.assertIn("iPhone", processed)
        self.assertIn("Đẹp", processed)

    def test_repeated_characters_reduction(self):
        """Rút gọn một chữ cái lặp từ 3 lần trở lên (ngonnnn -> ngon, điiii -> đi).
        Giống notebook: chỉ gộp chuỗi cùng MỘT ký tự nên 'quáaaaa' (á + aaaa) -> 'quáa'."""
        processed = clean_text("Món này ngonnnn quáaaaa điiii", "hate_speech")
        self.assertEqual(processed, "Món này ngon quáa đi")

    def test_repeated_punctuation_reduction(self):
        """Gộp dấu câu lặp (???, !!!! -> ?, !) và tách dấu câu dính chữ"""
        processed = clean_text("Thật không vậy??? Quá đỉnh!!!!", "hate_speech")
        self.assertNotIn("???", processed)
        self.assertNotIn("!!!!", processed)
        self.assertEqual(processed, "Thật không vậy ? Quá đỉnh !")

    def test_laughter_is_normalized(self):
        # Tắt teencode để thấy bước chuẩn hoá tiếng cười (bật teencode thì 'haha' còn được đổi tiếp theo từ điển)
        self.assertEqual(clean_text("ha ha ha buồn cười quá", "hate_speech", use_teencode=False), "haha buồn cười quá")
        self.assertEqual(clean_text("kkkkkkk", "hate_speech", use_teencode=False), "kkk")

    def test_three_slash_slang(self):
        self.assertIn("ba que", clean_text("đồ 3/ ", "hate_speech"))
        self.assertIn("3/4", clean_text("được 3/4 rồi", "hate_speech"))

    def test_emoji_replaced_with_vietnamese(self):
        """Emoji Unicode -> tên tiếng Việt theo emoji.json; emoji giống nhau liền nhau chỉ giữ một lần"""
        expected = P.EMOJI_VI["😂"]
        self.assertEqual(clean_text("😂", "toxicity"), expected)
        self.assertEqual(clean_text("😂😂😂", "toxicity"), expected)
        self.assertEqual(clean_text("hay 😂 quá", "toxicity"), f"hay {expected} quá")

    def test_emoji_removed_when_disabled_or_unknown(self):
        self.assertEqual(clean_text("hay 😂 quá", "toxicity", use_emoji=False), "hay quá")
        self.assertNotIn("⭐", clean_text("tốt ⭐⭐⭐", "toxicity"))

    def test_emoticon_replaced_and_time_untouched(self):
        """Emoticon ASCII -> tiếng Việt, nhưng giờ giấc kiểu 8:30 không bị bắt nhầm"""
        self.assertEqual(clean_text(":D", "toxicity"), P.EMOTICON_VI[":d"])
        self.assertIn("8:30", clean_text("họp lúc 8:30 nhé", "toxicity"))

    def test_task_specific_split_glued_words(self):
        """Chỉ toxicity (ViCTSD) tách chữ dính do mất xuống dòng: 'bạnNgười' -> 'bạn Người'"""
        self.assertEqual(clean_text("bạnNgười", "toxicity"), "bạn Người")
        self.assertEqual(clean_text("bạnNgười", "hate_speech"), "bạnNgười")

    def test_task_specific_number_protection(self):
        """toxicity/sentiment giữ nguyên số thập phân 4.0, hate_speech thì tách dấu câu"""
        self.assertEqual(clean_text("điểm 4.0", "toxicity"), "điểm 4.0")
        self.assertEqual(clean_text("điểm 4.0", "hate_speech"), "điểm 4 . 0")

    def test_vsfc_symbols_only_decoded_for_sentiment(self):
        """Ký hiệu riêng của UIT-VSFC (wzjwz123 = tên giảng viên) chỉ được giải mã ở sentiment"""
        raw = "wzjwz123 dạy tốt"
        self.assertEqual(clean_text(raw, "sentiment"), "X dạy tốt")
        self.assertIn("wzjwz123", clean_text(raw, "hate_speech"))

    def test_options_override_task_defaults(self):
        self.assertEqual(clean_text("bạnNgười", "hate_speech", options={"split_glued": True}), "bạn Người")

    def test_empty_and_whitespace_input(self):
        """Xử lý văn bản rỗng, null, hoặc toàn khoảng trắng"""
        self.assertEqual(clean_text("", "toxicity"), "")
        self.assertEqual(clean_text("   ", "toxicity"), "")
        self.assertEqual(clean_text(None, "toxicity"), "")
        self.assertEqual(clean_text(12345, "toxicity"), "")

    def test_task_none_uses_generic_pipeline(self):
        self.assertEqual(clean_text("ko thích", None), "không thích")


class TestPrepareText(unittest.TestCase):
    """prepare_text = clean_text + tách từ. Dùng pyvi để test không cần Java."""

    @classmethod
    def setUpClass(cls):
        segmenter.reset_segmenter()
        P.segment_vietnamese.cache_clear()
        segmenter.init_segmenter("pyvi")

    @classmethod
    def tearDownClass(cls):
        segmenter.reset_segmenter()
        P.segment_vietnamese.cache_clear()

    def test_empty_text_becomes_dot(self):
        """Câu rỗng sau làm sạch được thay bằng '.', giống Dev/Test trong notebook"""
        self.assertEqual(prepare_text("", "toxicity"), ".")
        self.assertEqual(prepare_text("   ", "toxicity"), ".")

    def test_word_segmentation_joins_compounds(self):
        processed = prepare_text("Hà Nội là thủ đô của Việt Nam", "toxicity")
        self.assertIn("_", processed)

    def test_segmentation_is_cached_and_deterministic(self):
        a = prepare_text("sản phẩm rất tốt", "sentiment")
        b = prepare_text("sản phẩm rất tốt", "sentiment")
        self.assertEqual(a, b)


class TestDictionaryStats(unittest.TestCase):
    def test_teencode_stats(self):
        stats = get_teencode_stats()
        self.assertIsInstance(stats, dict)
        self.assertGreater(stats["single_words_count"], 0)
        self.assertGreater(stats["multi_words_count"], 0)
        self.assertEqual(stats["total_terms"], stats["single_words_count"] + stats["multi_words_count"])
        self.assertEqual(stats["total_terms"], len(P.TEENCODE))

    def test_emoji_stats(self):
        stats = get_emoji_stats()
        self.assertGreater(stats["emoji_count"], 0)
        self.assertGreater(stats["emoticon_count"], 0)


if __name__ == "__main__":
    unittest.main()
