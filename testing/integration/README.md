# Kiểm thử tích hợp

Dùng **PowerShell** trên Windows. Mở terminal tại thư mục gốc
`social-comment-analyzer`, rồi chạy lần lượt **Backend**, **AI Service** và
**Postman/Newman**. Các lệnh xem báo cáo nằm ngay sau từng bộ test.

## Chuẩn bị

Chọn **JDK 25** cho Maven. Đổi đường dẫn bên dưới nếu máy cài JDK ở vị trí khác.

```powershell
$env:JAVA_HOME = 'C:\Program Files\Java\jdk-25'
.\backend\mvnw.cmd -v
```

Kiểm tra dòng `Java version` hiển thị **25**. Để chạy Newman, cài Node.js và npm,
sau đó cài Newman một lần nếu máy chưa có.

```powershell
npm install -g newman
newman --version
```

## 1. Backend

Chạy các test JUnit có tag `integration`. Backend sử dụng H2 và WireMock
để kiểm tra các luồng nghiệp vụ với dữ liệu mẫu.

```powershell
Push-Location .\backend
.\mvnw.cmd test "-Dgroups=integration"
Pop-Location
```

**Xem báo cáo** trong `backend/target/surefire-reports/`. Mỗi lớp test có
một tệp `.txt` và một tệp `TEST-*.xml`.

```powershell
Get-ChildItem .\backend\target\surefire-reports -Filter 'com.social.backend.integration.*.txt' |
    Sort-Object LastWriteTime -Descending |
    Select-String '^Tests run:'
```

### Báo cáo JaCoCo cho Integration Test Backend

Chạy từ thư mục gốc bằng profile `integration-coverage`. Bộ JUnit gọi API qua
MockMvc, dùng H2 cho dữ liệu và WireMock cho Threads, AI Service và PayOS.

```powershell
Push-Location .\backend
.\mvnw.cmd -P integration-coverage verify
Pop-Location
```

Mỗi lượt chạy tạo hai báo cáo trong thư mục `reposting` từ cùng dữ liệu JaCoCo.

| Báo cáo | Phạm vi đo |
| --- | --- |
| [Coverage API tích hợp](../../reposting/jacoco-integration-api/index.html) | Toàn bộ package `com.social.backend.controller`. Dùng báo cáo này để đối chiếu mục tiêu trên 90% số dòng tại tầng HTTP của các luồng OAuth, bài viết và phân tích, thống kê, PayOS, quản trị và health. |
| [Coverage toàn backend](../../reposting/jacoco-integration/index.html) | Toàn bộ mã Java backend được JaCoCo báo cáo, gồm cả lớp nghiệp vụ và lớp kết nối dịch vụ. |

Tính tỷ lệ số dòng đã chạy bằng `(Lines − Missed Lines) / Lines × 100`.
Cột `Cov.` trong báo cáo HTML hiển thị tỷ lệ lệnh bytecode hoặc tỷ lệ nhánh.
Mỗi thư mục báo cáo có thêm `jacoco.xml` và `jacoco.csv`. Kết quả pass/fail
của từng lớp JUnit nằm trong `backend/target/failsafe-reports/`.

## 2. AI Service

Các ca HTTP dùng FastAPI TestClient và mô hình giả lập. Tạo `.venv` một lần
bằng Python 3.12. Nếu đã có `.venv`, chỉ cần cài các thư viện còn thiếu.

```powershell
Push-Location .\ai-service
py -3.12 -m venv .venv
& .\.venv\Scripts\python.exe -m pip install -r requirements.txt httpx
Pop-Location
```

Chạy mọi ca trong `test_fastapi_integration.py` và lưu báo cáo.

```powershell
Push-Location .\ai-service
New-Item -ItemType Directory -Path ..\backend\target -Force | Out-Null
$env:PYTHONIOENCODING = 'utf-8'
[Console]::OutputEncoding = [Text.UTF8Encoding]::new($false)
cmd /d /c '.\.venv\Scripts\python.exe -m unittest discover -s tests -p test_fastapi_integration.py -v 2>&1' |
    Tee-Object -FilePath ..\backend\target\ai-integration.log
Pop-Location
```

**Xem báo cáo** bằng lệnh dưới đây. Cuối log ghi số ca đã chạy, số ca
thất bại và số ca bị bỏ qua. Nếu cả bộ bị skip vì thiếu thư viện, kiểm tra
lại bước cài đặt trong đúng `.venv`.

```powershell
Get-Content .\backend\target\ai-integration.log
```

## 3. Postman qua Newman

Maven khởi động backend cục bộ và tự tạo dữ liệu cho nhóm
**Excel API - Dữ liệu fixture**. Chọn một cách chạy AI bên dưới.

### Cách A · AI Service trên Vercel

Trong cùng terminal, nhập key AI Service khi được hỏi. PowerShell ẩn giá trị nhập.

```powershell
$env:POSTMAN_AI_API_KEY = [System.Net.NetworkCredential]::new(
    '', (Read-Host 'API key của AI Service trên Vercel' -AsSecureString)
).Password

Push-Location .\backend
.\mvnw.cmd test "-Dtest=PostmanExcelIntegrationTest" "-Dpostman.excel=true" `
    "-Dpostman.full=true" "-Dpostman.ai.url=https://social-comment-analyzer.vercel.app"
Pop-Location
```

### Cách B · AI Service cục bộ

Chuẩn bị `.venv` như mục 2 và đặt mô hình trong `ai-service/models`. Tại
terminal thứ nhất, chạy từ thư mục gốc để khởi động AI.

```powershell
Set-Location .\ai-service
$env:AI_SERVICE_API_KEY = 'test_ai_api_key'
& .\.venv\Scripts\python.exe -m uvicorn app.main:app --host 127.0.0.1 --port 8000
```

Tại terminal thứ hai, từ thư mục gốc, kiểm tra cả ba mô hình đã được nạp
rồi chạy test.

```powershell
Invoke-RestMethod 'http://127.0.0.1:8000/health' | Select-Object status, models

Push-Location .\backend
.\mvnw.cmd test "-Dtest=PostmanExcelIntegrationTest" "-Dpostman.excel=true" `
    "-Dpostman.full=true"
Pop-Location
```

Cờ `postman.full` mở rộng lượt chạy sang các nhóm trong
collection, với PayOS mô phỏng. Bốn ca `J2`, `Z3`, `Z4`, `Z5` nằm ngoài
lượt tự động này. Bỏ cờ để chạy bộ ca Excel.

**Xem báo cáo**. Mỗi lượt Newman tạo một tệp `postman-excel-*.log`.

```powershell
$latestLog = Get-ChildItem .\backend\target -Filter 'postman-excel-*.log' |
    Sort-Object LastWriteTime -Descending |
    Select-Object -First 1
if ($latestLog) { Get-Content -LiteralPath $latestLog.FullName -Encoding UTF8 }
```

Đọc dòng **requests** để xem số request và lỗi gửi. Đọc dòng **assertions**
để xem số điều kiện pass/fail. Bảng cuối log ghi tên ca và kết quả thực tế.
Maven gom cả lượt Newman thành một test JUnit.

## Chạy trên Postman Desktop

Dùng cách này để kiểm tra bản **Production**.

1. Import [collection](./SocialCommentAnalyzer.postman_collection.json) và
   [environment](./SocialCommentAnalyzer.postman_environment.json).
2. Chọn **Social Comment Analyzer - API Test v2** và environment
   **Social Comment Analyzer - Production**. Cập nhật thông tin đăng nhập,
   `aiApiKey` và `userCookie` của phiên Threads còn hiệu lực.
3. Chạy riêng **C6**. Khi C6 trả `200`, chọn **New Run** để chạy collection.
4. Xem **Run results** hoặc **View Summary**. Mở tab **Failed** để xem lỗi.

Các ca fixture hiện **No response / No tests found** trên Production vì
Runner bỏ qua trước khi gửi. Chạy qua Newman ở mục 3 để dùng dữ liệu mẫu.
