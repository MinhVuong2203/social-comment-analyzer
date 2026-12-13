import { API_URL } from "./authService";
import { getLocalUserSettings } from "./settingsService";

const defaultHeaders = {
    "Content-Type": "application/json",
};

// --- Offline Fallback Helpers ---
const OFFLINE_RISK_TERMS = [
    { pattern: /\b(ngu|óc chó|oc cho|đần|chết đi|cút|rác rưởi|súc vật|đồ điên|khùng|lừa đảo|bịp)\b/gi, score: 0.42, suggestion: "mình chưa đồng ý với quan điểm này", reason: "Từ ngữ công kích cá nhân dễ bị nhận diện là Toxic." },
    { pattern: /\b(vô học|thất bại|hãm|bẩn thỉu|ghê tởm|tẩy chay|xóa acc)\b/gi, score: 0.35, suggestion: "nội dung này cần xem xét lại thêm", reason: "Diễn đạt mang tính hạ thấp hoặc bài trừ dễ gây hiểu nhầm." },
    { pattern: /\b(đm|vcl|vl|vkl|clm|cc|cml|cmm|đéo|đụ|má mày)\b/gi, score: 0.48, suggestion: "(nên bỏ từ viết tắt nhạy cảm hoặc diễn đạt nhẹ nhàng hơn)", reason: "Teencode/từ viết tắt nhạy cảm làm tăng điểm Toxic & Hate Speech." },
];

function clamp01(val) {
    const n = Number(val);
    if (!Number.isFinite(n)) return 0;
    return Math.max(0, Math.min(1, n));
}

function buildOfflineExplainResponse(text, rawPrediction = null) {
    const safeText = String(text || "");
    const highlights = [];
    let maxScore = 0;

    OFFLINE_RISK_TERMS.forEach((rule) => {
        const regex = new RegExp(rule.pattern.source, rule.pattern.flags);
        let m;
        while ((m = regex.exec(safeText)) !== null) {
            maxScore = Math.max(maxScore, rule.score);
            highlights.push({
                token: m[0],
                start: m.index,
                end: m.index + m[0].length,
                score: rule.score,
                impact_percent: Math.round(rule.score * 100),
                role: "risk",
            });
            if (m.index === regex.lastIndex) regex.lastIndex += 1;
        }
    });

    const rawToxProb = rawPrediction?.toxicity?.probabilities?.TOXIC ?? rawPrediction?.toxicity?.confidence;
    const toxProb = clamp01(
        rawPrediction?.toxicity?.label === "TOXIC"
            ? (rawToxProb ?? Math.max(0.62, maxScore))
            : (rawToxProb != null && rawPrediction?.toxicity?.probabilities?.TOXIC != null
                ? rawPrediction.toxicity.probabilities.TOXIC
                : maxScore > 0 ? Math.min(0.82, maxScore + 0.22) : 0.08)
    );
    const hateProb = clamp01(
        rawPrediction?.hate_speech?.probabilities?.HATE ?? (maxScore >= 0.42 ? 0.55 : 0.05)
    );
    const offProb = clamp01(
        rawPrediction?.hate_speech?.probabilities?.OFFENSIVE ?? (maxScore > 0 ? 0.45 : 0.07)
    );
    const cleanProb = clamp01(1 - hateProb - offProb);

    const toxLabel = toxProb >= 0.5 ? "TOXIC" : "NON-TOXIC";
    const hateLabel = hateProb >= 0.45 ? "HATE" : offProb >= 0.35 ? "OFFENSIVE" : "CLEAN";
    const sentLabel = rawPrediction?.sentiment?.label || (maxScore > 0 ? "NEGATIVE" : "NEUTRAL");

    const tokList = highlights.map((h) => `'${h.token}' (+${h.impact_percent}%)`).slice(0, 3);
    const reasonSuffix = tokList.length > 0
        ? ` Các từ khóa ảnh hưởng mạnh: ${tokList.join(", ")}.`
        : " Chưa phát hiện từ khóa gây rủi ro rõ rệt.";

    return {
        text: safeText,
        processed_text: rawPrediction?.processed_text || safeText,
        method: "offline_heuristic",
        normalizations: [],
        toxicity: {
            label_id: toxLabel === "TOXIC" ? 1 : 0,
            label: toxLabel,
            confidence: toxLabel === "TOXIC" ? toxProb : clamp01(1 - toxProb),
            probabilities: {
                "NON-TOXIC": clamp01(1 - toxProb),
                TOXIC: toxProb,
            },
            summary: `[Chế độ offline] Đánh giá Toxicity: ${toxLabel}.${reasonSuffix}`,
            highlights,
            top_tokens: [...highlights].sort((a, b) => b.score - a.score).slice(0, 5),
        },
        hate_speech: {
            label_id: hateLabel === "HATE" ? 2 : hateLabel === "OFFENSIVE" ? 1 : 0,
            label: hateLabel,
            confidence: hateLabel === "HATE" ? hateProb : hateLabel === "OFFENSIVE" ? offProb : cleanProb,
            probabilities: {
                CLEAN: cleanProb,
                OFFENSIVE: offProb,
                HATE: hateProb,
            },
            summary: `[Chế độ offline] Phân loại ngôn từ: ${hateLabel}.${reasonSuffix}`,
            highlights,
            top_tokens: [...highlights].sort((a, b) => b.score - a.score).slice(0, 5),
        },
        sentiment: {
            label_id: sentLabel === "POSITIVE" ? 2 : sentLabel === "NEGATIVE" ? 0 : 1,
            label: sentLabel,
            confidence: rawPrediction?.sentiment?.confidence ?? (sentLabel === "NEGATIVE" ? 0.7 : 0.75),
            probabilities: rawPrediction?.sentiment?.probabilities || {
                NEGATIVE: sentLabel === "NEGATIVE" ? 0.72 : 0.12,
                NEUTRAL: sentLabel === "NEUTRAL" ? 0.76 : 0.18,
                POSITIVE: sentLabel === "POSITIVE" ? 0.75 : 0.1,
            },
            summary: `[Chế độ offline] Sắc thái tổng thể: ${sentLabel}.`,
            highlights: [],
            top_tokens: [],
        },
    };
}

function buildPreCheckFromExplain(explain, targetType = "POST", customSettings = null) {
    const settings = customSettings || getLocalUserSettings();
    const safeText = explain?.text || "";
    const toxPct = Math.round(clamp01(explain?.toxicity?.probabilities?.TOXIC ?? 0) * 100);
    const hateProb = clamp01(explain?.hate_speech?.probabilities?.HATE ?? 0);
    const offProb = clamp01(explain?.hate_speech?.probabilities?.OFFENSIVE ?? 0);
    const hateOrOffPct = Math.round(clamp01(hateProb + offProb) * 100);
    const negPct = Math.round(clamp01(explain?.sentiment?.probabilities?.NEGATIVE ?? 0) * 100);

    const thresholdWarnings = [];
    const toxLimit = settings?.toxicThreshold ?? 50;
    const hateLimit = settings?.hateThreshold ?? 50;
    const sentLimit = settings?.sentimentThreshold ?? 50;

    if (toxPct >= toxLimit) {
        thresholdWarnings.push(`Mức Toxic (${toxPct}%) vượt ngưỡng bạn đã cấu hình (${toxLimit}%).`);
    }
    if (hateOrOffPct >= hateLimit) {
        thresholdWarnings.push(`Mức xúc phạm/thù ghét (${hateOrOffPct}%) vượt ngưỡng (${hateLimit}%).`);
    }
    if (negPct >= sentLimit && explain?.sentiment?.label === "NEGATIVE") {
        thresholdWarnings.push(`Sắc thái tiêu cực (${negPct}%) vượt ngưỡng (${sentLimit}%).`);
    }

    const penalty = Math.min(95, Math.round(toxPct * 0.5 + hateProb * 100 * 0.35 + offProb * 100 * 0.15 + negPct * 0.1));
    const safetyScore = Math.max(0, 100 - penalty);

    let riskLevel = "SAFE";
    let verdict = `Nội dung ${targetType === "REPLY" ? "phản hồi" : "bài viết"} an toàn, có thể đăng lên Threads.`;
    if (safetyScore < 50 || explain?.hate_speech?.label === "HATE" || explain?.toxicity?.label === "TOXIC") {
        riskLevel = "HIGH_RISK";
        verdict = "Nội dung có rủi ro cao (độc hại hoặc công kích). Nên chỉnh sửa trước khi đăng.";
    } else if (safetyScore < 80 || thresholdWarnings.length > 0 || explain?.hate_speech?.label === "OFFENSIVE") {
        riskLevel = "CAUTION";
        verdict = "Nội dung có từ ngữ nhạy cảm hoặc vượt ngưỡng cá nhân. Hãy cân nhắc diễn đạt lại.";
    }

    const riskyMap = new Map();
    [...(explain?.toxicity?.highlights || []), ...(explain?.hate_speech?.highlights || [])]
        .filter((h) => h && h.score > 0.03)
        .forEach((h) => {
            const key = `${h.start}:${h.end}:${h.token}`;
            const prev = riskyMap.get(key);
            if (!prev || h.score > prev.score) {
                riskyMap.set(key, h);
            }
        });
    const riskyTokens = Array.from(riskyMap.values()).sort((a, b) => b.score - a.score);

    const suggestions = [];
    const seen = new Set();
    OFFLINE_RISK_TERMS.forEach((rule) => {
        const m = new RegExp(rule.pattern.source, rule.pattern.flags).exec(safeText);
        if (m && !seen.has(m[0].toLowerCase())) {
            seen.add(m[0].toLowerCase());
            suggestions.push({
                flaggedPhrase: m[0],
                suggestion: rule.suggestion,
                reason: rule.reason,
            });
        }
    });
    if (suggestions.length === 0 && riskyTokens.length > 0) {
        riskyTokens.slice(0, 3).forEach((t) => {
            if (!seen.has(t.token.toLowerCase())) {
                seen.add(t.token.toLowerCase());
                suggestions.push({
                    flaggedPhrase: t.token,
                    suggestion: "(diễn đạt nhẹ nhàng hoặc trung lập hơn)",
                    reason: `Từ '${t.token}' làm tăng xác suất Toxicity/Hate Speech (+${t.impact_percent}%).`,
                });
            }
        });
    }

    return {
        text: safeText,
        processedText: explain?.processed_text || safeText,
        safetyScore,
        riskLevel,
        verdict,
        exceededUserThreshold: thresholdWarnings.length > 0,
        thresholdWarnings,
        riskyTokens,
        suggestions,
        explanation: explain,
    };
}

/**
 * Service giao tiếp với Spring Boot Backend cho toàn bộ tính năng:
 * - Threads Posts / Comments
 * - AI Analysis (Single, Batch, Analyze Post)
 * - Dashboard Overview
 * - Admin Portal
 * 
 * Có cơ chế fallback tự động gọi thẳng FastAPI AI Service (port 8000)
 * khi Spring Boot Backend chưa chạy hoặc đang offline.
 */
export const apiService = {
    // ==================== THREADS POSTS & COMMENTS ====================
    async getPosts() {
        const res = await fetch(`${API_URL}/api/posts`, {
            method: "GET",
            credentials: "include",
        });
        if (!res.ok) throw new Error("Không thể lấy danh sách bài viết");
        return await res.json();
    },

    async getPostById(postId) {
        const res = await fetch(`${API_URL}/api/posts/${postId}`, {
            method: "GET",
            credentials: "include",
        });
        if (!res.ok) throw new Error("Không thể lấy chi tiết bài viết");
        return await res.json();
    },

    async getPostComments(postId) {
        const res = await fetch(`${API_URL}/api/posts/${postId}/comments`, {
            method: "GET",
            credentials: "include",
        });
        if (!res.ok) throw new Error("Không thể lấy bình luận bài viết");
        return await res.json();
    },

    // ==================== AI ANALYSIS ====================
    async predictSingle(text) {
        // 1. Thử gọi qua Spring Boot API Gateway
        try {
            const res = await fetch(`${API_URL}/api/analysis/predict`, {
                method: "POST",
                headers: defaultHeaders,
                credentials: "include",
                body: JSON.stringify({ text }),
            });
            if (res.ok) {
                return await res.json();
            }
        } catch (springErr) {
            console.warn("Spring Boot chưa khả dụng, thử kết nối trực tiếp FastAPI port 8000:", springErr);
        }

        // 2. Dự phòng: Gọi trực tiếp FastAPI AI Service (port 8000)
        try {
            const directRes = await fetch("http://localhost:8000/predict", {
                method: "POST",
                headers: defaultHeaders,
                body: JSON.stringify({ text }),
            });
            if (directRes.ok) {
                return await directRes.json();
            }
        } catch (fastApiErr) {
            console.error("Không thể kết nối tới cả Spring Boot và FastAPI AI Service:", fastApiErr);
        }

        throw new Error("Không thể kết nối dịch vụ AI. Hãy chắc chắn AI Service đang chạy trên cổng 8000.");
    },

    async predictBatch(comments) {
        // 1. Thử gọi qua Spring Boot API Gateway
        try {
            const res = await fetch(`${API_URL}/api/analysis/batch`, {
                method: "POST",
                headers: defaultHeaders,
                credentials: "include",
                body: JSON.stringify({ comments }),
            });
            if (res.ok) {
                return await res.json();
            }
        } catch (springErr) {
            console.warn("Spring Boot chưa khả dụng, thử kết nối trực tiếp FastAPI port 8000:", springErr);
        }

        // 2. Dự phòng: Gọi trực tiếp FastAPI AI Service (port 8000)
        try {
            const directRes = await fetch("http://localhost:8000/predict/batch", {
                method: "POST",
                headers: defaultHeaders,
                body: JSON.stringify({ comments }),
            });
            if (directRes.ok) {
                return await directRes.json();
            }
        } catch (fastApiErr) {
            console.error("Không thể kết nối tới cả Spring Boot và FastAPI AI Service:", fastApiErr);
        }

        throw new Error("Không thể kết nối dịch vụ AI. Hãy chắc chắn AI Service đang chạy trên cổng 8000.");
    },

    async analyzePost(postId) {
        const res = await fetch(`${API_URL}/api/posts/${postId}/analyze`, {
            method: "POST",
            headers: defaultHeaders,
            credentials: "include",
        });
        if (res.status === 429) {
            const body = await res.json().catch(() => ({}));
            throw new Error(body.message || "Bạn đã đạt giới hạn phân tích trong ngày. Nâng cấp VIP để phân tích không giới hạn.");
        }
        if (!res.ok) throw new Error("Lỗi khi phân tích toàn bộ bài viết");
        return await res.json();
    },

    async getPostAnalysis(postId) {
        const res = await fetch(`${API_URL}/api/posts/${postId}/analysis`, {
            method: "GET",
            credentials: "include",
        });
        if (!res.ok) throw new Error("Chưa có kết quả phân tích cho bài viết này");
        return await res.json();
    },

    async getAnalysisHistory() {
        const res = await fetch(`${API_URL}/api/analysis/history`, {
            method: "GET",
            credentials: "include",
        });
        if (!res.ok) throw new Error("Không thể lấy lịch sử phân tích");
        return await res.json();
    },

    async getOverview() {
        const res = await fetch(`${API_URL}/api/overview`, {
            method: "GET",
            credentials: "include",
        });
        if (!res.ok) throw new Error("Không thể lấy dữ liệu tổng quan");
        return await res.json();
    },

    // ==================== STATISTICS ====================
    async comparePosts({ sortBy = "controversy", order = "desc", minComments = 0 } = {}) {
        const params = new URLSearchParams({
            sortBy,
            order,
            minComments: String(minComments),
        });
        const res = await fetch(`${API_URL}/api/statistics/compare?${params.toString()}`, {
            method: "GET",
            credentials: "include",
        });
        if (!res.ok) throw new Error("Không thể lấy dữ liệu so sánh giữa các bài viết");
        return await res.json();
    },

    async getToxicHeatmap({ tz, days = null, postId = null } = {}) {
        const params = new URLSearchParams();
        if (tz) params.set("tz", tz);
        if (days !== null && days !== undefined && days !== "") params.set("days", String(days));
        if (postId) params.set("postId", postId);
        const query = params.toString();
        const res = await fetch(`${API_URL}/api/statistics/heatmap${query ? `?${query}` : ""}`, {
            method: "GET",
            credentials: "include",
        });
        if (!res.ok) throw new Error("Không thể lấy dữ liệu bản đồ nhiệt khung giờ");
        return await res.json();
    },

    async getPostStatistics(postId) {
        const res = await fetch(`${API_URL}/api/statistics/posts/${encodeURIComponent(postId)}`, {
            method: "GET",
            credentials: "include",
        });
        if (!res.ok) throw new Error("Không thể lấy thống kê bài viết");
        return await res.json();
    },

    async exportPostStatistics(postId, format) {
        const res = await fetch(
            `${API_URL}/api/statistics/posts/${encodeURIComponent(postId)}/export?format=${encodeURIComponent(format)}`,
            {
                method: "GET",
                credentials: "include",
            }
        );
        if (res.status === 429) {
            const body = await res.json().catch(() => ({}));
            throw new Error(body.message || "Bạn đã đạt giới hạn xuất báo cáo trong ngày. Nâng cấp VIP để xuất không giới hạn.");
        }
        if (!res.ok) throw new Error("Không thể xuất báo cáo");
        return await res.blob();
    },

    // ==================== ADMIN PORTAL ====================
    async adminLogin(username, password) {
        const res = await fetch(`${API_URL}/api/admin/auth/login`, {
            method: "POST",
            headers: defaultHeaders,
            credentials: "include",
            body: JSON.stringify({ username, password }),
        });
        if (!res.ok) throw new Error("Đăng nhập quản trị viên thất bại");
        return await res.json();
    },

    async adminLogout() {
        const res = await fetch(`${API_URL}/api/admin/auth/logout`, {
            method: "POST",
            credentials: "include",
        });
        return res.ok;
    },

    async getAdminMe() {
        const res = await fetch(`${API_URL}/api/admin/auth/me`, {
            method: "GET",
            credentials: "include",
        });
        if (!res.ok) return null;
        return await res.json();
    },

    async getAdminUsers() {
        const res = await fetch(`${API_URL}/api/admin/users`, {
            method: "GET",
            credentials: "include",
        });
        if (!res.ok) throw new Error("Không thể lấy danh sách người dùng");
        return await res.json();
    },

    async updateAdminUserStatus(userId, status) {
        const res = await fetch(`${API_URL}/api/admin/users/${userId}/status`, {
            method: "PATCH",
            headers: defaultHeaders,
            credentials: "include",
            body: JSON.stringify({ status }),
        });
        if (!res.ok) throw new Error("Không thể cập nhật trạng thái người dùng");
        return await res.json();
    },

    async getAdminStatistics() {
        const res = await fetch(`${API_URL}/api/admin/statistics`, {
            method: "GET",
            credentials: "include",
        });
        if (!res.ok) throw new Error("Không thể lấy thống kê hệ thống");
        return await res.json();
    },

    // ==================== EXPLAIN & PRE-CHECK ====================
    async explainComment({ text, commentId = null, rawPrediction = null } = {}) {
        const cleanText = String(text || "").trim();
        const isNumericId = commentId !== null && commentId !== undefined && /^\d+$/.test(String(commentId));

        if (isNumericId) {
            try {
                const res = await fetch(`${API_URL}/api/comments/${encodeURIComponent(commentId)}/explain`, {
                    method: "GET",
                    credentials: "include",
                });
                if (res.ok) return await res.json();
            } catch (e) {
            }
        }

        if (cleanText) {
            try {
                const res = await fetch(`${API_URL}/api/analysis/explain`, {
                    method: "POST",
                    headers: defaultHeaders,
                    credentials: "include",
                    body: JSON.stringify({ text: cleanText }),
                });
                if (res.ok) return await res.json();
            } catch (e) {
            }

            try {
                const directRes = await fetch("http://localhost:8000/explain", {
                    method: "POST",
                    headers: defaultHeaders,
                    body: JSON.stringify({ text: cleanText }),
                });
                if (directRes.ok) return await directRes.json();
            } catch (e) {
            }
        }

        return buildOfflineExplainResponse(cleanText, rawPrediction);
    },

    async preCheckDraft({ text, targetType = "POST", settings = null } = {}) {
        const cleanText = String(text || "").trim();
        if (!cleanText) {
            throw new Error("Vui lòng nhập nội dung nháp trước khi kiểm tra.");
        }

        try {
            const res = await fetch(`${API_URL}/api/analysis/pre-check`, {
                method: "POST",
                headers: defaultHeaders,
                credentials: "include",
                body: JSON.stringify({ text: cleanText, targetType }),
            });
            if (res.ok) return await res.json();
        } catch (e) {
        }

        try {
            const directRes = await fetch("http://localhost:8000/explain", {
                method: "POST",
                headers: defaultHeaders,
                body: JSON.stringify({ text: cleanText }),
            });
            if (directRes.ok) {
                const explain = await directRes.json();
                return buildPreCheckFromExplain(explain, targetType, settings);
            }
        } catch (e) {
        }

        const offlineExplain = buildOfflineExplainResponse(cleanText, null);
        return buildPreCheckFromExplain(offlineExplain, targetType, settings);
    },

    // ==================== SYSTEM HEALTH ====================
    async getBackendHealth() {
        const res = await fetch(`${API_URL}/api/health`);
        return await res.json();
    },

    async getAiHealth() {
        // Thử kiểm tra qua Spring Boot hoặc trực tiếp cổng 8000
        try {
            const res = await fetch(`${API_URL}/api/health/ai`);
            if (res.ok) return await res.json();
        } catch (e) {
            // ignore
        }
        try {
            const directRes = await fetch("http://localhost:8000/health");
            return await directRes.json();
        } catch (e) {
            return { status: "offline", error: e.message };
        }
    },
};
