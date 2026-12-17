# Hướng dẫn chạy Selenium E2E Test (`e2e-selenium`)

Mở Terminal tại thư mục `testing\e2e-selenium\`:

```powershell
cd testing\e2e-selenium
```

Tất cả các script bên dưới đều mặc định chạy vào bản Production (`https://extension-threads-analyze-production.up.railway.app`) và **không có test nào bị `Skipped`**. Nếu muốn chạy trên local, chỉ cần truyền thêm `http://localhost:5173` ở cuối lệnh (ví dụ: `.\run-full-test.cmd http://localhost:5173`).

---

## Cách 1: Chạy toàn bộ 58/58 test an toàn trong 1 lệnh duy nhất (`run-full-test.cmd`)
Phù hợp khi cần chạy đầy đủ cả **Admin**, **AI Report**, **Pre-check**, **Giải thích AI**, **So sánh & Bản đồ nhiệt**, **Auth/Redirect** và **User đã đăng nhập** (`Tests run: 58, Failures: 0, Errors: 0, Skipped: 0`).

1. **Mở Chrome chế độ E2E (port `9222`) và đăng nhập Threads:**
   ```powershell
   .\start-chrome.cmd
   ```
   *(Nếu trước đó đã đăng nhập trong profile này thì chỉ cần kiểm tra lại đã vào phiên User chưa; đảm bảo có ít nhất 1 bài viết đã phân tích để test mở modal `Nhãn này sai`.)*

2. **Giữ nguyên cửa sổ Chrome đó mở và chạy toàn bộ suite:**
   ```powershell
   .\run-full-test.cmd
   ```
   > **Cơ chế:** Chỉ các test gắn `@Tag("user-auth")` (18 test User đã đăng nhập) mới dùng cửa sổ Chrome `9222`; toàn bộ 40 test còn lại (Admin, AI Report Admin, `UserAuthUiTest`, redirect `/login`, `/pre-check` & `/admin/login`) tự động mở cửa sổ Chrome sạch riêng rồi tự đóng sau khi chạy xong. Các test ghi/thay đổi dữ liệu hoặc đăng xuất (`@Tag("mutating")`) được tách riêng để không ảnh hưởng Production và giữ `Skipped: 0`.

---

## Cách 2: Chạy tách riêng từng nhóm

### A. Chạy Admin, AI Report Admin & Auth/Redirect (`40/40`, không cần đăng nhập Threads)
```powershell
.\run-all-test.cmd
```
* Bỏ qua nhóm `@Tag("user-auth")` và `@Tag("mutating")` qua `-DexcludedGroups="user-auth,mutating"`.
* Kết quả mong đợi: `Tests run: 40, Failures: 0, Errors: 0, Skipped: 0`.

### B. Chạy riêng màn hình User đã đăng nhập (`18/18`)
1. Mở Chrome E2E và đăng nhập Threads (giữ cửa sổ mở):
   ```powershell
   .\start-chrome.cmd
   ```
2. Chạy nhóm `@Tag("user-auth")`:
   ```powershell
   .\run-user-test.cmd
   ```
* Kết quả mong đợi: `Tests run: 18, Failures: 0, Errors: 0, Skipped: 0`.

### C. Chạy nhóm test ghi DB / đăng xuất trên Local hoặc Test DB (`3/3`)
> Chỉ chạy trên môi trường Local/Test DB (mặc định `http://localhost:5173`), tránh làm thay đổi dữ liệu hoặc rớt phiên Production:
```powershell
.\run-mutating-test.cmd
```
* Gồm: khóa/mở khóa user (`AdminUsersUiTest`), quét phân tích AI (`OverviewUiTest`), và đăng xuất user (`UserAuthUiTest`).
* Nếu cần chỉ định tài khoản user test để khóa/mở khóa, truyền thêm `-DtestLockUserHandle=<username>`.

---

## Chạy chọn lọc theo từng class (tuỳ chọn)
```powershell
# Chạy riêng phần Admin AI Report vừa thêm:
..\..\backend\mvnw.cmd test -DbaseUrl=https://extension-threads-analyze-production.up.railway.app -Dtest="AdminFeedbackUiTest,AdminDashboardUiTest"

# Chạy riêng phần User Bình luận & Báo AI sai (cần đang mở start-chrome.cmd):
..\..\backend\mvnw.cmd test -DbaseUrl=https://extension-threads-analyze-production.up.railway.app -DdebuggerAddress=127.0.0.1:9222 -Dtest="CommentsAnalysisUiTest"
```

## Xem báo cáo kết quả
* Báo cáo tổng hợp dạng **HTML** (tự động tạo sau khi chạy các script `.cmd`, hoặc chạy riêng `.\generate-html-report.cmd` từ thư mục `testing\e2e-selenium\`): mở `testing\e2e-selenium\target\reports\surefire.html` bằng trình duyệt.
* Kết quả từng file test lưu tại `testing\e2e-selenium\target\surefire-reports\*.txt`.
* Chi tiết từng test case (XML) lưu tại `testing\e2e-selenium\target\surefire-reports\TEST-*.xml`.

## Chạy trên GitHub Actions

Job **UI smoke (Selenium)** dùng Chrome headless để thực thi các ca gắn
`@Tag("ci-ui")`. Các ca này kiểm tra giao diện đăng nhập, xác thực biểu mẫu,
thông báo lỗi OAuth và chuyển hướng của khách. Runner tải bản frontend do
job build tạo rồi phục vụ trên loopback cùng với phản hồi phiên khách mô phỏng.
Xem kết quả Selenium trong artifact `ui-smoke-results`.
