# Social Comment Analyzer — Hệ thống Phân tích Bình luận Tiếng Việt Đa Nhiệm trên Threads

[![CI/CD Pipeline](https://img.shields.io/badge/CI%2FCD-GitHub%20Actions-blue)](#kiểm-thử--cicd)
[![Backend](https://img.shields.io/badge/Backend-Spring%20Boot%204.1.1%20%7C%20Java%2025-brightgreen)](#công-nghệ-sử-dụng)
[![Frontend](https://img.shields.io/badge/Frontend-React%2019%20%7C%20Vite%208%20%7C%20Tailwind%204-61DAFB)](#công-nghệ-sử-dụng)
[![AI Service](https://img.shields.io/badge/AI%20Service-FastAPI%20%7C%20PhoBERT-orange)](#kiến-trúc-ai-service-phobert)

**Social Comment Analyzer** (**AI Phân Tích Đa Nhiệm**) là hệ thống hỗ trợ kết nối tài khoản **Meta Threads**, đồng bộ bài viết/bình luận và phân tích bình luận tiếng Việt đa nhiệm tự động bằng 3 mô hình **PhoBERT** độc lập:

1. **Toxicity Detection (`toxicity`)**: `NON-TOXIC` / `TOXIC`
2. **Hate Speech Detection (`hate_speech`)**: `CLEAN` / `OFFENSIVE` / `HATE`
3. **Sentiment Analysis (`sentiment`)**: `NEGATIVE` / `NEUTRAL` / `POSITIVE`

Hệ thống bao gồm 3 dịch vụ chính (`frontend`, `backend`, `ai-service`), hỗ trợ chạy dưới dạng **Web App (SPA)**, **Chrome Extension (Manifest V3)** và đóng gói triển khai qua **Docker**.

---

## Mục lục

- [Tính năng chính](#tính-năng-chính)
- [Kiến trúc hệ thống & Luồng hoạt động](#kiến-trúc-hệ-thống--luồng-hoạt-động)
- [Công nghệ sử dụng](#công-nghệ-sử-dụng)
- [Cấu trúc thư mục](#cấu-trúc-thư-mục)
- [Kiến trúc AI Service (PhoBERT)](#kiến-trúc-ai-service-phobert)
- [Cơ sở dữ liệu PostgreSQL](#cơ-sở-dữ-liệu-postgresql)
- [Danh sách REST API](#danh-sách-rest-api)
- [Hướng dẫn cài đặt & Chạy local](#hướng-dẫn-cài-đặt--chạy-local)
- [Triển khai bằng Docker](#triển-khai-bằng-docker)
- [Chạy dưới dạng Chrome Extension (MV3)](#chạy-dưới-dạng-chrome-extension-mv3)
- [Kiểm thử & CI/CD](#kiểm-thử--cicd)
- [Tài liệu & Ghi chú bảo mật](#tài-liệu--ghi-chú-bảo-mật)

---

## Tính năng chính

### 1. Dành cho Người dùng (Threads Creators / Users)
- **Đăng nhập bằng Threads OAuth 2.0:** Kết nối tài khoản Meta Threads (`threads_basic`, `threads_read_replies`), đồng bộ hồ sơ và lưu phiên làm việc qua HTTP Session cookie.
- **Tổng quan (Overview):** Thống kê tổng quan bài viết, tỷ lệ phân tích và phân bố cảm xúc/độc hại toàn tài khoản.
- **Quản lý bài viết & Phân tích bình luận (`CommentsPage`):**
  - Đồng bộ danh sách bài viết và toàn bộ bình luận (bao gồm comment gốc & reply) từ Threads Graph API.
  - Gửi bình luận theo batch tới AI Service để suy luận đồng thời 3 tác vụ (`toxicity`, `hate_speech`, `sentiment`) cùng độ tin cậy (`confidence`) và xác suất chi tiết (`raw_probabilities_json`).
  - Lọc, tìm kiếm, phân loại bình luận theo nhãn và độ tin cậy; lưu lại lịch sử kết quả phân tích.
- **Thống kê & Xuất báo cáo (`StatisticsPage`):**
  - Biểu đồ phân tích chi tiết theo từng bài viết (Toxicity, Hate Speech, Sentiment, tỷ lệ bình luận).
  - Xuất báo cáo dưới 3 định dạng: **CSV** (UTF-8 BOM + chống CSV formula injection), **JSON** và **Excel `.xlsx`** (Apache POI).
- **Cài đặt cá nhân (`SettingsPage`):**
  - Đổi giao diện Sáng/Tối (`theme`).
  - Cấu hình ngưỡng cảnh báo (`toxic_threshold`, `hate_threshold`, `sentiment_threshold`) — dành cho tài khoản **VIP / Admin**.
- **Gói VIP & Thanh toán PayOS (`ProfilePage`):**
  - Tài khoản Free bị giới hạn **3 lượt phân tích/ngày** và **3 lượt xuất báo cáo/ngày** (vượt quá trả về HTTP `429` với mã `QUOTA_EXCEEDED`).
  - Nâng cấp gói VIP (`VIP_30_DAYS`, `VIP_90_DAYS`, `VIP_365_DAYS`) qua **PayOS VietQR**, tự động kiểm tra trạng thái đơn hàng và xác thực webhook bằng chữ ký **HMAC-SHA256**.

### 2. Dành cho Quản trị viên (Admin Portal)
- **Đăng nhập Admin riêng (`/admin/login`):** Quản lý tài khoản quản trị trong bảng `admins` với mật khẩu băm `BCrypt`.
- **Dashboard quản trị (`/admin/dashboard`):**
  - Theo dõi KPI hệ thống, chuỗi thời gian hoạt động theo ngày (`days`), cảnh báo bài viết có tỷ lệ độc hại cao (`/api/admin/toxic-posts-alerts`).
  - Xem nhật ký kiểm toán thao tác quản trị (`admin_audit_logs`).
  - Kiểm tra sức khỏe AI Service (`/api/admin/ai-health`, hỗ trợ `testInfer=true` để test suy luận thực tế).
- **Quản lý Người dùng (`/admin/users`):**
  - Xem danh sách, lọc, xem chi tiết lịch sử hoạt động từng người dùng (`/api/admin/users/{id}/activity`).
  - Khóa tài khoản có thời hạn (`1_DAY`, `7_DAYS`, `30_DAYS`, `PERMANENT`) kèm lý do hoặc mở khóa / đổi trạng thái.
- **Quản lý Gói VIP & Doanh thu (`/admin/subscriptions`):**
  - CRUD và bật/tắt các gói `vip_plans`.
  - Theo dõi danh sách `user_subscriptions`, lịch sử giao dịch `payment_transactions` và thống kê doanh thu.
  - Cấp VIP thủ công (`manual-grant`), thu hồi VIP (`revoke`) hoặc cập nhật trạng thái gói đăng ký.

---

## Kiến trúc hệ thống & Luồng hoạt động

```mermaid
flowchart LR
    U["Người dùng / Admin<br/>(Web SPA hoặc Chrome Extension)"]
    FE["Frontend<br/>React 19 + Vite + Caddy<br/>(Port 5173 / Docker)"]
    BE["Backend API<br/>Spring Boot 4.1.1 (Java 25)<br/>Port 8080"]
    AI["AI Service<br/>FastAPI + PyTorch + PhoBERT<br/>Port 8000"]
    DB[("PostgreSQL<br/>(Neon / Local DB)")]
    TH["Meta Threads Graph API v1.0"]
    PO["PayOS VietQR API"]
    HF["Hugging Face Hub<br/>sHunOrinn/social-comment-models"]

    U <-->|HTTP / Cookie Session| FE
    FE <-->|REST JSON + Cookies| BE
    BE <-->|HTTP + X-API-Key| AI
    BE <-->|Spring Data JPA + JdbcTemplate| DB
    BE <-->|OAuth 2.0 + Posts/Replies| TH
    BE <-->|Payment Requests + Webhook HMAC| PO
    AI -.->|Tải model khi build/khởi chạy| HF
```

### Các luồng nghiệp vụ chính
1. **Luồng OAuth & Đồng bộ Threads:** Frontend điều hướng tới `GET /auth/threads` -> người dùng cấp quyền trên Threads -> callback `GET /auth/threads/callback` đổi `code` lấy token truy cập, lấy thông tin hồ sơ từ `https://graph.threads.net/me`, upsert vào `users` (và đồng bộ sang `app_users`), lưu `threads_user_id` và thông tin phiên OAuth vào HTTP Session.
2. **Luồng Phân tích Bình luận:** Khi gọi `POST /api/posts/{postId}/analyze`, Backend kiểm tra quota trong ngày (`UserLimitService`), đồng bộ comment từ Threads (nếu cần), chia batch gửi sang AI Service `POST /predict/batch` kèm header `X-API-Key`, lưu kết quả từng bình luận vào `predictions` và tổng hợp thống kê vào `analysis_results`.
3. **Luồng Thanh toán VIP PayOS:** Người dùng chọn gói trên `/profile` -> Backend tạo `UserSubscription` (`PENDING`) và `PaymentTransaction` (`PENDING`), gọi PayOS `/v2/payment-requests` để tạo giao dịch VietQR -> khi thanh toán xong, PayOS gọi webhook `/api/payments/payos/webhook` (hoặc Frontend kiểm tra qua `/api/payments/payos/check/{orderCode}`), Backend xác thực HMAC-SHA256 và kích hoạt gói `ACTIVE`.

---

## Công nghệ sử dụng

| Thành phần | Công nghệ / Thư viện chính |
|---|---|
| **Backend** | Java 25, Spring Boot `4.1.1`, Spring WebMVC, Spring Data JPA, Spring Security Crypto (`BCryptPasswordEncoder`), Spring Validation, PostgreSQL Driver, SpringDoc OpenAPI `2.8.5`, Apache POI `poi-ooxml 5.4.1`, Lombok, Maven (`mvnw`) |
| **Frontend** | React `19.2.8`, React Router DOM `7.18.4` (`HashRouter`), Vite `8.3.0`, Tailwind CSS `4.3.3` (`@tailwindcss/vite`), `lucide-react 1.47.0`, Caddy (Static SPA server trong Docker), Chrome Extension Manifest V3 |
| **AI Service** | Python `3.12`, FastAPI, Uvicorn, PyTorch (CPU wheel trong Docker), Hugging Face `transformers`, `safetensors`, `sentencepiece`, `py_vncorenlp` (VnCoreNLP), `pyvi` (dự phòng), `emoji`, Pydantic & `pydantic-settings` |
| **Cơ sở dữ liệu** | PostgreSQL (`spring.jpa.hibernate.ddl-auto=update`) |
| **Dịch vụ ngoài** | Meta Threads Graph API v1.0, PayOS Merchant API (VietQR), Hugging Face Hub |
| **CI/CD & Container** | Docker (Multi-stage build cho Frontend/Backend), GitHub Actions |

---

## Cấu trúc thư mục

```text
social-comment-analyzer/
├── .github/workflows/
│   └── cicd.yml                       # CI build/test & CD push Docker images khi tag v*
├── backend/                           # Spring Boot REST API (Port 8080)
│   ├── pom.xml
│   ├── Dockerfile
│   └── src/
│       ├── main/java/com/social/backend/
│       │   ├── BackendApplication.java
│       │   ├── config/                # SecurityCryptoConfig, WebConfig (CORS)
│       │   ├── controller/            # 10 REST Controllers (User, Analysis, Statistics, Payment, Admin...)
│       │   ├── dto/                   # 11 DTOs request/response
│       │   ├── entity/                # 10 JPA Entities
│       │   ├── repository/            # 10 Spring Data JPA Repositories
│       │   └── service/               # 13 Services (Threads, AI client, Analysis, Export, PayOS, Admin...)
│       ├── main/resources/
│       │   └── application.properties # Cấu hình local (gitignored, không commit secret)
│       └── test/java/com/social/backend/
│           ├── controller/            # 7 Controller unit tests
│           ├── service/               # 11 Service unit tests
│           └── util/                  # ExcelReportExtension & script sinh test sheet
├── frontend/                          # React 19 SPA & Chrome Extension MV3 (Port 5173)
│   ├── package.json
│   ├── vite.config.js
│   ├── Dockerfile & Caddyfile
│   ├── public/
│   │   └── manifest.json              # Chrome Extension Manifest V3
│   └── src/
│       ├── App.jsx, main.jsx
│       ├── router/AppRouter.jsx       # HashRouter routes (User + Admin)
│       ├── context/                   # AuthContext, ToastContext
│       ├── hooks/                     # useAppState, useVipStatus
│       ├── components/                # Layout, Header, CommentCard, SentimentBadge, ExportModal...
│       ├── pages/                     # 11 pages (Overview, Comments, Statistics, Profile, Settings, Admin...)
│       ├── services/                  # Gọi REST API & fallback cục bộ
│       ├── utils/                     # mockData, reportExporter
│       └── assets/styles/             # 16 file CSS theo module
├── ai-service/                        # FastAPI NLP Service (Port 8000)
│   ├── Dockerfile & Dockerfile.vercel
│   ├── requirements.txt
│   ├── run.py
│   ├── app/
│   │   ├── config.py                  # Đường dẫn model, LABELS, cấu hình mặc định theo tác vụ (TASK_CONFIG), bộ tách từ
│   │   ├── main.py                    # FastAPI app, /health, /models, /predict, /predict/batch
│   │   ├── model_manager.py           # Nạp task_meta.json + trọng số, suy luận 3 model theo batch (head+tail, class_bias)
│   │   ├── classifier.py              # Kiến trúc PhoBERT + CLS/Mean/Attention pooling (khớp notebook)
│   │   ├── preprocessing.py           # Pipeline làm sạch text (port từ notebook): emoji, teencode, VSFC...
│   │   ├── segmenter.py               # Tách từ VnCoreNLP (dự phòng pyvi)
│   │   ├── schemas.py                 # Pydantic request/response schemas
│   │   ├── teencode.xlsx, emoji.xlsx  # Nguồn từ điển (dùng chung với notebook huấn luyện)
│   │   └── data/{teencode,emoji}.json # Từ điển sinh từ xlsx bằng scripts/build_dictionaries.py
│   ├── scripts/                       # build_dictionaries.py (xlsx -> json), setup_vncorenlp.py (tải VnCoreNLP)
│   ├── models/                        # Weights 3 model từ notebook Colab (gitignored)
│   │   ├── toxicity/                  #   model.safetensors, config.json, task_meta.json, vocab.txt, bpe.codes...
│   │   ├── hate_speech/
│   │   └── sentiment/
│   ├── vncorenlp/                     # Jar + model tách từ VnCoreNLP (gitignored, tải bằng scripts/setup_vncorenlp.py)
│   ├── colab/                         # Notebook huấn luyện PhoBERT (Cell 14 xuất ai_service_models.zip)
│   └── tests/                         # Unit tests preprocessing, dictionaries, model_manager, model inference, API
├── docs/                              # Tài liệu UML (Use Case, Activity, Class, ERD, Sequence) & Git rules
├── testing/                           # Tài liệu Test viewpoint & Testcase Excel (AI, API, Screen)
├── CLAUDE.md                          # Hướng dẫn ngữ cảnh kỹ thuật cho AI coding assistants
└── README.md                          # Tài liệu dự án
```

---

## Kiến trúc AI Service (PhoBERT)

Dịch vụ AI (`ai-service/`) vận hành **3 mô hình PhoBERT-base-v2 độc lập** (`vinai/phobert-base-v2`, `hidden_size=768`, `12 layers`) do notebook [`colab/Project1_social_comment_analyzer.ipynb`](ai-service/colab/Project1_social_comment_analyzer.ipynb) huấn luyện. Mỗi model là kiến trúc tuỳ biến (**không phải** `RobertaForSequenceClassification`): PhoBERT + pooling `[CLS] | Mean | Attention` + `LayerNorm` + đầu phân loại tuyến tính (`app/classifier.py`). Mỗi thư mục `ai-service/models/<task>/` gồm `model.safetensors`, `config.json`, `task_meta.json` (nhãn, `max_length`, `class_bias`, cờ tiền xử lý...) và file tokenizer (`vocab.txt`, `bpe.codes`...).

### Gắn model từ Colab
1. Chạy notebook đến **Cell 10**, rồi chạy **Cell 14** → tạo `Project1/Export/ai_service_models.zip` (cũng tự tải về nếu chạy trên Colab).
2. Xoá `ai-service/models/` cũ (model định dạng cũ không dùng được) và giải nén zip vào thư mục `ai-service/` để có `ai-service/models/{toxicity,hate_speech,sentiment}/`.
3. Cài VnCoreNLP một lần (cần Java ≥ 8): `pip install -r requirements.txt && python scripts/setup_vncorenlp.py`.
4. `python run.py`, rồi kiểm tra `GET /health`: `segmenter.name` phải là `vncorenlp` và `segmenter.degraded` là `false`.

### Tiền xử lý văn bản tiếng Việt (`app/preprocessing.py`, `app/segmenter.py`)
Là bản port của `clean_text` trong notebook (Cell 5) nên **phải sửa đồng bộ với notebook và huấn luyện lại** nếu đổi. Mỗi tác vụ có cấu hình riêng (`TASK_CONFIG` / `task_meta.json`), thứ tự các bước:
1. Giải mã HTML, chuẩn hoá Unicode NFC, xoá URL và email. *(UIT-VSFC / sentiment)* giải mã ký hiệu riêng (`wzjwz123` -> `X`, `colonsmile` -> `:)`...). *(ViCTSD / toxicity)* tách chữ dính do mất xuống dòng (`bạnNgười` -> `bạn Người`).
2. `3/` -> `ba que`; chữ IN HOA -> chữ thường; chuẩn hoá tiếng cười (`hahaha`, `kkkk`...); rút gọn chữ cái lặp từ 3 lần (`ngonnnn` -> `ngon`).
3. Emoticon ASCII (`:D`, `^^`, `<3`...) -> tiếng Việt theo `emoji.json`.
4. Teencode -> dạng chuẩn theo `teencode.json` (đã loại các khoá gây nhiễu như `vl`, `dm`, `bt`...).
5. Emoji Unicode -> tiếng Việt theo `emoji.json` (emoji không có trong từ điển bị xoá).
6. Tách dấu câu dính chữ, gộp dấu câu lặp (toxicity/sentiment giữ nguyên số như `4.0`, `11:55`).
7. Tách từ bằng **VnCoreNLP** (giống lúc train). Nếu không có Java/VnCoreNLP, chế độ `AI_SEGMENTER=auto` (mặc định) tạm dùng `pyvi` và ghi cảnh báo (kết quả lệch so với lúc train); đặt `AI_SEGMENTER=vncorenlp` để bắt buộc (Docker image đã đặt sẵn).
8. Mã hoá bằng `PhobertTokenizer`; câu dài hơn `max_length` (toxicity 256, hate_speech/sentiment 128) được cắt kiểu **head + tail** (25% đầu, 75% cuối). Nhãn = `argmax(log(prob) + class_bias)`; `probabilities` và `confidence` là xác suất softmax gốc.

Từ điển lấy từ `app/teencode.xlsx` và `app/emoji.xlsx`. Sau khi sửa xlsx, chạy `python scripts/build_dictionaries.py` để sinh lại `app/data/*.json` (`--check` để kiểm tra JSON còn khớp xlsx; unit test cũng kiểm tra điều này). Service sẽ cảnh báo nếu model được train với từ điển khác (so mã băm xlsx ghi trong `task_meta.json`).

### Nhãn đầu ra của từng mô hình (`app/config.py`)

| Tác vụ | Model folder | Số lớp | Mapping ID -> Nhãn API |
|---|---|---|---|
| **Toxicity** | `models/toxicity` | 2 | `0: NON-TOXIC`, `1: TOXIC` |
| **Hate Speech** | `models/hate_speech` | 3 | `0: CLEAN`, `1: OFFENSIVE`, `2: HATE` |
| **Sentiment** | `models/sentiment` | 3 | `0: NEGATIVE`, `1: NEUTRAL`, `2: POSITIVE` |

---

## Cơ sở dữ liệu PostgreSQL

Backend sử dụng **PostgreSQL** kết hợp **Spring Data JPA** (10 entity) và **JdbcTemplate** (3 bảng phụ trợ/đồng bộ):

### 10 Bảng JPA Entity
| Bảng | Entity | Mô tả |
|---|---|---|
| `users` | `User` | Tài khoản người dùng Threads (`threads_user_id`, `username`, `role`, `status`, `blocked_until`, `block_reason`, `last_login_at`) |
| `posts` | `Post` | Bài viết đồng bộ từ Threads (`threads_post_id`, `threads_user_id`, `text`, `permalink`, `media_type`, `total_replies`, `analyzed`) |
| `comments` | `Comment` | Bình luận & phản hồi (`threads_comment_id`, `threads_post_id`, `parent_id`, `is_reply`, `username`, `text`) |
| `predictions` | `Prediction` | Kết quả suy luận AI cho từng bình luận (`toxicity_*`, `hate_speech_*`, `sentiment_*`, `raw_probabilities_json`) |
| `analysis_results` | `AnalysisResult` | Tổng hợp phân tích theo bài viết (`total_comments`, số lượng từng nhãn và `summary_json`) |
| `admins` | `Admin` | Tài khoản quản trị viên (`username`, `password_hash` BCrypt, `display_name`, `role`, `account_status`) |
| `admin_audit_logs` | `AdminAuditLog` | Nhật ký thao tác quản trị (`admin_username`, `action`, `target_type`, `target_id`, `description`, `ip_address`) |
| `vip_plans` | `VipPlan` | Cấu hình gói VIP (`plan_code`, `plan_name`, `price`, `duration_days`, `is_active`). Mặc định seed: `VIP_30_DAYS` (99.000đ), `VIP_90_DAYS` (249.000đ), `VIP_365_DAYS` (799.000đ) |
| `user_subscriptions` | `UserSubscription` | Trạng thái gói VIP của người dùng (`PENDING`, `ACTIVE`, `EXPIRED`, `CANCELLED`, `FAILED`, `REPLACED`) |
| `payment_transactions` | `PaymentTransaction` | Giao dịch PayOS (`order_code`, `payment_provider=PAYOS`, `amount`, `currency=VND`, `status`, `payment_method=VIETQR`, `paid_at`) |

### 3 Bảng quản lý qua `JdbcTemplate` / Native SQL
- `app_users`: Bảng đích khóa ngoại (`FK`) của `user_subscriptions.user_id`; được đồng bộ tự động từ `users` khi người dùng đăng nhập (`UserService`) hoặc thanh toán (`PaymentService`).
- `user_settings`: Lưu cấu hình cá nhân theo `threads_user_id` (`theme`, `toxic_threshold`, `hate_threshold`, `sentiment_threshold`), tự động khởi tạo trong `UserSettingsController`.
- `export_logs`: Ghi nhận lượt xuất báo cáo (`threads_user_id`, `post_id`, `format`, `created_at`) để tính quota cho tài khoản Free (`UserLimitService`).

---

## Danh sách REST API

### Backend API (`http://localhost:8080`)
Tài liệu OpenAPI/Swagger được tích hợp thông qua dependency `springdoc-openapi-starter-webmvc-ui` (`2.8.5`).

- **Xác thực Threads (`ThreadsOAuthController`)**
  - `GET /auth/threads` — Chuyển hướng tới trang cấp quyền OAuth Meta Threads
  - `GET /auth/threads/callback` — Nhận `code`, tạo/cập nhật user và session
  - `GET /api/auth/me` — Lấy thông tin user đang đăng nhập (kèm trạng thái khóa nếu `BLOCKED`)
  - `POST /api/auth/logout` — Hủy session hiện tại
- **Bài viết & Bình luận (`ThreadsPostController`)**
  - `GET /api/posts` — Lấy danh sách bài viết của người dùng
  - `GET /api/posts/{postId}` — Chi tiết một bài viết
  - `GET /api/posts/{postId}/comments` — Danh sách bình luận & reply của bài viết
- **Phân tích AI & Quota (`AnalysisController`)**
  - `POST /api/analysis/predict` — Dự đoán nhanh 1 đoạn text
  - `POST /api/analysis/batch` — Dự đoán nhiều đoạn text
  - `POST /api/posts/{postId}/analyze` — Đồng bộ và phân tích toàn bộ bình luận bài viết (giới hạn 3 lượt/ngày với user Free -> `429 QUOTA_EXCEEDED`)
  - `GET /api/posts/{postId}/analysis` — Xem kết quả phân tích đã lưu của bài viết
  - `GET /api/analysis/history` — Lịch sử các bài viết đã phân tích
  - `GET /api/overview` — Dữ liệu trang Tổng quan
  - `GET /api/user/limit-status` — Kiểm tra quota phân tích/export trong ngày & trạng thái VIP
- **Thống kê & Xuất báo cáo (`StatisticsController`)**
  - `GET /api/statistics/posts/{postId}` — Dữ liệu biểu đồ & thống kê bài viết
  - `GET /api/statistics/posts/{postId}/export?format=csv|json|xlsx` — Xuất báo cáo (giới hạn 3 lượt/ngày với user Free)
- **Cài đặt người dùng (`UserSettingsController`)**
  - `GET /api/user/settings` — Đọc cài đặt `theme` và các ngưỡng cảnh báo
  - `PUT /api/user/settings` — Cập nhật cài đặt (ngưỡng cảnh báo chỉ áp dụng cho VIP/Admin)
- **Thanh toán PayOS & Hồ sơ (`PaymentController`)**
  - `GET /api/user/profile` — Thông tin hồ sơ, gói VIP hiện tại và lịch sử giao dịch
  - `POST /api/payments/payos/create` — Tạo yêu cầu thanh toán PayOS VietQR
  - `GET|POST /api/payments/payos/webhook` — Endpoint nhận webhook từ PayOS (xác thực HMAC-SHA256)
  - `GET /api/payments/payos/check/{orderCode}` — Kiểm tra và đồng bộ trạng thái đơn hàng PayOS
  - `POST /api/payments/payos/cancel/{orderCode}` — Hủy giao dịch đang chờ
- **Kiểm tra sức khỏe (`SystemHealthController`)**
  - `GET /api/health` — Trạng thái Backend
  - `GET /api/health/ai` — Trạng thái kết nối tới AI Service
- **Quản trị Admin (`AdminAuthController`, `AdminController`, `AdminSubscriptionController`)**
  - `POST /api/admin/login`, `GET /api/admin/me`, `POST /api/admin/logout` — Xác thực Admin qua bảng `admins` (BCrypt)
  - `POST /api/admin/auth/login`, `GET /api/admin/auth/me`, `POST /api/admin/auth/logout` — Endpoint xác thực Admin phụ trợ
  - `GET /api/admin/users`, `GET /api/admin/users/{id}`, `GET /api/admin/users/{id}/activity` — Quản lý & xem chi tiết hoạt động user
  - `POST /api/admin/users/{id}/lock`, `POST /api/admin/users/{id}/unlock`, `PATCH /api/admin/users/{id}/status` — Khóa/mở khóa tài khoản
  - `GET /api/admin/statistics?days=...`, `GET /api/admin/toxic-posts-alerts?limit=3`, `GET /api/admin/audit-logs?limit=5`, `GET /api/admin/ai-health?testInfer=false`
  - `GET|POST /api/admin/vip-plans`, `PUT /api/admin/vip-plans/{id}`, `PATCH /api/admin/vip-plans/{id}/toggle-active`, `DELETE /api/admin/vip-plans/{id}`
  - `GET /api/admin/subscriptions`, `PATCH /api/admin/subscriptions/{id}/status`, `POST /api/admin/subscriptions/manual-grant`, `POST /api/admin/subscriptions/revoke/{userId}`
  - `GET /api/admin/subscriptions/payments`, `GET /api/admin/subscriptions/stats?days=...`

### AI Service API (`http://localhost:8000`)
- `GET /health` — Kiểm tra tình trạng sẵn sàng và các model đã tải
- `GET /models` — Danh sách tên mô hình và cấu hình nhãn
- `POST /predict` — Phân tích 1 bình luận (`{"text": "..."}`) — yêu cầu header `X-API-Key` nếu `AI_SERVICE_API_KEY` được bật
- `POST /predict/batch` — Phân tích hàng loạt (`{"texts": ["...", "..."]}`) — trả về danh sách dự đoán cho cả 3 tác vụ

---

## Hướng dẫn cài đặt & Chạy local

### Yêu cầu môi trường
- **Java JDK 25** (Backend dùng `spring-boot-starter-parent` `4.1.1` và Maven wrapper `mvnw`)
- **Node.js** & **npm**
- **Python 3.12** & **pip**
- **PostgreSQL** (local hoặc cloud DB như Neon)

### 1. Chạy AI Service
```bash
cd ai-service
python -m venv .venv
# Windows PowerShell: .\.venv\Scripts\Activate.ps1
# Linux/macOS: source .venv/bin/activate
pip install -r requirements.txt
```

Tạo hoặc cập nhật file `ai-service/.env` (nếu cần bảo mật API key và giới hạn batch):
```env
AI_SERVICE_API_KEY=<your-ai-service-api-key>
AI_BATCH_SIZE=8
```

> Lưu ý: Thư mục `ai-service/models/` cần chứa 3 subfolder `toxicity/`, `hate_speech/`, `sentiment/` giải nén từ `ai_service_models.zip` do notebook Colab (Cell 14) xuất ra, xem mục [Gắn model từ Colab](#gắn-model-từ-colab). Cần Java ≥ 8 và chạy `python scripts/setup_vncorenlp.py` một lần để có bộ tách từ VnCoreNLP. Biến môi trường tuỳ chọn: `AI_SEGMENTER` (`auto` / `vncorenlp` / `pyvi`), `VNCORENLP_DIR`, `AI_MODEL_DIR`.

Khởi chạy server AI tại `http://127.0.0.1:8000`:
```bash
python run.py
```

### 2. Chạy Backend (Spring Boot)
Tạo file `backend/src/main/resources/application.properties` (file này đã được `.gitignore` loại trừ khỏi Git) và khai báo đầy đủ các nhóm cấu hình sau với thông tin môi trường của bạn (dùng placeholder, tuyệt đối không commit secret thật):

- **Server & Session Cookie:** `server.port=8080`, cùng `server.servlet.session.cookie.same-site=none` và `server.servlet.session.cookie.secure=true` (cần thiết khi Frontend/Extension gọi API qua HTTPS cross-origin).
- **PostgreSQL & JPA:** chuỗi kết nối `spring.datasource.*` tới PostgreSQL và `spring.jpa.hibernate.ddl-auto=update`.
- **Meta Threads OAuth 2.0:** App ID, App Secret, Redirect URI trỏ tới `/auth/threads/callback` và Frontend redirect URL.
- **AI Service:** base URL (`http://localhost:8000`) và API key khớp với `AI_SERVICE_API_KEY`.
- **PayOS VietQR:** thông tin merchant/API key/checksum phục vụ tạo giao dịch (`https://api-merchant.payos.vn/v2/payment-requests`) và xác thực webhook HMAC-SHA256.
- **Admin fallback:** `admin.username` và `admin.password` (dùng bởi endpoint dự phòng `/api/admin/auth/login` trong `AdminController`).

Chạy Backend:
```bash
cd backend
# Windows: .\mvnw.cmd spring-boot:run
# Linux/macOS: ./mvnw spring-boot:run
```

### 3. Chạy Frontend (Web SPA)
```bash
cd frontend
npm install
```

Tạo/cập nhật file `frontend/.env`:
```env
VITE_API_URL=http://localhost:8080
```

Chạy dev server tại `http://localhost:5173`:
```bash
npm run dev
```

- Giao diện Người dùng: `http://localhost:5173/#/login`
- Giao diện Quản trị Admin: `http://localhost:5173/#/admin/login` (lần đầu khởi chạy Backend tự seed tài khoản mặc định trong bảng `admins` theo `AdminAuthService` nếu bảng đang rỗng; hãy đổi mật khẩu ngay sau khi cài đặt).

---

## Triển khai bằng Docker

Mỗi service đều có sẵn `Dockerfile` độc lập (được build trong workflow `.github/workflows/cicd.yml`):

```bash
# Build từng image từ thư mục service tương ứng
docker build -t sca-ai-service ./ai-service
docker build -t sca-backend ./backend
docker build -t sca-frontend ./frontend
```

- **`ai-service/Dockerfile`:** Cài đặt Python 3.12, JRE (cho VnCoreNLP) và PyTorch (CPU wheel), tải VnCoreNLP lúc build, chạy Uvicorn trên cổng `8000` (mount `ai-service/models/` vào `/app/models`). Ngoài ra có `ai-service/Dockerfile.vercel` tự động tải model từ Hugging Face (`sHunOrinn/social-comment-models`); repo đó phải chứa model xuất từ notebook (có `task_meta.json`), model định dạng cũ sẽ làm build dừng.
- **`backend/Dockerfile`:** Đóng gói và chạy ứng dụng Spring Boot (Java 25, cổng `8080`).
- **`frontend/Dockerfile`:** Build bản static SPA và phục vụ qua `caddy` theo cấu hình `frontend/Caddyfile` (`try_files {path} /index.html`).

---

## Chạy dưới dạng Chrome Extension (MV3)

Frontend tích hợp sẵn `frontend/public/manifest.json` (`manifest_version: 3`, `"name": "AI Phân Tích Đa Nhiệm"`):
1. Cập nhật `VITE_API_URL` trong `frontend/.env` (trỏ tới Backend URL đang chạy) và kiểm tra quyền truy cập domain trong `frontend/public/manifest.json`.
2. Build bản production:
   ```bash
   cd frontend
   npm run build
   ```
3. Mở Chrome tại `chrome://extensions/` -> bật **Developer mode** -> **Load unpacked** -> chọn thư mục `frontend/dist`.

---

## Kiểm thử & CI/CD

### Lệnh kiểm thử theo từng service
- **Backend Unit Tests:**
  ```bash
  cd backend
  # Windows: .\mvnw.cmd test
  # Linux/macOS: ./mvnw test
  ```
  > Lưu ý: Một số test controller/service dùng `ExcelReportExtension`, khi chạy sẽ tự động cập nhật kết quả vào `testing/Testcase_API.xlsx` và xuất `testcases_tu_api.tsv`. `BackendApplicationTests` hiện đang để `@Disabled` để không phụ thuộc DB thật khi chạy CI.
- **AI Service Tests:**
  ```bash
  cd ai-service
  python tests/run_tests.py
  ```
- **Frontend Build & Lint:**
  ```bash
  cd frontend
  npm run build
  npm test
  npm run lint
  ```

### GitHub Actions (`.github/workflows/cicd.yml`)

CI chạy khi push lên `main`, `develop` hoặc `feature/testing`, khi tạo hoặc cập
nhật pull request vào `main` hoặc `develop`, và khi push tag `v*`. Có thể chạy
thủ công từ **Actions → CI/CD → Run workflow**.

Job **Detect affected components** chọn các job kiểm thử cần chạy dựa trên
đường dẫn đã thay đổi. Tag phát hành, lượt chạy thủ công và thay đổi trong
`.github/` chạy đủ các job. Job Gitleaks kiểm tra tệp được Git theo dõi trong
mỗi lượt chạy. **CI gate** tổng hợp các kết quả và chặn phát hành khi một job
bắt buộc thất bại hoặc bị bỏ qua.

| Thành phần | Kiểm tra trong CI |
| --- | --- |
| Frontend | Build bằng Node.js 24, chạy unit test và chặn lỗi ESLint vượt số lỗi đã ghi nhận theo từng tệp và quy tắc. Số lỗi hiện có nằm trong `frontend/scripts/lint-baseline.json`. |
| Backend | Job unit test và job integration chạy riêng trên JDK 25. CI yêu cầu JaCoCo bao phủ trên 90% số dòng ở tầng API (`com.social.backend.controller`). Artifact có cả báo cáo tầng API và báo cáo toàn backend. |
| API smoke | Newman chạy sáu request cơ bản với H2 và AI mô phỏng. |
| UI smoke | Selenium headless chạy các ca giao diện gắn tag `ci-ui` trên bản frontend đã build và phản hồi phiên khách mô phỏng tại loopback. |
| AI Service | Kiểm tra cú pháp và chạy bộ test Python 3.12 với PyTorch CPU. Bộ test dùng mô hình nhỏ cục bộ và dữ liệu mô phỏng. |

Tải báo cáo từ mục **Artifacts** của từng lượt chạy. Kết quả nằm trong
`backend-unit-results`, `backend-integration-coverage`, `api-smoke-results`,
`ui-smoke-results` và `ai-test-results`. Bộ Selenium cần phiên Threads,
collection Postman đầy đủ và các kịch bản JMeter có hướng dẫn chạy riêng trong
`testing/`.

Khi push tag `v*`, **CI gate** phải thành công trước khi Docker Hub nhận
image `sca-frontend`, `sca-backend` và `sca-ai-service` với tag phiên bản và
`latest`. Cấu hình secrets `DOCKERHUB_USERNAME`, `DOCKERHUB_TOKEN` và biến
`VITE_API_URL` trong mục **Settings → Secrets and variables → Actions**.

Railway triển khai từ nhánh GitHub đã liên kết. Để mỗi lượt triển khai chờ
kiểm thử hoàn tất, bật **Wait for CI** trong cài đặt service Railway và chọn
nhánh có trigger push trong workflow. [Hướng dẫn Railway](https://docs.railway.com/deployments/github-autodeploys#wait-for-ci)

---

## Tài liệu & Ghi chú bảo mật

- **Tài liệu thiết kế & kiểm thử:** Tham khảo thêm sơ đồ UML trong `docs/UML/` (Use Case, Activity, Class, ERD, Sequence), quy tắc nhánh tại `docs/git/GIT_BRANCHING_RULES.docx` và bộ testcase Excel trong `testing/`.
- **Bảo mật cấu hình:** Tuyệt đối **không commit** các file chứa secret như `backend/src/main/resources/application.properties`, `backend/src/test/resources/application.properties`, `ai-service/.env` hay thư mục weights `ai-service/models/` lên kho lưu trữ công khai. Nếu từng lộ thông tin kết nối DB, Threads App Secret hoặc PayOS keys trong lịch sử cục bộ, hãy thực hiện xoay vòng khóa (rotate secrets) trước khi triển khai production.
