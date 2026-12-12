import { useEffect, useMemo, useState } from 'react';
import {
  Flame,
  Calendar,
  Clock,
  ShieldCheck,
  RefreshCw,
  ChevronRight,
  Pin,
  AlertTriangle,
} from 'lucide-react';
import { apiService } from '../../services/apiService';
import './ToxicHeatmapView.css';

const DAY_LABELS = ['T2', 'T3', 'T4', 'T5', 'T6', 'T7', 'CN'];
const DAY_FULL_LABELS = ['Thứ 2', 'Thứ 3', 'Thứ 4', 'Thứ 5', 'Thứ 6', 'Thứ 7', 'Chủ Nhật'];

const DAY_RANGE_OPTIONS = [
  { id: 'all', label: 'Tất cả', days: null },
  { id: '7',   label: '7 ngày', days: 7 },
  { id: '30',  label: '30 ngày', days: 30 },
  { id: '90',  label: '90 ngày', days: 90 },
];

const METRIC_OPTIONS = [
  { id: 'toxicCount',    label: 'Số lượng Toxic' },
  { id: 'toxicPercent',  label: 'Tỉ lệ Toxic (%)' },
  { id: 'negativeCount', label: 'Tiêu cực' },
];

const BLOCK_LABELS = ['0-3h', '3-6h', '6-9h', '9-12h', '12-15h', '15-18h', '18-21h', '21-24h'];

function detectBrowserTimezone() {
  try {
    return Intl.DateTimeFormat().resolvedOptions().timeZone || 'Asia/Ho_Chi_Minh';
  } catch {
    return 'Asia/Ho_Chi_Minh';
  }
}

function getInitialGranularity() {
  if (typeof window !== 'undefined' && window.innerWidth < 520) {
    return '3h';
  }
  return '1h';
}

function formatHourRange(hour, span = 1) {
  const start = String(hour).padStart(2, '0');
  const end = String(hour + span).padStart(2, '0');
  return `${start}:00 – ${end}:00`;
}

function formatCommentTime(ts) {
  if (!ts) return '';
  const d = new Date(ts);
  if (Number.isNaN(d.getTime())) return '';
  return d.toLocaleString('vi-VN', {
    day: '2-digit',
    month: '2-digit',
    hour: '2-digit',
    minute: '2-digit',
  });
}

function percent1(part, total) {
  if (!total || total <= 0) return 0;
  const rounded = Math.round((part * 1000) / total) / 10;
  return rounded === 0 ? 0 : rounded;
}

function buildMatrix(cells, granularity) {
  const cols = granularity === '3h' ? 8 : 24;
  const span = granularity === '3h' ? 3 : 1;

  const grid = Array.from({ length: 7 }, (_, dayOfWeek) =>
    Array.from({ length: cols }, (_, col) => ({
      key: `${dayOfWeek}-${col}`,
      dayOfWeek,
      col,
      startHour: col * span,
      span,
      analyzedCount: 0,
      toxicCount: 0,
      toxicPercent: 0,
      hateCount: 0,
      negativeCount: 0,
      positiveCount: 0,
      neutralCount: 0,
      sampleToxicComments: [],
    }))
  );

  for (const c of cells || []) {
    if (c.dayOfWeek < 0 || c.dayOfWeek > 6 || c.hour < 0 || c.hour > 23) continue;
    const col = granularity === '3h' ? Math.floor(c.hour / 3) : c.hour;
    const target = grid[c.dayOfWeek][col];
    target.analyzedCount += c.analyzedCount;
    target.toxicCount += c.toxicCount;
    target.hateCount += c.hateCount;
    target.negativeCount += c.negativeCount;
    target.positiveCount += c.positiveCount;
    target.neutralCount += c.neutralCount;
    if (c.sampleToxicComments?.length) {
      target.sampleToxicComments.push(...c.sampleToxicComments);
    }
  }

  let maxToxicCount = 0;
  let maxToxicPercent = 0;
  let maxNegativeCount = 0;
  const colToxicTotals = Array(cols).fill(0);
  const colNegTotals = Array(cols).fill(0);
  const colAnalyzedTotals = Array(cols).fill(0);

  for (let d = 0; d < 7; d++) {
    for (let col = 0; col < cols; col++) {
      const cell = grid[d][col];
      cell.toxicPercent = percent1(cell.toxicCount, cell.analyzedCount);
      if (cell.sampleToxicComments.length > 3) {
        cell.sampleToxicComments.sort((a, b) => String(b.timestamp || '').localeCompare(String(a.timestamp || '')));
        cell.sampleToxicComments = cell.sampleToxicComments.slice(0, 3);
      }
      if (cell.toxicCount > maxToxicCount) maxToxicCount = cell.toxicCount;
      if (cell.toxicPercent > maxToxicPercent) maxToxicPercent = cell.toxicPercent;
      if (cell.negativeCount > maxNegativeCount) maxNegativeCount = cell.negativeCount;

      colToxicTotals[col] += cell.toxicCount;
      colNegTotals[col] += cell.negativeCount;
      colAnalyzedTotals[col] += cell.analyzedCount;
    }
  }

  return {
    cols,
    span,
    grid,
    maxToxicCount,
    maxToxicPercent,
    maxNegativeCount,
    colToxicTotals,
    colNegTotals,
    colAnalyzedTotals,
  };
}

function getMetricValue(cell, metric) {
  if (metric === 'toxicPercent') return cell.toxicPercent;
  if (metric === 'negativeCount') return cell.negativeCount;
  return cell.toxicCount;
}

function getIntensityLevel(value, maxValue, isCountMetric) {
  if (!value || value <= 0) return 0;
  // Khi cỡ mẫu nhỏ (max = 1), hiển thị mức trung bình thay vì đỏ chói tối đa
  const denominator = isCountMetric ? Math.max(maxValue, 2) : Math.max(maxValue, 1);
  const ratio = value / denominator;
  if (ratio <= 0.25) return 1;
  if (ratio <= 0.5) return 2;
  if (ratio <= 0.75) return 3;
  return 4;
}

function HeatmapSpotlight({ data, onJumpToPeak, onSwitchToNegative }) {
  const peak = data.insights?.peakSlot;

  if (!peak) {
    return (
      <div className="hm-spotlight hm-spotlight--calm">
        <div className="hm-spotlight-head">
          <span className="hm-kicker hm-kicker--calm">
            <ShieldCheck size={13} />
            Khung giờ độc hại cao điểm
          </span>
        </div>
        <p className="hm-calm-text">
          Không ghi nhận bình luận độc hại nào trong phạm vi đang chọn ({data.totalAnalyzed} bình luận đã phân tích).
        </p>
        {data.totalNegative > 0 && (
          <button type="button" className="hm-action-btn" onClick={onSwitchToNegative}>
            Xem bản đồ nhiệt theo Tiêu cực ({data.totalNegative})
            <ChevronRight size={13} />
          </button>
        )}
      </div>
    );
  }

  const sharePercent = percent1(peak.toxicCount, data.totalToxic);

  return (
    <div className="hm-spotlight">
      <div className="hm-spotlight-head">
        <span className="hm-kicker">
          <Flame size={13} />
          Khung giờ độc hại cao điểm nhất
        </span>
        <span className="hm-peak-pill">
          Chiếm {sharePercent}% tổng toxic
        </span>
      </div>

      <div className="hm-spotlight-body">
        <div className="hm-peak-slot-box">
          <span className="hm-peak-day">{DAY_FULL_LABELS[peak.dayOfWeek]}</span>
          <span className="hm-peak-hour">{formatHourRange(peak.hour, 1)}</span>
        </div>
        <div className="hm-peak-details">
          <div className="hm-peak-numbers">
            <span className="hm-peak-count">{peak.toxicCount} toxic</span>
            <span className="hm-peak-pct">
              ({peak.toxicPercent}% trên {peak.analyzedCount} bình luận)
            </span>
          </div>
          <p className="hm-peak-hint">
            Nên ưu tiên theo dõi và kiểm duyệt bình luận vào khung {formatHourRange(peak.hour, 1)} ngày {DAY_FULL_LABELS[peak.dayOfWeek]}.
          </p>
        </div>
        <button type="button" className="hm-action-btn" onClick={() => onJumpToPeak(peak.dayOfWeek, peak.hour)}>
          Soi khung giờ
          <ChevronRight size={13} />
        </button>
      </div>
    </div>
  );
}

function HeatmapHighlights({ data }) {
  const { peakDay, peakHour } = data.insights || {};

  const cards = [
    {
      key: 'day',
      label: 'NGÀY ĐỘC HẠI NHẤT',
      icon: <Calendar size={12} />,
      color: '#f59e0b',
      value: peakDay ? DAY_FULL_LABELS[peakDay.dayOfWeek] : '—',
      sub: peakDay ? `${peakDay.toxicCount} toxic (${peakDay.toxicPercent}%)` : 'Chưa có toxic',
    },
    {
      key: 'hour',
      label: 'GIỜ CAO ĐIỂM CẢ TUẦN',
      icon: <Clock size={12} />,
      color: '#f87171',
      value: peakHour ? formatHourRange(peakHour.hour, 1) : '—',
      sub: peakHour ? `${peakHour.toxicCount} toxic (${peakHour.toxicPercent}%)` : 'Chưa có toxic',
    },
    {
      key: 'overall',
      label: 'MẬT ĐỘ TOXIC CHUNG',
      icon: <AlertTriangle size={12} />,
      color: data.totalToxic > 0 ? '#fb7185' : '#10b981',
      value: `${data.overallToxicPercent}%`,
      sub: `${data.totalToxic}/${data.totalAnalyzed} bình luận`,
    },
  ];

  return (
    <div className="hm-hl-grid">
      {cards.map(c => (
        <div key={c.key} className="hm-hl-card">
          <div className="hm-hl-head">
            <span className="hm-hl-label">{c.label}</span>
            <span style={{ color: c.color, display: 'inline-flex' }}>{c.icon}</span>
          </div>
          <div className="hm-hl-val" style={{ color: c.color }}>{c.value}</div>
          <div className="hm-hl-sub">{c.sub}</div>
        </div>
      ))}
    </div>
  );
}

function CellInspector({ cell, isPinned, metric, onUnpin, onSelectPost }) {
  if (!cell) return null;

  const posPct = percent1(cell.positiveCount, cell.analyzedCount);
  const neuPct = percent1(cell.neutralCount, cell.analyzedCount);
  const negPct = percent1(cell.negativeCount, cell.analyzedCount);
  const lowSampleWarning = metric === 'toxicPercent' && cell.analyzedCount > 0 && cell.analyzedCount < 3;

  return (
    <div className="hm-inspector">
      <div className="hm-inspector-head">
        <div className="hm-inspector-title-group">
          <span className="hm-inspector-title">
            {DAY_FULL_LABELS[cell.dayOfWeek]} · {formatHourRange(cell.startHour, cell.span)}
          </span>
          {isPinned && (
            <button type="button" className="hm-pin-badge" onClick={onUnpin} title="Bỏ ghim ô này">
              <Pin size={10} />
              Đang ghim ×
            </button>
          )}
          {lowSampleWarning && (
            <span className="hm-sample-badge">Ít mẫu (&lt;3)</span>
          )}
        </div>
        <span className="hm-inspector-count">{cell.analyzedCount} bình luận đã phân tích</span>
      </div>

      {cell.analyzedCount === 0 ? (
        <p className="st-empty">Chưa có bình luận nào được ghi nhận trong khung giờ này.</p>
      ) : (
        <>
          <div className="hm-inspector-stats">
            <div className="hm-ins-stat">
              <span className="hm-ins-label">TOXIC</span>
              <strong style={{ color: cell.toxicCount > 0 ? '#f87171' : '#10b981' }}>
                {cell.toxicCount} ({cell.toxicPercent}%)
              </strong>
            </div>
            <div className="hm-ins-stat">
              <span className="hm-ins-label">HATE SPEECH</span>
              <strong style={{ color: cell.hateCount > 0 ? '#ef4444' : 'var(--text-secondary)' }}>
                {cell.hateCount}
              </strong>
            </div>
            <div className="hm-ins-stat">
              <span className="hm-ins-label">TIÊU CỰC</span>
              <strong style={{ color: cell.negativeCount > 0 ? '#c084fc' : 'var(--text-secondary)' }}>
                {cell.negativeCount} ({negPct}%)
              </strong>
            </div>
            <div className="hm-ins-stat">
              <span className="hm-ins-label">TÍCH CỰC</span>
              <strong style={{ color: '#10b981' }}>
                {cell.positiveCount} ({posPct}%)
              </strong>
            </div>
          </div>

          <div
            className="hm-sent-bar"
            title={`Tích cực ${posPct}% · Trung tính ${neuPct}% · Tiêu cực ${negPct}%`}
          >
            {posPct > 0 && <div className="hm-sent-seg hm-sent-seg--pos" style={{ width: `${posPct}%` }} />}
            {neuPct > 0 && <div className="hm-sent-seg hm-sent-seg--neu" style={{ width: `${neuPct}%` }} />}
            {negPct > 0 && <div className="hm-sent-seg hm-sent-seg--neg" style={{ width: `${negPct}%` }} />}
          </div>

          {cell.sampleToxicComments.length > 0 ? (
            <div className="hm-samples">
              <div className="hm-samples-head">
                Bình luận độc hại tiêu biểu trong khung giờ này ({cell.sampleToxicComments.length}/{cell.toxicCount})
              </div>
              {cell.sampleToxicComments.map(c => (
                <div key={c.commentId} className="hm-sample-item">
                  <div className="hm-sample-meta">
                    <span className="hm-sample-user">@{c.username || 'threads_user'}</span>
                    <span className="hm-sample-time">{formatCommentTime(c.timestamp)}</span>
                    {c.hateSpeechLabel && c.hateSpeechLabel !== 'CLEAN' && (
                      <span className="hm-sample-tag hm-sample-tag--hate">{c.hateSpeechLabel}</span>
                    )}
                    {c.postId && onSelectPost && (
                      <button
                        type="button"
                        className="hm-sample-jump"
                        onClick={() => onSelectPost(c.postId)}
                      >
                        Xem bài viết
                        <ChevronRight size={11} />
                      </button>
                    )}
                  </div>
                  <p className="hm-sample-text">{c.text || '(Không có nội dung văn bản)'}</p>
                </div>
              ))}
            </div>
          ) : (
            <p className="st-empty">
              Không ghi nhận bình luận độc hại nào trong khung giờ này.
            </p>
          )}
        </>
      )}
    </div>
  );
}

export default function ToxicHeatmapView({ posts = [], onSelectPost, onGoToDetail, refreshKey = 0 }) {
  const [timezone] = useState(detectBrowserTimezone);
  const [days, setDays] = useState(null);
  const [selectedPostId, setSelectedPostId] = useState('');
  const [metric, setMetric] = useState('toxicCount');
  const [granularity, setGranularity] = useState(getInitialGranularity);
  const [pinnedKey, setPinnedKey] = useState(null);
  const [hoveredKey, setHoveredKey] = useState(null);
  const [manualReload, setManualReload] = useState(0);

  const queryKey = `${timezone}-${days ?? 'all'}-${selectedPostId || 'all'}-${refreshKey}-${manualReload}`;
  const [fetched, setFetched] = useState(null);

  useEffect(() => {
    let ignore = false;
    apiService.getToxicHeatmap({
      tz: timezone,
      days,
      postId: selectedPostId || null,
    })
      .then(data => {
        if (!ignore) setFetched({ queryKey, data, error: null });
      })
      .catch(err => {
        if (!ignore) setFetched({ queryKey, data: null, error: err.message });
      });
    return () => { ignore = true; };
  }, [queryKey, timezone, days, selectedPostId]);

  const loading = fetched?.queryKey !== queryKey;
  const data = fetched?.queryKey === queryKey ? fetched.data : null;
  const error = fetched?.queryKey === queryKey ? fetched.error : null;

  const matrix = useMemo(
    () => buildMatrix(data?.cells, granularity),
    [data, granularity]
  );

  const peakCellKey = useMemo(() => {
    const peak = data?.insights?.peakSlot;
    if (!peak) return null;
    const col = granularity === '3h' ? Math.floor(peak.hour / 3) : peak.hour;
    return `${peak.dayOfWeek}-${col}`;
  }, [data, granularity]);

  const activeCell = useMemo(() => {
    const lookupKey = hoveredKey || pinnedKey || peakCellKey;
    if (lookupKey) {
      const [dStr, cStr] = lookupKey.split('-');
      const d = Number(dStr);
      const c = Number(cStr);
      if (matrix.grid[d]?.[c]) {
        return matrix.grid[d][c];
      }
    }
    for (let d = 0; d < 7; d++) {
      for (let c = 0; c < matrix.cols; c++) {
        if (matrix.grid[d][c].analyzedCount > 0) return matrix.grid[d][c];
      }
    }
    return null;
  }, [hoveredKey, pinnedKey, peakCellKey, matrix]);

  const maxMetricValue =
    metric === 'toxicPercent'
      ? matrix.maxToxicPercent
      : metric === 'negativeCount'
        ? matrix.maxNegativeCount
        : matrix.maxToxicCount;

  const maxDayMetric = useMemo(() => {
    if (!data?.dailyTotals?.length) return 1;
    return Math.max(
      1,
      ...data.dailyTotals.map(d =>
        metric === 'negativeCount' ? d.negativeCount : d.toxicCount
      )
    );
  }, [data, metric]);

  const maxColMetric = useMemo(() => {
    const arr = metric === 'negativeCount' ? matrix.colNegTotals : matrix.colToxicTotals;
    return Math.max(1, ...arr);
  }, [matrix, metric]);

  const handleJumpToPeak = (dayOfWeek, hour) => {
    const col = granularity === '3h' ? Math.floor(hour / 3) : hour;
    setPinnedKey(`${dayOfWeek}-${col}`);
    setHoveredKey(null);
  };

  const handleGranularityChange = (next) => {
    setGranularity(next);
    setPinnedKey(null);
    setHoveredKey(null);
  };

  const isNegativeMode = metric === 'negativeCount';

  return (
    <div className="hm-wrap">
      {/* ── Meta bar: múi giờ + làm mới ── */}
      <div className="hm-meta-bar">
        <span className="hm-tz-label">
          Múi giờ: <strong>{data?.timezone || timezone}</strong>
          {data && data.totalAnalyzed > 0 && (
            <span className="hm-tz-sub"> · {data.totalAnalyzed} bình luận</span>
          )}
        </span>
        <button
          type="button"
          className="hm-refresh-btn"
          onClick={() => setManualReload(n => n + 1)}
          disabled={loading}
          title="Làm mới bản đồ nhiệt"
        >
          <RefreshCw size={12} className={loading ? 'hm-spin' : ''} />
          <span>Làm mới</span>
        </button>
      </div>

      {/* ── Bộ lọc khoảng thời gian & phạm vi bài viết ── */}
      <div className="hm-filter-row">
        <div className="hm-pill-group" role="group" aria-label="Lọc khoảng thời gian">
          {DAY_RANGE_OPTIONS.map(opt => (
            <button
              key={opt.id}
              type="button"
              className={`hm-pill-btn ${days === opt.days ? 'hm-pill-btn--active' : ''}`}
              onClick={() => {
                setDays(opt.days);
                setPinnedKey(null);
              }}
            >
              {opt.label}
            </button>
          ))}
        </div>

        <select
          className="hm-post-filter"
          aria-label="Phạm vi bài viết"
          value={selectedPostId}
          onChange={e => {
            setSelectedPostId(e.target.value);
            setPinnedKey(null);
          }}
        >
          <option value="">Tất cả bài viết ({posts.length})</option>
          {posts.map(p => (
            <option key={p.id} value={p.id}>
              {p.text?.trim() ? p.text.trim().slice(0, 60) : `Bài viết ${p.id}`}
            </option>
          ))}
        </select>
      </div>

      {error && <p className="st-error">⚠️ {error}</p>}
      {loading && <p className="st-empty">Đang tổng hợp bản đồ nhiệt khung giờ...</p>}

      {/* ── Trạng thái rỗng ── */}
      {!loading && !error && data && data.totalAnalyzed === 0 && (
        <div className="st-section hm-empty-card">
          <p className="hm-empty-title">Chưa có dữ liệu bình luận có thời gian hợp lệ</p>
          <p className="st-empty">
            {days
              ? `Không có bình luận đã phân tích nào trong ${days} ngày gần đây. Hãy thử chọn "Tất cả" hoặc phân tích thêm bài viết.`
              : 'Hãy phân tích bình luận của ít nhất một bài viết để hiển thị bản đồ nhiệt theo khung giờ.'}
          </p>
          <div className="hm-empty-actions">
            {days !== null && (
              <button type="button" className="hm-action-btn" onClick={() => setDays(null)}>
                Xem tất cả thời gian
              </button>
            )}
            {onGoToDetail && (
              <button type="button" className="hm-action-btn" onClick={onGoToDetail}>
                Chuyển sang Chi tiết bài viết
                <ChevronRight size={13} />
              </button>
            )}
          </div>
        </div>
      )}

      {/* ── Nội dung chính khi có dữ liệu ── */}
      {!loading && !error && data && data.totalAnalyzed > 0 && (
        <>
          <HeatmapSpotlight
            data={data}
            onJumpToPeak={handleJumpToPeak}
            onSwitchToNegative={() => setMetric('negativeCount')}
          />

          <HeatmapHighlights data={data} />

          {/* ── Ma trận Bản đồ nhiệt ── */}
          <div className="st-section hm-matrix-section">
            <div className="hm-matrix-controls">
              <div className="hm-pill-group" role="group" aria-label="Chỉ số màu bản đồ nhiệt">
                {METRIC_OPTIONS.map(opt => (
                  <button
                    key={opt.id}
                    type="button"
                    className={`hm-pill-btn ${metric === opt.id ? 'hm-pill-btn--active' : ''}`}
                    onClick={() => setMetric(opt.id)}
                  >
                    {opt.label}
                  </button>
                ))}
              </div>

              <div className="hm-granularity-toggle" role="group" aria-label="Độ chia khung giờ">
                <button
                  type="button"
                  className={`hm-gran-btn ${granularity === '1h' ? 'hm-gran-btn--active' : ''}`}
                  onClick={() => handleGranularityChange('1h')}
                >
                  24 giờ
                </button>
                <button
                  type="button"
                  className={`hm-gran-btn ${granularity === '3h' ? 'hm-gran-btn--active' : ''}`}
                  onClick={() => handleGranularityChange('3h')}
                >
                  Khung 3h
                </button>
              </div>
            </div>

            <div className="hm-grid-scroll">
              <div className={`hm-grid-container ${granularity === '3h' ? 'hm-grid-container--3h' : 'hm-grid-container--1h'}`}>
                {/* Hàng tiêu đề giờ */}
                <div className="hm-header-row">
                  <div className="hm-corner-cell" />
                  <div
                    className="hm-hour-headers"
                    style={{ gridTemplateColumns: `repeat(${matrix.cols}, minmax(0, 1fr))` }}
                  >
                    {Array.from({ length: matrix.cols }, (_, col) => (
                      <span key={col} className="hm-hour-label">
                        {granularity === '3h'
                          ? BLOCK_LABELS[col]
                          : (col % 3 === 0 ? `${col}h` : '')}
                      </span>
                    ))}
                  </div>
                  <div className="hm-total-head">{isNegativeMode ? 'Neg' : 'Toxic'}</div>
                </div>

                {/* 7 hàng T2 -> CN */}
                {matrix.grid.map((rowCells, dayIdx) => {
                  const dayTotal = data.dailyTotals?.[dayIdx];
                  const dayMetricVal = dayTotal
                    ? (isNegativeMode ? dayTotal.negativeCount : dayTotal.toxicCount)
                    : 0;
                  const dayBarPct = Math.round((dayMetricVal / maxDayMetric) * 100);

                  return (
                    <div key={dayIdx} className="hm-day-row">
                      <span className="hm-day-label" title={DAY_FULL_LABELS[dayIdx]}>
                        {DAY_LABELS[dayIdx]}
                      </span>

                      <div
                        className="hm-cells-row"
                        style={{ gridTemplateColumns: `repeat(${matrix.cols}, minmax(0, 1fr))` }}
                      >
                        {rowCells.map(cell => {
                          const val = getMetricValue(cell, metric);
                          const level = getIntensityLevel(val, maxMetricValue, metric !== 'toxicPercent');
                          const isPeak = !isNegativeMode && cell.key === peakCellKey && cell.toxicCount > 0;
                          const isPinned = cell.key === pinnedKey;
                          const isHovered = cell.key === hoveredKey;
                          const hasCommentsButZero = cell.analyzedCount > 0 && level === 0;

                          return (
                            <button
                              key={cell.key}
                              type="button"
                              className={[
                                'hm-cell',
                                isNegativeMode ? `hm-cell--neg-${level}` : `hm-cell--tox-${level}`,
                                hasCommentsButZero ? 'hm-cell--clean' : '',
                                isPeak ? 'hm-cell--peak' : '',
                                isPinned ? 'hm-cell--pinned' : '',
                                isHovered ? 'hm-cell--hovered' : '',
                              ].filter(Boolean).join(' ')}
                              aria-label={`${DAY_FULL_LABELS[dayIdx]} ${formatHourRange(cell.startHour, cell.span)}: ${cell.toxicCount} toxic trên ${cell.analyzedCount} bình luận`}
                              onMouseEnter={() => setHoveredKey(cell.key)}
                              onMouseLeave={() => setHoveredKey(null)}
                              onClick={() => setPinnedKey(prev => (prev === cell.key ? null : cell.key))}
                            >
                              {granularity === '3h' && val > 0 && (
                                <span className="hm-cell-num">
                                  {metric === 'toxicPercent' ? `${Math.round(val)}%` : val}
                                </span>
                              )}
                            </button>
                          );
                        })}
                      </div>

                      <div className="hm-day-total" title={`${DAY_FULL_LABELS[dayIdx]}: ${dayMetricVal} / ${dayTotal?.analyzedCount ?? 0} bình luận`}>
                        <span className="hm-day-total-num">{dayMetricVal}</span>
                        <div className="hm-day-bar-track">
                          <div
                            className={`hm-day-bar-fill ${isNegativeMode ? 'hm-day-bar-fill--neg' : ''}`}
                            style={{ width: `${dayBarPct}%` }}
                          />
                        </div>
                      </div>
                    </div>
                  );
                })}

                {/* Hàng tổng hợp theo giờ (mini bar chart ở chân ma trận) */}
                <div className="hm-footer-row">
                  <span className="hm-footer-label">Tổng</span>
                  <div
                    className="hm-hour-bars"
                    style={{ gridTemplateColumns: `repeat(${matrix.cols}, minmax(0, 1fr))` }}
                  >
                    {Array.from({ length: matrix.cols }, (_, col) => {
                      const colVal = isNegativeMode ? matrix.colNegTotals[col] : matrix.colToxicTotals[col];
                      const hPct = colVal > 0 ? Math.max(12, Math.round((colVal / maxColMetric) * 100)) : 0;
                      return (
                        <div
                          key={col}
                          className="hm-hour-bar-col"
                          title={`${formatHourRange(col * matrix.span, matrix.span)}: ${colVal} ${isNegativeMode ? 'tiêu cực' : 'toxic'} / ${matrix.colAnalyzedTotals[col]} bình luận`}
                        >
                          <div
                            className={`hm-hour-bar-fill ${isNegativeMode ? 'hm-hour-bar-fill--neg' : ''}`}
                            style={{ height: `${hPct}%` }}
                          />
                        </div>
                      );
                    })}
                  </div>
                  <div className="hm-corner-cell" />
                </div>
              </div>
            </div>

            {/* Chú giải thang màu */}
            <div className="hm-legend-row">
              <span className="hm-legend-hint">Nhấn vào bất kỳ ô nào để ghim và xem bình luận mẫu</span>
              <div className="hm-scale">
                <span>Ít</span>
                {[0, 1, 2, 3, 4].map(lvl => (
                  <span
                    key={lvl}
                    className={`hm-scale-box ${isNegativeMode ? `hm-cell--neg-${lvl}` : `hm-cell--tox-${lvl}`}`}
                  />
                ))}
                <span>Nhiều</span>
              </div>
            </div>

            {/* Khối chi tiết & bình luận mẫu cho ô đang chọn/hover */}
            <CellInspector
              cell={activeCell}
              isPinned={Boolean(pinnedKey && activeCell?.key === pinnedKey)}
              metric={metric}
              onUnpin={() => setPinnedKey(null)}
              onSelectPost={onSelectPost}
            />
          </div>
        </>
      )}

      {data && data.skippedInvalidTimestamp > 0 && (
        <p className="st-note">
          Đã bỏ qua {data.skippedInvalidTimestamp} bình luận không có mốc thời gian hợp lệ nên không đưa vào bản đồ nhiệt.
        </p>
      )}
    </div>
  );
}
