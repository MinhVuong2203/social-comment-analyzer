import React, { useEffect, useState, useCallback } from 'react';
import {
  ArrowLeft,
  Check,
  X,
  Download,
  RefreshCw,
  Search,
  MessageSquareWarning,
  Edit3,
  Database,
} from 'lucide-react';
import { useNavigate } from 'react-router-dom';
import {
  getAdminFeedbacks,
  reviewAdminFeedback,
  downloadFeedbackDataset,
} from '../services/adminFeedbackService';

const STATUS_TABS = [
  { key: 'ALL', label: 'Tất cả' },
  { key: 'PENDING', label: 'Chờ duyệt' },
  { key: 'APPROVED', label: 'Đã duyệt' },
  { key: 'REJECTED', label: 'Từ chối' },
];

const TOXICITY_VALUES = ['NON-TOXIC', 'TOXIC'];
const HATE_VALUES = ['CLEAN', 'OFFENSIVE', 'HATE'];
const SENTIMENT_VALUES = ['POSITIVE', 'NEUTRAL', 'NEGATIVE'];

function getLabelStyle(label) {
  const up = (label || '').toUpperCase();
  if (['TOXIC', 'HATE', 'NEGATIVE'].includes(up)) {
    return 'bg-red-500/15 text-red-300 border-red-500/30';
  }
  if (['OFFENSIVE', 'NEUTRAL'].includes(up)) {
    return 'bg-amber-500/15 text-amber-300 border-amber-500/30';
  }
  return 'bg-emerald-500/15 text-emerald-300 border-emerald-500/30';
}

export default function AdminFeedbackPage() {
  const navigate = useNavigate();
  const [statusFilter, setStatusFilter] = useState('ALL');
  const [keyword, setKeyword] = useState('');
  const [items, setItems] = useState([]);
  const [summary, setSummary] = useState({ total: 0, pending: 0, approved: 0, rejected: 0 });
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState('');
  const [actionId, setActionId] = useState(null);
  const [exporting, setExporting] = useState('');
  const [editingItem, setEditingItem] = useState(null);

  const loadData = useCallback(async () => {
    setLoading(true);
    setError('');
    try {
      const data = await getAdminFeedbacks(statusFilter, keyword);
      setItems(data.items || []);
      setSummary(data.summary || { total: 0, pending: 0, approved: 0, rejected: 0 });
    } catch (err) {
      setError(err?.message || 'Lỗi khi tải dữ liệu');
    } finally {
      setLoading(false);
    }
  }, [statusFilter, keyword]);

  useEffect(() => {
    loadData();
  }, [loadData]);

  const handleReview = async (id, status, overrides = null) => {
    setActionId(id);
    setError('');
    try {
      await reviewAdminFeedback(id, {
        status,
        ...(overrides || {}),
      });
      setEditingItem(null);
      await loadData();
    } catch (err) {
      setError(err?.message || 'Không thể cập nhật trạng thái');
    } finally {
      setActionId(null);
    }
  };

  const handleExport = async (task, format) => {
    const key = `${task}_${format}`;
    setExporting(key);
    setError('');
    try {
      await downloadFeedbackDataset(task, format);
    } catch (err) {
      setError(err?.message || 'Xuất dataset thất bại');
    } finally {
      setExporting('');
    }
  };

  return (
    <div className="min-h-screen bg-[#0f1021] text-[#f1f5f9] p-4 md:p-6">
      <div className="max-w-7xl mx-auto space-y-5">
        {/* Header */}
        <div className="flex flex-col md:flex-row md:items-center md:justify-between gap-4 bg-[#1a1a2e] border border-white/10 rounded-xl p-4">
          <div className="flex items-center gap-3">
            <button
              type="button"
              onClick={() => navigate('/admin/dashboard')}
              className="p-2 rounded-lg bg-white/5 hover:bg-white/10 border border-white/10 text-[#cbd5e1] transition"
              title="Quay lại Dashboard"
            >
              <ArrowLeft size={18} />
            </button>
            <div>
              <h1 className="text-lg font-bold text-white flex items-center gap-2">
                <MessageSquareWarning size={20} className="text-[#4cd7f6]" />
                Kiểm duyệt Phản hồi AI &amp; Dataset PhoBERT
              </h1>
              <p className="text-xs text-[#94a3b8]">
                Duyệt nhãn người dùng báo sai và xuất dữ liệu chuẩn để fine-tune lại 3 mô hình PhoBERT
              </p>
            </div>
          </div>

          <div className="flex flex-wrap items-center gap-2">
            <button
              type="button"
              onClick={loadData}
              disabled={loading}
              className="px-3 py-2 rounded-lg bg-white/5 hover:bg-white/10 border border-white/10 text-xs font-semibold flex items-center gap-1.5"
            >
              <RefreshCw size={14} className={loading ? 'animate-spin' : ''} />
              Làm mới
            </button>

            <div className="h-5 w-px bg-white/10 hidden sm:block" />

            <button
              type="button"
              onClick={() => handleExport('toxicity', 'csv')}
              disabled={Boolean(exporting) || summary.approved === 0}
              className="px-3 py-2 rounded-lg bg-sky-500/15 hover:bg-sky-500/25 border border-sky-400/30 text-sky-300 text-xs font-semibold flex items-center gap-1.5 disabled:opacity-40"
              title="Xuất CSV (text,label) cho model Toxicity"
            >
              <Download size={14} />
              Toxicity CSV
            </button>
            <button
              type="button"
              onClick={() => handleExport('hate_speech', 'csv')}
              disabled={Boolean(exporting) || summary.approved === 0}
              className="px-3 py-2 rounded-lg bg-amber-500/15 hover:bg-amber-500/25 border border-amber-400/30 text-amber-300 text-xs font-semibold flex items-center gap-1.5 disabled:opacity-40"
              title="Xuất CSV (text,label) cho model Hate Speech"
            >
              <Download size={14} />
              Hate Speech CSV
            </button>
            <button
              type="button"
              onClick={() => handleExport('sentiment', 'csv')}
              disabled={Boolean(exporting) || summary.approved === 0}
              className="px-3 py-2 rounded-lg bg-emerald-500/15 hover:bg-emerald-500/25 border border-emerald-400/30 text-emerald-300 text-xs font-semibold flex items-center gap-1.5 disabled:opacity-40"
              title="Xuất CSV (text,label) cho model Sentiment"
            >
              <Download size={14} />
              Sentiment CSV
            </button>
            <button
              type="button"
              onClick={() => handleExport('all', 'json')}
              disabled={Boolean(exporting) || summary.approved === 0}
              className="px-3 py-2 rounded-lg bg-indigo-500/20 hover:bg-indigo-500/30 border border-indigo-400/30 text-indigo-200 text-xs font-semibold flex items-center gap-1.5 disabled:opacity-40"
              title="Xuất toàn bộ dữ liệu đã duyệt dạng JSON"
            >
              <Database size={14} />
              JSON tổng hợp
            </button>
          </div>
        </div>

        {/* Summary Cards */}
        <div className="grid grid-cols-2 md:grid-cols-4 gap-3">
          <SummaryCard title="Tổng phản hồi" value={summary.total} accent="text-slate-100" />
          <SummaryCard title="Chờ duyệt (PENDING)" value={summary.pending} accent="text-amber-400" />
          <SummaryCard title="Đã duyệt (APPROVED)" value={summary.approved} accent="text-emerald-400" />
          <SummaryCard title="Từ chối (REJECTED)" value={summary.rejected} accent="text-rose-400" />
        </div>

        {/* Filter & Search */}
        <div className="flex flex-col sm:flex-row sm:items-center justify-between gap-3 bg-[#1a1a2e] border border-white/10 rounded-xl p-3">
          <div className="flex flex-wrap gap-2">
            {STATUS_TABS.map((tab) => {
              const active = statusFilter === tab.key;
              return (
                <button
                  key={tab.key}
                  type="button"
                  onClick={() => setStatusFilter(tab.key)}
                  className={`px-3 py-1.5 rounded-lg text-xs font-semibold border transition ${
                    active
                      ? 'bg-[#4cd7f6]/20 border-[#4cd7f6]/50 text-[#4cd7f6]'
                      : 'bg-white/5 border-white/10 text-[#94a3b8] hover:text-white'
                  }`}
                >
                  {tab.label}
                </button>
              );
            })}
          </div>

          <div className="relative w-full sm:w-72">
            <Search size={14} className="absolute left-3 top-1/2 -translate-y-1/2 text-[#94a3b8]" />
            <input
              type="text"
              value={keyword}
              onChange={(e) => setKeyword(e.target.value)}
              placeholder="Tìm nội dung bình luận, ghi chú..."
              className="w-full pl-8 pr-3 py-1.5 rounded-lg bg-[#0f1021] border border-white/10 text-xs text-white placeholder-[#64748b] focus:outline-none focus:border-[#4cd7f6]/60"
            />
          </div>
        </div>

        {error && (
          <div className="bg-red-500/15 border border-red-500/30 text-red-300 text-xs px-4 py-2.5 rounded-lg">
            {error}
          </div>
        )}

        {/* Table */}
        <div className="bg-[#1a1a2e] border border-white/10 rounded-xl overflow-hidden">
          <div className="overflow-x-auto">
            <table className="w-full text-left border-collapse">
              <thead>
                <tr className="border-b border-white/10 text-[11px] uppercase tracking-wider text-[#94a3b8] bg-white/[0.02]">
                  <th className="p-3">Bình luận &amp; Ghi chú</th>
                  <th className="p-3">AI dự đoán</th>
                  <th className="p-3">User đề xuất</th>
                  <th className="p-3">Trạng thái</th>
                  <th className="p-3 text-right">Thao tác</th>
                </tr>
              </thead>
              <tbody className="divide-y divide-white/10 text-xs">
                {loading ? (
                  <tr>
                    <td colSpan={5} className="p-8 text-center text-[#94a3b8]">
                      Đang tải dữ liệu...
                    </td>
                  </tr>
                ) : items.length === 0 ? (
                  <tr>
                    <td colSpan={5} className="p-8 text-center text-[#94a3b8]">
                      Chưa có phản hồi nào phù hợp bộ lọc.
                    </td>
                  </tr>
                ) : (
                  items.map((item) => (
                    <tr key={item.id} className="hover:bg-white/[0.02] align-top">
                      <td className="p-3 max-w-xs">
                        <div className="text-slate-100 font-medium break-words">{item.commentText}</div>
                        <div className="text-[11px] text-[#64748b] mt-1">
                          Comment ID: {item.threadsCommentId} • User: {item.reporterUserId}
                        </div>
                        {item.userNote && (
                          <div className="mt-1.5 text-[11px] text-sky-300 bg-sky-500/10 border border-sky-500/20 rounded px-2 py-1">
                            Ghi chú: {item.userNote}
                          </div>
                        )}
                      </td>

                      <td className="p-3">
                        <LabelStack
                          tox={item.aiToxicityLabel}
                          hate={item.aiHateSpeechLabel}
                          sent={item.aiSentimentLabel}
                        />
                      </td>

                      <td className="p-3">
                        <LabelStack
                          tox={item.correctedToxicityLabel}
                          hate={item.correctedHateSpeechLabel}
                          sent={item.correctedSentimentLabel}
                          compareWith={{
                            tox: item.aiToxicityLabel,
                            hate: item.aiHateSpeechLabel,
                            sent: item.aiSentimentLabel,
                          }}
                        />
                      </td>

                      <td className="p-3">
                        <span
                          className={`inline-block px-2 py-0.5 rounded text-[11px] font-semibold border ${
                            item.status === 'APPROVED'
                              ? 'bg-emerald-500/15 text-emerald-300 border-emerald-500/30'
                              : item.status === 'REJECTED'
                                ? 'bg-rose-500/15 text-rose-300 border-rose-500/30'
                                : 'bg-amber-500/15 text-amber-300 border-amber-500/30'
                          }`}
                        >
                          {item.status}
                        </span>
                        {item.reviewedBy && (
                          <div className="text-[10px] text-[#64748b] mt-1">
                            Bởi {item.reviewedBy}
                          </div>
                        )}
                      </td>

                      <td className="p-3 text-right">
                        <div className="inline-flex items-center gap-1.5">
                          <button
                            type="button"
                            disabled={actionId === item.id}
                            onClick={() => handleReview(item.id, 'APPROVED')}
                            className="px-2.5 py-1.5 rounded-lg bg-emerald-500/20 hover:bg-emerald-500/30 border border-emerald-500/30 text-emerald-300 font-semibold inline-flex items-center gap-1 disabled:opacity-40"
                            title="Duyệt nhãn user đề xuất vào dataset"
                          >
                            <Check size={13} />
                            Duyệt
                          </button>
                          <button
                            type="button"
                            disabled={actionId === item.id}
                            onClick={() =>
                              setEditingItem({
                                ...item,
                                correctedToxicityLabel: item.correctedToxicityLabel || 'NON-TOXIC',
                                correctedHateSpeechLabel: item.correctedHateSpeechLabel || 'CLEAN',
                                correctedSentimentLabel: item.correctedSentimentLabel || 'NEUTRAL',
                              })
                            }
                            className="px-2.5 py-1.5 rounded-lg bg-sky-500/20 hover:bg-sky-500/30 border border-sky-500/30 text-sky-300 font-semibold inline-flex items-center gap-1 disabled:opacity-40"
                            title="Chỉnh lại nhãn trước khi duyệt"
                          >
                            <Edit3 size={13} />
                            Sửa
                          </button>
                          <button
                            type="button"
                            disabled={actionId === item.id}
                            onClick={() => handleReview(item.id, 'REJECTED')}
                            className="px-2.5 py-1.5 rounded-lg bg-rose-500/20 hover:bg-rose-500/30 border border-rose-500/30 text-rose-300 font-semibold inline-flex items-center gap-1 disabled:opacity-40"
                            title="Từ chối phản hồi này"
                          >
                            <X size={13} />
                            Từ chối
                          </button>
                        </div>
                      </td>
                    </tr>
                  ))
                )}
              </tbody>
            </table>
          </div>
        </div>
      </div>

      {/* Modal Sửa & Duyệt */}
      {editingItem && (
        <div
          className="fixed inset-0 bg-black/70 backdrop-blur-sm flex items-center justify-center z-50 p-4"
          onClick={() => setEditingItem(null)}
        >
          <div
            className="w-full max-w-md bg-[#1a1a2e] border border-white/15 rounded-xl p-5 space-y-4"
            onClick={(e) => e.stopPropagation()}
          >
            <h3 className="text-base font-bold text-white">Chỉnh sửa nhãn &amp; Duyệt</h3>
            <div className="text-xs text-slate-300 bg-[#0f1021] border border-white/10 rounded-lg p-3 max-h-28 overflow-y-auto">
              {editingItem.commentText}
            </div>

            <div className="space-y-3 text-xs">
              <div>
                <label className="block text-[#94a3b8] mb-1">Toxicity</label>
                <select
                  value={editingItem.correctedToxicityLabel}
                  onChange={(e) =>
                    setEditingItem((prev) => ({ ...prev, correctedToxicityLabel: e.target.value }))
                  }
                  className="w-full bg-[#0f1021] border border-white/15 rounded-lg px-3 py-2 text-white"
                >
                  {TOXICITY_VALUES.map((v) => (
                    <option key={v} value={v}>{v}</option>
                  ))}
                </select>
              </div>

              <div>
                <label className="block text-[#94a3b8] mb-1">Hate Speech</label>
                <select
                  value={editingItem.correctedHateSpeechLabel}
                  onChange={(e) =>
                    setEditingItem((prev) => ({ ...prev, correctedHateSpeechLabel: e.target.value }))
                  }
                  className="w-full bg-[#0f1021] border border-white/15 rounded-lg px-3 py-2 text-white"
                >
                  {HATE_VALUES.map((v) => (
                    <option key={v} value={v}>{v}</option>
                  ))}
                </select>
              </div>

              <div>
                <label className="block text-[#94a3b8] mb-1">Sentiment</label>
                <select
                  value={editingItem.correctedSentimentLabel}
                  onChange={(e) =>
                    setEditingItem((prev) => ({ ...prev, correctedSentimentLabel: e.target.value }))
                  }
                  className="w-full bg-[#0f1021] border border-white/15 rounded-lg px-3 py-2 text-white"
                >
                  {SENTIMENT_VALUES.map((v) => (
                    <option key={v} value={v}>{v}</option>
                  ))}
                </select>
              </div>
            </div>

            <div className="flex justify-end gap-2 pt-2">
              <button
                type="button"
                onClick={() => setEditingItem(null)}
                className="px-3 py-2 rounded-lg border border-white/15 text-xs text-slate-300"
              >
                Hủy
              </button>
              <button
                type="button"
                disabled={actionId === editingItem.id}
                onClick={() =>
                  handleReview(editingItem.id, 'APPROVED', {
                    correctedToxicityLabel: editingItem.correctedToxicityLabel,
                    correctedHateSpeechLabel: editingItem.correctedHateSpeechLabel,
                    correctedSentimentLabel: editingItem.correctedSentimentLabel,
                  })
                }
                className="px-4 py-2 rounded-lg bg-emerald-600 hover:bg-emerald-500 text-xs font-semibold text-white"
              >
                Lưu &amp; Duyệt
              </button>
            </div>
          </div>
        </div>
      )}
    </div>
  );
}

function SummaryCard({ title, value, accent }) {
  return (
    <div className="bg-[#1a1a2e] border border-white/10 rounded-xl p-3">
      <div className="text-[11px] text-[#94a3b8]">{title}</div>
      <div className={`text-xl font-bold mt-1 ${accent}`}>{value ?? 0}</div>
    </div>
  );
}

function LabelStack({ tox, hate, sent, compareWith = null }) {
  const rows = [
    { key: 'Tox', val: tox || 'N/A', changed: compareWith && tox && compareWith.tox && tox !== compareWith.tox },
    { key: 'Hate', val: hate || 'N/A', changed: compareWith && hate && compareWith.hate && hate !== compareWith.hate },
    { key: 'Sent', val: sent || 'N/A', changed: compareWith && sent && compareWith.sent && sent !== compareWith.sent },
  ];

  return (
    <div className="flex flex-col gap-1">
      {rows.map((r) => (
        <div key={r.key} className="flex items-center gap-1.5">
          <span className="text-[10px] text-[#64748b] w-7">{r.key}:</span>
          <span className={`px-1.5 py-0.5 rounded border text-[10px] font-semibold ${getLabelStyle(r.val)}`}>
            {r.val}
          </span>
          {r.changed && <span className="text-[10px] text-[#4cd7f6] font-bold">*</span>}
        </div>
      ))}
    </div>
  );
}
