-- =====================================================================
-- NẠP DỮ LIỆU MẪU cho DBeaver (bản không dùng lệnh psql).
-- Chạy: mở file -> Alt+X (Execute script). Chạy lại được nhiều lần.
-- Đổi kích thước: sửa các con số 1000 / 5000 / 10 / 5000 / 500 / 600 trong file
--   (số người dùng / số bài / bình luận mỗi bài / nhật ký / đăng ký VIP / thanh toán).
-- Cần các bảng đã tồn tại (chạy schema.sql hoặc khởi động backend trước).
-- =====================================================================

-- ---------------------------------------------------------------------
-- 0. Xóa dữ liệu mẫu của lần chạy trước
-- ---------------------------------------------------------------------
DELETE FROM payment_transactions WHERE order_code LIKE 'PERF%';
DELETE FROM user_subscriptions
 WHERE user_id IN (SELECT id FROM users WHERE threads_user_id LIKE 'perf_user_%');
DELETE FROM predictions      WHERE threads_post_id LIKE 'perf_post_%';
DELETE FROM comments         WHERE threads_post_id LIKE 'perf_post_%';
DELETE FROM analysis_results WHERE threads_post_id LIKE 'perf_post_%';
DELETE FROM posts            WHERE threads_post_id LIKE 'perf_post_%';
DELETE FROM admin_audit_logs WHERE ip_address = 'perf-seed';

DO $$
BEGIN
  IF to_regclass('public.app_users') IS NOT NULL THEN
    EXECUTE 'DELETE FROM app_users WHERE threads_user_id LIKE ''perf_user_%''';
  END IF;
END $$;

DELETE FROM users WHERE threads_user_id LIKE 'perf_user_%';

-- ---------------------------------------------------------------------
-- 0b. Nếu chưa có gói VIP (database mới tạo) thì thêm 3 gói y như backend tự tạo.
--     Backend thấy bảng đã có dữ liệu sẽ không thêm nữa.
-- ---------------------------------------------------------------------
INSERT INTO vip_plans (plan_code, plan_name, description, price, duration_days, is_active, created_at, updated_at)
SELECT v.plan_code, v.plan_name, v.description, v.price, v.duration_days, true, now(), now()
FROM (VALUES
  ('VIP_30_DAYS',  'VIP 30 ngày',  'Quyền sử dụng VIP trong 30 ngày',  99000,  30),
  ('VIP_90_DAYS',  'VIP 90 ngày',  'Quyền sử dụng VIP trong 90 ngày',  249000, 90),
  ('VIP_365_DAYS', 'VIP 365 ngày', 'Quyền sử dụng VIP trong 365 ngày', 799000, 365)
) AS v(plan_code, plan_name, description, price, duration_days)
WHERE NOT EXISTS (SELECT 1 FROM vip_plans);

-- ---------------------------------------------------------------------
-- 1. Bảng tạm: 10 mẫu bình luận kèm nhãn AI tương ứng
--    (nhãn đúng quy ước: toxicity NON-TOXIC/TOXIC,
--     hate_speech CLEAN/OFFENSIVE/HATE, sentiment NEGATIVE/NEUTRAL/POSITIVE)
-- ---------------------------------------------------------------------
DROP TABLE IF EXISTS perf_texts;
CREATE TEMP TABLE perf_texts (
  k int, txt text, tox text, hate text, sent text
);

INSERT INTO perf_texts VALUES
  (0, 'Tuyệt vời, rất hài lòng',               'NON-TOXIC', 'CLEAN',     'POSITIVE'),
  (1, 'Sản phẩm dùng rất tốt, mình ủng hộ shop', 'NON-TOXIC', 'CLEAN',     'POSITIVE'),
  (2, 'Bài viết hay quá, cảm ơn bạn',          'NON-TOXIC', 'CLEAN',     'POSITIVE'),
  (3, 'Mình thấy bình thường thôi',            'NON-TOXIC', 'CLEAN',     'NEUTRAL'),
  (4, 'Chưa biết sao, để mình xem thêm',       'NON-TOXIC', 'CLEAN',     'NEUTRAL'),
  (5, 'ko thik lắm nhưng cx dc',               'NON-TOXIC', 'CLEAN',     'NEUTRAL'),
  (6, 'Dịch vụ quá tệ, thất vọng',             'NON-TOXIC', 'CLEAN',     'NEGATIVE'),
  (7, 'Đồ lừa đảo, đừng mua',                  'TOXIC',     'OFFENSIVE', 'NEGATIVE'),
  (8, 'Mấy người này ngu thật',                'TOXIC',     'OFFENSIVE', 'NEGATIVE'),
  (9, 'Bọn này đáng bị đuổi khỏi đây',         'TOXIC',     'HATE',      'NEGATIVE');

-- ---------------------------------------------------------------------
-- 2. Người dùng: 5% bị khóa, 1% là ADMIN
-- ---------------------------------------------------------------------
INSERT INTO users (threads_user_id, username, name, role, status,
                   blocked_until, block_reason, created_at, updated_at, last_login_at)
SELECT 'perf_user_' || g,
       'perf_user_' || g,
       'Perf User ' || g,
       CASE WHEN g % 100 = 0 THEN 'ADMIN' ELSE 'USER' END,
       CASE WHEN g % 20  = 0 THEN 'BLOCKED' ELSE 'ACTIVE' END,
       CASE WHEN g % 20  = 0 THEN now() + interval '30 days' END,
       CASE WHEN g % 20  = 0 THEN 'Dữ liệu mẫu: vi phạm quy định' END,
       now() - make_interval(days => (random() * 180)::int),
       now(),
       now() - make_interval(days => (random() * 30)::int)
FROM generate_series(1, 1000) g;

-- Nếu có bảng app_users (khóa ngoại của đăng ký VIP) thì đồng bộ như app làm
DO $$
BEGIN
  IF to_regclass('public.app_users') IS NOT NULL THEN
    EXECUTE 'INSERT INTO app_users (id, threads_user_id, account_status, created_at, updated_at)
             OVERRIDING SYSTEM VALUE
             SELECT id, threads_user_id, ''ACTIVE'', now(), now()
             FROM users WHERE threads_user_id LIKE ''perf_user_%''
             ON CONFLICT (threads_user_id) DO NOTHING';
  END IF;
END $$;

-- ---------------------------------------------------------------------
-- 3. Bài viết: chia đều cho người dùng, 80% đã được phân tích
-- ---------------------------------------------------------------------
INSERT INTO posts (threads_post_id, threads_user_id, text, permalink, media_type,
                   analyzed, total_replies, threads_timestamp, created_at, updated_at)
SELECT 'perf_post_' || g,
       'perf_user_' || (1 + (g - 1) % 1000),
       'Bài viết mẫu số ' || g,
       'https://www.threads.net/@perf/post/' || g,
       'TEXT_POST',
       (g % 5 <> 0),
       10,
       to_char(ts, 'YYYY-MM-DD"T"HH24:MI:SS') || '+0000',
       ts,
       ts
FROM (
  SELECT g, now() - make_interval(days => (random() * 90)::int,
                                  mins => (random() * 1440)::int) AS ts
  FROM generate_series(1, 5000) g
) s;

-- ---------------------------------------------------------------------
-- 4. Bình luận: 10 bình luận cho mỗi bài
-- ---------------------------------------------------------------------
INSERT INTO comments (threads_comment_id, threads_post_id, text, username,
                      is_reply, threads_timestamp, created_at)
SELECT 'perf_comment_' || g,
       p.threads_post_id,
       t.txt,
       'commenter_' || (g % 500),
       false,
       to_char(p.created_at, 'YYYY-MM-DD"T"HH24:MI:SS') || '+0000',
       p.created_at + make_interval(mins => (random() * 600)::int)
FROM generate_series(1, 5000 * 10) g
JOIN posts p       ON p.threads_post_id = 'perf_post_' || (1 + (g - 1) / 10)
JOIN perf_texts t  ON t.k = g % 10;

-- ---------------------------------------------------------------------
-- 5. Kết quả dự đoán của AI cho các bình luận thuộc bài đã phân tích
-- ---------------------------------------------------------------------
INSERT INTO predictions (threads_comment_id, threads_post_id,
                         toxicity_label, toxicity_confidence,
                         hate_speech_label, hate_speech_confidence,
                         sentiment_label, sentiment_confidence,
                         raw_probabilities_json, created_at)
SELECT c.threads_comment_id,
       c.threads_post_id,
       t.tox,  round((0.70 + random() * 0.29)::numeric, 4),
       t.hate, round((0.70 + random() * 0.29)::numeric, 4),
       t.sent, round((0.70 + random() * 0.29)::numeric, 4),
       '{"source":"perf-seed"}',
       c.created_at + interval '1 hour'
FROM comments c
JOIN posts p      ON p.threads_post_id = c.threads_post_id AND p.analyzed
JOIN perf_texts t ON t.k = split_part(c.threads_comment_id, '_', 3)::int % 10
WHERE c.threads_post_id LIKE 'perf_post_%';

-- ---------------------------------------------------------------------
-- 6. Kết quả phân tích tổng hợp theo bài (cộng từ predictions)
-- ---------------------------------------------------------------------
INSERT INTO analysis_results (threads_post_id, threads_user_id, total_comments,
                              toxic_count, non_toxic_count,
                              clean_count, offensive_count, hate_count,
                              positive_count, neutral_count, negative_count,
                              summary_json, created_at)
SELECT p.threads_post_id,
       p.threads_user_id,
       count(*),
       count(*) FILTER (WHERE pr.toxicity_label    = 'TOXIC'),
       count(*) FILTER (WHERE pr.toxicity_label    = 'NON-TOXIC'),
       count(*) FILTER (WHERE pr.hate_speech_label = 'CLEAN'),
       count(*) FILTER (WHERE pr.hate_speech_label = 'OFFENSIVE'),
       count(*) FILTER (WHERE pr.hate_speech_label = 'HATE'),
       count(*) FILTER (WHERE pr.sentiment_label   = 'POSITIVE'),
       count(*) FILTER (WHERE pr.sentiment_label   = 'NEUTRAL'),
       count(*) FILTER (WHERE pr.sentiment_label   = 'NEGATIVE'),
       '{"source":"perf-seed"}',
       p.created_at + interval '1 hour'
FROM posts p
JOIN predictions pr ON pr.threads_post_id = p.threads_post_id
WHERE p.threads_post_id LIKE 'perf_post_%'
GROUP BY p.threads_post_id, p.threads_user_id, p.created_at;

-- ---------------------------------------------------------------------
-- 7. Nhật ký hoạt động của admin (đánh dấu bằng ip_address = 'perf-seed')
-- ---------------------------------------------------------------------
INSERT INTO admin_audit_logs (action, admin_username, description,
                              target_type, target_id, ip_address, created_at)
SELECT a.action,
       'admin',
       'Dữ liệu mẫu: ' || a.action || ' #' || g,
       a.target_type,
       a.target_id || CASE WHEN a.target_type = 'USER' THEN '_' || (1 + g % 1000) ELSE '' END,
       'perf-seed',
       now() - make_interval(days => (random() * 90)::int,
                             mins => (random() * 1440)::int)
FROM generate_series(1, 5000) g
JOIN (VALUES (0, 'ADMIN_LOGIN',  'AUTH',     'admin'),
             (1, 'LOCK_USER',    'USER',     'perf_user'),
             (2, 'UNLOCK_USER',  'USER',     'perf_user'),
             (3, 'TOGGLE_PLAN',  'VIP_PLAN', 'VIP_30_DAYS'))
     AS a(k, action, target_type, target_id)
  ON a.k = g % 4;

-- ---------------------------------------------------------------------
-- 8. Đăng ký VIP (dùng các gói đang có trong vip_plans)
--    50% ACTIVE, 30% EXPIRED, 10% CANCELLED, 10% PENDING
-- ---------------------------------------------------------------------
INSERT INTO user_subscriptions (user_id, vip_plan_id, status, start_at, end_at,
                                created_at, updated_at)
SELECT u.id,
       pl.id,
       s.status,
       CASE s.status WHEN 'ACTIVE'  THEN now() - interval '10 days'
                     WHEN 'EXPIRED' THEN now() - interval '60 days'
                     WHEN 'CANCELLED' THEN now() - interval '20 days' END,
       CASE s.status WHEN 'ACTIVE'  THEN now() + interval '20 days'
                     WHEN 'EXPIRED' THEN now() - interval '30 days'
                     WHEN 'CANCELLED' THEN now() + interval '10 days' END,
       now() - make_interval(days => (random() * 90)::int),
       now()
FROM generate_series(1, 500) g
JOIN LATERAL (SELECT CASE WHEN g % 10 < 5 THEN 'ACTIVE'
                          WHEN g % 10 < 8 THEN 'EXPIRED'
                          WHEN g % 10 < 9 THEN 'CANCELLED'
                          ELSE 'PENDING' END AS status) s ON true
JOIN (SELECT id, row_number() OVER (ORDER BY id) AS rn FROM users
       WHERE threads_user_id LIKE 'perf_user_%') u
  ON u.rn = 1 + (g - 1) % 1000
JOIN (SELECT id, row_number() OVER (ORDER BY id) AS rn, count(*) OVER () AS total
        FROM vip_plans) pl
  ON pl.rn = 1 + (g - 1) % pl.total;

-- ---------------------------------------------------------------------
-- 9. Giao dịch thanh toán
-- ---------------------------------------------------------------------
INSERT INTO payment_transactions (order_code, user_id, amount, currency,
                                  payment_provider, payment_method, status,
                                  paid_at, created_at, updated_at)
SELECT 'PERF' || lpad(g::text, 8, '0'),
       u.id,
       CASE g % 3 WHEN 0 THEN 99000 WHEN 1 THEN 249000 ELSE 899000 END,
       'VND',
       'PAYOS',
       'VIETQR',
       s.status,
       CASE WHEN s.status = 'SUCCESS' THEN now() - make_interval(days => (random() * 60)::int) END,
       now() - make_interval(days => (random() * 90)::int),
       now()
FROM generate_series(1, 600) g
JOIN LATERAL (SELECT CASE WHEN g % 10 < 6 THEN 'SUCCESS'
                          WHEN g % 10 < 8 THEN 'PENDING'
                          WHEN g % 10 < 9 THEN 'CANCELLED'
                          ELSE 'FAILED' END AS status) s ON true
JOIN (SELECT id, row_number() OVER (ORDER BY id) AS rn FROM users
       WHERE threads_user_id LIKE 'perf_user_%') u
  ON u.rn = 1 + (g - 1) % 1000;


-- Cập nhật thống kê để bộ tối ưu truy vấn của PostgreSQL chọn kế hoạch đúng
DROP TABLE IF EXISTS perf_texts;

ANALYZE;

-- ---------------------------------------------------------------------
-- Tóm tắt
-- ---------------------------------------------------------------------
SELECT 'users' AS bang, count(*) AS so_dong FROM users
UNION ALL SELECT 'posts',              count(*) FROM posts
UNION ALL SELECT 'comments',           count(*) FROM comments
UNION ALL SELECT 'predictions',        count(*) FROM predictions
UNION ALL SELECT 'analysis_results',   count(*) FROM analysis_results
UNION ALL SELECT 'admin_audit_logs',   count(*) FROM admin_audit_logs
UNION ALL SELECT 'user_subscriptions', count(*) FROM user_subscriptions
UNION ALL SELECT 'payment_transactions', count(*) FROM payment_transactions
UNION ALL SELECT 'vip_plans',          count(*) FROM vip_plans;