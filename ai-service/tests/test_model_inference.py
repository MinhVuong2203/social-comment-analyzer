"""
Kiểm thử luồng nạp + suy luận thật (không mock predict_task) với model nhỏ ngẫu nhiên.

Model tham chiếu được lấy NGUYÊN VĂN từ notebook huấn luyện (class PhoBERTMultiTaskClassifier), lưu theo
đúng cách `save_best_model()` của notebook, rồi nạp bằng ModelManager của ai-service. Nhờ vậy nếu kiến trúc
trong notebook hoặc trong ai-service bị sửa lệch nhau, test sẽ báo ngay.
"""
import json
import shutil
import sys
import tempfile
import unittest
from pathlib import Path
from unittest.mock import patch

BASE_DIR = Path(__file__).resolve().parent.parent
sys.path.insert(0, str(BASE_DIR))

try:
    import numpy as np
    import torch
    import torch.nn as nn
    from transformers import AutoConfig, AutoModel, RobertaConfig
    from transformers.modeling_outputs import SequenceClassifierOutput

    TORCH_AVAILABLE = True
except ImportError:
    TORCH_AVAILABLE = False

from app import model_manager as mm
from app import preprocessing as P
from app import segmenter
from app.config import LABELS, TASK_CONFIG

NOTEBOOK = BASE_DIR / "colab" / "Project1_social_comment_analyzer.ipynb"
VOCAB = 100


def _load_notebook_model_class():
    """Lấy class PhoBERTMultiTaskClassifier (kèm AttentionPooling) từ notebook."""
    nb = json.loads(NOTEBOOK.read_text(encoding="utf-8"))
    for cell in nb["cells"]:
        src = "".join(cell["source"])
        if cell["cell_type"] == "code" and "class PhoBERTMultiTaskClassifier" in src:
            body = src[src.index("class AttentionPooling"): src.index("class LLRDMultiTaskTrainer")]
            ns = {
                "nn": nn, "torch": torch, "AutoModel": AutoModel, "AutoConfig": AutoConfig,
                "SequenceClassifierOutput": SequenceClassifierOutput,
            }
            exec(body, ns)
            return ns["PhoBERTMultiTaskClassifier"]
    raise RuntimeError("Không tìm thấy PhoBERTMultiTaskClassifier trong notebook")


class StubTokenizer:
    """Tokenizer giả, xác định: mỗi từ -> một id trong [4, VOCAB). Không cần file vocab/bpe."""
    pad_token_id = 1

    def __call__(self, texts, truncation=False, add_special_tokens=True):
        ids = [[0] + [4 + sum(map(ord, w)) % (VOCAB - 4) for w in t.split()] + [2] for t in texts]
        return {"input_ids": ids}


def _tiny_config():
    return RobertaConfig(
        vocab_size=VOCAB, hidden_size=32, num_hidden_layers=2, num_attention_heads=2, intermediate_size=64,
        max_position_embeddings=258, type_vocab_size=1, pad_token_id=1, bos_token_id=0, eos_token_id=2,
    )


@unittest.skipUnless(TORCH_AVAILABLE and NOTEBOOK.exists(), "cần torch + transformers và notebook huấn luyện")
class TestModelInference(unittest.TestCase):
    BIAS = {"toxicity": [0.0, 2.5], "hate_speech": [0.0, 3.0, -3.0], "sentiment": [0.0, 0.0, 0.0]}

    @classmethod
    def setUpClass(cls):
        segmenter.reset_segmenter()
        P.segment_vietnamese.cache_clear()
        segmenter.init_segmenter("pyvi")
        cls.tmp = Path(tempfile.mkdtemp(prefix="sca_models_"))
        cls.ref = {}
        RefModel = _load_notebook_model_class()
        torch.manual_seed(0)
        for task, labels in LABELS.items():
            names = [labels[i] for i in sorted(labels)]
            use_aux = task == "toxicity"
            model = RefModel(
                "unused", num_labels=len(names), num_aux_labels=2 if use_aux else 0, use_aux=use_aux,
                class_weights=torch.ones(len(names)), aux_weights=torch.ones(2) if use_aux else None,
                pretrained=False, config=_tiny_config(),
            )
            for p in model.parameters():  # trọng số ngẫu nhiên đủ lớn để các nhãn khác nhau
                if p.dim() > 1:
                    nn.init.normal_(p, std=0.5)
            model.eval()
            cls.ref[task] = model
            cls._write_model_dir(task, model, names, use_aux)

    @classmethod
    def _write_model_dir(cls, task, model, names, use_aux):
        d = cls.tmp / task
        d.mkdir()
        # Giống save_best_model() của notebook
        torch.save(model.state_dict(), d / "pytorch_model.bin")
        model.config.save_pretrained(d)
        meta = {
            "task": task, "seed": 42, "dev_macro_f1": 0.8, "model_name": "vinai/phobert-base-v2",
            "class_names": names, "num_aux": 2 if use_aux else 0,
            "max_length": 16, "truncation": "head_tail", "head_tail_ratio": 0.25,
            "use_teencode": True, "use_emoji": True, "class_bias": cls.BIAS[task],
        }
        (d / "task_meta.json").write_text(json.dumps(meta), encoding="utf-8")

    @classmethod
    def tearDownClass(cls):
        shutil.rmtree(cls.tmp, ignore_errors=True)
        segmenter.reset_segmenter()
        P.segment_vietnamese.cache_clear()

    # ---------------------------------------------------------------- helpers
    def _manager(self, root=None):
        root = root or self.tmp
        paths = {t: root / t for t in LABELS}
        patches = [
            patch.object(mm, "MODEL_PATHS", paths),
            patch.object(mm.ModelManager, "_load_tokenizer", staticmethod(lambda path: StubTokenizer())),
        ]
        for p in patches:
            p.start()
            self.addCleanup(p.stop)
        manager = mm.ModelManager()
        manager.load_models()
        return manager

    def _reference(self, manager, task, text):
        """Đường suy luận của notebook (predict_comment) trên cùng văn bản đã chuẩn bị."""
        rt = manager.runtimes[task]
        ids = torch.tensor(manager.tokenizers[task]([manager.prepare_text(task, text)])["input_ids"])
        head = max(1, int(rt.max_length * 0.25))
        if ids.shape[1] > rt.max_length:
            ids = torch.cat([ids[:, :head], ids[:, -(rt.max_length - head):]], dim=1)
        with torch.no_grad():
            logits = self.ref[task](input_ids=ids, attention_mask=torch.ones_like(ids)).logits.float().numpy()[0]
        probs = np.exp(logits - logits.max())
        probs /= probs.sum()
        return int(np.argmax(np.log(np.clip(probs, 1e-12, 1.0)) + np.array(rt.class_bias))), probs

    # ---------------------------------------------------------------- tests
    def test_loads_all_three_models_with_meta(self):
        manager = self._manager()
        self.assertEqual(set(manager.models), set(LABELS))
        self.assertEqual(manager.runtimes["toxicity"].max_length, 16)
        self.assertEqual(manager.runtimes["hate_speech"].class_bias.tolist(), [0.0, 3.0, -3.0])
        self.assertTrue(manager.runtimes["sentiment"].preprocessing["vsfc_decode"])

    def test_predictions_match_notebook_reference_single_and_batch(self):
        manager = self._manager()
        texts = [
            "Thầy dạy dễ hiểu nhiệt tình",
            "đúng là lũ ngu nói mãi không hiểu",
            "ok",
            "từ " * 60 + "cuối cùng rất tệ",  # dài hơn max_length -> cắt head+tail
        ]
        batch = manager.predict_batch([{"id": str(i), "text": t} for i, t in enumerate(texts)])
        for i, text in enumerate(texts):
            single = manager.predict_single(text)
            for task in LABELS:
                pred, probs = self._reference(manager, task, text)
                for got in (single[task], batch[i][task]):
                    self.assertEqual(got["label_id"], pred, f"{task} / {text[:20]}")
                    self.assertEqual(got["label"], LABELS[task][pred])
                    for j, name in enumerate(LABELS[task].values()):
                        self.assertAlmostEqual(got["probabilities"][name], float(probs[j]), places=4)
                    self.assertAlmostEqual(sum(got["probabilities"].values()), 1.0, places=5)
                    self.assertAlmostEqual(got["confidence"], float(probs[pred]), places=4)

    def test_batch_results_do_not_depend_on_padding(self):
        """Câu ngắn dự đoán trong batch cùng câu dài (bị pad) phải ra cùng kết quả khi dự đoán một mình."""
        manager = self._manager()
        short, long_ = "tốt lắm", "từ " * 12
        alone = manager.predict_batch([{"id": "a", "text": short}])[0]
        padded = manager.predict_batch([{"id": "a", "text": short}, {"id": "b", "text": long_}])[0]
        for task in LABELS:
            self.assertEqual(alone[task]["label_id"], padded[task]["label_id"])
            for name, p in alone[task]["probabilities"].items():
                self.assertAlmostEqual(p, padded[task]["probabilities"][name], places=5)

    def test_class_bias_changes_label_but_not_probabilities(self):
        manager = self._manager()
        prepared = manager.prepare_text("hate_speech", "đúng là lũ ngu")
        manager.runtimes["hate_speech"].class_bias = np.zeros(3)
        plain = manager.predict_task("hate_speech", [prepared])[0]
        self.assertEqual(plain["label_id"], int(np.argmax(list(plain["probabilities"].values()))))

        manager.runtimes["hate_speech"].class_bias = np.array([0.0, 1e3, 0.0])  # áp đảo mọi logit
        biased = manager.predict_task("hate_speech", [prepared])[0]
        self.assertEqual(biased["label_id"], 1)
        self.assertEqual(biased["label"], "OFFENSIVE")
        self.assertEqual(biased["probabilities"], plain["probabilities"])  # bias chỉ ảnh hưởng nhãn, không đổi xác suất
        self.assertAlmostEqual(biased["confidence"], plain["probabilities"]["OFFENSIVE"])

    def test_head_tail_truncation(self):
        manager = self._manager()
        manager.runtimes["toxicity"].max_length = 10
        text = " ".join(f"w{i}" for i in range(40))
        ids, mask = manager._encode("toxicity", [manager.prepare_text("toxicity", text)])
        full = StubTokenizer()([manager.prepare_text("toxicity", text)])["input_ids"][0]
        head = max(1, int(10 * 0.25))
        self.assertEqual(ids.shape, (1, 10))
        self.assertEqual(ids[0].tolist(), full[:head] + full[-(10 - head):])
        self.assertEqual(ids[0, -1].item(), 2)  # vẫn kết thúc bằng </s>
        self.assertEqual(int(mask.sum()), 10)

    def test_rejects_state_dict_that_does_not_match_architecture(self):
        root = Path(tempfile.mkdtemp(prefix="sca_bad_"))
        self.addCleanup(shutil.rmtree, root, True)
        for task in LABELS:
            shutil.copytree(self.tmp / task, root / task)
        bad = root / "sentiment" / "pytorch_model.bin"
        state = torch.load(bad, map_location="cpu", weights_only=True)
        state.pop("cls_head.weight")
        torch.save(state, bad)
        with self.assertRaises(RuntimeError) as ctx:
            self._manager(root)
        self.assertIn("cls_head.weight", str(ctx.exception))

    def test_rejects_model_dir_without_task_meta(self):
        root = Path(tempfile.mkdtemp(prefix="sca_legacy_"))
        self.addCleanup(shutil.rmtree, root, True)
        for task in LABELS:
            shutil.copytree(self.tmp / task, root / task)
        (root / "toxicity" / "task_meta.json").unlink()
        with self.assertRaises(FileNotFoundError) as ctx:
            self._manager(root)
        self.assertIn("task_meta.json", str(ctx.exception))

    def test_rejects_labels_that_break_the_system_contract(self):
        root = Path(tempfile.mkdtemp(prefix="sca_labels_"))
        self.addCleanup(shutil.rmtree, root, True)
        for task in LABELS:
            shutil.copytree(self.tmp / task, root / task)
        meta_path = root / "hate_speech" / "task_meta.json"
        meta = json.loads(meta_path.read_text(encoding="utf-8"))
        meta["class_names"] = ["CLEAN", "HATE", "OFFENSIVE"]  # sai thứ tự so với config.LABELS
        meta_path.write_text(json.dumps(meta), encoding="utf-8")
        with self.assertRaises(ValueError):
            self._manager(root)

    def test_defaults_are_used_when_meta_omits_optional_fields(self):
        root = Path(tempfile.mkdtemp(prefix="sca_defaults_"))
        self.addCleanup(shutil.rmtree, root, True)
        for task in LABELS:
            shutil.copytree(self.tmp / task, root / task)
        meta_path = root / "sentiment" / "task_meta.json"
        meta = json.loads(meta_path.read_text(encoding="utf-8"))
        for key in ("max_length", "truncation", "head_tail_ratio", "class_bias", "use_emoji"):
            meta.pop(key)
        meta_path.write_text(json.dumps(meta), encoding="utf-8")
        rt = self._manager(root).runtimes["sentiment"]
        self.assertEqual(rt.max_length, TASK_CONFIG["sentiment"]["max_length"])
        self.assertEqual(rt.class_bias.tolist(), [0.0, 0.0, 0.0])
        self.assertTrue(rt.use_emoji)


if __name__ == "__main__":
    unittest.main()
