"""
Tách từ tiếng Việt cho PhoBERT.

Notebook huấn luyện tách từ bằng VnCoreNLP (py_vncorenlp, annotators=["wseg"]) rồi nối các câu bằng
khoảng trắng. Module này làm đúng như vậy. pyvi chỉ là phương án dự phòng: nó tách khác VnCoreNLP
nên độ chính xác của model sẽ giảm.
"""
import logging
import os
import re
import shutil
import tempfile
import threading
from pathlib import Path
from typing import Optional

from .config import SEGMENTER, VNCORENLP_DIR

logger = logging.getLogger("ai_service.segmenter")


class SegmenterUnavailable(RuntimeError):
    """Không khởi tạo được bộ tách từ được yêu cầu."""


_JAVA_SAFE_PATH = re.compile(r"^[A-Za-z0-9_\-./\\:]+$")  # ASCII, không khoảng trắng; cho phép "\" của Windows


def _java_safe_dir(save_dir: Path) -> Path:
    """
    VnCoreNLP (Java) dựng đường dẫn model từ URL của file .jar nên đường dẫn có khoảng trắng hoặc ký tự
    không phải ASCII (vd. thư mục "DAI HOC" trên Windows) bị mã hoá thành "%20" và nạp model thất bại
    ("wordsegmenter.rdr is not found"). Khi đó chép các file cần thiết (~28 MB) sang một thư mục có đường
    dẫn an toàn và dùng bản chép.
    """
    if _JAVA_SAFE_PATH.match(str(save_dir)):
        return save_dir

    needed = [Path("VnCoreNLP-1.2.jar"), Path("models/wordsegmenter/vi-vocab"), Path("models/wordsegmenter/wordsegmenter.rdr")]
    bases = [os.environ.get("PUBLIC"), os.environ.get("ProgramData"), "/tmp", tempfile.gettempdir()]
    for base in bases:
        if not base:
            continue
        target = Path(base) / "sca-vncorenlp"
        if not _JAVA_SAFE_PATH.match(str(target)):
            continue
        try:
            for rel in needed:
                src, dst = save_dir / rel, target / rel
                if not dst.exists() or dst.stat().st_size != src.stat().st_size:
                    dst.parent.mkdir(parents=True, exist_ok=True)
                    shutil.copyfile(src, dst)
            logger.warning(
                "Đường dẫn VnCoreNLP '%s' có ký tự Java không đọc được (khoảng trắng/không ASCII); dùng bản chép tại '%s'.",
                save_dir, target,
            )
            return target
        except OSError as e:
            logger.debug("Không chép được VnCoreNLP sang %s: %s", target, e)
    raise SegmenterUnavailable(
        f"Đường dẫn VnCoreNLP '{save_dir}' có khoảng trắng/ký tự không phải ASCII nên Java không nạp được model "
        "và không tìm được thư mục thay thế. Đặt VNCORENLP_DIR trỏ tới thư mục có đường dẫn thuần ASCII, không khoảng trắng."
    )


class VnCoreNLPSegmenter:
    name = "vncorenlp"
    degraded = False

    def __init__(self, save_dir: Path):
        jar = save_dir / "VnCoreNLP-1.2.jar"
        seg_model = save_dir / "models" / "wordsegmenter"
        if not jar.exists() or not seg_model.is_dir():
            raise SegmenterUnavailable(
                f"Thiếu VnCoreNLP tại {save_dir} (cần VnCoreNLP-1.2.jar và models/wordsegmenter). "
                "Chạy: python scripts/setup_vncorenlp.py"
            )
        try:
            import py_vncorenlp
        except ImportError as e:
            raise SegmenterUnavailable(
                "Chưa cài py_vncorenlp/pyjnius (pip install py_vncorenlp) hoặc thiếu Java (JDK/JRE >= 8)."
            ) from e
        save_dir = _java_safe_dir(save_dir)

        # py_vncorenlp tự os.chdir vào save_dir khi khởi tạo (Java nạp model theo đường dẫn tương đối)
        # nên phải khôi phục thư mục làm việc, giống notebook.
        old_cwd = os.getcwd()
        try:
            self._rdr = py_vncorenlp.VnCoreNLP(annotators=["wseg"], save_dir=str(save_dir).replace("\\", "/"))
        except Exception as e:
            raise SegmenterUnavailable(f"Khởi tạo VnCoreNLP thất bại: {e}") from e
        finally:
            os.chdir(old_cwd)
        # Annotator Java không được đảm bảo thread-safe; FastAPI chạy endpoint sync trong threadpool.
        self._lock = threading.Lock()

    def segment(self, text: str) -> str:
        with self._lock:
            sentences = self._rdr.word_segment(text)
        return " ".join(sentences) if isinstance(sentences, list) else str(sentences)


class PyViSegmenter:
    name = "pyvi"
    degraded = True

    def __init__(self):
        try:
            from pyvi import ViTokenizer
        except ImportError as e:
            raise SegmenterUnavailable("Chưa cài pyvi (pip install pyvi).") from e
        self._tokenize = ViTokenizer.tokenize

    def segment(self, text: str) -> str:
        return self._tokenize(text)


_segmenter = None
_init_lock = threading.Lock()


def init_segmenter(mode: Optional[str] = None):
    """Khởi tạo (một lần) và trả về bộ tách từ. Gọi ở lifespan để JVM khởi động trước request đầu tiên."""
    global _segmenter
    with _init_lock:
        if _segmenter is not None:
            return _segmenter
        mode = (mode or SEGMENTER).lower()
        if mode not in ("auto", "vncorenlp", "pyvi"):
            raise ValueError(f"AI_SEGMENTER không hợp lệ: '{mode}' (auto | vncorenlp | pyvi)")

        if mode == "pyvi":
            _segmenter = PyViSegmenter()
        elif mode == "vncorenlp":
            _segmenter = VnCoreNLPSegmenter(VNCORENLP_DIR)
        else:
            try:
                _segmenter = VnCoreNLPSegmenter(VNCORENLP_DIR)
            except SegmenterUnavailable as e:
                logger.warning(
                    "KHÔNG dùng được VnCoreNLP (%s). Tạm dùng pyvi: kết quả dự đoán sẽ lệch so với lúc huấn luyện. "
                    "Đặt AI_SEGMENTER=vncorenlp để bắt buộc.", e,
                )
                _segmenter = PyViSegmenter()
        logger.info("Bộ tách từ: %s%s", _segmenter.name, " (dự phòng, kém chính xác)" if _segmenter.degraded else "")
        return _segmenter


def get_segmenter():
    return _segmenter if _segmenter is not None else init_segmenter()


def reset_segmenter():
    """Chỉ dùng cho test."""
    global _segmenter
    with _init_lock:
        _segmenter = None


def segmenter_info() -> dict:
    s = _segmenter
    return {
        "name": s.name if s else None,
        "degraded": s.degraded if s else None,
        "requested": SEGMENTER,
    }
