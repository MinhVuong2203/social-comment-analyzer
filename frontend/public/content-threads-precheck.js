(function initThreadsPreCheck() {
  if (window.__scaPreCheckInitialized) return;
  window.__scaPreCheckInitialized = true;

  // --- Config & State ---
  const BACKEND_BASE = 'https://nonruinously-glariest-kyler.ngrok-free.dev';
  const LOCAL_BACKEND = 'http://localhost:8080';
  const LOCAL_AI = 'http://localhost:8000';

  const RISK_COLORS = {
    SAFE: { bg: '#064e3b', border: '#10b981', text: '#6ee7b7', label: 'An toàn' },
    CAUTION: { bg: '#78350f', border: '#f59e0b', text: '#fde68a', label: 'Cân nhắc' },
    HIGH_RISK: { bg: '#7f1d1d', border: '#ef4444', text: '#fecaca', label: 'Rủi ro cao' },
  };

  let activeInputEl = null;
  let badgeEl = null;
  let popoverEl = null;
  let isChecking = false;

  // --- DOM Compose Helpers ---
  function getComposeText(el) {
    if (!el) return '';
    return (el.tagName === 'TEXTAREA' ? el.value : (el.innerText || el.textContent || '')).trim();
  }

  function setComposeText(el, nextText) {
    if (!el) return;
    el.focus();
    if (el.tagName === 'TEXTAREA') {
      el.value = nextText;
      el.dispatchEvent(new Event('input', { bubbles: true }));
      return;
    }
    try {
      const sel = window.getSelection();
      const range = document.createRange();
      range.selectNodeContents(el);
      sel.removeAllRanges();
      sel.addRange(range);
      document.execCommand('insertText', false, nextText);
      el.dispatchEvent(new Event('input', { bubbles: true }));
    } catch (err) {
      el.textContent = nextText;
      el.dispatchEvent(new Event('input', { bubbles: true }));
    }
  }

  // --- Floating Badge & Popover UI ---
  function ensureUI() {
    if (badgeEl) return;

    badgeEl = document.createElement('button');
    badgeEl.id = 'sca-precheck-badge';
    badgeEl.type = 'button';
    badgeEl.textContent = 'Kiểm tra AI';
    Object.assign(badgeEl.style, {
      position: 'fixed',
      zIndex: '2147483646',
      display: 'none',
      padding: '6px 12px',
      borderRadius: '999px',
      border: '1px solid rgba(56, 189, 248, 0.6)',
      background: 'linear-gradient(135deg, #0f172a, #1e293b)',
      color: '#38bdf8',
      fontSize: '12px',
      fontWeight: '700',
      fontFamily: 'system-ui, -apple-system, sans-serif',
      boxShadow: '0 8px 20px rgba(0,0,0,0.45)',
      cursor: 'pointer',
    });

    badgeEl.addEventListener('click', (e) => {
      e.preventDefault();
      e.stopPropagation();
      runPreCheck();
    });

    popoverEl = document.createElement('div');
    popoverEl.id = 'sca-precheck-popover';
    Object.assign(popoverEl.style, {
      position: 'fixed',
      zIndex: '2147483647',
      display: 'none',
      width: '320px',
      maxWidth: 'calc(100vw - 24px)',
      background: '#0f172a',
      border: '1px solid rgba(148, 163, 184, 0.28)',
      borderRadius: '14px',
      padding: '14px',
      color: '#e2e8f0',
      fontFamily: 'system-ui, -apple-system, sans-serif',
      fontSize: '12.5px',
      boxShadow: '0 20px 44px rgba(0, 0, 0, 0.6)',
    });

    document.body.appendChild(badgeEl);
    document.body.appendChild(popoverEl);
  }

  function positionUI() {
    if (!activeInputEl || !badgeEl || !document.contains(activeInputEl)) {
      if (badgeEl) badgeEl.style.display = 'none';
      return;
    }
    const rect = activeInputEl.getBoundingClientRect();
    if (rect.width < 40 || rect.height < 16) {
      badgeEl.style.display = 'none';
      return;
    }
    const top = Math.max(12, Math.min(window.innerHeight - 44, rect.bottom + 8));
    const left = Math.max(12, Math.min(window.innerWidth - 120, rect.right - 108));
    badgeEl.style.top = `${top}px`;
    badgeEl.style.left = `${left}px`;
    badgeEl.style.display = 'inline-flex';

    if (popoverEl && popoverEl.style.display !== 'none') {
      popoverEl.style.top = `${Math.max(12, Math.min(window.innerHeight - 280, top + 36))}px`;
      popoverEl.style.left = `${Math.max(12, Math.min(window.innerWidth - 336, rect.right - 320))}px`;
    }
  }

  // --- Pre-Check API ---
  async function callPreCheckApi(text) {
    const body = JSON.stringify({ text, targetType: 'POST' });
    const endpoints = [
      { url: `${LOCAL_BACKEND}/api/analysis/pre-check`, mode: 'backend' },
      { url: `${BACKEND_BASE}/api/analysis/pre-check`, mode: 'backend' },
      { url: `${LOCAL_AI}/explain`, mode: 'ai' },
    ];

    for (const ep of endpoints) {
      try {
        const res = await fetch(ep.url, {
          method: 'POST',
          headers: { 'Content-Type': 'application/json' },
          credentials: ep.mode === 'backend' ? 'include' : 'omit',
          body: ep.mode === 'backend' ? body : JSON.stringify({ text }),
        });
        if (!res.ok) continue;
        const json = await res.json();
        if (ep.mode === 'backend') return json;
        const toxProb = Number(json?.toxicity?.probabilities?.TOXIC || 0);
        const hateProb = Number(json?.hate_speech?.probabilities?.HATE || 0);
        const offProb = Number(json?.hate_speech?.probabilities?.OFFENSIVE || 0);
        const safetyScore = Math.max(0, Math.round(100 - (toxProb * 50 + hateProb * 35 + offProb * 15)));
        const riskLevel = safetyScore < 50 || toxProb >= 0.5 || hateProb >= 0.5
          ? 'HIGH_RISK'
          : safetyScore < 80
            ? 'CAUTION'
            : 'SAFE';
        return {
          text,
          safetyScore,
          riskLevel,
          verdict: riskLevel === 'SAFE'
            ? 'Nội dung an toàn, có thể đăng lên Threads.'
            : riskLevel === 'CAUTION'
              ? 'Có từ ngữ hơi gắt, cân nhắc diễn đạt mềm mại hơn.'
              : 'Phát hiện rủi ro cao (Toxic/Hate Speech), nên sửa trước khi đăng.',
          riskyTokens: json?.toxicity?.top_tokens || [],
          suggestions: [],
        };
      } catch (err) {
      }
    }
    throw new Error('Không thể kết nối tới Backend hoặc AI Service.');
  }

  function renderPopoverResult(data) {
    const meta = RISK_COLORS[data.riskLevel] || RISK_COLORS.SAFE;
    const tokens = (data.riskyTokens || []).slice(0, 4);
    const suggestions = (data.suggestions || []).slice(0, 3);

    popoverEl.innerHTML = '';

    const header = document.createElement('div');
    Object.assign(header.style, {
      display: 'flex',
      justifyContent: 'space-between',
      alignItems: 'center',
      marginBottom: '10px',
    });

    const badge = document.createElement('span');
    badge.textContent = `${meta.label} • ${data.safetyScore}/100`;
    Object.assign(badge.style, {
      padding: '3px 9px',
      borderRadius: '999px',
      background: meta.bg,
      border: `1px solid ${meta.border}`,
      color: meta.text,
      fontWeight: '700',
      fontSize: '11.5px',
    });

    const closeBtn = document.createElement('button');
    closeBtn.type = 'button';
    closeBtn.textContent = '✕';
    Object.assign(closeBtn.style, {
      background: 'transparent',
      border: 'none',
      color: '#94a3b8',
      cursor: 'pointer',
      fontSize: '14px',
    });
    closeBtn.addEventListener('click', () => {
      popoverEl.style.display = 'none';
    });

    header.appendChild(badge);
    header.appendChild(closeBtn);
    popoverEl.appendChild(header);

    const verdict = document.createElement('div');
    verdict.textContent = data.verdict || '';
    verdict.style.lineHeight = '1.5';
    verdict.style.marginBottom = '10px';
    popoverEl.appendChild(verdict);

    if (tokens.length > 0) {
      const tokBox = document.createElement('div');
      tokBox.style.marginBottom = '10px';
      tokBox.innerHTML = `<div style="font-size:11px;color:#94a3b8;margin-bottom:4px;">Từ khóa ảnh hưởng:</div>`;
      tokens.forEach((t) => {
        const chip = document.createElement('span');
        chip.textContent = `${t.token} (+${Math.round(t.impact_percent || 0)}%)`;
        Object.assign(chip.style, {
          display: 'inline-block',
          margin: '0 4px 4px 0',
          padding: '2px 7px',
          borderRadius: '6px',
          background: 'rgba(239,68,68,0.2)',
          border: '1px solid rgba(248,113,113,0.45)',
          color: '#fecaca',
          fontSize: '11px',
        });
        tokBox.appendChild(chip);
      });
      popoverEl.appendChild(tokBox);
    }

    if (suggestions.length > 0) {
      const sugWrap = document.createElement('div');
      sugWrap.innerHTML = `<div style="font-size:11px;color:#94a3b8;margin-bottom:6px;">Gợi ý sửa nhanh:</div>`;
      suggestions.forEach((s) => {
        const row = document.createElement('div');
        Object.assign(row.style, {
          display: 'flex',
          alignItems: 'center',
          justifyContent: 'space-between',
          gap: '8px',
          padding: '6px 8px',
          borderRadius: '8px',
          background: 'rgba(30,41,59,0.75)',
          marginBottom: '6px',
        });
        const label = document.createElement('span');
        label.textContent = `"${s.flaggedPhrase}" → "${s.suggestion}"`;
        label.style.fontSize = '11.5px';
        row.appendChild(label);

        if (!String(s.suggestion || '').startsWith('(')) {
          const applyBtn = document.createElement('button');
          applyBtn.type = 'button';
          applyBtn.textContent = 'Sửa';
          Object.assign(applyBtn.style, {
            padding: '3px 8px',
            borderRadius: '6px',
            border: '1px solid rgba(16,185,129,0.5)',
            background: 'rgba(16,185,129,0.16)',
            color: '#34d399',
            cursor: 'pointer',
            fontSize: '11px',
            fontWeight: '700',
          });
          applyBtn.addEventListener('click', () => {
            const current = getComposeText(activeInputEl);
            const escaped = String(s.flaggedPhrase).replace(/[.*+?^${}()|[\]\\]/g, '\\$&');
            const replaced = current.replace(new RegExp(escaped, 'gi'), s.suggestion);
            setComposeText(activeInputEl, replaced);
            runPreCheck();
          });
          row.appendChild(applyBtn);
        }
        sugWrap.appendChild(row);
      });
      popoverEl.appendChild(sugWrap);
    }
  }

  async function runPreCheck() {
    if (isChecking || !activeInputEl) return;
    const text = getComposeText(activeInputEl);
    ensureUI();
    popoverEl.style.display = 'block';
    positionUI();

    if (!text) {
      popoverEl.innerHTML = '<div style="color:#94a3b8;">Hãy nhập nội dung trong ô soạn thảo Threads trước khi kiểm tra.</div>';
      return;
    }

    isChecking = true;
    badgeEl.textContent = 'Đang quét...';
    popoverEl.innerHTML = '<div style="color:#94a3b8;">Đang chấm điểm an toàn bằng PhoBERT...</div>';

    try {
      const data = await callPreCheckApi(text);
      renderPopoverResult(data);
    } catch (err) {
      popoverEl.innerHTML = `<div style="color:#fca5a5;">${err.message || 'Lỗi kiểm tra'}</div>`;
    } finally {
      isChecking = false;
      badgeEl.textContent = 'Kiểm tra AI';
    }
  }

  // --- Event Listeners ---
  function isComposeInput(el) {
    if (!el || el.nodeType !== 1) return false;
    if (el.tagName === 'TEXTAREA') return true;
    return el.getAttribute('contenteditable') === 'true' && (el.getAttribute('role') === 'textbox' || el.closest('[role="dialog"]'));
  }

  document.addEventListener('focusin', (e) => {
    const target = e.target?.closest?.('[contenteditable="true"], textarea') || e.target;
    if (isComposeInput(target)) {
      activeInputEl = target;
      ensureUI();
      positionUI();
    }
  });

  document.addEventListener('input', (e) => {
    const target = e.target?.closest?.('[contenteditable="true"], textarea') || e.target;
    if (isComposeInput(target)) {
      activeInputEl = target;
      ensureUI();
      positionUI();
    }
  });

  window.addEventListener('scroll', positionUI, true);
  window.addEventListener('resize', positionUI);
})();
