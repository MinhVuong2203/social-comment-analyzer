# Hướng dẫn chạy Integration Test

Bộ Integration Test chạy **độc lập**:
- **Backend (`backend/src/test/java/com/social/backend/integration/`):** 27 test dùng H2 In-Memory + WireMock (`@Tag("integration")`).
- **AI Service (`ai-service/tests/test_fastapi_integration.py`):** 4 test HTTP dùng FastAPI `TestClient`.

---

## 1. Yêu cầu môi trường
- **Backend:** Cài **JDK 25**.
- **AI Service:** Cài **Python 3.10–3.12 chuẩn**.
---

## 2. Chạy Integration Test Backend (`27/27`)

```powershell
cd backend
.\mvnw.cmd test "-Dgroups=integration"   # Windows
```

Chạy riêng từng luồng nếu cần:
```powershell
.\mvnw.cmd test -Dtest=SystemHealthIntegrationTest      # Luồng A: Health & AI Health (3)
.\mvnw.cmd test -Dtest=ThreadsOAuthIntegrationTest      # Luồng B: OAuth & Session (4)
.\mvnw.cmd test -Dtest=AnalysisOverviewIntegrationTest  # Luồng C: Analyze, Overview & Quota (9)
.\mvnw.cmd test -Dtest=StatisticsIntegrationTest        # Luồng D: Statistics & Export XLSX (3)
.\mvnw.cmd test -Dtest=PaymentIntegrationTest           # Luồng E: PayOS & Webhook HMAC (4)
.\mvnw.cmd test -Dtest=AdminIntegrationTest             # Luồng F: Admin & Audit Log (4)
```

> Chỉ chạy Unit Test (bỏ qua Integration Test): `.\mvnw.cmd test "-DexcludedGroups=integration"`

---

## 3. Chạy Integration Test AI Service (`4/4`)

```
cd ai-service
python -m venv .venv
.\.venv\Scripts\Activate.ps1
```

Cài thư viện và chạy test:
```
python -m pip install -r requirements.txt httpx

python -m unittest tests/test_fastapi_integration.py -v
```
