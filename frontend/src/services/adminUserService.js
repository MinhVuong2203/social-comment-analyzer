import { ADMIN_API_URL, getAdminHeaders } from "./adminAuthService";

export const getAdminUsers = async () => {
  const response = await fetch(`${ADMIN_API_URL}/api/admin/users`, {
    method: "GET",
    credentials: "include",
    headers: getAdminHeaders(),
  });

  if (!response.ok) {
    const data = await response.json().catch(() => ({}));
    throw new Error(data.message || `Lỗi lấy danh sách người dùng (${response.status})`);
  }

  return await response.json();
};

export const lockUser = async (userId, duration, reason = "") => {
  const response = await fetch(`${ADMIN_API_URL}/api/admin/users/${userId}/lock`, {
    method: "POST",
    credentials: "include",
    headers: getAdminHeaders(),
    body: JSON.stringify({ duration, reason }),
  });

  if (!response.ok) {
    const data = await response.json().catch(() => ({}));
    throw new Error(data.message || `Lỗi khóa người dùng (${response.status})`);
  }

  return await response.json();
};

export const unlockUser = async (userId) => {
  const response = await fetch(`${ADMIN_API_URL}/api/admin/users/${userId}/unlock`, {
    method: "POST",
    credentials: "include",
    headers: getAdminHeaders(),
  });

  if (!response.ok) {
    const data = await response.json().catch(() => ({}));
    throw new Error(data.message || `Lỗi mở khóa người dùng (${response.status})`);
  }

  return await response.json();
};

export const getUserActivity = async (userId) => {
  const response = await fetch(`${ADMIN_API_URL}/api/admin/users/${userId}/activity`, {
    method: "GET",
    credentials: "include",
    headers: getAdminHeaders(),
  });

  if (!response.ok) {
    const data = await response.json().catch(() => ({}));
    throw new Error(data.message || `Lỗi tải chi tiết hoạt động người dùng (${response.status})`);
  }

  return await response.json();
};
