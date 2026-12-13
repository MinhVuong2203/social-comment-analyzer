import { useEffect, useMemo, useState } from 'react';
import { apiService } from '../../services/apiService';
import './ExplainModal.css';

// --- Config ---
const TASKS = [
  { key: 'toxicity', label: 'Độ độc hại (Toxicity)' },
  { key: 'hate_speech', label: 'Ngôn từ thù ghét (Hate Speech)' },
  { key: 'sentiment', label: 'Sắc thái (Sentiment)' },
];

const LABEL_COLORS = {
  TOXIC: { bg: 'rgba(239, 68, 68, 0.18)', text: '#f87171', bar: '#ef4444' },
  'NON-TOXIC': { bg: 'rgba(16, 185, 129, 0.18)', text: '#34d399', bar: '#10b981' },
  HATE: { bg: 'rgba(239, 68, 68, 0.18)', text: '#f87171', bar: '#ef4444' },
  OFFENSIVE: { bg: 'rgba(245, 158, 11, 0.18)', text: '#fbbf24', bar: '#f59e0b' },
  CLEAN: { bg: 'rgba(16, 185, 129, 0.18)', text: '#34d399', bar: '#10b981' },
  NEGATIVE: { bg: 'rgba(248, 113, 113, 0.18)', text: '#f87171', bar: '#f87171' },
  NEUTRAL: { bg: 'rgba(148, 163, 184, 0.18)', text: '#cbd5e1', bar: '#94a3b8' },
  POSITIVE: { bg: 'rgba(16, 185, 129, 0.18)', text: '#34d399', bar: '#10b981' },
};

// --- Token Highlighting ---
function renderHighlightedSegments(text, highlights = [], predictedLabel = '') {
  const safeText = String(text || '');
  if (!safeText) return null;
  if (!Array.isArray(highlights) || highlights.length === 0) {
    return <span>{safeText}</span>;
  }

  const sorted = [...highlights]
    .filter((h) => Number.isFinite(h?.start) && Number.isFinite(h?.end) && h.start >= 0 && h.end > h.start && h.end <= safeText.length)
    .sort((a, b) => a.start - b.start);

  const merged = [];
  let cursor = 0;
  for (const h of sorted) {
    if (h.start >= cursor && Math.abs(h.score || 0) >= 0.01) {
      merged.push(h);
      cursor = h.end;
    }
  }

  if (merged.length === 0) {
    return <span>{safeText}</span>;
  }

  const parts = [];
  let pos = 0;
  merged.forEach((h, idx) => {
    if (h.start > pos) {
      parts.push(<span key={`plain-${idx}`}>{safeText.slice(pos, h.start)}</span>);
    }
    const rawSlice = safeText.slice(h.start, h.end);
    const absScore = Math.min(1, Math.abs(h.score || 0));
    const alpha = Math.max(0.18, Math.min(0.62, 0.15 + absScore * 0.9));
    const negativeLabel = ['TOXIC', 'HATE', 'OFFENSIVE', 'NEGATIVE'].includes(String(predictedLabel).toUpperCase());
    const isRisk = negativeLabel ? h.score >= 0 : (h.role === 'risk' || h.score < 0);
    const bgColor = isRisk
      ? `rgba(239, 68, 68, ${alpha.toFixed(2)})`
      : `rgba(16, 185, 129, ${alpha.toFixed(2)})`;
    const borderColor = isRisk ? 'rgba(248, 113, 113, 0.6)' : 'rgba(52, 211, 153, 0.55)';
    const sign = h.impact_percent >= 0 ? '+' : '';

    parts.push(
      <mark
        key={`tok-${idx}`}
        className="exm-token-mark"
        style={{ backgroundColor: bgColor, border: `1px solid ${borderColor}`, color: '#f8fafc' }}
        title={`Từ "${rawSlice}" ảnh hưởng ${sign}${Number(h.impact_percent || 0).toFixed(1)}% đến nhãn dự đoán`}
      >
        {rawSlice}
      </mark>
    );
    pos = h.end;
  });

  if (pos < safeText.length) {
    parts.push(<span key="plain-tail">{safeText.slice(pos)}</span>);
  }
  return parts;
}

// --- Component ---
export default function ExplainModal({ isOpen, reply, onClose }) {
  const [activeTask, setActiveTask] = useState('toxicity');
  const [loading, setLoading] = useState(false);
  const [error, setError] = useState('');
  const [data, setData] = useState(null);

  useEffect(() => {
    if (!isOpen || !reply) return;
    let cancelled = false;
    setLoading(true);
    setError('');
    setData(null);

    apiService
      .explainComment({
        text: reply.text,
        commentId: reply.id,
        rawPrediction: reply.rawPrediction,
      })
      .then((res) => {
        if (!cancelled) setData(res);
      })
      .catch((err) => {
        if (!cancelled) setError(err?.message || 'Không thể giải thích dự đoán cho bình luận này.');
      })
      .finally(() => {
        if (!cancelled) setLoading(false);
      });

    return () => {
      cancelled = true;
    };
  }, [isOpen, reply]);

  useEffect(() => {
    if (!isOpen) return undefined;
    const handleEsc = (e) => {
      if (e.key === 'Escape') onClose?.();
    };
    window.addEventListener('keydown', handleEsc);
    return () => window.removeEventListener('keydown', handleEsc);
  }, [isOpen, onClose]);

  const currentTask = useMemo(() => {
    if (!data) return null;
    return data[activeTask] || data.toxicity || null;
  }, [data, activeTask]);

  if (!isOpen || !reply) return null;

  const isOffline = data?.method === 'offline_heuristic';

  return (
    <div
      className="exm-backdrop"
      role="dialog"
      aria-modal="true"
      aria-label="Giải thích dự đoán AI"
      onClick={(e) => {
        if (e.target === e.currentTarget) onClose?.();
      }}
    >
      <div className="exm-modal">
        <div className="exm-header">
          <div className="exm-title-wrap">
            <h3 className="exm-title">
              <span>Giải thích dự đoán AI (PhoBERT)</span>
              {data?.method && (
                <span className={`exm-badge-method ${isOffline ? 'exm-badge-offline' : ''}`}>
                  {isOffline ? 'Chế độ offline' : 'Token Occlusion'}
                </span>
              )}
            </h3>
            <div className="exm-subtitle">
              Bình luận của <strong>{reply.username || 'Người dùng'}</strong> — Rê chuột lên từ được tô sáng để xem % tác động
            </div>
          </div>
          <button type="button" className="exm-close" onClick={onClose} aria-label="Đóng">
            ✕
          </button>
        </div>

        {loading && (
          <div className="exm-loading">
            Đang phân tích mức độ đóng góp từng từ bằng PhoBERT Token Occlusion...
          </div>
        )}

        {error && !loading && <div className="exm-error">{error}</div>}

        {!loading && data && (
          <>
            <div className="exm-tabs">
              {TASKS.map((t) => {
                const taskObj = data[t.key];
                const lbl = taskObj?.label || 'N/A';
                const c = LABEL_COLORS[lbl] || { bg: 'rgba(148,163,184,0.18)', text: '#cbd5e1' };
                const conf = Math.round((taskObj?.confidence || 0) * 100);
                return (
                  <button
                    key={t.key}
                    type="button"
                    className={`exm-tab ${activeTask === t.key ? 'exm-tab--active' : ''}`}
                    onClick={() => setActiveTask(t.key)}
                  >
                    <span>{t.label}</span>
                    <span className="exm-tab-pill" style={{ background: c.bg, color: c.text }}>
                      {lbl} ({conf}%)
                    </span>
                  </button>
                );
              })}
            </div>

            {currentTask && (
              <>
                <div className="exm-section">
                  <div className="exm-section-label">
                    <span>Từ khóa ảnh hưởng trực tiếp trong câu</span>
                    <span>Độ tin cậy: {Math.round((currentTask.confidence || 0) * 100)}%</span>
                  </div>
                  <div className="exm-highlighted-text">
                    {renderHighlightedSegments(data.text || reply.text, currentTask.highlights, currentTask.label)}
                  </div>
                  {currentTask.summary && <p className="exm-summary">{currentTask.summary}</p>}
                </div>

                {Array.isArray(currentTask.top_tokens) && currentTask.top_tokens.length > 0 && (
                  <div className="exm-section">
                    <div className="exm-section-label">
                      <span>Top từ/cụm từ đóng góp cao nhất</span>
                    </div>
                    <div className="exm-token-list">
                      {currentTask.top_tokens.map((tok, i) => {
                        const sign = tok.impact_percent >= 0 ? '+' : '';
                        const isPosImpact = tok.impact_percent >= 0;
                        return (
                          <span key={`${tok.token}-${i}`} className="exm-token-chip">
                            <strong>“{tok.token}”</strong>
                            <span style={{ color: isPosImpact ? '#f87171' : '#34d399', fontWeight: 700 }}>
                              {sign}{Number(tok.impact_percent || 0).toFixed(1)}%
                            </span>
                          </span>
                        );
                      })}
                    </div>
                  </div>
                )}

                {currentTask.probabilities && (
                  <div className="exm-section">
                    <div className="exm-section-label">
                      <span>Phân bố xác suất đầu ra (Softmax)</span>
                    </div>
                    <div className="exm-prob-list">
                      {Object.entries(currentTask.probabilities).map(([lbl, prob]) => {
                        const pct = Math.max(0, Math.min(100, Math.round(Number(prob || 0) * 1000) / 10));
                        const barColor = LABEL_COLORS[lbl]?.bar || '#38bdf8';
                        return (
                          <div key={lbl} className="exm-prob-row">
                            <span style={{ fontWeight: 600, color: '#cbd5e1' }}>{lbl}</span>
                            <div className="exm-prob-track">
                              <div className="exm-prob-fill" style={{ width: `${pct}%`, background: barColor }} />
                            </div>
                            <span style={{ textAlign: 'right', color: '#94a3b8' }}>{pct}%</span>
                          </div>
                        );
                      })}
                    </div>
                  </div>
                )}
              </>
            )}

            <div className="exm-section">
              <div className="exm-section-label">
                <span>Tiền xử lý Teencode / Emoji trước khi đưa vào PhoBERT</span>
              </div>
              {Array.isArray(data.normalizations) && data.normalizations.length > 0 ? (
                <div className="exm-norm-list">
                  {data.normalizations.map((item, idx) => (
                    <span key={`${item.original}-${idx}`} className="exm-norm-chip">
                      <code>{item.original}</code> → <strong>{item.normalized}</strong> ({item.type})
                    </span>
                  ))}
                </div>
              ) : (
                <div style={{ fontSize: 12, color: '#94a3b8' }}>
                  Không có teencode hay emoji cần chuẩn hóa trong câu này.
                </div>
              )}
              {data.processed_text && (
                <div className="exm-processed">
                  <strong>Chuỗi đã tách từ gửi model:</strong> {data.processed_text}
                </div>
              )}
            </div>
          </>
        )}
      </div>
    </div>
  );
}
