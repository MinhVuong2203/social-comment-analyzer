import { API_URL } from './authService';

const getAdminHeaders = () => ({
  'Content-Type': 'application/json',
  'ngrok-skip-browser-warning': 'true',
  'X-Admin-Auth': 'true',
  'Authorization': 'Bearer admin',
});

async function parseError(res, fallback) {
  try {
    const data = await res.json();
    return data?.message || data?.error || fallback;
  } catch {
    return fallback;
  }
}

export async function getAdminFeedbacks(status = 'ALL', keyword = '') {
  const params = new URLSearchParams();
  if (status && status !== 'ALL') params.set('status', status);
  if (keyword && keyword.trim()) params.set('keyword', keyword.trim());

  const res = await fetch(`${API_URL}/api/admin/feedback?${params.toString()}`, {
    method: 'GET',
    credentials: 'include',
    headers: getAdminHeaders(),
  });

  if (!res.ok) {
    throw new Error(await parseError(res, 'Không thể tải danh sách phản hồi AI'));
  }
  return res.json();
}

export async function reviewAdminFeedback(id, payload) {
  const res = await fetch(`${API_URL}/api/admin/feedback/${id}/review`, {
    method: 'PUT',
    credentials: 'include',
    headers: getAdminHeaders(),
    body: JSON.stringify(payload),
  });

  if (!res.ok) {
    throw new Error(await parseError(res, 'Không thể xử lý phản hồi'));
  }
  return res.json();
}

export async function downloadFeedbackDataset(task = 'toxicity', format = 'csv') {
  const params = new URLSearchParams({ task, format });
  const res = await fetch(`${API_URL}/api/admin/feedback/export?${params.toString()}`, {
    method: 'GET',
    credentials: 'include',
    headers: getAdminHeaders(),
  });

  if (!res.ok) {
    throw new Error(await parseError(res, 'Không thể xuất file dataset'));
  }

  const blob = await res.blob();
  const filename = format === 'json'
    ? 'phobert_feedback_dataset.json'
    : `phobert_${task}_feedback.csv`;

  const url = window.URL.createObjectURL(blob);
  const a = document.createElement('a');
  a.href = url;
  a.download = filename;
  document.body.appendChild(a);
  a.click();
  a.remove();
  window.URL.revokeObjectURL(url);
}
