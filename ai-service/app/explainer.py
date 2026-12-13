import re
from typing import Any, Dict, List

from .config import MODEL_PATHS
from . import preprocessing

MAX_EXPLAIN_TOKENS = 24
_WORD_OR_SPACE_RE = re.compile(r"\S+")


# --- Token & Normalization Helpers ---
def _extract_tokens(text: str) -> List[Dict[str, Any]]:
    tokens = []
    for idx, match in enumerate(_WORD_OR_SPACE_RE.finditer(text or "")):
        tok = match.group()
        is_candidate = bool(re.search(r"[\wà-ỹÀ-Ỹ]", tok))
        tokens.append({
            "index": idx,
            "token": tok,
            "start": match.start(),
            "end": match.end(),
            "is_candidate": is_candidate,
        })
    return tokens


def _remove_token(text: str, start: int, end: int) -> str:
    left = text[:start].rstrip()
    right = text[end:].lstrip()
    variant = f"{left} {right}" if (left and right) else (left or right)
    return variant.strip() or "."


def _extract_normalizations(text: str) -> List[Dict[str, str]]:
    found: List[Dict[str, str]] = []
    seen = set()
    if not text:
        return found

    teencode_map = getattr(preprocessing, "TEENCODE", {}) or {}
    if preprocessing.TEENCODE_RE is not None:
        for m in preprocessing.TEENCODE_RE.finditer(text):
            raw_tok = m.group()
            norm = teencode_map.get(raw_tok.lower())
            if norm and raw_tok.lower() not in seen and norm.lower() != raw_tok.lower():
                seen.add(raw_tok.lower())
                found.append({"original": raw_tok, "normalized": norm, "type": "teencode"})

    emoticon_map = getattr(preprocessing, "EMOTICON_VI", {}) or {}
    if preprocessing.EMOTICON_RE is not None:
        for m in preprocessing.EMOTICON_RE.finditer(text):
            raw_tok = m.group()
            norm = emoticon_map.get(raw_tok.lower()) or emoticon_map.get(raw_tok)
            if norm and raw_tok not in seen:
                seen.add(raw_tok)
                found.append({"original": raw_tok, "normalized": norm, "type": "emoticon"})

    emoji_map = getattr(preprocessing, "EMOJI_VI", {}) or {}
    for ch in text:
        if ch in emoji_map and ch not in seen:
            seen.add(ch)
            found.append({"original": ch, "normalized": emoji_map[ch], "type": "emoji"})

    return found[:10]


def _build_task_summary(task: str, label: str, confidence: float, top_tokens: List[Dict[str, Any]]) -> str:
    pct = round(confidence * 100, 1)
    top_words = [f"\"{t['token']}\" (+{round(t['score'] * 100, 1)}%)" for t in top_tokens if t["score"] >= 0.015][:3]
    reason_clause = (
        f" chủ yếu do ảnh hưởng từ: {', '.join(top_words)}."
        if top_words
        else " dựa trên ngữ cảnh tổng thể của câu (không phụ thuộc riêng lẻ một từ đơn)."
    )

    task_labels = {
        "toxicity": {
            "TOXIC": f"PhoBERT đánh giá bình luận có tính ĐỘC HẠI ({pct}%)",
            "NON-TOXIC": f"PhoBERT đánh giá bình luận LÀNH MẠNH ({pct}%)",
        },
        "hate_speech": {
            "HATE": f"PhoBERT phát hiện ngôn từ THÙ GHÉT ({pct}%)",
            "OFFENSIVE": f"PhoBERT phát hiện ngôn từ KHIÊU KHÍCH / XÚC PHẠM ({pct}%)",
            "CLEAN": f"PhoBERT đánh giá nội dung SẠCH ({pct}%)",
        },
        "sentiment": {
            "NEGATIVE": f"PhoBERT nhận diện sắc thái TIÊU CỰC ({pct}%)",
            "NEUTRAL": f"PhoBERT nhận diện sắc thái TRUNG TÍNH ({pct}%)",
            "POSITIVE": f"PhoBERT nhận diện sắc thái TÍCH CỰC ({pct}%)",
        },
    }
    prefix = task_labels.get(task, {}).get(label, f"Dự đoán {label} ({pct}%)")
    return prefix + reason_clause


# --- Token Occlusion Explainer ---
def explain_prediction(manager: Any, text: str) -> Dict[str, Any]:
    tokens = _extract_tokens(text)
    candidates = [t for t in tokens if t["is_candidate"]][:MAX_EXPLAIN_TOKENS]
    normalizations = _extract_normalizations(text)

    tasks_output: Dict[str, Any] = {}
    first_processed = ""

    for task in MODEL_PATHS:
        baseline_prepared = manager.prepare_text(task, text)
        if not first_processed:
            first_processed = baseline_prepared

        baseline_pred = manager.predict_task(task, [baseline_prepared])[0]
        target_label = baseline_pred["label"]
        base_prob = float(baseline_pred["probabilities"].get(target_label, baseline_pred["confidence"]))

        token_scores: Dict[int, float] = {}
        if candidates:
            variant_prepared_list = [
                manager.prepare_text(task, _remove_token(text, c["start"], c["end"]))
                for c in candidates
            ]
            variant_preds = manager.predict_task(task, variant_prepared_list)
            for cand, v_pred in zip(candidates, variant_preds):
                v_prob = float(v_pred["probabilities"].get(target_label, 0.0))
                delta = base_prob - v_prob
                token_scores[cand["index"]] = round(delta, 4)

        highlights: List[Dict[str, Any]] = []
        for tok in tokens:
            score = token_scores.get(tok["index"], 0.0)
            role = "supports" if score >= 0.015 else ("opposes" if score <= -0.015 else "neutral")
            highlights.append({
                "token": tok["token"],
                "start": tok["start"],
                "end": tok["end"],
                "score": score,
                "impact_percent": round(score * 100, 1),
                "role": role,
            })

        ranked_supports = sorted(
            [h for h in highlights if h["score"] > 0],
            key=lambda x: x["score"],
            reverse=True,
        )

        tasks_output[task] = {
            "label_id": baseline_pred["label_id"],
            "label": target_label,
            "confidence": baseline_pred["confidence"],
            "probabilities": baseline_pred["probabilities"],
            "summary": _build_task_summary(task, target_label, baseline_pred["confidence"], ranked_supports),
            "highlights": highlights,
            "top_tokens": ranked_supports[:5],
        }

    return {
        "text": text,
        "processed_text": first_processed,
        "method": "phobert_occlusion",
        "normalizations": normalizations,
        "toxicity": tasks_output["toxicity"],
        "hate_speech": tasks_output["hate_speech"],
        "sentiment": tasks_output["sentiment"],
    }
