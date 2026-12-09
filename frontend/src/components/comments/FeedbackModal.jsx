import { useEffect, useMemo, useState } from 'react';
import { getHateSpeechInfo } from './ReplyCard';

const TOXICITY_OPTIONS = [
  { value: 'NON-TOXIC', label: 'An toàn (NON-TOXIC)', color: '#10b981' },
  { value: 'TOXIC', label: 'Độc hại (TOXIC)', color: '#ef4444' },
];

const HATE_OPTIONS = [
  { value: 'CLEAN', label: 'Lành mạnh (CLEAN)', color: '#10b981' },
  { value: 'OFFENSIVE', label: 'Xúc phạm (OFFENSIVE)', color: '#f59e0b' },
  { value: 'HATE', label: 'Thù ghét (HATE)', color: '#ef4444' },
];

const SENTIMENT_OPTIONS = [
  { value: 'POSITIVE', label: 'Tích cực (POSITIVE)', color: '#10b981' },
  { value: 'NEUTRAL', label: 'Trung tính (NEUTRAL)', color: '#94a3b8' },
  { value: 'NEGATIVE', label: 'Tiêu cực (NEGATIVE)', color: '#f87171' },
];

export function extractAiLabels(reply) {
  const rawTox = reply?.rawPrediction?.toxicity?.label?.toUpperCase();
  const aiToxicityLabel =
    rawTox === 'TOXIC' || rawTox === 'NON-TOXIC'
      ? rawTox
      : (reply?.toxicity ?? 0) >= 50 || reply?.toxicityLevel === 'High'
        ? 'TOXIC'
        : 'NON-TOXIC';

  const hateInfo = getHateSpeechInfo(reply);
  const aiHateSpeechLabel = hateInfo?.key || 'CLEAN';

  const rawSent = (reply?.rawPrediction?.sentiment?.label || reply?.sentiment || 'NEUTRAL').toUpperCase();
  const aiSentimentLabel = ['POSITIVE', 'NEUTRAL', 'NEGATIVE'].includes(rawSent) ? rawSent : 'NEUTRAL';

  return { aiToxicityLabel, aiHateSpeechLabel, aiSentimentLabel };
}

export default function FeedbackModal({
  isOpen,
  reply,
  postId,
  existingFeedback,
  onClose,
  onSubmit,
}) {
  const aiLabels = useMemo(() => extractAiLabels(reply), [reply]);

  const [toxLabel, setToxLabel] = useState(aiLabels.aiToxicityLabel);
  const [hateLabel, setHateLabel] = useState(aiLabels.aiHateSpeechLabel);
  const [sentLabel, setSentLabel] = useState(aiLabels.aiSentimentLabel);
  const [note, setNote] = useState('');
  const [submitting, setSubmitting] = useState(false);
  const [error, setError] = useState('');

  useEffect(() => {
    if (!isOpen || !reply) return;
    setToxLabel(existingFeedback?.correctedToxicityLabel || aiLabels.aiToxicityLabel);
    setHateLabel(existingFeedback?.correctedHateSpeechLabel || aiLabels.aiHateSpeechLabel);
    setSentLabel(existingFeedback?.correctedSentimentLabel || aiLabels.aiSentimentLabel);
    setNote(existingFeedback?.userNote || '');
    setError('');
  }, [isOpen, reply, existingFeedback, aiLabels]);

  if (!isOpen || !reply) return null;

  const hasChanges =
    toxLabel !== aiLabels.aiToxicityLabel ||
    hateLabel !== aiLabels.aiHateSpeechLabel ||
    sentLabel !== aiLabels.aiSentimentLabel;

  const handleSubmit = async (e) => {
    e.preventDefault();
    if (!hasChanges) {
      setError('Vui lòng chọn ít nhất một nhãn khác với dự đoán hiện tại của AI.');
      return;
    }

    setSubmitting(true);
    setError('');
    try {
      await onSubmit({
        threadsCommentId: String(reply.id),
        threadsPostId: String(postId || reply.postId || ''),
        commentText: reply.text || '',
        aiToxicityLabel: aiLabels.aiToxicityLabel,
        aiHateSpeechLabel: aiLabels.aiHateSpeechLabel,
        aiSentimentLabel: aiLabels.aiSentimentLabel,
        correctedToxicityLabel: toxLabel,
        correctedHateSpeechLabel: hateLabel,
        correctedSentimentLabel: sentLabel,
        userNote: note.trim() || null,
      });
      onClose();
    } catch (err) {
      setError(err?.message || 'Gửi phản hồi thất bại, vui lòng thử lại.');
    } finally {
      setSubmitting(false);
    }
  };

  return (
    <div
      style={{
        position: 'fixed',
        inset: 0,
        backgroundColor: 'rgba(2, 6, 23, 0.78)',
        backdropFilter: 'blur(4px)',
        display: 'flex',
        alignItems: 'center',
        justifyContent: 'center',
        zIndex: 1000,
        padding: '16px',
      }}
      onClick={onClose}
    >
      <div
        style={{
          width: '100%',
          maxWidth: '540px',
          backgroundColor: '#131629',
          border: '1px solid rgba(255, 255, 255, 0.12)',
          borderRadius: '14px',
          padding: '20px',
          color: '#f1f5f9',
          boxShadow: '0 24px 48px rgba(0, 0, 0, 0.5)',
        }}
        onClick={(e) => e.stopPropagation()}
      >
        <div style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'center', marginBottom: '12px' }}>
          <div>
            <h3 style={{ margin: 0, fontSize: '16px', fontWeight: 700, color: '#f8fafc' }}>
              {existingFeedback?.status === 'REJECTED'
                ? 'Gửi lại góp ý nhãn AI'
                : existingFeedback
                  ? 'Cập nhật góp ý nhãn AI'
                  : 'Báo AI dự đoán sai'}
            </h3>
            <p style={{ margin: '4px 0 0', fontSize: '12px', color: '#94a3b8' }}>
              Chọn lại nhãn đúng cho bình luận này để cải thiện mô hình PhoBERT
            </p>
          </div>
          <button
            type="button"
            onClick={onClose}
            style={{
              background: 'transparent',
              border: 'none',
              color: '#94a3b8',
              fontSize: '20px',
              cursor: 'pointer',
              lineHeight: 1,
            }}
            aria-label="Đóng"
          >
            ×
          </button>
        </div>

        <div
          style={{
            backgroundColor: '#0c0f1d',
            border: '1px solid rgba(255, 255, 255, 0.08)',
            borderRadius: '8px',
            padding: '10px 12px',
            marginBottom: '16px',
            fontSize: '13px',
            color: '#e2e8f0',
            maxHeight: '110px',
            overflowY: 'auto',
          }}
        >
          <div style={{ fontSize: '11px', color: '#64748b', marginBottom: '4px' }}>
            {reply.username || '@user'}
          </div>
          <div>{reply.text}</div>
        </div>

        <form onSubmit={handleSubmit} style={{ display: 'flex', flexDirection: 'column', gap: '14px' }}>
          <LabelSelectorGroup
            title="1. Độ độc hại (Toxicity)"
            aiValue={aiLabels.aiToxicityLabel}
            value={toxLabel}
            options={TOXICITY_OPTIONS}
            onChange={setToxLabel}
          />
          <LabelSelectorGroup
            title="2. Ngôn từ thù ghét (Hate Speech)"
            aiValue={aiLabels.aiHateSpeechLabel}
            value={hateLabel}
            options={HATE_OPTIONS}
            onChange={setHateLabel}
          />
          <LabelSelectorGroup
            title="3. Sắc thái cảm xúc (Sentiment)"
            aiValue={aiLabels.aiSentimentLabel}
            value={sentLabel}
            options={SENTIMENT_OPTIONS}
            onChange={setSentLabel}
          />

          <div>
            <label style={{ display: 'block', fontSize: '12px', fontWeight: 600, color: '#cbd5e1', marginBottom: '6px' }}>
              Ghi chú thêm (tùy chọn)
            </label>
            <textarea
              rows={2}
              value={note}
              onChange={(e) => setNote(e.target.value)}
              placeholder="Ví dụ: Đây chỉ là câu đùa với bạn bè, không phải công kích..."
              style={{
                width: '100%',
                backgroundColor: '#0c0f1d',
                border: '1px solid rgba(255, 255, 255, 0.14)',
                borderRadius: '8px',
                padding: '8px 10px',
                color: '#f1f5f9',
                fontSize: '12.5px',
                resize: 'vertical',
                boxSizing: 'border-box',
              }}
            />
          </div>

          {error && (
            <div style={{ fontSize: '12px', color: '#f87171', backgroundColor: 'rgba(239, 68, 68, 0.12)', padding: '8px 10px', borderRadius: '6px' }}>
              {error}
            </div>
          )}

          <div style={{ display: 'flex', justifyContent: 'flex-end', gap: '10px', marginTop: '4px' }}>
            <button
              type="button"
              onClick={onClose}
              disabled={submitting}
              style={{
                padding: '8px 14px',
                borderRadius: '8px',
                border: '1px solid rgba(255, 255, 255, 0.16)',
                background: 'transparent',
                color: '#cbd5e1',
                fontSize: '13px',
                cursor: 'pointer',
              }}
            >
              Hủy
            </button>
            <button
              type="submit"
              disabled={submitting || !hasChanges}
              style={{
                padding: '8px 16px',
                borderRadius: '8px',
                border: 'none',
                background: !hasChanges || submitting ? '#334155' : 'linear-gradient(135deg, #0284c7, #2563eb)',
                color: '#ffffff',
                fontSize: '13px',
                fontWeight: 600,
                cursor: !hasChanges || submitting ? 'not-allowed' : 'pointer',
              }}
            >
              {submitting
                ? 'Đang gửi...'
                : existingFeedback?.status === 'REJECTED'
                  ? 'Gửi lại báo cáo'
                  : existingFeedback
                    ? 'Cập nhật góp ý'
                    : 'Gửi báo cáo'}
            </button>
          </div>
        </form>
      </div>
    </div>
  );
}

function LabelSelectorGroup({ title, aiValue, value, options, onChange }) {
  return (
    <div>
      <div style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'center', marginBottom: '6px' }}>
        <span style={{ fontSize: '12px', fontWeight: 600, color: '#cbd5e1' }}>{title}</span>
        <span style={{ fontSize: '11px', color: '#94a3b8' }}>AI đoán: <strong>{aiValue}</strong></span>
      </div>
      <div style={{ display: 'flex', flexWrap: 'wrap', gap: '8px' }}>
        {options.map((opt) => {
          const selected = value === opt.value;
          const isAi = aiValue === opt.value;
          return (
            <button
              key={opt.value}
              type="button"
              onClick={() => onChange(opt.value)}
              style={{
                padding: '6px 10px',
                borderRadius: '7px',
                fontSize: '12px',
                fontWeight: selected ? 700 : 500,
                cursor: 'pointer',
                border: selected ? `1.5px solid ${opt.color}` : '1px solid rgba(255, 255, 255, 0.14)',
                backgroundColor: selected ? `${opt.color}22` : '#0c0f1d',
                color: selected ? opt.color : '#cbd5e1',
              }}
            >
              {opt.label}{isAi ? ' • AI' : ''}
            </button>
          );
        })}
      </div>
    </div>
  );
}
