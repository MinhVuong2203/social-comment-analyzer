import { useEffect, useMemo, useState } from 'react';
import {
  Flame,
  AlertTriangle,
  TrendingUp,
  TrendingDown,
  Search,
  ExternalLink,
  RefreshCw,
  Info,
  ChevronRight,
  Scale,
  ArrowUpDown,
} from 'lucide-react';
import { apiService } from '../../services/apiService';
import './PostComparisonView.css';

const SORT_OPTIONS = [
  { id: 'controversy-desc', label: 'Tranh cãi nhất', sortBy: 'controversy', order: 'desc' },
  { id: 'toxic-desc',       label: 'Toxic cao nhất', sortBy: 'toxic',       order: 'desc' },
  { id: 'net-desc',         label: 'Net cao nhất',   sortBy: 'netSentiment', order: 'desc' },
  { id: 'net-asc',          label: 'Net thấp nhất',  sortBy: 'netSentiment', order: 'asc'  },
  { id: 'replies-desc',     label: 'Nhiều reply',    sortBy: 'replies',     order: 'desc' },
];

const CONTROVERSY_META = {
  HIGH:   { label: 'Tranh cãi cao',  className: 'pc-pill--high',   color: '#f59e0b' },
  MEDIUM: { label: 'Tranh luận vừa', className: 'pc-pill--medium', color: '#38bdf8' },
  LOW:    { label: 'Ít tranh cãi',   className: 'pc-pill--low',    color: '#94a3b8' },
};

function formatPostDate(ts) {
  if (!ts) return 'Không rõ ngày';
  const d = new Date(ts);
  if (Number.isNaN(d.getTime())) return 'Không rõ ngày';
  return d.toLocaleDateString('vi-VN', { day: '2-digit', month: '2-digit', year: 'numeric' });
}

function formatNetSentiment(value) {
  const num = Number(value) || 0;
  if (num > 0) return `+${num}`;
  return `${num}`;
}

function getToxicColor(percent) {
  if (percent > 25) return '#ef4444';
  if (percent > 10) return '#f59e0b';
  return '#10b981';
}

function getNetColor(value) {
  if (value > 5) return '#10b981';
  if (value < -5) return '#f87171';
  return '#94a3b8';
}

function getPostTitle(item) {
  const trimmed = item?.text?.trim();
  return trimmed ? trimmed : `Bài viết ${item?.postId || ''}`;
}

function buildControversyInsight(item) {
  const gap = Math.abs(item.positivePercent - item.negativePercent);
  if (gap <= 10) {
    return `Ý kiến chia rẽ gần như cân bằng giữa tích cực (${item.positivePercent}%) và tiêu cực (${item.negativePercent}%) trên ${item.analyzedReplies} bình luận.`;
  }
  return `Hai luồng ý kiến đối lập nổi bật (${item.positivePercent}% tích cực so với ${item.negativePercent}% tiêu cực) trên ${item.analyzedReplies} bình luận.`;
}

function sortItemsClient(items, sortBy, order) {
  const dir = order === 'asc' ? 1 : -1;
  return [...items].sort((a, b) => {
    let diff = 0;
    if (sortBy === 'controversy') {
      diff = (a.controversyScore - b.controversyScore) * dir;
      if (diff === 0) diff = b.analyzedReplies - a.analyzedReplies;
      if (diff === 0) diff = b.toxicPercent - a.toxicPercent;
    } else if (sortBy === 'toxic') {
      diff = (a.toxicPercent - b.toxicPercent) * dir;
      if (diff === 0) diff = b.toxicCount - a.toxicCount;
      if (diff === 0) diff = b.analyzedReplies - a.analyzedReplies;
    } else if (sortBy === 'netSentiment') {
      diff = (a.netSentiment - b.netSentiment) * dir;
      if (diff === 0) diff = b.analyzedReplies - a.analyzedReplies;
    } else if (sortBy === 'replies') {
      diff = (a.analyzedReplies - b.analyzedReplies) * dir;
      if (diff === 0) diff = b.controversyScore - a.controversyScore;
    }
    return diff !== 0 ? diff : String(a.postId).localeCompare(String(b.postId));
  });
}

/* ── Thanh phân cực 3 màu (Pos / Neu / Neg) ── */
function PolarizationBar({ item, height = 6 }) {
  return (
    <div
      className="pc-polar-bar"
      style={{ height }}
      title={`Tích cực ${item.positivePercent}% (${item.positiveCount}) · Trung tính ${item.neutralPercent}% (${item.neutralCount}) · Tiêu cực ${item.negativePercent}% (${item.negativeCount})`}
    >
      {item.positivePercent > 0 && (
        <div className="pc-polar-seg pc-polar-seg--pos" style={{ width: `${item.positivePercent}%` }} />
      )}
      {item.neutralPercent > 0 && (
        <div className="pc-polar-seg pc-polar-seg--neu" style={{ width: `${item.neutralPercent}%` }} />
      )}
      {item.negativePercent > 0 && (
        <div className="pc-polar-seg pc-polar-seg--neg" style={{ width: `${item.negativePercent}%` }} />
      )}
    </div>
  );
}

/* ── Thanh cân bằng 2 chiều cho Net Sentiment (-100 .. +100) ── */
function NetSentimentBar({ value }) {
  const clamped = Math.max(-100, Math.min(100, Number(value) || 0));
  const halfWidth = Math.abs(clamped) / 2;
  const isPositive = clamped >= 0;
  return (
    <div className="pc-net-track" aria-hidden="true">
      <span className="pc-net-center" />
      <span
        className={`pc-net-fill ${isPositive ? 'pc-net-fill--pos' : 'pc-net-fill--neg'}`}
        style={
          isPositive
            ? { left: '50%', width: `${halfWidth}%` }
            : { left: `${50 - halfWidth}%`, width: `${halfWidth}%` }
        }
      />
    </div>
  );
}

/* ── Biểu đồ phân tán 2 chiều SVG (Net Sentiment vs Điểm tranh cãi / Toxic) ── */
function ComparisonScatterChart({ items, mostControversialId, onSelectPost }) {
  const [yMetric, setYMetric] = useState('controversy');
  const [hoveredId, setHoveredId] = useState(null);

  const W = 440;
  const H = 190;
  const PAD = { top: 18, right: 18, bottom: 28, left: 34 };
  const plotW = W - PAD.left - PAD.right;
  const plotH = H - PAD.top - PAD.bottom;

  const maxReplies = Math.max(1, ...items.map(i => i.analyzedReplies));
  const toX = (net) => PAD.left + ((Math.max(-100, Math.min(100, net)) + 100) / 200) * plotW;
  const toY = (val) => PAD.top + (1 - Math.max(0, Math.min(100, val)) / 100) * plotH;
  const toR = (replies) => 4.5 + Math.sqrt(replies / maxReplies) * 4.5;

  const activeItem =
    items.find(i => i.postId === hoveredId) ||
    items.find(i => i.postId === mostControversialId) ||
    items[0];

  const zoneLeft = toX(-20);
  const zoneWidth = toX(20) - zoneLeft;

  return (
    <div className="st-section pc-scatter-card">
      <div className="st-section-head pc-scatter-head">
        <div className="pc-scatter-title-group">
          <span className="st-section-icon">◎</span>
          <span className="st-section-title">Bản đồ phân bố bài viết</span>
        </div>
        <div className="pc-axis-toggle" role="group" aria-label="Chọn trục dọc biểu đồ">
          <button
            type="button"
            className={`pc-axis-btn ${yMetric === 'controversy' ? 'pc-axis-btn--active' : ''}`}
            onClick={() => setYMetric('controversy')}
          >
            Tranh cãi
          </button>
          <button
            type="button"
            className={`pc-axis-btn ${yMetric === 'toxic' ? 'pc-axis-btn--active' : ''}`}
            onClick={() => setYMetric('toxic')}
          >
            Tỉ lệ Toxic
          </button>
        </div>
      </div>

      <div className="pc-scatter-wrap">
        <svg viewBox={`0 0 ${W} ${H}`} className="pc-scatter-svg" role="img" aria-label="Biểu đồ phân tán so sánh các bài viết">
          {/* Vùng gần cân bằng Net [-20, +20] */}
          <rect
            x={zoneLeft}
            y={PAD.top}
            width={zoneWidth}
            height={plotH}
            className="pc-scatter-zone"
          />

          {/* Lưới ngang Y */}
          {[0, 25, 50, 75, 100].map(tick => {
            const y = toY(tick);
            return (
              <g key={tick}>
                <line x1={PAD.left} y1={y} x2={W - PAD.right} y2={y} className="pc-grid-line" />
                <text x={PAD.left - 6} y={y + 3} textAnchor="end" className="pc-axis-label">
                  {tick}{yMetric === 'toxic' ? '%' : ''}
                </text>
              </g>
            );
          })}

          {/* Trục dọc Net = 0 */}
          <line
            x1={toX(0)}
            y1={PAD.top}
            x2={toX(0)}
            y2={PAD.top + plotH}
            className="pc-zero-line"
          />

          {/* Nhãn trục X */}
          {[-100, -50, 0, 50, 100].map(tick => (
            <text
              key={tick}
              x={toX(tick)}
              y={H - 8}
              textAnchor="middle"
              className="pc-axis-label"
            >
              {tick > 0 ? `+${tick}` : tick}
            </text>
          ))}

          <text x={toX(0)} y={PAD.top - 5} textAnchor="middle" className="pc-zone-label">
            Cân bằng (Net ≈ 0)
          </text>

          {/* Các điểm bài viết */}
          {items.map(item => {
            const cx = toX(item.netSentiment);
            const yVal = yMetric === 'controversy' ? item.controversyScore : item.toxicPercent;
            const cy = toY(yVal);
            const r = toR(item.analyzedReplies);
            const isTop = item.postId === mostControversialId;
            const isActive = activeItem?.postId === item.postId;
            const color =
              yMetric === 'toxic'
                ? getToxicColor(item.toxicPercent)
                : (CONTROVERSY_META[item.controversyLevel]?.color || '#94a3b8');

            return (
              <g
                key={item.postId}
                className="pc-dot-group"
                onMouseEnter={() => setHoveredId(item.postId)}
                onMouseLeave={() => setHoveredId(null)}
                onClick={() => onSelectPost(item.postId)}
              >
                {isTop && (
                  <circle cx={cx} cy={cy} r={r + 4.5} className="pc-dot-halo" stroke={color} />
                )}
                <circle
                  cx={cx}
                  cy={cy}
                  r={isActive ? r + 1.5 : r}
                  fill={color}
                  fillOpacity={isActive ? 0.95 : 0.72}
                  stroke={isActive ? '#ffffff' : color}
                  strokeWidth={isActive ? 1.8 : 1}
                />
              </g>
            );
          })}
        </svg>
      </div>

      {/* Thanh chi tiết điểm đang chọn/hover (không bao giờ bị tràn khung popup) */}
      {activeItem && (
        <div className="pc-scatter-focus" onClick={() => onSelectPost(activeItem.postId)} role="button" tabIndex={0}
          onKeyDown={e => { if (e.key === 'Enter' || e.key === ' ') onSelectPost(activeItem.postId); }}>
          <div className="pc-scatter-focus-main">
            <span className="pc-scatter-focus-title">{getPostTitle(activeItem)}</span>
            <span className="pc-scatter-focus-stats">
              Tranh cãi <strong>{activeItem.controversyScore}</strong> · Toxic{' '}
              <strong style={{ color: getToxicColor(activeItem.toxicPercent) }}>{activeItem.toxicPercent}%</strong> · Net{' '}
              <strong style={{ color: getNetColor(activeItem.netSentiment) }}>{formatNetSentiment(activeItem.netSentiment)}</strong> ·{' '}
              {activeItem.analyzedReplies} replies
            </span>
          </div>
          <ChevronRight size={14} className="pc-row-chevron" />
        </div>
      )}

      <div className="pc-scatter-legend">
        <span>Trục ngang: Net Sentiment (-100 → +100)</span>
        <span>Kích thước điểm: Số reply · Nhấn để xem chi tiết</span>
      </div>
    </div>
  );
}

/* ── Spotlight trả lời trực tiếp "Bài nào gây tranh cãi nhất?" ── */
function ControversySpotlight({ item, onSelectPost }) {
  if (!item) {
    return (
      <div className="pc-spotlight pc-spotlight--calm">
        <div className="pc-spotlight-head">
          <span className="pc-spotlight-kicker">
            <Scale size={13} />
            Bài nào gây tranh cãi nhất?
          </span>
        </div>
        <p className="pc-spotlight-calm-text">
          Chưa có bài viết nào gây tranh cãi nổi bật. Các bài viết đã phân tích hiện tại chủ yếu đồng thuận một chiều (đa số tích cực hoặc đa số tiêu cực) hoặc mang sắc thái trung tính.
        </p>
      </div>
    );
  }

  const levelMeta = CONTROVERSY_META[item.controversyLevel] || CONTROVERSY_META.LOW;

  return (
    <div className="pc-spotlight">
      <div className="pc-spotlight-head">
        <span className="pc-spotlight-kicker">
          <Flame size={13} />
          Bài viết gây tranh cãi nhất
        </span>
        <div className="pc-spotlight-badges">
          <span className={`pc-pill ${levelMeta.className}`}>{levelMeta.label}</span>
          {item.lowSample && <span className="pc-pill pc-pill--sample">Ít mẫu (&lt;5)</span>}
        </div>
      </div>

      <div className="pc-spotlight-body">
        <div className="pc-spotlight-score-box" title={`Điểm tranh cãi thuần (chưa làm mượt cỡ mẫu): ${item.rawControversyScore}/100`}>
          <span className="pc-spotlight-score">{item.controversyScore}</span>
          <span className="pc-spotlight-score-unit">/ 100 điểm</span>
        </div>
        <div className="pc-spotlight-info">
          <p className="pc-spotlight-text" title={getPostTitle(item)}>
            {getPostTitle(item)}
          </p>
          <div className="pc-spotlight-meta">
            <span>{formatPostDate(item.timestamp)}</span>
            <span>·</span>
            <span>{item.analyzedReplies} replies đã phân tích</span>
            <span>·</span>
            <span style={{ color: getToxicColor(item.toxicPercent) }}>
              Toxic {item.toxicPercent}%
            </span>
            <span>·</span>
            <span style={{ color: getNetColor(item.netSentiment) }}>
              Net {formatNetSentiment(item.netSentiment)}
            </span>
          </div>
        </div>
      </div>

      <div className="pc-spotlight-polar">
        <PolarizationBar item={item} height={8} />
        <div className="pc-polar-legend">
          <span className="pc-polar-item pc-polar-item--pos">
            Tích cực {item.positivePercent}% ({item.positiveCount})
          </span>
          <span className="pc-polar-item pc-polar-item--neu">
            Trung tính {item.neutralPercent}% ({item.neutralCount})
          </span>
          <span className="pc-polar-item pc-polar-item--neg">
            Tiêu cực {item.negativePercent}% ({item.negativeCount})
          </span>
        </div>
      </div>

      <p className="pc-spotlight-insight">{buildControversyInsight(item)}</p>

      <div className="pc-spotlight-actions">
        <button
          type="button"
          className="pc-btn-primary"
          onClick={() => onSelectPost(item.postId)}
        >
          Xem thống kê chi tiết
          <ChevronRight size={13} />
        </button>
        {item.permalink && (
          <a
            href={item.permalink}
            target="_blank"
            rel="noopener noreferrer"
            className="pc-btn-link"
          >
            Mở trên Threads
            <ExternalLink size={12} />
          </a>
        )}
      </div>
    </div>
  );
}

/* ── Mini Highlights: Toxic cao nhất, Tích cực nhất, Tiêu cực nhất ── */
function HighlightsStrip({ highlights, onSelectPost }) {
  const cards = [
    {
      key: 'toxic',
      label: 'TOXIC CAO NHẤT',
      icon: <AlertTriangle size={12} />,
      iconColor: '#f87171',
      item: highlights?.mostToxic,
      value: highlights?.mostToxic ? `${highlights.mostToxic.toxicPercent}%` : '0%',
      sub: highlights?.mostToxic
        ? `${highlights.mostToxic.toxicCount}/${highlights.mostToxic.analyzedReplies} replies`
        : 'Chưa ghi nhận toxic',
      valueColor: highlights?.mostToxic ? getToxicColor(highlights.mostToxic.toxicPercent) : '#10b981',
    },
    {
      key: 'positive',
      label: 'NET CAO NHẤT',
      icon: <TrendingUp size={12} />,
      iconColor: '#10b981',
      item: highlights?.mostPositive,
      value: highlights?.mostPositive ? formatNetSentiment(highlights.mostPositive.netSentiment) : '—',
      sub: highlights?.mostPositive
        ? `${highlights.mostPositive.positivePercent}% tích cực`
        : 'Chưa có dữ liệu',
      valueColor: '#10b981',
    },
    {
      key: 'negative',
      label: highlights?.mostNegative && highlights.mostNegative.netSentiment < 0 ? 'TIÊU CỰC NHẤT' : 'NET THẤP NHẤT',
      icon: <TrendingDown size={12} />,
      iconColor: '#f87171',
      item: highlights?.mostNegative,
      value: highlights?.mostNegative ? formatNetSentiment(highlights.mostNegative.netSentiment) : '—',
      sub: highlights?.mostNegative
        ? `${highlights.mostNegative.negativePercent}% tiêu cực`
        : 'Chưa có bài tiêu cực',
      valueColor: highlights?.mostNegative ? getNetColor(highlights.mostNegative.netSentiment) : '#94a3b8',
    },
  ];

  return (
    <div className="pc-highlights-grid">
      {cards.map(c => (
        <button
          key={c.key}
          type="button"
          className={`pc-hl-card ${c.item ? 'pc-hl-card--clickable' : ''}`}
          disabled={!c.item}
          onClick={() => c.item && onSelectPost(c.item.postId)}
          title={c.item ? getPostTitle(c.item) : undefined}
        >
          <div className="pc-hl-head">
            <span className="pc-hl-label">{c.label}</span>
            <span style={{ color: c.iconColor, display: 'inline-flex' }}>{c.icon}</span>
          </div>
          <div className="pc-hl-val" style={{ color: c.valueColor }}>{c.value}</div>
          <div className="pc-hl-sub">{c.sub}</div>
          {c.item && <div className="pc-hl-post">{getPostTitle(c.item)}</div>}
        </button>
      ))}
    </div>
  );
}

export default function PostComparisonView({ onSelectPost, onGoToDetail, refreshKey = 0 }) {
  const [minComments, setMinComments] = useState(0);
  const [sortBy, setSortBy] = useState('controversy');
  const [order, setOrder] = useState('desc');
  const [search, setSearch] = useState('');
  const [showFormula, setShowFormula] = useState(false);
  const [manualReload, setManualReload] = useState(0);

  const queryKey = `${minComments}-${refreshKey}-${manualReload}`;
  const [fetched, setFetched] = useState(null);

  useEffect(() => {
    let ignore = false;
    apiService.comparePosts({ sortBy: 'controversy', order: 'desc', minComments })
      .then(data => {
        if (!ignore) setFetched({ queryKey, data, error: null });
      })
      .catch(err => {
        if (!ignore) setFetched({ queryKey, data: null, error: err.message });
      });
    return () => { ignore = true; };
  }, [queryKey, minComments]);

  const loading = fetched?.queryKey !== queryKey;
  const data = fetched?.queryKey === queryKey ? fetched.data : null;
  const error = fetched?.queryKey === queryKey ? fetched.error : null;

  const visibleItems = useMemo(() => {
    const raw = data?.items || [];
    const q = search.trim().toLowerCase();
    const filtered = q
      ? raw.filter(item =>
          getPostTitle(item).toLowerCase().includes(q) ||
          String(item.postId).toLowerCase().includes(q)
        )
      : raw;
    return sortItemsClient(filtered, sortBy, order);
  }, [data, search, sortBy, order]);

  const handleHeaderSort = (column) => {
    if (sortBy === column) {
      setOrder(prev => (prev === 'desc' ? 'asc' : 'desc'));
    } else {
      setSortBy(column);
      setOrder('desc');
    }
  };

  const activePresetId = SORT_OPTIONS.find(o => o.sortBy === sortBy && o.order === order)?.id || null;
  const mostControversialId = data?.highlights?.mostControversial?.postId ?? null;

  return (
    <div className="pc-wrap">
      {/* ── Thanh trạng thái phủ phân tích + Giải thích công thức ── */}
      <div className="pc-toolbar-meta">
        <span className="pc-coverage">
          {data
            ? `${data.analyzedPosts}/${data.totalPosts} bài đã phân tích`
            : 'Đang tổng hợp dữ liệu các bài viết...'}
          {data && data.unanalyzedPosts > 0 && (
            <span className="pc-coverage-muted"> ({data.unanalyzedPosts} bài chưa phân tích)</span>
          )}
        </span>
        <div className="pc-toolbar-actions">
          <button
            type="button"
            className={`pc-icon-btn ${showFormula ? 'pc-icon-btn--active' : ''}`}
            onClick={() => setShowFormula(v => !v)}
            title="Cách tính Điểm tranh cãi và Net Sentiment"
          >
            <Info size={12} />
            <span>Công thức</span>
          </button>
          <button
            type="button"
            className="pc-icon-btn"
            onClick={() => setManualReload(n => n + 1)}
            disabled={loading}
            title="Làm mới bảng xếp hạng"
          >
            <RefreshCw size={12} className={loading ? 'pc-spin' : ''} />
          </button>
        </div>
      </div>

      {showFormula && (
        <div className="pc-formula-box">
          <div className="pc-formula-row">
            <strong>Điểm tranh cãi (0–100):</strong>{' '}
            <code>2 × min(Tích cực, Tiêu cực) / (N + {data?.controversySmoothingK ?? 5}) × 100</code>
            <p>
              Cao nhất khi Tích cực và Tiêu cực gần cân bằng và chiếm tỉ trọng lớn. Bài toàn Trung tính hoặc đồng thuận chê 100% có điểm 0; hệ số làm mượt +{data?.controversySmoothingK ?? 5} tránh việc bài chỉ có 1–2 reply xếp #1 giả tạo.
            </p>
          </div>
          <div className="pc-formula-row">
            <strong>Net Sentiment (-100 → +100):</strong>{' '}
            <code>(Tích cực − Tiêu cực) / N × 100</code>
          </div>
          <div className="pc-formula-row">
            <strong>Tỉ lệ Toxic (0–100%):</strong>{' '}
            <code>Số bình luận Toxic / N × 100</code>
          </div>
        </div>
      )}

      {error && <p className="st-error">⚠️ {error}</p>}
      {loading && <p className="st-empty">Đang tổng hợp bảng xếp hạng bài viết...</p>}

      {/* ── Trạng thái chưa có bài viết nào được phân tích ── */}
      {!loading && !error && data && data.analyzedPosts === 0 && (
        <div className="st-section pc-empty-state">
          <p className="pc-empty-title">Chưa có bài viết nào được phân tích</p>
          <p className="st-empty">
            {data.totalPosts > 0
              ? `Bạn có ${data.totalPosts} bài viết nhưng chưa bài nào chạy phân tích AI. Hãy chọn một bài viết để phân tích trước khi so sánh.`
              : 'Chưa có bài viết nào được đồng bộ từ Threads.'}
          </p>
          {data.totalPosts > 0 && onGoToDetail && (
            <button type="button" className="pc-btn-primary" onClick={onGoToDetail}>
              Chuyển sang Chi tiết bài viết
              <ChevronRight size={13} />
            </button>
          )}
        </div>
      )}

      {/* ── Nội dung so sánh khi có ít nhất 1 bài đã phân tích ── */}
      {!loading && !error && data && data.analyzedPosts > 0 && (
        <>
          {data.analyzedPosts === 1 && (
            <div className="pc-notice">
              Bạn mới phân tích <strong>1 bài viết</strong>. Hãy phân tích thêm ít nhất 1 bài khác để so sánh giữa các bài trực quan hơn.
            </div>
          )}

          {/* 1. Spotlight trả lời "Bài nào gây tranh cãi nhất?" */}
          <ControversySpotlight
            item={data.highlights?.mostControversial}
            onSelectPost={onSelectPost}
          />

          {/* 2. Mini highlights: Toxic / Net cao nhất / Net thấp nhất */}
          {data.items.length > 0 && (
            <HighlightsStrip highlights={data.highlights} onSelectPost={onSelectPost} />
          )}

          {/* 3. Biểu đồ phân tán 2 chiều SVG */}
          {data.items.length >= 2 && (
            <ComparisonScatterChart
              items={data.items}
              mostControversialId={mostControversialId}
              onSelectPost={onSelectPost}
            />
          )}

          {/* 4. Bảng xếp hạng các bài viết */}
          <div className="st-section pc-ranking-section">
            <div className="st-section-head">
              <span className="st-section-icon">▤</span>
              <span className="st-section-title">Bảng xếp hạng bài viết</span>
              <span className="st-section-meta">{visibleItems.length} bài</span>
            </div>

            {/* Bộ điều khiển sắp xếp */}
            <div className="pc-sort-pills" role="group" aria-label="Sắp xếp bảng xếp hạng">
              {SORT_OPTIONS.map(opt => (
                <button
                  key={opt.id}
                  type="button"
                  className={`pc-sort-pill ${activePresetId === opt.id ? 'pc-sort-pill--active' : ''}`}
                  onClick={() => {
                    setSortBy(opt.sortBy);
                    setOrder(opt.order);
                  }}
                >
                  {opt.label}
                </button>
              ))}
            </div>

            {/* Tìm kiếm + Lọc ít bình luận */}
            <div className="pc-filter-bar">
              <div className="pc-search-box">
                <Search size={12} className="pc-search-icon" />
                <input
                  type="text"
                  className="pc-search-input"
                  placeholder="Tìm theo nội dung bài viết..."
                  value={search}
                  onChange={e => setSearch(e.target.value)}
                />
              </div>
              <label className="pc-filter-check">
                <input
                  type="checkbox"
                  checked={minComments >= 5}
                  onChange={e => setMinComments(e.target.checked ? 5 : 0)}
                />
                <span>Ẩn bài &lt; 5 reply</span>
              </label>
            </div>

            {visibleItems.length === 0 ? (
              <p className="st-empty">
                {minComments >= 5 && data.items.length === 0
                  ? 'Không có bài viết nào đạt từ 5 bình luận đã phân tích trở lên. Bỏ chọn bộ lọc để xem tất cả.'
                  : 'Không tìm thấy bài viết nào khớp với từ khóa tìm kiếm.'}
              </p>
            ) : (
              <>
                {/* Bảng đầy đủ cho màn hình rộng (>= 640px) */}
                <div className="pc-table-wrap">
                  <table className="pc-table">
                    <thead>
                      <tr>
                        <th className="pc-col-rank">#</th>
                        <th className="pc-col-post">Bài viết</th>
                        <th className="pc-col-metric">
                          <button type="button" className="pc-th-btn" onClick={() => handleHeaderSort('controversy')}>
                            Tranh cãi
                            <ArrowUpDown size={10} className={sortBy === 'controversy' ? 'pc-th-active' : ''} />
                          </button>
                        </th>
                        <th className="pc-col-metric">
                          <button type="button" className="pc-th-btn" onClick={() => handleHeaderSort('toxic')}>
                            Tỉ lệ Toxic
                            <ArrowUpDown size={10} className={sortBy === 'toxic' ? 'pc-th-active' : ''} />
                          </button>
                        </th>
                        <th className="pc-col-metric">
                          <button type="button" className="pc-th-btn" onClick={() => handleHeaderSort('netSentiment')}>
                            Net Sentiment
                            <ArrowUpDown size={10} className={sortBy === 'netSentiment' ? 'pc-th-active' : ''} />
                          </button>
                        </th>
                        <th className="pc-col-act" />
                      </tr>
                    </thead>
                    <tbody>
                      {visibleItems.map((item, idx) => {
                        const rank = idx + 1;
                        const levelMeta = CONTROVERSY_META[item.controversyLevel] || CONTROVERSY_META.LOW;
                        const isTopControversy = item.postId === mostControversialId;
                        const hasPending = item.totalReplies > item.analyzedReplies;
                        return (
                          <tr
                            key={item.postId}
                            className={`pc-row ${isTopControversy ? 'pc-row--top' : ''}`}
                            onClick={() => onSelectPost(item.postId)}
                          >
                            <td className="pc-col-rank">
                              <span className={`pc-rank-badge ${rank <= 3 ? `pc-rank-badge--${rank}` : ''}`}>
                                {rank}
                              </span>
                            </td>
                            <td className="pc-col-post">
                              <div className="pc-post-cell">
                                <span className="pc-post-text" title={getPostTitle(item)}>
                                  {getPostTitle(item)}
                                </span>
                                <div className="pc-post-sub">
                                  <span>{formatPostDate(item.timestamp)}</span>
                                  <span>·</span>
                                  <span>
                                    {item.analyzedReplies}
                                    {hasPending ? `/${item.totalReplies}` : ''} replies
                                  </span>
                                  {item.lowSample && <span className="pc-mini-tag">Ít mẫu</span>}
                                </div>
                              </div>
                            </td>
                            <td className="pc-col-metric">
                              <div className="pc-metric-cell">
                                <div className="pc-metric-top">
                                  <strong style={{ color: levelMeta.color }}>{item.controversyScore}</strong>
                                  <span className={`pc-pill pc-pill--xs ${levelMeta.className}`}>
                                    {item.positivePercent}% / {item.negativePercent}%
                                  </span>
                                </div>
                                <PolarizationBar item={item} height={4} />
                              </div>
                            </td>
                            <td className="pc-col-metric">
                              <div className="pc-metric-cell">
                                <div className="pc-metric-top">
                                  <strong style={{ color: getToxicColor(item.toxicPercent) }}>
                                    {item.toxicPercent}%
                                  </strong>
                                  <span className="pc-metric-count">{item.toxicCount} toxic</span>
                                </div>
                                <div className="st-bar-track" style={{ height: 4 }}>
                                  <div
                                    className="st-bar-fill"
                                    style={{
                                      width: `${item.toxicPercent}%`,
                                      background: getToxicColor(item.toxicPercent),
                                    }}
                                  />
                                </div>
                              </div>
                            </td>
                            <td className="pc-col-metric">
                              <div className="pc-metric-cell">
                                <div className="pc-metric-top">
                                  <strong style={{ color: getNetColor(item.netSentiment) }}>
                                    {formatNetSentiment(item.netSentiment)}
                                  </strong>
                                  <span className="pc-metric-count">
                                    +{item.positiveCount} / -{item.negativeCount}
                                  </span>
                                </div>
                                <NetSentimentBar value={item.netSentiment} />
                              </div>
                            </td>
                            <td className="pc-col-act">
                              <ChevronRight size={14} className="pc-row-chevron" />
                            </td>
                          </tr>
                        );
                      })}
                    </tbody>
                  </table>
                </div>

                {/* Danh sách thẻ gọn cho màn hình hẹp / Chrome Extension popup (< 640px) */}
                <div className="pc-card-list">
                  {visibleItems.map((item, idx) => {
                    const rank = idx + 1;
                    const levelMeta = CONTROVERSY_META[item.controversyLevel] || CONTROVERSY_META.LOW;
                    const isTopControversy = item.postId === mostControversialId;
                    const hasPending = item.totalReplies > item.analyzedReplies;
                    return (
                      <div
                        key={item.postId}
                        className={`pc-rank-card ${isTopControversy ? 'pc-rank-card--top' : ''}`}
                        onClick={() => onSelectPost(item.postId)}
                        role="button"
                        tabIndex={0}
                        onKeyDown={e => { if (e.key === 'Enter' || e.key === ' ') onSelectPost(item.postId); }}
                      >
                        <div className="pc-rank-card-head">
                          <span className={`pc-rank-badge ${rank <= 3 ? `pc-rank-badge--${rank}` : ''}`}>
                            #{rank}
                          </span>
                          <span className="pc-rank-card-title">{getPostTitle(item)}</span>
                          <ChevronRight size={13} className="pc-row-chevron" />
                        </div>

                        <div className="pc-rank-card-meta">
                          <span>{formatPostDate(item.timestamp)}</span>
                          <span>·</span>
                          <span>
                            {item.analyzedReplies}
                            {hasPending ? `/${item.totalReplies}` : ''} replies
                          </span>
                          {item.lowSample && <span className="pc-mini-tag">Ít mẫu</span>}
                          {isTopControversy && <span className="pc-mini-tag pc-mini-tag--hot">Tranh cãi #1</span>}
                        </div>

                        <div className="pc-rank-card-metrics">
                          <div className="pc-rc-stat">
                            <span className="pc-rc-label">TRANH CÃI</span>
                            <span className="pc-rc-val" style={{ color: levelMeta.color }}>
                              {item.controversyScore}
                            </span>
                          </div>
                          <div className="pc-rc-stat">
                            <span className="pc-rc-label">TOXIC</span>
                            <span className="pc-rc-val" style={{ color: getToxicColor(item.toxicPercent) }}>
                              {item.toxicPercent}%
                            </span>
                          </div>
                          <div className="pc-rc-stat">
                            <span className="pc-rc-label">NET SENTIMENT</span>
                            <span className="pc-rc-val" style={{ color: getNetColor(item.netSentiment) }}>
                              {formatNetSentiment(item.netSentiment)}
                            </span>
                          </div>
                        </div>

                        <div className="pc-rank-card-polar">
                          <PolarizationBar item={item} height={5} />
                          <div className="pc-rc-polar-nums">
                            <span style={{ color: '#10b981' }}>+{item.positivePercent}%</span>
                            <span style={{ color: '#94a3b8' }}>~{item.neutralPercent}%</span>
                            <span style={{ color: '#f87171' }}>-{item.negativePercent}%</span>
                          </div>
                        </div>
                      </div>
                    );
                  })}
                </div>
              </>
            )}
          </div>
        </>
      )}
    </div>
  );
}
