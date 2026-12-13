#!/usr/bin/env python3
"""
Sinh app/data/teencode.json và app/data/emoji.json từ app/teencode.xlsx và app/emoji.xlsx.

Logic đọc file được sao y từ notebook huấn luyện (colab/Project1_social_comment_analyzer.ipynb,
Cell 5: `load_teencode_file` / `load_emoji_file`) để từ điển ở ai-service khớp 100% với từ điển
lúc train. Chỉ dùng thư viện chuẩn (không cần pandas/openpyxl).

Chạy (từ thư mục ai-service):
    python scripts/build_dictionaries.py            # ghi lại 2 file JSON
    python scripts/build_dictionaries.py --check    # chỉ kiểm tra JSON có khớp xlsx không (exit 1 nếu lệch)

Khi sửa teencode.xlsx / emoji.xlsx: chạy lại script rồi train lại model nếu muốn từ điển mới
được model "nhìn thấy" lúc huấn luyện.
"""
import argparse
import hashlib
import json
import re
import sys
import xml.etree.ElementTree as ET
import zipfile
from pathlib import Path

BASE_DIR = Path(__file__).resolve().parent.parent
APP_DIR = BASE_DIR / "app"

# Giữ nguyên từ notebook (Cell 3: TEENCODE_EXCLUDE). Đây là các khoá teencode gây nhiễu,
# bị loại khỏi từ điển khi train nên cũng phải loại khi suy luận.
TEENCODE_EXCLUDE = {
    "lol", "vl", "vcl", "vkl", "éo", "éo hiểu", "del", "xl", "hãm", "cs", "tk", "l", "dm",
    "ta", "báo", "đá", "hi", "nc", "bt", "add",
    "ck", "hk", "hp", "tn", "hm", "it", "dd", "cưa", "muối", "trà sữa",
}

# pandas.read_excel coi các chuỗi này là ô trống (NaN) -> notebook bỏ qua chúng.
PANDAS_NA = {
    "", "#N/A", "#N/A N/A", "#NA", "-1.#IND", "-1.#QNAN", "-NaN", "-nan", "1.#IND", "1.#QNAN",
    "<NA>", "N/A", "NA", "NULL", "NaN", "None", "n/a", "nan", "null",
}

_NS = "{http://schemas.openxmlformats.org/spreadsheetml/2006/main}"
_REL_NS = "{http://schemas.openxmlformats.org/officeDocument/2006/relationships}"


# --------------------------------------------------------------------------------------
# Đọc xlsx bằng stdlib
# --------------------------------------------------------------------------------------
def _col_index(ref: str) -> int:
    n = 0
    for ch in re.match(r"[A-Z]+", ref).group(0):
        n = n * 26 + ord(ch) - 64
    return n - 1


def read_xlsx_rows(path: Path):
    """Trả về list các dòng (list ô, None nếu ô trống) của sheet đầu tiên."""
    with zipfile.ZipFile(path) as z:
        shared = []
        if "xl/sharedStrings.xml" in z.namelist():
            for si in ET.fromstring(z.read("xl/sharedStrings.xml")).findall(f"{_NS}si"):
                # Chỉ lấy <t> trực tiếp/trong <r>, bỏ <rPh> (chú âm) để không lẫn vào nội dung ô
                parts = []
                for node in si:
                    if node.tag == f"{_NS}t":
                        parts.append(node.text or "")
                    elif node.tag == f"{_NS}r":
                        parts.extend(t.text or "" for t in node.findall(f"{_NS}t"))
                shared.append("".join(parts))

        wb = ET.fromstring(z.read("xl/workbook.xml"))
        rels = {
            r.get("Id"): r.get("Target")
            for r in ET.fromstring(z.read("xl/_rels/workbook.xml.rels"))
        }
        first_sheet = wb.find(f"{_NS}sheets")[0]
        target = rels[first_sheet.get(f"{_REL_NS}id")].lstrip("/")
        sheet_path = target if target.startswith("xl/") else f"xl/{target}"

        rows = []
        for row in ET.fromstring(z.read(sheet_path)).iter(f"{_NS}row"):
            cells = {}
            for c in row.findall(f"{_NS}c"):
                t = c.get("t")
                v = c.find(f"{_NS}v")
                if t == "inlineStr":
                    val = "".join(x.text or "" for x in c.iter(f"{_NS}t"))
                elif v is None or v.text is None:
                    continue
                elif t == "s":
                    val = shared[int(v.text)]
                else:
                    val = v.text
                cells[_col_index(c.get("r"))] = val
            width = (max(cells) + 1) if cells else 0
            rows.append([cells.get(i) for i in range(width)])
        return rows


def _is_missing(cell) -> bool:
    return cell is None or cell in PANDAS_NA


def _pick_columns(header, wanted_name, default_idx):
    names = {str(h).strip().lower(): i for i, h in enumerate(header) if h is not None}
    return names.get(wanted_name, default_idx)


def _norm_col_idx(header, *names, default_idx):
    for n in names:
        idx = _pick_columns(header, n, None)
        if idx is not None:
            return idx
    return default_idx


# --------------------------------------------------------------------------------------
# Teencode (sao y notebook: _parse_normalized + load_teencode_file)
# --------------------------------------------------------------------------------------
_VI_CHAR_RE = re.compile(r"[^\x00-\x7F]")


def parse_normalized(value) -> str:
    value = re.sub(r"\([^)]*\)", " ", str(value))
    alts = [a.strip() for a in value.split("/") if a.strip()]
    if not alts:
        return ""
    pick = next((a for a in alts if _VI_CHAR_RE.search(a)), alts[0])
    pick = re.sub(r"\s+", " ", pick).strip()
    if pick[1:] == pick[1:].lower():
        pick = pick[:1].lower() + pick[1:]
    return pick


def build_teencode(xlsx_path: Path, exclude=TEENCODE_EXCLUDE):
    rows = read_xlsx_rows(xlsx_path)
    header, body = rows[0], rows[1:]
    k_col = _norm_col_idx(header, "teencode", default_idx=1)
    v_col = _norm_col_idx(header, "dạng chuẩn hóa", "dang chuan hoa", default_idx=3)

    mapping, conflicts = {}, []
    for row in body:
        key_cell = row[k_col] if k_col < len(row) else None
        value_cell = row[v_col] if v_col < len(row) else None
        if _is_missing(key_cell) or _is_missing(value_cell):
            continue
        val = parse_normalized(value_cell)
        if not val:
            continue
        for key in str(key_cell).split("/"):
            key = re.sub(r"\s+", " ", key).strip().lower()
            if not key or key in exclude:
                continue
            if key in mapping:
                if mapping[key] != val:
                    conflicts.append((key, mapping[key], val))
                continue
            mapping[key] = val
    mapping = {k: v for k, v in mapping.items() if k != v.lower()}
    return mapping, conflicts


# --------------------------------------------------------------------------------------
# Emoji (sao y notebook: _emoji_base + load_emoji_file)
# --------------------------------------------------------------------------------------
_EMOJI_MOD_RE = re.compile("[︎️\U0001F3FB-\U0001F3FF‍♀♂]")


def emoji_base(e) -> str:
    return _EMOJI_MOD_RE.sub("", str(e).strip()) or str(e).strip()


def build_emoji(xlsx_path: Path):
    rows = read_xlsx_rows(xlsx_path)
    header, body = rows[0], rows[1:]
    e_col = _norm_col_idx(header, "emoji", default_idx=1)
    v_col = _norm_col_idx(header, "dạng chuẩn hóa", "dang chuan hoa", default_idx=3)

    uni, asc = {}, {}
    for row in body:
        em_cell = row[e_col] if e_col < len(row) else None
        val_cell = row[v_col] if v_col < len(row) else None
        if _is_missing(em_cell) or _is_missing(val_cell):
            continue
        raw = str(em_cell).strip()
        val = re.sub(r"\s+", " ", str(val_cell)).strip().lower()
        if not raw or not val:
            continue
        if raw.isascii():
            asc.setdefault(raw.lower(), val)
        else:
            uni.setdefault(emoji_base(raw), val)
    return uni, asc


# --------------------------------------------------------------------------------------
# Ghi / kiểm tra
# --------------------------------------------------------------------------------------
def _md5(path: Path) -> str:
    return hashlib.md5(path.read_bytes()).hexdigest()[:8]


def make_teencode_json(xlsx_path: Path):
    mapping, conflicts = build_teencode(xlsx_path)
    single = {k: v for k, v in mapping.items() if not re.search(r"\s", k)}
    multi = {k: v for k, v in mapping.items() if re.search(r"\s", k)}
    return {
        "_meta": {
            "source": xlsx_path.name,
            "source_md5": _md5(xlsx_path),
            "generated_by": "scripts/build_dictionaries.py",
            "note": "Sinh tự động từ xlsx, đừng sửa tay. Logic khớp notebook huấn luyện (load_teencode_file).",
            "excluded_keys": sorted(TEENCODE_EXCLUDE),
            "total_keys": len(mapping),
        },
        "single_words": single,
        "multi_words": multi,
    }, conflicts


def make_emoji_json(xlsx_path: Path):
    uni, asc = build_emoji(xlsx_path)
    return {
        "_meta": {
            "source": xlsx_path.name,
            "source_md5": _md5(xlsx_path),
            "generated_by": "scripts/build_dictionaries.py",
            "note": "Sinh tự động từ xlsx, đừng sửa tay. Logic khớp notebook huấn luyện (load_emoji_file).",
            "emoji_count": len(uni),
            "emoticon_count": len(asc),
        },
        "emoji": uni,
        "emoticon": asc,
    }


def _dump(data) -> str:
    return json.dumps(data, ensure_ascii=False, indent=2) + "\n"


def main(argv=None) -> int:
    ap = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    ap.add_argument("--teencode-xlsx", type=Path, default=APP_DIR / "teencode.xlsx")
    ap.add_argument("--emoji-xlsx", type=Path, default=APP_DIR / "emoji.xlsx")
    ap.add_argument("--out-dir", type=Path, default=APP_DIR / "data")
    ap.add_argument("--check", action="store_true", help="Không ghi file, chỉ báo JSON hiện có có khớp xlsx không")
    args = ap.parse_args(argv)

    if hasattr(sys.stdout, "reconfigure"):
        sys.stdout.reconfigure(encoding="utf-8")

    tc_json, conflicts = make_teencode_json(args.teencode_xlsx)
    em_json = make_emoji_json(args.emoji_xlsx)
    targets = {
        args.out_dir / "teencode.json": tc_json,
        args.out_dir / "emoji.json": em_json,
    }

    print(f"[teencode] {tc_json['_meta']['total_keys']} khoá "
          f"({len(tc_json['single_words'])} từ đơn + {len(tc_json['multi_words'])} cụm từ) "
          f"| loại {len(TEENCODE_EXCLUDE)} khoá nhiễu | {len(conflicts)} khoá xung đột (giữ giá trị xuất hiện trước)")
    print(f"[emoji]    {em_json['_meta']['emoji_count']} emoji Unicode + {em_json['_meta']['emoticon_count']} emoticon ASCII")

    if args.check:
        stale = []
        for path, data in targets.items():
            current = path.read_text(encoding="utf-8") if path.exists() else None
            if current != _dump(data):
                stale.append(path.name)
        if stale:
            print(f"❌ Lệch so với xlsx: {', '.join(stale)} -> chạy lại: python scripts/build_dictionaries.py")
            return 1
        print("✅ JSON khớp xlsx.")
        return 0

    args.out_dir.mkdir(parents=True, exist_ok=True)
    for path, data in targets.items():
        path.write_text(_dump(data), encoding="utf-8", newline="\n")
        print(f"💾 Đã ghi {path}")
    return 0


if __name__ == "__main__":
    sys.exit(main())
