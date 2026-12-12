from pathlib import Path
import os

BASE_DIR = Path(__file__).resolve().parent.parent
# Thư mục chứa models/<task>/ (giải nén từ ai_service_models.zip do notebook Colab xuất ra)
MODEL_DIR = Path(os.getenv("AI_MODEL_DIR", str(BASE_DIR / "models")))
DATA_DIR = BASE_DIR / "app" / "data"

# Từ điển tiền xử lý. Sinh từ app/teencode.xlsx + app/emoji.xlsx bằng:
#   python scripts/build_dictionaries.py
TEENCODE_JSON_PATH = Path(os.getenv("TEENCODE_JSON_PATH", str(DATA_DIR / "teencode.json")))
EMOJI_JSON_PATH = Path(os.getenv("EMOJI_JSON_PATH", str(DATA_DIR / "emoji.json")))

# ---------------------------------------------------------------------------
# Tách từ tiếng Việt
# Lúc train, notebook dùng VnCoreNLP (py_vncorenlp). Suy luận phải dùng đúng bộ tách từ đó,
# nếu không văn bản đưa vào PhoBERT sẽ lệch phân phối so với lúc huấn luyện.
#   AI_SEGMENTER = auto      : ưu tiên VnCoreNLP, không có thì cảnh báo và dùng pyvi (kém chính xác)
#                  vncorenlp : bắt buộc VnCoreNLP, thiếu thì service không khởi động
#                  pyvi      : chỉ dùng pyvi (dev/test nhanh, không cần Java)
# ---------------------------------------------------------------------------
SEGMENTER = os.getenv("AI_SEGMENTER", "auto").strip().lower()
# Thư mục chứa VnCoreNLP-1.2.jar và models/wordsegmenter (tải bằng scripts/setup_vncorenlp.py)
VNCORENLP_DIR = Path(os.getenv("VNCORENLP_DIR", str(BASE_DIR / "vncorenlp")))

# Trần độ dài chuỗi (PhoBERT có 258 vị trí, trừ 2 cho <s> và </s>).
MAX_LENGTH = 256
# Số bình luận đưa vào model mỗi lần: càng lớn càng tốn RAM.
BATCH_SIZE = int(os.getenv("AI_BATCH_SIZE", "8"))
# Không đặt thì các API dự đoán không yêu cầu key (dùng khi chạy local).
API_KEY = os.getenv("AI_SERVICE_API_KEY")

MODEL_PATHS = {
    "toxicity": MODEL_DIR / "toxicity",
    "hate_speech": MODEL_DIR / "hate_speech",
    "sentiment": MODEL_DIR / "sentiment",
}

LABELS = {
    "toxicity": {
        0: "NON-TOXIC",
        1: "TOXIC",
    },
    "hate_speech": {
        0: "CLEAN",
        1: "OFFENSIVE",
        2: "HATE",
    },
    "sentiment": {
        0: "NEGATIVE",
        1: "NEUTRAL",
        2: "POSITIVE",
    },
}

# Tên token thay cho tên giảng viên bị che trong UIT-VSFC (notebook: VSFC_NAME_TOKEN)
VSFC_NAME_TOKEN = "X"

# ---------------------------------------------------------------------------
# Cấu hình suy luận / tiền xử lý theo từng tác vụ.
# Sao y từ khối TASKS trong colab/Project1_social_comment_analyzer.ipynb (Cell 3).
# Mỗi model xuất từ notebook có kèm task_meta.json; các giá trị trong file đó (nếu có) sẽ ghi đè
# lên mặc định dưới đây, nên đây chỉ là giá trị dự phòng cho model xuất từ bản notebook cũ.
# ---------------------------------------------------------------------------
TASK_CONFIG = {
    "toxicity": {
        "max_length": 256,
        "truncation": "head_tail",
        "head_tail_ratio": 0.25,
        "use_teencode": True,
        "use_emoji": True,
        "class_bias": None,
        "preprocessing": {"protect_numbers": True, "vsfc_decode": False, "split_glued": True},
    },
    "hate_speech": {
        "max_length": 128,
        "truncation": "head_tail",
        "head_tail_ratio": 0.25,
        "use_teencode": True,
        "use_emoji": True,
        "class_bias": None,
        "preprocessing": {"protect_numbers": False, "vsfc_decode": False, "split_glued": False},
    },
    "sentiment": {
        "max_length": 128,
        "truncation": "head_tail",
        "head_tail_ratio": 0.25,
        "use_teencode": True,
        "use_emoji": True,
        "class_bias": None,
        "preprocessing": {"protect_numbers": True, "vsfc_decode": True, "split_glued": False},
    },
}

# Host & Port configuration
HOST = os.getenv("AI_SERVICE_HOST", "0.0.0.0")
PORT = int(os.getenv("AI_SERVICE_PORT", "8000"))
