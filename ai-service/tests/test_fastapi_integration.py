import sys
import unittest
from pathlib import Path
from unittest.mock import patch

BASE_DIR = Path(__file__).resolve().parent.parent
sys.path.insert(0, str(BASE_DIR))

try:
    from fastapi.testclient import TestClient
    from app import main as ai_main
    FASTAPI_AVAILABLE = True
except ImportError:
    FASTAPI_AVAILABLE = False


def _fake_predict_task(task: str, processed_texts):
    results = []
    for text in processed_texts:
        is_bad = any(w in text for w in ("lừa đảo", "tệ", "xấu", "độc hại", "rác"))
        if task == "toxicity":
            label_id, label = (1, "TOXIC") if is_bad else (0, "NON-TOXIC")
            probs = {"NON-TOXIC": 0.05, "TOXIC": 0.95} if is_bad else {"NON-TOXIC": 0.98, "TOXIC": 0.02}
        elif task == "hate_speech":
            label_id, label = (1, "OFFENSIVE") if is_bad else (0, "CLEAN")
            probs = {"CLEAN": 0.10, "OFFENSIVE": 0.85, "HATE": 0.05} if is_bad else {"CLEAN": 0.97, "OFFENSIVE": 0.02, "HATE": 0.01}
        else:
            label_id, label = (0, "NEGATIVE") if is_bad else (2, "POSITIVE")
            probs = {"NEGATIVE": 0.96, "NEUTRAL": 0.03, "POSITIVE": 0.01} if is_bad else {"NEGATIVE": 0.01, "NEUTRAL": 0.02, "POSITIVE": 0.97}
        results.append({
            "label_id": label_id,
            "label": label,
            "confidence": max(probs.values()),
            "probabilities": probs,
        })
    return results


@unittest.skipUnless(FASTAPI_AVAILABLE, "Cần cài fastapi & httpx (pip install -r requirements.txt httpx) để chạy HTTP TestClient")
class TestFastApiIntegration(unittest.TestCase):
    """
    Integration Test Luồng G: Kiểm tra vòng đời HTTP thật qua FastAPI TestClient
    (Routing, CORS, Pydantic schemas.py validation, require_api_key, BATCH_SIZE slicing).
    """

    def setUp(self):
        self.load_patch = patch.object(ai_main.manager, "load_models", return_value=None)
        self.load_patch.start()
        ai_main.manager.models = {"toxicity": object(), "hate_speech": object(), "sentiment": object()}
        self.client = TestClient(ai_main.app)

    def tearDown(self):
        self.load_patch.stop()
        ai_main.manager.models.clear()

    def test_health_and_models_endpoints(self):
        """IT-AI-001: GET /health và GET /models qua FastAPI HTTP stack"""
        res_health = self.client.get("/health")
        self.assertEqual(res_health.status_code, 200)
        body_health = res_health.json()
        self.assertEqual(body_health["status"], "healthy")
        self.assertTrue(body_health["models"]["toxicity"])
        self.assertTrue(body_health["models"]["hate_speech"])
        self.assertTrue(body_health["models"]["sentiment"])
        self.assertGreater(body_health["teencode"]["total_terms"], 0)
        self.assertGreater(body_health["emoji"]["emoji_count"], 0)
        self.assertIn("segmenter", body_health)  # name/degraded/requested: để biết đang dùng VnCoreNLP hay pyvi

        res_models = self.client.get("/models")
        self.assertEqual(res_models.status_code, 200)
        tasks = [m["task"] for m in res_models.json()["models"]]
        self.assertEqual(tasks, ["toxicity", "hate_speech", "sentiment"])

    def test_predict_endpoint_and_pydantic_validation(self):
        """IT-AI-002: POST /predict hợp lệ trả 200 OK và text rỗng/quá dài trả 422"""
        with patch.object(ai_main.manager, "predict_task", side_effect=_fake_predict_task), \
             patch.object(ai_main, "API_KEY", None):
            ok_res = self.client.post("/predict", json={"text": "Sản phẩm rất tuyệt vời!"})
            self.assertEqual(ok_res.status_code, 200)
            data = ok_res.json()
            self.assertEqual(data["toxicity"]["label"], "NON-TOXIC")
            self.assertEqual(data["sentiment"]["label"], "POSITIVE")

            empty_res = self.client.post("/predict", json={"text": ""})
            self.assertEqual(empty_res.status_code, 422)

            too_long_res = self.client.post("/predict", json={"text": "a" * 20001})
            self.assertEqual(too_long_res.status_code, 422)

    def test_predict_batch_chunking(self):
        """IT-AI-003: POST /predict/batch chia nhỏ danh sách theo BATCH_SIZE=8"""
        comments = [{"id": f"c_{i}", "text": "bình luận tốt" if i % 2 == 0 else "hàng tệ"} for i in range(20)]

        with patch.object(ai_main.manager, "predict_task", side_effect=_fake_predict_task), \
             patch.object(ai_main, "BATCH_SIZE", 8), \
             patch.object(ai_main, "API_KEY", None), \
             patch.object(ai_main.manager, "predict_batch", wraps=ai_main.manager.predict_batch) as spy_batch:
            res = self.client.post("/predict/batch", json={"comments": comments})
            self.assertEqual(res.status_code, 200)
            body = res.json()
            self.assertEqual(body["total"], 20)
            self.assertEqual(len(body["predictions"]), 20)
            # 20 items chia lô size 8 -> 3 lần gọi (8 + 8 + 4)
            self.assertEqual(spy_batch.call_count, 3)

    def test_api_key_authentication(self):
        """IT-AI-004: Kiểm tra bảo mật X-API-Key trên POST /predict"""
        with patch.object(ai_main.manager, "predict_task", side_effect=_fake_predict_task), \
             patch.object(ai_main, "API_KEY", "secret-it-key"):
            no_key = self.client.post("/predict", json={"text": "hello"})
            self.assertEqual(no_key.status_code, 401)

            wrong_key = self.client.post("/predict", json={"text": "hello"}, headers={"X-API-Key": "bad"})
            self.assertEqual(wrong_key.status_code, 401)

            good_key = self.client.post("/predict", json={"text": "hello"}, headers={"X-API-Key": "secret-it-key"})
            self.assertEqual(good_key.status_code, 200)


if __name__ == "__main__":
    unittest.main()
