"""
Tiền xử lý bình luận tiếng Việt cho PhoBERT.

Đây là bản port của pipeline `clean_text` + `segment_vietnamese` trong notebook huấn luyện
(colab/Project1_social_comment_analyzer.ipynb, Cell 5 và Cell 6). Mọi thay đổi ở đây phải đi cùng
thay đổi trong notebook (và train lại), nếu không văn bản lúc suy luận sẽ lệch so với lúc train.

Thứ tự các bước (quan trọng):
  1. HTML, Unicode NFC, [VSFC] giải mã ký hiệu riêng, xoá URL/email, [ViCTSD] tách câu dính
  2. "3/" -> "ba que"
  3. ALL-CAPS -> chữ thường, chuẩn hoá tiếng cười, rút gọn ký tự lặp
  4. emoticon ASCII -> tiếng Việt (emoji.json)
  5. teencode -> dạng chuẩn (teencode.json)
  6. emoji Unicode -> tiếng Việt (emoji.json)
  7. tách dấu câu dính chữ, gộp dấu câu lặp
  Sau cùng: tách từ bằng VnCoreNLP (xem segmenter.py).
"""
import html
import json
import logging
import re
import unicodedata
from collections import Counter
from functools import lru_cache
from pathlib import Path
from typing import Any, Dict, Mapping, Optional, Tuple

import emoji as emoji_lib

from .config import EMOJI_JSON_PATH, TASK_CONFIG, TEENCODE_JSON_PATH, VSFC_NAME_TOKEN
from .segmenter import get_segmenter

logger = logging.getLogger("ai_service.preprocessing")

# ---------------------------------------------------------------------------
# Từ điển (nạp từ JSON sinh bởi scripts/build_dictionaries.py)
# ---------------------------------------------------------------------------
TEENCODE: Dict[str, str] = {}
TEENCODE_RE: Optional[re.Pattern] = None
TEENCODE_SOURCE: str = ""
TEENCODE_MD5: Optional[str] = None  # mã băm teencode.xlsx đã dùng để sinh JSON
TEENCODE_EXCLUDED: frozenset = frozenset()
EMOJI_MD5: Optional[str] = None
EMOJI_VI: Dict[str, str] = {}
EMOTICON_VI: Dict[str, str] = {}
EMOTICON_RE: Optional[re.Pattern] = None
EMOJI_SOURCE: str = ""
EMOJI_UNMAPPED: Counter = Counter()


def _teencode_pattern(key: str) -> str:
    p = re.escape(key).replace(r"\ ", r"\s+")
    if not key[-1].isalnum():
        p += re.escape(key[-1]) + "*"
    return p


def _emoticon_pattern(k: str) -> str:
    p = re.escape(k)
    if not k[-1].isalnum():
        p += re.escape(k[-1]) + "*"  # ":)))" , ":((((" , "^^^^"
    pre = r"(?<!\w)" if k[0].isalnum() else r"(?<!\d)"  # không bắt giờ/tỉ lệ kiểu 8:30, 2:3
    post = r"(?!\w)" if k[-1].isalnum() else ""
    return pre + p + post


def _read_json(path: Path, what: str) -> dict:
    if not path.exists():
        raise RuntimeError(
            f"Không tìm thấy từ điển {what}: {path}. "
            "Sinh lại từ file xlsx bằng: python scripts/build_dictionaries.py"
        )
    with open(path, "r", encoding="utf-8") as f:
        return json.load(f)


def load_dictionaries() -> None:
    """Nạp (hoặc nạp lại) teencode.json và emoji.json vào bộ nhớ và biên dịch regex."""
    global TEENCODE, TEENCODE_RE, TEENCODE_SOURCE, TEENCODE_MD5, TEENCODE_EXCLUDED
    global EMOJI_VI, EMOTICON_VI, EMOTICON_RE, EMOJI_SOURCE, EMOJI_MD5

    tc = _read_json(TEENCODE_JSON_PATH, "teencode")
    mapping: Dict[str, str] = {}
    mapping.update(tc.get("single_words", {}))
    mapping.update(tc.get("multi_words", {}))
    TEENCODE = mapping
    TEENCODE_RE = (
        re.compile(
            r"(?<!\w)(?:" + "|".join(_teencode_pattern(k) for k in sorted(mapping, key=len, reverse=True)) + r")(?!\w)",
            re.IGNORECASE,
        )
        if mapping
        else None
    )
    tc_meta = tc.get("_meta", {})
    TEENCODE_MD5 = tc_meta.get("source_md5")
    TEENCODE_EXCLUDED = frozenset(tc_meta.get("excluded_keys", []))
    TEENCODE_SOURCE = f"json ({TEENCODE_JSON_PATH.name}, xlsx md5 {TEENCODE_MD5 or '?'})"

    em = _read_json(EMOJI_JSON_PATH, "emoji")
    EMOJI_VI = dict(em.get("emoji", {}))
    EMOTICON_VI = dict(em.get("emoticon", {}))
    EMOTICON_RE = (
        re.compile(
            "|".join(_emoticon_pattern(k) for k in sorted(EMOTICON_VI, key=len, reverse=True)), re.IGNORECASE
        )
        if EMOTICON_VI
        else None
    )
    EMOJI_MD5 = em.get("_meta", {}).get("source_md5")
    EMOJI_SOURCE = f"json ({EMOJI_JSON_PATH.name}, xlsx md5 {EMOJI_MD5 or '?'})"

    logger.info(
        "Đã nạp từ điển: %d teencode, %d emoji, %d emoticon.", len(TEENCODE), len(EMOJI_VI), len(EMOTICON_VI)
    )


def reload_teencode() -> None:
    """Nạp lại từ điển mà không cần restart service (giữ tên cũ để tương thích)."""
    load_dictionaries()


def get_teencode_stats() -> Dict[str, Any]:
    single = sum(1 for k in TEENCODE if not re.search(r"\s", k))
    return {
        "source": TEENCODE_SOURCE,
        "single_words_count": single,
        "multi_words_count": len(TEENCODE) - single,
        "total_terms": len(TEENCODE),
    }


def get_emoji_stats() -> Dict[str, Any]:
    return {
        "source": EMOJI_SOURCE,
        "emoji_count": len(EMOJI_VI),
        "emoticon_count": len(EMOTICON_VI),
    }


load_dictionaries()


# ---------------------------------------------------------------------------
# Các quy tắc làm sạch
# ---------------------------------------------------------------------------
LAUGH_RULES = [
    (re.compile(r"(?<!\w)k{3,}(?!\w)", re.IGNORECASE), "kkk"),
    (re.compile(r"(?<!\w)h[aá](?:\s?h[aá])+h?(?!\w)", re.IGNORECASE), "haha"),
    (re.compile(r"(?<!\w)hi(?:\s?hi)+i*(?!\w)", re.IGNORECASE), "hihi"),
    (re.compile(r"(?<!\w)he(?:\s?he)+(?!\w)", re.IGNORECASE), "hehe"),
    (re.compile(r"(?<!\w)ka(?:ka)+a*(?!\w)", re.IGNORECASE), "kaka"),
]

_EMOJI_MOD_RE = re.compile("[︎️\U0001F3FB-\U0001F3FF‍♀♂]")


def _emoji_base(e: str) -> str:
    return _EMOJI_MOD_RE.sub("", str(e).strip()) or str(e).strip()


def _teencode_sub(m: re.Match) -> str:
    key = re.sub(r"\s+", " ", m.group()).lower()
    while key and key not in TEENCODE:
        key = key[:-1]
    return TEENCODE.get(key, m.group())


def _emoticon_sub(m: re.Match) -> str:
    key = m.group().lower()
    while key and key not in EMOTICON_VI:
        key = key[:-1]
    return f" {EMOTICON_VI[key]} " if key else m.group()


def _lower_allcaps(m: re.Match) -> str:
    w = m.group()
    return w.lower() if len(w) > 1 and w.isupper() else w


def normalize_emoji(text: str, use_emoji: bool = True) -> str:
    """Bật: emoji -> tên tiếng Việt trong emoji.json (emoji giống nhau liền nhau chỉ giữ 1 lần).
    Tắt: xoá emoji (PhoBERT không có emoji trong từ điển)."""
    found = emoji_lib.emoji_list(text)
    if not found:
        return text
    out, last_end, prev = [], 0, None
    for item in found:
        gap = text[last_end:item["match_start"]]
        if gap.strip():
            prev = None
        out.append(gap)
        base = _emoji_base(item["emoji"])
        if use_emoji and base != prev:
            word = EMOJI_VI.get(base)
            if word is None:
                EMOJI_UNMAPPED[base] += 1
            out.append(f" {word} " if word else " ")
        else:
            out.append(" ")
        prev = base
        last_end = item["match_end"]
    out.append(text[last_end:])
    return "".join(out)


# --- Giải mã ký hiệu đặc biệt của UIT-VSFC (chỉ bật cho tác vụ sentiment) ---
VSFC_EMOTICON_CODES = {
    "colonsmilesmile": ":))", "colonsmallsmile": ":)", "colonbigsmile": ":D", "colonsmile": ":)",
    "colonsadcolon": ":(", "colonsad": ":(", "colonlovelove": "<3", "colonlove": "<3",
    "colondoublesurprise": ":o", "colonsurprise": ":o", "colonhihi": "^^", "coloncontemn": ":/",
    "coloncolon": " ", "coloncc": " ",
}
VSFC_EMOTICON_RE = re.compile("|".join(sorted(VSFC_EMOTICON_CODES, key=len, reverse=True)))
VSFC_SPECIAL_RULES = [
    (re.compile(r"wzjwz\d+"), f" {VSFC_NAME_TOKEN} "),
    (re.compile(r"cplusplus"), "cpp"),  # không dùng "c++" vì teencode sẽ đổi nhầm chữ "c"
    (re.compile(r"dotnet"), "dotnet "),  # giữ nguyên tên công nghệ (chặn luật "dot" -> ".")
    (re.compile(r"(?<!\w)vdotv(?!\w)"), "vân vân"),
    (re.compile(r"dotdotdot"), "..."),
    (re.compile(r"doubledot"), ":"),
    (re.compile(r"fraction"), "/"),
    (re.compile(r"(?<!\w)dot(?!net)|(?<=\w)dot(?=\w)"), "."),
]


def decode_vsfc(text: str) -> str:
    text = VSFC_EMOTICON_RE.sub(lambda m: f" {VSFC_EMOTICON_CODES[m.group()]} ", text)
    for pattern, repl in VSFC_SPECIAL_RULES:
        text = pattern.sub(repl, text)
    return text


# --- Dấu câu / từ dính ---
_PUNCT_RE = re.compile(r"([!?.,;:()\x22\x27“”—–•●])")


def split_punct(text: str, protect_numbers: bool = False) -> str:
    if not protect_numbers:
        return _PUNCT_RE.sub(r" \1 ", text)

    def rep(m: re.Match) -> str:
        i, ch = m.start(), m.group()
        if ch in ".,:" and 0 < i < len(text) - 1 and text[i - 1].isdigit() and text[i + 1].isdigit():
            return ch  # 4.0 | 1,5 | 11:55 giữ nguyên
        return f" {ch} "

    return _PUNCT_RE.sub(rep, text)


def split_glued_words(text: str) -> str:
    """Tách câu bị dính do mất xuống dòng: 'bạnNgười' -> 'bạn Người', '19Chúc' -> '19 Chúc' (giữ 'iPhone')."""

    def fix(m: re.Match) -> str:
        w, parts, last = m.group(), [], 0
        for i in range(1, len(w) - 1):
            if w[i].isupper() and w[i + 1].islower() and (
                w[i - 1].isdigit() or (i >= 2 and w[i - 1].islower() and w[i - 2].islower())
            ):
                parts.append(w[last:i])
                last = i
        parts.append(w[last:])
        return " ".join(parts)

    return re.sub(r"\w+", fix, text)


def task_options(task: Optional[str]) -> Dict[str, Any]:
    """Cấu hình tiền xử lý mặc định của một tác vụ (khớp khối TASKS của notebook)."""
    cfg = TASK_CONFIG.get(task or "")
    base = {"protect_numbers": False, "vsfc_decode": False, "split_glued": False}
    if cfg:
        base.update(cfg["preprocessing"])
    return base


def clean_text(
    text: Any,
    task: Optional[str] = None,
    use_teencode: Optional[bool] = None,
    use_emoji: Optional[bool] = None,
    options: Optional[Mapping[str, Any]] = None,
) -> str:
    """
    Làm sạch một bình luận theo đúng pipeline lúc train của `task`.

    - `task=None`: dùng cấu hình chung (không có quy tắc riêng của ViCTSD/VSFC).
    - `options`: ghi đè các cờ `protect_numbers` / `vsfc_decode` / `split_glued` (lấy từ task_meta.json).
    - `use_teencode` / `use_emoji`: None -> mặc định của tác vụ (đều bật).
    Kết quả CHƯA tách từ; dùng `prepare_text()` để có chuỗi đưa vào tokenizer.
    """
    if not isinstance(text, str):
        return ""

    opts = task_options(task)
    if options:
        opts.update({k: bool(v) for k, v in options.items() if k in opts})
    task_cfg = TASK_CONFIG.get(task or "", {})
    if use_teencode is None:
        use_teencode = task_cfg.get("use_teencode", True)
    if use_emoji is None:
        use_emoji = task_cfg.get("use_emoji", True)

    # 1. HTML + Unicode NFC (+ giải mã VSFC), URL, email
    text = html.unescape(text)
    text = re.sub(r"<[^>]+>", " ", text)
    text = unicodedata.normalize("NFC", text)
    if opts["vsfc_decode"]:
        text = decode_vsfc(text)
    text = re.sub(r"https?://\S+|www\.\S+", " ", text)
    text = re.sub(r"\S+@\S+\.\S+", " ", text)
    if opts["split_glued"]:
        text = split_glued_words(text)

    # 2. Tiếng lóng "3/" -> "ba que" (không đụng ngày tháng/phân số như 3/4)
    text = re.sub(r"(?<!\w)3/(?!\d)", " ba que ", text)

    # 3. ALL-CAPS -> thường; chuẩn hoá tiếng cười; "ccc" -> "cc"; rút gọn ký tự CHỮ lặp
    text = re.sub(r"\w+", _lower_allcaps, text)
    for pattern, repl in LAUGH_RULES:
        text = pattern.sub(f" {repl} ", text)
    text = re.sub(r"(?<!\w)[cC]{3,}(?!\w)", "cc", text)
    text = re.sub(r"(?!(?<!\w)kkk(?!\w))([^\W\d_])\1{2,}", r"\1", text)

    # 4. Emoticon ASCII -> tiếng Việt (trước teencode để teencode không đổi nhầm ký tự trong emoticon)
    if use_emoji and EMOTICON_RE is not None:
        text = EMOTICON_RE.sub(_emoticon_sub, text)

    # 5. Teencode
    if use_teencode and TEENCODE_RE is not None:
        text = TEENCODE_RE.sub(_teencode_sub, text)

    # 6. Emoji Unicode -> tiếng Việt (SAU teencode để teencode không sửa nhầm tên emoji)
    text = normalize_emoji(text, use_emoji=use_emoji)

    # 7. Tách dấu câu dính chữ, gộp dấu câu lặp
    text = split_punct(text, protect_numbers=opts["protect_numbers"])
    text = re.sub(r"([!?.,])(?:\s*\1)+", r"\1", text)
    text = re.sub(r"\s+", " ", text).strip()
    return text


# ---------------------------------------------------------------------------
# Tách từ
# ---------------------------------------------------------------------------
@lru_cache(maxsize=4096)
def segment_vietnamese(text: str) -> str:
    """Tách từ bằng VnCoreNLP (hoặc pyvi dự phòng). Lỗi -> trả nguyên văn, giống notebook."""
    text = (text or "").strip()
    if not text:
        return ""
    try:
        return get_segmenter().segment(text)
    except Exception as e:  # noqa: BLE001 - notebook cũng nuốt mọi lỗi và trả lại văn bản gốc
        logger.warning("Tách từ thất bại, dùng văn bản chưa tách: %s", e)
        return text


def prepare_text(
    text: Any,
    task: Optional[str] = None,
    use_teencode: Optional[bool] = None,
    use_emoji: Optional[bool] = None,
    options: Optional[Mapping[str, Any]] = None,
) -> str:
    """clean_text -> tách từ. Đây là chuỗi đưa thẳng vào tokenizer PhoBERT (rỗng -> '.')."""
    cleaned = clean_text(text, task, use_teencode, use_emoji, options)
    return segment_vietnamese(cleaned) or "."
