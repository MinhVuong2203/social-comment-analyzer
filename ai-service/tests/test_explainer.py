import sys
import unittest
from pathlib import Path

BASE_DIR = Path(__file__).resolve().parent.parent
sys.path.insert(0, str(BASE_DIR))

from app.explainer import (
    _extract_tokens,
    _extract_normalizations,
    _remove_token,
    explain_prediction,
)


# --- Stub ModelManager ---
class _StubModelManager:
    def prepare_text(self, task: str, text: str) -> str:
        return (text or "").lower().strip()

    def predict_task(self, task: str, processed_texts):
        results = []
        for text in processed_texts:
            has_bad = any(w in text for w in ("ngu", "cút", "rác"))
            if task == "toxicity":
                tox_p = 0.91 if has_bad else 0.11
                lbl = "TOXIC" if tox_p >= 0.5 else "NON-TOXIC"
                results.append({
                    "label_id": 1 if lbl == "TOXIC" else 0,
                    "label": lbl,
                    "confidence": tox_p if lbl == "TOXIC" else 1.0 - tox_p,
                    "probabilities": {"NON-TOXIC": round(1.0 - tox_p, 4), "TOXIC": tox_p},
                })
            elif task == "hate_speech":
                hate_p = 0.85 if has_bad else 0.05
                lbl = "HATE" if hate_p >= 0.5 else "CLEAN"
                results.append({
                    "label_id": 2 if lbl == "HATE" else 0,
                    "label": lbl,
                    "confidence": hate_p if lbl == "HATE" else 0.90,
                    "probabilities": {"CLEAN": round(1.0 - hate_p, 4), "OFFENSIVE": 0.04, "HATE": hate_p},
                })
            else:
                neg_p = 0.88 if has_bad else 0.12
                lbl = "NEGATIVE" if neg_p >= 0.5 else "POSITIVE"
                results.append({
                    "label_id": 0 if lbl == "NEGATIVE" else 2,
                    "label": lbl,
                    "confidence": neg_p if lbl == "NEGATIVE" else 0.85,
                    "probabilities": {"NEGATIVE": neg_p, "NEUTRAL": 0.08, "POSITIVE": round(1.0 - neg_p, 4)},
                })
        return results


class TestExplainerModule(unittest.TestCase):
    def test_extract_tokens_tracks_exact_offsets_and_punctuation(self):
        text = "Đồ ngu, thật tệ!"
        tokens = _extract_tokens(text)
        self.assertGreaterEqual(len(tokens), 4)
        self.assertEqual(text[tokens[1]["start"]:tokens[1]["end"]], "ngu,")
        self.assertTrue(tokens[1]["is_candidate"])

    def test_remove_token_builds_clean_variant(self):
        text = "Bài viết quá ngu"
        tokens = _extract_tokens(text)
        variant = _remove_token(text, tokens[-1]["start"], tokens[-1]["end"])
        self.assertEqual(variant, "Bài viết quá")

    def test_extract_normalizations_detects_teencode(self):
        items = _extract_normalizations("bài này ko hay lắm :((")
        originals = [it["original"].lower() for it in items]
        self.assertIn("ko", originals)

    def test_explain_prediction_identifies_high_impact_toxic_token(self):
        manager = _StubModelManager()
        result = explain_prediction(manager, "Nói thật quá ngu")

        self.assertEqual(result["method"], "phobert_occlusion")
        self.assertEqual(result["toxicity"]["label"], "TOXIC")
        top_tokens = result["toxicity"]["top_tokens"]
        self.assertTrue(len(top_tokens) > 0)
        self.assertEqual(top_tokens[0]["token"], "ngu")
        self.assertGreater(top_tokens[0]["score"], 0.5)
        self.assertIn("ngu", result["toxicity"]["summary"])

    def test_explain_prediction_clean_text_returns_non_toxic(self):
        manager = _StubModelManager()
        result = explain_prediction(manager, "Chia sẻ rất hữu ích và tích cực")

        self.assertEqual(result["toxicity"]["label"], "NON-TOXIC")
        self.assertEqual(result["hate_speech"]["label"], "CLEAN")
        self.assertEqual(result["sentiment"]["label"], "POSITIVE")


if __name__ == "__main__":
    unittest.main()
