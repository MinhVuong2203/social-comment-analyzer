# Hướng dẫn chạy Selenium E2E Test (dành cho Team)

Mở Terminal tại thư mục `testing\e2e-selenium\`:

## 1. Chạy test Admin & Auth/Redirect (không cần đăng nhập trước)
```powershell
.\run-all-test.cmd
```
*(Nếu muốn test trên local `http://localhost:5173` thì truyền thêm URL: `.\run-all-test.cmd http://localhost:5173`)*

## 2. Chạy test các màn hình User đã đăng nhập Threads
**Bước 1:** Mở Chrome test (chỉ cần làm 1 lần, rồi đăng nhập Threads trên cửa sổ mới mở):
```powershell
.\start-chrome.cmd
```
**Bước 2:** Giữ cửa sổ Chrome đó mở và chạy:
```powershell
.\run-user-test.cmd
```

## Xem báo cáo kết quả
Kết quả chi tiết lưu tại `testing\e2e-selenium\target\surefire-reports\*.txt`.
