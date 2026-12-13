"""
Kiến trúc model dùng lúc suy luận. Khớp tên tham số với `PhoBERTMultiTaskClassifier` trong notebook
(Cell 7) để nạp được state_dict do notebook xuất ra:

    encoder.*      PhoBERT-base-v2 (RobertaModel)
    attn_pool.*    Attention pooling
    norm.*         LayerNorm trên vector ghép [CLS | Mean | Attention]
    cls_head.*     Đầu phân loại chính
    (aux_head.*, aux_weights  chỉ có ở toxicity, dùng cho multi-task lúc train -> bỏ qua khi suy luận)

Khác với lúc train: bỏ Multi-Sample Dropout (ở chế độ eval 5 dropout là identity nên trung bình 5 đầu ra
giống hệt 1 đầu ra) và bỏ phần tính loss.
"""
from pathlib import Path
from typing import Dict, List

import torch
import torch.nn as nn
from transformers import AutoConfig, AutoModel

# Các khoá trong state_dict mà việc thiếu/thừa không ảnh hưởng suy luận
_IGNORED_PREFIXES = ("aux_head.",)
_IGNORED_NAMES = {"aux_weights", "class_weights"}  # trọng số loss, không dùng khi suy luận
_IGNORED_SUFFIXES = (".position_ids", ".token_type_ids")  # buffer không bền vững, khác nhau giữa các bản transformers


class AttentionPooling(nn.Module):
    def __init__(self, hidden_size: int):
        super().__init__()
        self.attn = nn.Sequential(nn.Linear(hidden_size, hidden_size // 2), nn.Tanh(), nn.Linear(hidden_size // 2, 1))

    def forward(self, last_hidden_state: torch.Tensor, attention_mask: torch.Tensor) -> torch.Tensor:
        scores = self.attn(last_hidden_state).squeeze(-1)
        scores = scores.masked_fill(attention_mask == 0, -1e4)
        weights = torch.softmax(scores, dim=-1).unsqueeze(-1)
        return torch.sum(last_hidden_state * weights, dim=1)


class PhoBERTClassifier(nn.Module):
    def __init__(self, config, num_labels: int):
        super().__init__()
        self.config = config
        self.encoder = AutoModel.from_config(config)
        h = config.hidden_size
        self.attn_pool = AttentionPooling(h)
        pooled_dim = h * 3  # [CLS] + MeanPool + AttentionPool
        self.norm = nn.LayerNorm(pooled_dim)
        self.cls_head = nn.Linear(pooled_dim, num_labels)
        # Có trong state_dict của notebook (register_buffer) nên khai báo để khớp khoá.
        self.register_buffer("class_weights", torch.ones(num_labels))

    def forward(self, input_ids: torch.Tensor, attention_mask: torch.Tensor) -> torch.Tensor:
        seq_out = self.encoder(input_ids=input_ids, attention_mask=attention_mask).last_hidden_state
        cls_vec = seq_out[:, 0, :]
        mask_f = attention_mask.unsqueeze(-1).float()
        mean_vec = (seq_out * mask_f).sum(dim=1) / mask_f.sum(dim=1).clamp(min=1e-6)
        attn_vec = self.attn_pool(seq_out, attention_mask)
        feat = self.norm(torch.cat([cls_vec, mean_vec, attn_vec], dim=-1))
        return self.cls_head(feat)


def read_state_dict(model_dir: Path) -> Dict[str, torch.Tensor]:
    """Đọc trọng số: ưu tiên model.safetensors (không dùng pickle), nếu không có thì pytorch_model.bin."""
    st_path = model_dir / "model.safetensors"
    if st_path.exists():
        from safetensors.torch import load_file

        return load_file(str(st_path), device="cpu")
    bin_path = model_dir / "pytorch_model.bin"
    if bin_path.exists():
        return torch.load(str(bin_path), map_location="cpu", weights_only=True)
    raise FileNotFoundError(f"Không thấy model.safetensors hoặc pytorch_model.bin trong {model_dir}")


def build_classifier(model_dir: Path, num_labels: int) -> PhoBERTClassifier:
    """Dựng model từ config.json trong `model_dir` rồi nạp state_dict, kiểm tra khoá chặt chẽ."""
    config = AutoConfig.from_pretrained(str(model_dir))
    model = PhoBERTClassifier(config, num_labels)

    # Trọng số có thể lưu fp16 để file nhỏ hơn -> đưa về fp32 để chạy ổn định trên CPU.
    state = {k: (v.float() if v.is_floating_point() else v) for k, v in read_state_dict(model_dir).items()}
    result = model.load_state_dict(state, strict=False)

    def _ignorable(key: str) -> bool:
        return (
            key in _IGNORED_NAMES
            or key.startswith(_IGNORED_PREFIXES)
            or key.endswith(_IGNORED_SUFFIXES)
        )

    missing: List[str] = [k for k in result.missing_keys if not _ignorable(k)]
    unexpected: List[str] = [k for k in result.unexpected_keys if not _ignorable(k)]
    if missing or unexpected:
        raise RuntimeError(
            f"State_dict trong {model_dir} không khớp kiến trúc: "
            f"thiếu {missing[:5]}{'...' if len(missing) > 5 else ''}, "
            f"thừa {unexpected[:5]}{'...' if len(unexpected) > 5 else ''}. "
            "Model phải được xuất từ notebook Project1_social_comment_analyzer.ipynb."
        )
    return model
