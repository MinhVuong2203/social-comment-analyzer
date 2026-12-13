import json
import logging
from dataclasses import dataclass, field
from pathlib import Path
from typing import Any, Dict, List, Optional

import numpy as np

try:
    import torch
    from transformers import AutoTokenizer
except ImportError:  # cho phép import module khi chưa cài torch (vd. chỉ chạy test tiền xử lý)
    torch = None
    AutoTokenizer = None

from .config import LABELS, MAX_LENGTH, MODEL_PATHS, TASK_CONFIG
from . import preprocessing
from .preprocessing import prepare_text

logger = logging.getLogger("ai_service.model_manager")
logging.basicConfig(level=logging.INFO)


@dataclass
class TaskRuntime:
    """Cấu hình suy luận của một tác vụ (đọc từ task_meta.json do notebook xuất)."""
    class_names: List[str]
    max_length: int
    truncation: str
    head_tail_ratio: float
    use_teencode: bool
    use_emoji: bool
    class_bias: np.ndarray
    preprocessing: Dict[str, bool]
    info: Dict[str, Any] = field(default_factory=dict)


def dictionary_drift(task: str, meta: Dict[str, Any]) -> List[str]:
    """
    So từ điển đang chạy với từ điển lúc model được huấn luyện (task_meta.json do notebook xuất).
    Trả về danh sách cảnh báo; rỗng nếu khớp hoặc model không ghi dấu vết từ điển.
    """
    issues = []
    for key, current, label in (
        ("teencode_md5", preprocessing.TEENCODE_MD5, "teencode.xlsx"),
        ("emoji_md5", preprocessing.EMOJI_MD5, "emoji.xlsx"),
    ):
        trained = meta.get(key)
        if trained and current and trained != current:
            issues.append(f"{label} lúc train (md5 {trained}) khác từ điển của service (md5 {current})")
    trained_excl = meta.get("teencode_exclude")
    if trained_excl is not None and set(trained_excl) != set(preprocessing.TEENCODE_EXCLUDED):
        diff = sorted(set(trained_excl) ^ set(preprocessing.TEENCODE_EXCLUDED))
        issues.append(f"danh sách khoá teencode bị loại khác lúc train ({diff[:6]})")
    return [f"[{task}] {i}" for i in issues]


def _softmax(x: np.ndarray) -> np.ndarray:
    x = x - np.max(x, axis=-1, keepdims=True)
    e = np.exp(x)
    return e / np.sum(e, axis=-1, keepdims=True)


class ModelManager:
    """
    Quản lý việc nạp và suy luận 3 mô hình PhoBERT (toxicity, hate_speech, sentiment) do notebook
    colab/Project1_social_comment_analyzer.ipynb xuất ra. Mỗi thư mục models/<task>/ gồm:
        model.safetensors (hoặc pytorch_model.bin), config.json, task_meta.json, các file tokenizer.
    Mô hình được nạp một lần duy nhất vào bộ nhớ khi khởi động server.
    """

    def __init__(self):
        self.device = torch.device("cuda" if torch.cuda.is_available() else "cpu") if torch else "cpu"
        self.models: Dict[str, Any] = {}
        self.tokenizers: Dict[str, Any] = {}
        self.runtimes: Dict[str, TaskRuntime] = {}

    # ------------------------------------------------------------------ nạp model
    @staticmethod
    def _load_tokenizer(model_path: Path):
        # Notebook dùng use_fast=False (PhobertTokenizer đọc vocab.txt + bpe.codes)
        return AutoTokenizer.from_pretrained(str(model_path), use_fast=False)

    @staticmethod
    def _read_runtime(task: str, model_path: Path) -> TaskRuntime:
        meta_path = model_path / "task_meta.json"
        if not meta_path.exists():
            raise FileNotFoundError(
                f"Thiếu {meta_path}. Thư mục model '{task}' phải được xuất từ notebook "
                "Project1_social_comment_analyzer.ipynb (cell cuối: đóng gói zip cho ai-service), "
                "không dùng được model RobertaForSequenceClassification cũ."
            )
        with open(meta_path, "r", encoding="utf-8") as f:
            meta = json.load(f)

        defaults = TASK_CONFIG[task]
        expected = [LABELS[task][i] for i in sorted(LABELS[task])]
        class_names = meta.get("class_names", expected)
        if class_names != expected:
            raise ValueError(
                f"Nhãn của model '{task}' ({class_names}) khác hợp đồng nhãn của hệ thống ({expected}). "
                "Đổi nhãn phải sửa đồng bộ config.py, backend và frontend."
            )

        bias = meta.get("class_bias") or defaults["class_bias"] or [0.0] * len(class_names)
        if len(bias) != len(class_names):
            raise ValueError(f"class_bias của '{task}' có {len(bias)} phần tử, cần {len(class_names)}.")

        for issue in dictionary_drift(task, meta):
            logger.warning(
                "%s -> văn bản đưa vào model khác lúc huấn luyện. Chạy lại scripts/build_dictionaries.py "
                "với đúng file xlsx đã train (hoặc train lại model).", issue,
            )

        return TaskRuntime(
            class_names=class_names,
            max_length=min(int(meta.get("max_length", defaults["max_length"])), MAX_LENGTH),
            truncation=str(meta.get("truncation", defaults["truncation"])),
            head_tail_ratio=float(meta.get("head_tail_ratio", defaults["head_tail_ratio"])),
            use_teencode=bool(meta.get("use_teencode", defaults["use_teencode"])),
            use_emoji=bool(meta.get("use_emoji", defaults["use_emoji"])),
            class_bias=np.asarray(bias, dtype=np.float64),
            preprocessing={**defaults["preprocessing"], **meta.get("preprocessing", {})},
            info={k: meta[k] for k in ("seed", "dev_macro_f1", "model_name") if k in meta},
        )

    def load_models(self):
        from .classifier import build_classifier  # import muộn: cần torch + transformers
        from .segmenter import init_segmenter

        logger.info(f"Đang khởi động ModelManager trên thiết bị: {self.device}")
        init_segmenter()

        for task, model_path in MODEL_PATHS.items():
            if not model_path.exists():
                logger.warning(f"Không tìm thấy thư mục mô hình cho task '{task}' tại {model_path}")
                continue

            logger.info(f"Đang tải mô hình & tokenizer cho '{task}' từ {model_path}...")
            try:
                runtime = self._read_runtime(task, model_path)
                tokenizer = self._load_tokenizer(model_path)
                model = build_classifier(model_path, num_labels=len(runtime.class_names))
                model.to(self.device)
                model.eval()

                self.runtimes[task] = runtime
                self.tokenizers[task] = tokenizer
                self.models[task] = model
                logger.info(
                    f"Tải thành công mô hình '{task}' (max_length={runtime.max_length}, "
                    f"bias={runtime.class_bias.round(3).tolist()}, {runtime.info})."
                )
            except Exception as e:
                logger.error(f"Lỗi khi nạp mô hình '{task}': {e}", exc_info=True)
                raise e

        logger.info(f"Hoàn tất nạp {len(self.models)}/{len(MODEL_PATHS)} mô hình PhoBERT.")

    def unload(self):
        self.models.clear()
        self.tokenizers.clear()
        self.runtimes.clear()

    # ------------------------------------------------------------------ tiền xử lý
    def prepare_text(self, task: str, text: str) -> str:
        """Làm sạch + tách từ theo đúng cấu hình lúc train của `task`."""
        rt = self.runtimes.get(task)
        if rt is None:
            return prepare_text(text, task)
        return prepare_text(text, task, rt.use_teencode, rt.use_emoji, rt.preprocessing)

    # ------------------------------------------------------------------ suy luận
    def _encode(self, task: str, prepared_texts: List[str]):
        """Tokenize không cắt, rồi cắt kiểu head+tail với câu dài hơn max_length (khớp notebook: encode_texts)."""
        rt, tokenizer = self.runtimes[task], self.tokenizers[task]
        enc = tokenizer(list(prepared_texts), truncation=False, add_special_tokens=True)
        head = max(1, int(rt.max_length * rt.head_tail_ratio))
        seqs = []
        for ids in enc["input_ids"]:
            if len(ids) > rt.max_length:
                if rt.truncation == "head_tail":
                    ids = ids[:head] + ids[-(rt.max_length - head):]
                else:
                    ids = ids[:rt.max_length - 1] + ids[-1:]
            seqs.append(ids)

        pad_id = tokenizer.pad_token_id if tokenizer.pad_token_id is not None else 1
        width = max(len(s) for s in seqs)
        input_ids = torch.full((len(seqs), width), pad_id, dtype=torch.long)
        attention_mask = torch.zeros((len(seqs), width), dtype=torch.long)
        for i, s in enumerate(seqs):
            input_ids[i, :len(s)] = torch.tensor(s, dtype=torch.long)
            attention_mask[i, :len(s)] = 1
        return input_ids.to(self.device), attention_mask.to(self.device)

    def predict_task(self, task: str, processed_texts: List[str]) -> List[Dict[str, Any]]:
        """
        Dự đoán cho danh sách chuỗi ĐÃ qua `prepare_text(task, ...)` (đã làm sạch + tách từ).
        Nhãn = argmax(log(prob) + class_bias) như notebook; `probabilities`/`confidence` là xác suất softmax gốc.
        """
        if task not in self.models:
            raise ValueError(f"Mô hình cho tác vụ '{task}' chưa sẵn sàng hoặc không tồn tại.")

        rt, model = self.runtimes[task], self.models[task]
        input_ids, attention_mask = self._encode(task, processed_texts)

        with torch.no_grad():
            logits = model(input_ids, attention_mask).float().cpu().numpy()

        probs = _softmax(logits)
        adjusted = np.log(np.clip(probs, 1e-12, 1.0)) + rt.class_bias
        label_map = LABELS[task]

        results = []
        for row, pred in zip(probs, adjusted.argmax(axis=-1)):
            pred = int(pred)
            results.append({
                "label_id": pred,
                "label": label_map.get(pred, f"LABEL_{pred}"),
                "confidence": float(row[pred]),
                "probabilities": {label_map.get(i, f"LABEL_{i}"): float(p) for i, p in enumerate(row)},
            })
        return results

    def predict_single(self, text: str) -> Dict[str, Any]:
        """
        Phân tích 1 bình luận cho toàn bộ 3 tác vụ trong một lần gọi.
        Mỗi tác vụ có pipeline tiền xử lý riêng nên `processed_text` ở cấp ngoài là bản của tác vụ đầu tiên.
        """
        prepared = {task: self.prepare_text(task, text) for task in MODEL_PATHS}
        result = {
            "text": text,
            "processed_text": next(iter(prepared.values())),
        }
        for task in MODEL_PATHS:
            result[task] = self.predict_task(task, [prepared[task]])[0]
        return result

    def predict_batch(self, comments: List[Dict[str, str]]) -> List[Dict[str, Any]]:
        """
        Phân tích batch nhiều bình luận:
        Mỗi comment có {"id": "...", "text": "..."}
        """
        if not comments:
            return []

        prepared = {task: [self.prepare_text(task, c["text"]) for c in comments] for task in MODEL_PATHS}
        first_task = next(iter(MODEL_PATHS))

        output = [
            {
                "id": c["id"],
                "text": c["text"],
                "processed_text": prepared[first_task][idx],
            }
            for idx, c in enumerate(comments)
        ]

        # Chạy batch từng tác vụ để tận dụng vectorization của PyTorch
        for task in MODEL_PATHS:
            for idx, pred in enumerate(self.predict_task(task, prepared[task])):
                output[idx][task] = pred

        return output
