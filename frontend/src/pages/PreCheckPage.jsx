import { useEffect, useMemo, useState } from 'react';
import { apiService } from '../services/apiService';
import { getLocalUserSettings, getUserSettings } from '../services/settingsService';
import { useToast } from '../context/ToastContext';
import './PreCheckPage.css';

// --- Config ---
const HISTORY_KEY = 'precheck-draft-history';

const SAMPLES = [
  {
    label: 'Mẫu an toàn',
    targetType: 'POST',
    text: 'Hôm nay thời tiết dễ chịu thật, mình vừa hoàn thành dự án nhỏ cùng team và thấy rất vui!',
  },
  {
    label: 'Mẫu hơi gắt',
    targetType: 'REPLY',
    text: 'Quan điểm này nghe hơi vớ vẩn, bạn nói vậy làm người khác thấy khó chịu lắm đấy.',
  },
  {
    label: 'Mẫu rủi ro cao',
    targetType: 'REPLY',
    text: 'Đúng là đồ ngu, viết thế này mà cũng đăng lên mạng được à? Cút đi cho rảnh mắt!',
  },
];

const RISK_META = {
  SAFE: {
    label: 'AN TOÀN ĐỂ ĐĂNG',
    color: '#10b981',
    bg: 'rgba(16, 185, 129, 0.12)',
    border: 'rgba(16, 185, 129, 0.4)',
  },
  CAUTION: {
    label: 'CẦN CÂN NHẮC',
    color: '#f59e0b',
    bg: 'rgba(245, 158, 11, 0.12)',
    border: 'rgba(245, 158, 11, 0.4)',
  },
  HIGH_RISK: {
    label: 'RỦI RO CAO',
    color: '#ef4444',
    bg: 'rgba(239, 68, 68, 0.14)',
    border: 'rgba(239, 68, 68, 0.45)',
  },
};

// --- Highlight & Threads DOM Helpers ---
function escapeRegExp(str) {
  return String(str).replace(/[.*+?^${}()|[\]\\]/g, '\\$&');
}

function renderRiskHighlightedDraft(text, riskyTokens = []) {
  const safeText = String(text || '');
  if (!safeText || !Array.isArray(riskyTokens) || riskyTokens.length === 0) {
    return <span>{safeText}</span>;
  }

  const sorted = [...riskyTokens]
    .filter((t) => Number.isFinite(t?.start) && Number.isFinite(t?.end) && t.start >= 0 && t.end > t.start && t.end <= safeText.length)
    .sort((a, b) => a.start - b.start);

  const unique = [];
  let cursor = 0;
  for (const t of sorted) {
    if (t.start >= cursor) {
      unique.push(t);
      cursor = t.end;
    }
  }

  if (unique.length === 0) return <span>{safeText}</span>;

  const nodes = [];
  let pos = 0;
  unique.forEach((tok, idx) => {
    if (tok.start > pos) {
      nodes.push(<span key={`p-${idx}`}>{safeText.slice(pos, tok.start)}</span>);
    }
    const word = safeText.slice(tok.start, tok.end);
    nodes.push(
      <mark
        key={`r-${idx}`}
        className="pcp-risk-mark"
        title={`Từ khóa làm tăng rủi ro (+${Number(tok.impact_percent || 0).toFixed(1)}%)`}
      >
        {word}
      </mark>
    );
    pos = tok.end;
  });
  if (pos < safeText.length) {
    nodes.push(<span key="p-tail">{safeText.slice(pos)}</span>);
  }
  return nodes;
}

function readComposeBoxInPage() {
  const selectors = [
    '[role="dialog"] [contenteditable="true"][role="textbox"]',
    '[role="dialog"] [contenteditable="true"]',
    '[contenteditable="true"][role="textbox"]',
    'textarea[placeholder*="Thread"]',
    'textarea',
  ];
  for (const sel of selectors) {
    const el = document.querySelector(sel);
    if (el) {
      const value = el.tagName === 'TEXTAREA' ? el.value : (el.innerText || el.textContent || '');
      if (value && value.trim()) {
        return { found: true, text: value.trim() };
      }
    }
  }
  return { found: false, text: '' };
}

function writeComposeBoxInPage(newText) {
  const selectors = [
    '[role="dialog"] [contenteditable="true"][role="textbox"]',
    '[role="dialog"] [contenteditable="true"]',
    '[contenteditable="true"][role="textbox"]',
    'textarea',
  ];
  for (const sel of selectors) {
    const el = document.querySelector(sel);
    if (!el) continue;
    el.focus();
    if (el.tagName === 'TEXTAREA') {
      el.value = newText;
      el.dispatchEvent(new Event('input', { bubbles: true }));
      return { updated: true };
    }
    try {
      const selection = window.getSelection();
      const range = document.createRange();
      range.selectNodeContents(el);
      selection.removeAllRanges();
      selection.addRange(range);
      document.execCommand('insertText', false, newText);
      el.dispatchEvent(new Event('input', { bubbles: true }));
      return { updated: true };
    } catch (e) {
      el.textContent = newText;
      el.dispatchEvent(new Event('input', { bubbles: true }));
      return { updated: true };
    }
  }
  return { updated: false };
}

export default function PreCheckPage() {
  const toast = useToast();
  const [draft, setDraft] = useState('');
  const [targetType, setTargetType] = useState('POST');
  const [settings, setSettings] = useState(() => getLocalUserSettings());
  const [checking, setChecking] = useState(false);
  const [result, setResult] = useState(null);
  const [error, setError] = useState('');
  const [history, setHistory] = useState(() => {
    try {
      const raw = localStorage.getItem(HISTORY_KEY);
      return raw ? JSON.parse(raw) : [];
    } catch {
      return [];
    }
  });

  const hasChromeExt = useMemo(
    () => typeof chrome !== 'undefined' && Boolean(chrome?.tabs?.query) && Boolean(chrome?.scripting?.executeScript),
    []
  );

  useEffect(() => {
    getUserSettings().then((s) => setSettings(s)).catch(() => {});
  }, []);

  const persistHistory = (nextResult) => {
    if (!nextResult?.text) return;
    const entry = {
      id: Date.now(),
      text: nextResult.text,
      targetType,
      safetyScore: nextResult.safetyScore,
      riskLevel: nextResult.riskLevel,
      createdAt: new Date().toLocaleTimeString('vi-VN', { hour: '2-digit', minute: '2-digit' }),
    };
    setHistory((prev) => {
      const next = [entry, ...prev.filter((item) => item.text !== entry.text)].slice(0, 6);
      try {
        localStorage.setItem(HISTORY_KEY, JSON.stringify(next));
      } catch {
      }
      return next;
    });
  };

  const runCheck = async (customText = null, customType = null) => {
    const textToCheck = (customText ?? draft).trim();
    const typeToUse = customType ?? targetType;
    if (!textToCheck) {
      setError('Vui lòng nhập nội dung bài viết hoặc bình luận nháp cần kiểm tra.');
      return;
    }
    setChecking(true);
    setError('');
    try {
      const res = await apiService.preCheckDraft({
        text: textToCheck,
        targetType: typeToUse,
        settings,
      });
      setResult(res);
      persistHistory(res);
    } catch (err) {
      setError(err?.message || 'Không thể kiểm tra nội dung nháp.');
    } finally {
      setChecking(false);
    }
  };

  const handlePullFromThreads = async () => {
    if (!hasChromeExt) {
      toast?.warning?.('Tính năng đọc trực tiếp từ ô soạn thảo Threads chỉ khả dụng khi mở dưới dạng Chrome Extension.');
      return;
    }
    try {
      const [tab] = await chrome.tabs.query({ active: true, currentWindow: true });
      if (!tab?.id || !/threads\.(net|com)/i.test(tab.url || '')) {
        toast?.warning?.('Hãy mở tab Threads có ô soạn thảo bài viết/bình luận rồi bấm lại.');
        return;
      }
      const results = await chrome.scripting.executeScript({
        target: { tabId: tab.id },
        func: readComposeBoxInPage,
      });
      const payload = results?.[0]?.result;
      if (!payload?.found || !payload.text) {
        toast?.info?.('Chưa tìm thấy nội dung nháp đang gõ trong tab Threads hiện tại.');
        return;
      }
      setDraft(payload.text);
      toast?.success?.('Đã lấy nội dung nháp từ Threads!');
      await runCheck(payload.text, targetType);
    } catch (err) {
      toast?.error?.('Không thể đọc ô soạn thảo Threads: ' + (err?.message || 'lỗi quyền truy cập'));
    }
  };

  const handlePushToThreads = async () => {
    if (!hasChromeExt || !draft.trim()) return;
    try {
      const [tab] = await chrome.tabs.query({ active: true, currentWindow: true });
      if (!tab?.id || !/threads\.(net|com)/i.test(tab.url || '')) {
        toast?.warning?.('Vui lòng chuyển sang tab Threads có ô soạn thảo trước.');
        return;
      }
      const results = await chrome.scripting.executeScript({
        target: { tabId: tab.id },
        func: writeComposeBoxInPage,
        args: [draft],
      });
      if (results?.[0]?.result?.updated) {
        toast?.success?.('Đã cập nhật nội dung đã chỉnh sửa vào ô soạn thảo Threads!');
      } else {
        toast?.warning?.('Không tìm thấy ô soạn thảo đang mở trên tab Threads.');
      }
    } catch (err) {
      toast?.error?.('Không thể ghi vào Threads: ' + (err?.message || 'lỗi quyền'));
    }
  };

  const handleApplySuggestion = async (sugg) => {
    if (!sugg?.flaggedPhrase) return;
    const isRemovalHint = String(sugg.suggestion || '').startsWith('(');
    const replacement = isRemovalHint ? '' : sugg.suggestion;
    const regex = new RegExp(escapeRegExp(sugg.flaggedPhrase), 'gi');
    const updated = draft.replace(regex, replacement).replace(/\s{2,}/g, ' ').trim();
    setDraft(updated);
    toast?.success?.(`Đã thay thế "${sugg.flaggedPhrase}" — đang kiểm tra lại...`);
    if (updated) {
      await runCheck(updated, targetType);
    } else {
      setResult(null);
    }
  };

  const riskMeta = RISK_META[result?.riskLevel] || RISK_META.SAFE;

  return (
    <div className="pcp-page">
      <div className="pcp-hero">
        <div>
          <h2 className="pcp-hero-title">Kiểm tra an toàn trước khi đăng (Pre-post Check)</h2>
          <p className="pcp-hero-sub">
            Chấm điểm an toàn bài viết / bình luận nháp bằng PhoBERT trước khi xuất bản lên Threads &amp; gợi ý viết lại nhẹ nhàng hơn.
          </p>
        </div>
        <div className="pcp-ext-bar">
          <button
            type="button"
            className="pcp-btn pcp-btn--ext"
            onClick={handlePullFromThreads}
            title={hasChromeExt ? 'Đọc nội dung từ ô soạn thảo Threads đang mở' : 'Khả dụng khi chạy dưới dạng Chrome Extension'}
          >
            Lấy nháp từ Threads
          </button>
          {hasChromeExt && draft.trim() && (
            <button type="button" className="pcp-btn" onClick={handlePushToThreads}>
              Áp dụng lại lên Threads
            </button>
          )}
        </div>
      </div>

      <div className="pcp-grid">
        {/* --- Editor --- */}
        <div className="pcp-card">
          <div className="pcp-toolbar">
            <div className="pcp-type-group">
              <button
                type="button"
                className={`pcp-type-btn ${targetType === 'POST' ? 'pcp-type-btn--active' : ''}`}
                onClick={() => setTargetType('POST')}
              >
                Bài viết mới
              </button>
              <button
                type="button"
                className={`pcp-type-btn ${targetType === 'REPLY' ? 'pcp-type-btn--active' : ''}`}
                onClick={() => setTargetType('REPLY')}
              >
                Bình luận / Reply
              </button>
            </div>

            <div className="pcp-samples">
              {SAMPLES.map((s) => (
                <button
                  key={s.label}
                  type="button"
                  className="pcp-sample-pill"
                  onClick={() => {
                    setDraft(s.text);
                    setTargetType(s.targetType);
                    runCheck(s.text, s.targetType);
                  }}
                >
                  {s.label}
                </button>
              ))}
            </div>
          </div>

          <textarea
            className="pcp-textarea"
            value={draft}
            onChange={(e) => setDraft(e.target.value)}
            placeholder="Nhập hoặc dán nội dung bạn định đăng lên Threads để AI kiểm tra mức độ Toxic, Hate Speech, Sắc thái và đối chiếu với ngưỡng cá nhân..."
          />

          <div className="pcp-editor-footer">
            <span>
              {draft.length} ký tự • Ngưỡng cá nhân: Toxic {settings.toxicThreshold}% / Hate {settings.hateThreshold}%
            </span>
            <div style={{ display: 'flex', gap: 8 }}>
              {draft && (
                <button
                  type="button"
                  className="pcp-btn"
                  onClick={() => {
                    setDraft('');
                    setResult(null);
                    setError('');
                  }}
                >
                  Xóa nháp
                </button>
              )}
              <button
                type="button"
                className="pcp-btn pcp-btn--primary"
                disabled={checking || !draft.trim()}
                onClick={() => runCheck()}
              >
                {checking ? 'Đang kiểm tra...' : 'Kiểm tra ngay'}
              </button>
            </div>
          </div>

          {error && (
            <div className="pcp-warning-item" style={{ background: 'rgba(239,68,68,0.14)', borderColor: 'rgba(239,68,68,0.4)', color: '#fecaca' }}>
              {error}
            </div>
          )}

          {history.length > 0 && (
            <div style={{ marginTop: 6 }}>
              <div style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'center', marginBottom: 6 }}>
                <span style={{ fontSize: 11, fontWeight: 700, textTransform: 'uppercase', color: '#94a3b8' }}>
                  Lịch sử kiểm tra gần đây
                </span>
                <button
                  type="button"
                  style={{ background: 'none', border: 'none', color: '#94a3b8', fontSize: 11, cursor: 'pointer' }}
                  onClick={() => {
                    setHistory([]);
                    try { localStorage.removeItem(HISTORY_KEY); } catch {}
                  }}
                >
                  Xóa lịch sử
                </button>
              </div>
              <div className="pcp-history-list">
                {history.map((item) => {
                  const meta = RISK_META[item.riskLevel] || RISK_META.SAFE;
                  return (
                    <div
                      key={item.id}
                      className="pcp-history-item"
                      onClick={() => {
                        setDraft(item.text);
                        setTargetType(item.targetType || 'POST');
                        runCheck(item.text, item.targetType || 'POST');
                      }}
                    >
                      <span style={{ fontSize: 12, color: '#cbd5e1', overflow: 'hidden', textOverflow: 'ellipsis', whiteSpace: 'nowrap', maxWidth: '75%' }}>
                        {item.text}
                      </span>
                      <span style={{ fontSize: 11, fontWeight: 700, color: meta.color }}>
                        {item.safetyScore}/100 ({item.createdAt})
                      </span>
                    </div>
                  );
                })}
              </div>
            </div>
          )}
        </div>

        {/* --- Result Panel --- */}
        <div className="pcp-card">
          {!result ? (
            <div style={{ padding: '44px 16px', textAlign: 'center', color: '#94a3b8', fontSize: 13 }}>
              Nhập nội dung bên trái hoặc chọn một mẫu thử để xem <strong>Điểm an toàn (0–100)</strong>, từ khóa rủi ro và gợi ý diễn đạt lại trước khi đăng.
            </div>
          ) : (
            <>
              <div
                className="pcp-score-banner"
                style={{ background: riskMeta.bg, borderColor: riskMeta.border }}
              >
                <div
                  className="pcp-score-ring"
                  style={{ borderColor: riskMeta.color, color: riskMeta.color }}
                >
                  <span className="pcp-score-num">{result.safetyScore}</span>
                  <span className="pcp-score-unit">/100</span>
                </div>
                <div style={{ display: 'flex', flexDirection: 'column', gap: 4 }}>
                  <div style={{ display: 'flex', alignItems: 'center', gap: 8, flexWrap: 'wrap' }}>
                    <span style={{ fontSize: 13, fontWeight: 800, color: riskMeta.color }}>
                      {riskMeta.label}
                    </span>
                    {result.explanation?.method === 'offline_heuristic' && (
                      <span style={{ fontSize: 10, fontWeight: 700, padding: '2px 6px', borderRadius: 6, background: 'rgba(245,158,11,0.2)', color: '#fbbf24' }}>
                        Chế độ offline
                      </span>
                    )}
                  </div>
                  <div style={{ fontSize: 12.5, color: '#e2e8f0', lineHeight: 1.45 }}>
                    {result.verdict}
                  </div>
                </div>
              </div>

              {Array.isArray(result.thresholdWarnings) && result.thresholdWarnings.length > 0 && (
                <div className="pcp-warning-list">
                  {result.thresholdWarnings.map((w, idx) => (
                    <div key={idx} className="pcp-warning-item">
                      ⚠ {w}
                    </div>
                  ))}
                </div>
              )}

              <div>
                <div style={{ fontSize: 11, fontWeight: 700, textTransform: 'uppercase', color: '#94a3b8', marginBottom: 6 }}>
                  Từ khóa nhạy cảm cần chú ý
                </div>
                <div className="pcp-preview-box">
                  {renderRiskHighlightedDraft(result.text, result.riskyTokens)}
                </div>
              </div>

              {Array.isArray(result.suggestions) && result.suggestions.length > 0 && (
                <div>
                  <div style={{ fontSize: 11, fontWeight: 700, textTransform: 'uppercase', color: '#94a3b8', marginBottom: 6 }}>
                    Gợi ý viết lại mềm mại hơn
                  </div>
                  <div className="pcp-sugg-list">
                    {result.suggestions.map((sugg, idx) => (
                      <div key={idx} className="pcp-sugg-item">
                        <div style={{ display: 'flex', flexDirection: 'column', gap: 3 }}>
                          <div style={{ fontSize: 12.5 }}>
                            <span style={{ color: '#fca5a5', textDecoration: 'line-through', marginRight: 6 }}>
                              {sugg.flaggedPhrase}
                            </span>
                            → <strong style={{ color: '#34d399' }}>{sugg.suggestion}</strong>
                          </div>
                          <div style={{ fontSize: 11.5, color: '#94a3b8' }}>{sugg.reason}</div>
                        </div>
                        <button
                          type="button"
                          className="pcp-btn"
                          style={{ padding: '5px 10px', fontSize: 11, whiteSpace: 'nowrap' }}
                          onClick={() => handleApplySuggestion(sugg)}
                        >
                          Áp dụng
                        </button>
                      </div>
                    ))}
                  </div>
                </div>
              )}

              {result.explanation && (
                <div className="pcp-task-mini-grid">
                  {[
                    { key: 'toxicity', title: 'Toxicity' },
                    { key: 'hate_speech', title: 'Hate Speech' },
                    { key: 'sentiment', title: 'Sentiment' },
                  ].map((t) => {
                    const taskData = result.explanation[t.key];
                    return (
                      <div key={t.key} className="pcp-task-mini">
                        <span style={{ fontSize: 10.5, color: '#94a3b8', fontWeight: 700 }}>{t.title}</span>
                        <strong style={{ fontSize: 12.5, color: '#f8fafc' }}>
                          {taskData?.label || 'N/A'} ({Math.round((taskData?.confidence || 0) * 100)}%)
                        </strong>
                      </div>
                    );
                  })}
                </div>
              )}
            </>
          )}
        </div>
      </div>
    </div>
  );
}
