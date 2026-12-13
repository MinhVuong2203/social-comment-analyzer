#!/usr/bin/env python3
"""
Tải VnCoreNLP (chỉ phần tách từ) vào ai-service/vncorenlp/ để service tách từ giống lúc huấn luyện.

Cần: Java (JDK/JRE >= 8) trong PATH/JAVA_HOME và `pip install py_vncorenlp` (kéo theo pyjnius).
Khác `py_vncorenlp.download_model`: script này chỉ tải phần cần cho annotator "wseg" và không phụ thuộc
`wget` (không có sẵn trên Windows / image python:slim).

    python scripts/setup_vncorenlp.py [--dir ai-service/vncorenlp]
"""
import argparse
import os
import sys
import tempfile
import urllib.request
from pathlib import Path

BASE_DIR = Path(__file__).resolve().parent.parent
RAW = "https://raw.githubusercontent.com/vncorenlp/VnCoreNLP/master"
FILES = [
    ("VnCoreNLP-1.2.jar", "VnCoreNLP-1.2.jar"),
    ("models/wordsegmenter/vi-vocab", "models/wordsegmenter/vi-vocab"),
    ("models/wordsegmenter/wordsegmenter.rdr", "models/wordsegmenter/wordsegmenter.rdr"),
]


def download(url: str, dest: Path) -> None:
    dest.parent.mkdir(parents=True, exist_ok=True)
    fd, tmp = tempfile.mkstemp(dir=dest.parent, suffix=".part")
    try:
        with os.fdopen(fd, "wb") as out, urllib.request.urlopen(url, timeout=120) as resp:
            while chunk := resp.read(1 << 20):
                out.write(chunk)
        if os.path.getsize(tmp) == 0:
            raise IOError(f"Tải về rỗng: {url}")
        os.replace(tmp, dest)
    finally:
        if os.path.exists(tmp):
            os.remove(tmp)


def main() -> int:
    ap = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    ap.add_argument("--dir", type=Path, default=Path(os.getenv("VNCORENLP_DIR", BASE_DIR / "vncorenlp")))
    args = ap.parse_args()

    if hasattr(sys.stdout, "reconfigure"):
        sys.stdout.reconfigure(encoding="utf-8")

    for remote, local in FILES:
        dest = args.dir / local
        if dest.exists() and dest.stat().st_size > 0:
            print(f"✓ đã có   {dest}")
            continue
        print(f"↓ đang tải {remote} ...")
        download(f"{RAW}/{remote}", dest)
        print(f"✓ đã lưu  {dest} ({dest.stat().st_size / 1e6:.1f} MB)")
    # py_vncorenlp yêu cầu thư mục models/ tồn tại (đã tạo ở trên khi tải wordsegmenter)
    print(f"✅ VnCoreNLP sẵn sàng tại {args.dir}")
    return 0


if __name__ == "__main__":
    sys.exit(main())
