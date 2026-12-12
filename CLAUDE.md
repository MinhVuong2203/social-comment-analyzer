# CLAUDE.md

This file provides guidance to Claude Code (and other AI coding assistants) when working with code in this repository.

## Project Overview

**Social Comment Analyzer** (**AI Phân Tích Đa Nhiệm**) is a 3-service application that connects to **Meta Threads**, fetches user posts and replies, runs multi-label Vietnamese NLP inference across 3 separate **PhoBERT** models (`toxicity`, `hate_speech`, `sentiment`), provides analytics/export (`CSV`, `JSON`, `XLSX`), supports **PayOS VietQR VIP subscriptions**, and includes an **Admin Portal**.

It runs as both a standard React SPA (`frontend/`) and a **Chrome Extension (Manifest V3)** popup (`frontend/public/manifest.json`).

---

## Architecture & Service Map

```text
frontend/ (React 19 + Vite 8 + Tailwind v4 + HashRouter, :5173)
   ├── User routes: /overview, /comments, /statistics, /profile, /settings, /login
   └── Admin routes: /admin/login, /admin/dashboard, /admin/users, /admin/subscriptions
         │
         ▼ REST JSON + Session Cookies (plus X-Admin-Auth headers for admin calls)
backend/ (Spring Boot 4.1.1, Java 25, Maven, :8080)
   ├── External APIs: Meta Threads Graph API v1.0, PayOS Merchant API (VietQR + HMAC webhook)
   ├── Database: PostgreSQL (10 JPA entities + 3 JdbcTemplate/native SQL tables)
   └── Internal HTTP client (AiServiceClient)
         │
         ▼ POST /predict & /predict/batch (+ optional X-API-Key header)
ai-service/ (Python 3.12 + FastAPI + PyTorch + HuggingFace Transformers, :8000)
   └── 3 independent PhoBERT-base-v2 models (custom PhoBERTClassifier, exported by the Colab notebook) in models/{toxicity,hate_speech,sentiment}/
```

---

## Development, Build & Test Commands

### Backend (`backend/`)
Requires **Java 25** (configured in `backend/pom.xml` via `spring-boot-starter-parent` `4.1.1`).
```bash
# Run local server (port 8080)
cd backend
./mvnw spring-boot:run          # Windows: .\mvnw.cmd spring-boot:run

# Run unit tests (Controller & Service unit tests; BackendApplicationTests is @Disabled)
./mvnw test                     # Windows: .\mvnw.cmd test
```
> **Important side effect:** Six backend test classes (`AdminAuthControllerTest`, `AnalysisControllerTest`, `ThreadsPostControllerTest`, `AiServiceClientTest`, `AnalysisServiceTest`, `ThreadsPostServiceTest`) use `@ExtendWith(ExcelReportExtension.class)`, which mutates `testing/Testcase_API.xlsx` and generates `testcases_tu_api.tsv` when tests run. Check `git status` after running `./mvnw test`.

### Frontend (`frontend/`)
Uses **React 19.2.8**, **React Router 7.18.4 (`HashRouter`)**, **Vite 8.3.0**, **Tailwind CSS v4 (`@tailwindcss/vite`)**, **ESLint 10**.
```bash
cd frontend
npm install
npm run dev                     # Vite dev server at http://localhost:5173
npm run build                   # Builds SPA / Chrome Extension bundle to frontend/dist/
npm run lint                    # ESLint check (CI currently sets continue-on-error: true; pre-existing lint errors exist)
```

### AI Service (`ai-service/`)
Uses **Python 3.12**, **FastAPI**, **Uvicorn**, **PyTorch**, **Transformers**, **py_vncorenlp (VnCoreNLP, needs Java >= 8)**, `pyvi` (degraded fallback), `emoji`.
```bash
cd ai-service
python -m venv .venv
pip install -r requirements.txt
python scripts/setup_vncorenlp.py   # one-time: downloads VnCoreNLP jar + word-segmenter model into ai-service/vncorenlp/
python run.py                   # Starts Uvicorn on 127.0.0.1:8000

# After editing app/teencode.xlsx or app/emoji.xlsx (shared with the training notebook):
python scripts/build_dictionaries.py          # regenerates app/data/{teencode,emoji}.json (--check to verify only)

# Syntax & unit test suite
python -m compileall -q app
python tests/run_tests.py
```

### Docker Builds (per `.github/workflows/cicd.yml`)
```bash
docker build -t sca-ai-service ./ai-service
docker build -t sca-backend ./backend
docker build -t sca-frontend ./frontend
```
Note: `ai-service/Dockerfile.vercel` automatically downloads model weights from Hugging Face Hub (`sHunOrinn/social-comment-models`; the repo must hold models exported by the notebook, i.e. with `task_meta.json`), whereas `ai-service/Dockerfile` expects `models/` to be mounted at `/app/models`. Both images install a JRE and run `scripts/setup_vncorenlp.py` at build time and set `AI_SEGMENTER=vncorenlp`.

---

## Codebase Structure & Key Modules

### Backend (`backend/src/main/java/com/social/backend/`)
- **Config (`config/`):**
  - `WebConfig.java` — Global CORS (`allowedOrigins` hardcoded for `localhost:5173`, `127.0.0.1:5173`, and production Railway URL, `allowCredentials(true)`).
  - `SecurityCryptoConfig.java` — Provides `BCryptPasswordEncoder` bean (no full Spring Security filter chain; auth is handled manually per controller/session).
- **Entities (`entity/` - 10 JPA tables):**
  - Core social/NLP: `User` (`users`), `Post` (`posts`), `Comment` (`comments`), `Prediction` (`predictions`), `AnalysisResult` (`analysis_results`).
  - Admin: `Admin` (`admins`), `AdminAuditLog` (`admin_audit_logs`).
  - VIP/Billing: `VipPlan` (`vip_plans`), `UserSubscription` (`user_subscriptions`), `PaymentTransaction` (`payment_transactions`).
- **Additional Raw SQL Tables (managed via `JdbcTemplate` / native SQL):**
  - `app_users` — Referenced by FK on `user_subscriptions.user_id`. Synchronized from `users` in `UserService.syncThreadsUser()` and `PaymentService.@PostConstruct` (`OVERRIDING SYSTEM VALUE`).
  - `user_settings` — Created/migrated in `UserSettingsController.@PostConstruct` (`threads_user_id` PK, `theme`, `toxic_threshold`, `hate_threshold`, `sentiment_threshold`).
  - `export_logs` — Created in `UserLimitService.@PostConstruct` to count daily exports per user.
- **Controllers (`controller/` - 10 controllers):**
  - `ThreadsOAuthController` (`/auth/threads`, `/auth/threads/callback`, `/api/auth/me`, `/api/auth/logout`)
  - `ThreadsPostController` (`/api/posts`, `/api/posts/{postId}`, `/api/posts/{postId}/comments`)
  - `AnalysisController` (`/api/analysis/predict`, `/api/analysis/batch`, `/api/posts/{postId}/analyze`, `/api/posts/{postId}/analysis`, `/api/analysis/history`, `/api/overview`, `/api/user/limit-status`)
  - `StatisticsController` (`/api/statistics/posts/{postId}`, `/api/statistics/posts/{postId}/export`)
  - `UserSettingsController` (`/api/user/settings`)
  - `PaymentController` (`/api/user/profile`, `/api/payments/payos/*`)
  - `SystemHealthController` (`/api/health`, `/api/health/ai`)
  - `AdminAuthController` (`/api/admin/login`, `/api/admin/me`, `/api/admin/logout` — uses `AdminAuthService` + `admins` table)
  - `AdminController` (`/api/admin/auth/*`, `/api/admin/users/*`, `/api/admin/statistics`, `/api/admin/toxic-posts-alerts`, `/api/admin/audit-logs`, `/api/admin/ai-health`)
  - `AdminSubscriptionController` (`/api/admin/vip-plans/*`, `/api/admin/subscriptions/*`)
- **Services (`service/` - 13 services):**
  - `ThreadsOAuthService`, `ThreadsPostService`, `UserService`
  - `AiServiceClient`, `AnalysisService`
  - `StatisticsService`, `StatisticsExportService` (Apache POI `.xlsx`, RFC-safe CSV with UTF-8 BOM + formula neutralization, JSON)
  - `UserLimitService` (Free tier: 3 analyses/day & 3 exports/day -> HTTP `429 QUOTA_EXCEEDED`; bypassed for active VIP or `ADMIN`)
  - `PaymentService`, `PayOSService` (HMAC-SHA256 webhook verification)
  - `AdminAuthService` (auto-seeds `admin`/`admin123` `SUPER_ADMIN` if `admins` is empty), `AdminAuditLogService`, `AdminSubscriptionService` (auto-seeds `VIP_30_DAYS`, `VIP_90_DAYS`, `VIP_365_DAYS` if `vip_plans` is empty)

### Frontend (`frontend/src/`)
- **Routing (`router/AppRouter.jsx`):** Uses `HashRouter` (required for Chrome Extension compatibility).
  - `ProtectedRoute` wraps user pages (`/overview`, `/comments`, `/statistics`, `/profile`, `/settings`).
  - Admin routes (`/admin/login`, `/admin/dashboard`, `/admin/users`, `/admin/subscriptions`) are rendered directly outside `ProtectedRoute`.
  - `HomePage.jsx` exists in `pages/` as legacy code and is unused in `AppRouter.jsx`.
- **State & Context:** `AuthContext.jsx` (user auth + blocked user state), `ToastContext.jsx`, `useAppState.js`, `useVipStatus.js`.
- **Services (`services/`):** `apiService.js`, `authService.js`, `settingsService.js`, `paymentService.js`, `adminAuthService.js`, `adminDashboardService.js`, `adminUserService.js`, `adminSubscriptionService.js`.
- **Utilities (`utils/`):** `mockData.js` (extensive mock fixtures for offline/fallback mode), `reportExporter.js`.

### AI Service (`ai-service/app/`)
The inference pipeline is a **port of `ai-service/colab/Project1_social_comment_analyzer.ipynb`**. Keep them in sync: change the notebook's preprocessing/architecture => change the service => retrain.
- `config.py` — `MODEL_PATHS` (`AI_MODEL_DIR` overrides `models/`), `LABELS`, `TASK_CONFIG` (per-task defaults mirroring the notebook's `TASKS`; `task_meta.json` overrides them), `SEGMENTER`/`VNCORENLP_DIR`, `AI_SERVICE_API_KEY`, `AI_BATCH_SIZE` (default `8`), `MAX_LENGTH = 256` (ceiling).
- `preprocessing.py` — `clean_text(text, task, ...)`: HTML/NFC/URL/email -> `3/` slang -> ALL-CAPS/laughter/repeat collapse -> ASCII emoticons -> teencode -> Unicode emoji -> punctuation split; per-task flags `protect_numbers`/`vsfc_decode`/`split_glued`. `prepare_text()` = clean + VnCoreNLP segmentation (`"."` if empty). Does **not** lowercase and does **not** strip `@mentions`/`#hashtags` (the notebook doesn't either).
- `segmenter.py` — VnCoreNLP via `py_vncorenlp` (lock-protected; auto-copies the jar to a Java-safe path if the configured one contains spaces/non-ASCII, e.g. `D:\DAI HOC\...`); `AI_SEGMENTER=auto|vncorenlp|pyvi`. `auto` falls back to pyvi with a warning; `/health` reports `segmenter.degraded`.
- `classifier.py` — `PhoBERTClassifier` (encoder + CLS/Mean/Attention pooling + LayerNorm + linear head); parameter names must match the notebook's `PhoBERTMultiTaskClassifier` state_dict (aux head ignored at inference). `tests/test_model_inference.py` executes the notebook's class to enforce this.
- `model_manager.py` — loads `models/<task>/{model.safetensors|pytorch_model.bin, config.json, task_meta.json, tokenizer files}`; validates `class_names` against `LABELS`; head+tail truncation; label = `argmax(log(softmax) + class_bias)` while `probabilities`/`confidence` stay raw softmax; warns when `task_meta.json` dictionary hashes differ from `app/data/*.json`. Top-level `processed_text` is the toxicity task's text (pipelines differ per task).
- `data/teencode.json`, `data/emoji.json` — generated from `app/teencode.xlsx` / `app/emoji.xlsx` by `scripts/build_dictionaries.py` (same parsing + `TEENCODE_EXCLUDE` as the notebook). Do not hand-edit; `tests/test_dictionaries.py` fails if they drift from the xlsx.
- `main.py` & `schemas.py` — FastAPI app exposing `/health` (models, teencode/emoji stats, segmenter), `/models`, `/predict`, `/predict/batch` with optional `X-API-Key` header validation.

---

## AI Label Contracts & Business Rules

Do NOT alter these label strings without updating `ai-service/app/config.py`, `backend/.../AnalysisService.java`, `Prediction.java`, `AnalysisResult.java`, and frontend components (`SentimentBadge.jsx`, `CommentsPage.jsx`, `StatisticsPage.jsx`):
- **`toxicity`:** `NON-TOXIC` (id 0), `TOXIC` (id 1) *(Note: model `config.json` stores lowercase `non-toxic`/`toxic`, normalized by `app/config.py`)*
- **`hate_speech`:** `CLEAN` (id 0), `OFFENSIVE` (id 1), `HATE` (id 2) — **3 classes**, not 2
- **`sentiment`:** `NEGATIVE` (id 0), `NEUTRAL` (id 1), `POSITIVE` (id 2)
- **Quota rules (`UserLimitService.java`):** Free users get **3 post analyses/day** and **3 report exports/day** (counts reset daily). Active VIP (`user_subscriptions.status = 'ACTIVE'` and `end_at > now`) or `role = 'ADMIN'` users have unlimited quota and can persist custom AI thresholds in `UserSettingsController`.

---

## Critical Gotchas & Existing Tech Debt

Keep these implementation details in mind before modifying authentication, CORS, serialization, or tests:

1. **Dual Jackson Packages in Backend (Spring Boot 4):**
   - Newer payment files (`PaymentController`, `PaymentService`, `PayOSService`) import **Jackson 3** (`tools.jackson.databind.*`).
   - Older social/analysis/config files (`WebConfig`, `AnalysisService`, `StatisticsExportService`, `ThreadsOAuthService`, `ThreadsPostService`) import **Jackson 2** (`com.fasterxml.jackson.databind.*`).
   - Do not mix both `ObjectMapper` types within the same method signature.
2. **Dual Admin Auth Paths & Header-Based Auth Workaround:**
   - `/api/admin/login` (`AdminAuthController`) validates against the BCrypt `admins` table via `AdminAuthService`.
   - `/api/admin/auth/login` (`AdminController`) checks `@Value("${admin.username:admin}")` / `@Value("${admin.password:admin123}")`.
   - `AdminController.validateAdmin()` and `AdminSubscriptionController.validateAdmin()` check the HTTP session AND accept any non-blank `X-Admin-Auth` or `Authorization` header (used by `adminDashboardService.js`, `adminUserService.js`, `adminSubscriptionService.js` as a cross-origin ngrok cookie workaround). `AdminLoginPage.jsx` also contains a client-side fallback for `admin`/`admin123`. Treat this carefully if tightening security—changing header validation without updating frontend admin services will break cross-origin admin requests.
3. **Inconsistent `VITE_API_URL` Fallbacks Across Frontend Services:**
   - `apiService.js`/`authService.js`, `paymentService.js`, `adminAuthService.js`, `adminDashboardService.js`, `adminSubscriptionService.js`, `adminUserService.js`, and `settingsService.js` fall back to different hardcoded `ngrok` URLs when `VITE_API_URL` is unset, and `frontend/public/manifest.json` also contains an ngrok host permission. Always set `VITE_API_URL` in `frontend/.env` and prefer centralizing base URL config if refactoring.
4. **Silent Mock / Demo Fallbacks:**
   - `PaymentController.getAuthenticatedUser()` falls back to the first DB user (or creates `demo_user_1`) when no `threads_user_id` session attribute exists.
   - Frontend services (`CommentsPage.jsx`, `adminDashboardService.js`, `adminSubscriptionService.js`, `settingsService.js`) catch network errors and return mock data from `mockData.js` or permissive defaults (e.g., `getUserLimitStatus` in `settingsService.js` returns `isVipOrAdmin: true` on failure).
5. **CORS & Session Cookie Constraints:**
   - `WebConfig.java` hardcodes allowed origins (`http://localhost:5173`, `http://127.0.0.1:5173`, `https://extension-threads-analyze-production.up.railway.app`). If running from a new Chrome Extension ID or frontend domain, update `WebConfig.java`.
   - `application.properties` configures `server.servlet.session.cookie.same-site=none` and `secure=true` for cross-site cookies; local HTTP testing vs HTTPS proxy behavior depends on browser rules for `localhost` vs remote origins.
6. **`users` -> `app_users` FK Sync:**
   - `user_subscriptions.user_id` has a database FK referencing `app_users(id)` instead of JPA `users(id)`. Any new code creating users directly must also sync `app_users` (see `UserService.syncThreadsUser`).
7. **Admin AI Health Check:**
   - `AdminDashboardPage.jsx` calls `/api/admin/ai-health?testInfer=false` on mount and only runs real PhoBERT inference (`testInfer=true`) when clicking the explicit check button, to avoid unnecessary GPU/CPU load on dashboard load.

---

## Secrets & Git Hygiene

- Never read-and-copy or commit credentials from:
  - `backend/src/main/resources/application.properties`
  - `backend/src/test/resources/application.properties`
  - `ai-service/.env` / `frontend/.env`
- Keep `ai-service/models/` and local configuration files untracked (`.gitignore` excludes `**/application.properties` and `models/`).
- When documenting configuration or writing examples, always use `<PLACEHOLDER>` values for PostgreSQL credentials, Threads App Secret, PayOS merchant/API/checksum keys, and `AI_SERVICE_API_KEY`.
