import { API_URL } from './authService';

async function parseErrorMessage(res, fallback) {
  try {
    const data = await res.json();
    return data?.message || data?.error || fallback;
  } catch {
    return fallback;
  }
}

export const feedbackService = {
  async submitFeedback(payload) {
    const res = await fetch(`${API_URL}/api/feedback`, {
      method: 'POST',
      credentials: 'include',
      headers: {
        'Content-Type': 'application/json',
      },
      body: JSON.stringify(payload),
    });

    if (!res.ok) {
      throw new Error(await parseErrorMessage(res, 'Không thể gửi báo cáo nhãn sai'));
    }
    return res.json();
  },

  async getMyFeedbacks(postId) {
    if (!postId) return [];
    const res = await fetch(`${API_URL}/api/feedback/my?postId=${encodeURIComponent(postId)}`, {
      method: 'GET',
      credentials: 'include',
    });

    if (!res.ok) {
      return [];
    }
    return res.json();
  },
};

export default feedbackService;
