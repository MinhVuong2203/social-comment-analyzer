# Performance Test bằng Apache JMeter

- [1. Tổng quan](#1-tổng-quan)
- [2. Chuẩn bị môi trường](#2-chuẩn-bị-môi-trường)
- [3. Giải thích chi tiết từng file .jmx](#3-giải-thích-chi-tiết-từng-file-jmx)
- [4. Cách chạy](#4-cách-chạy)
- [5. Kết quả nhận được và cách đọc](#5-kết-quả-nhận-được-và-cách-đọc)
- [6. Lưu ý và hạn chế](#6-lưu-ý-và-hạn-chế)

---

## 1. Tổng quan

| File                                       | Kiểm thử cái gì                                          | Loại test                 | Người dùng ảo mặc định | Thời gian mặc định |
| ------------------------------------------ | -------------------------------------------------------- | ------------------------- | ---------------------- | ------------------ |
| [01-smoke.jmx](01-smoke.jmx)               | 6 API chính còn sống và trả đúng mã không                | Smoke (kiểm tra nhanh)    | 1                      | 1 vòng, vài giây   |
| [02-backend-load.jmx](02-backend-load.jmx) | Backend + database khi nhiều quản trị viên dùng cùng lúc | Load, Stress, Spike, Soak | 20 (+2 đăng nhập)      | 120 giây           |
| [03-ai-service.jmx](03-ai-service.jmx)     | AI service (PhoBERT) gọi trực tiếp                       | Load, Stress, Spike, Soak | 2                      | 120 giây           |
| [04-analysis-e2e.jmx](04-analysis-e2e.jmx) | Đường đi trọn vẹn JMeter → Backend → AI                  | Load, Stress, Spike, Soak | 2                      | 120 giây           |

Sơ đồ hệ thống được kiểm thử:

```
            ┌──────── 02 ────────┐
JMeter ───► Backend :8080 ───► PostgreSQL (Docker, cổng 5433)
   │            │
   │            └────── 04 ──────► AI service :8000
   └────────────── 03 ───────────►
```

### Các loại chế độ chạy

| Chế độ     | Mục đích                                                                           |
| ---------- | ---------------------------------------------------------------------------------- |
| **load**   | Tải bình thường: hệ thống có đáp ứng tốt khi dùng đúng mức dự kiến không           |
| **stress** | Tăng tải từng nấc để tìm điểm gãy: từ mức nào thì chậm hoặc lỗi                    |
| **spike**  | Tăng tải đột ngột (ramp-up 5 giây): hệ thống có chịu được và hồi phục không        |
| **soak**   | Tải vừa phải chạy lâu (20 phút): có rò rỉ bộ nhớ hay chậm dần theo thời gian không |

### Tổng số thành phần

Đếm theo cây thành phần của JMeter (không tính các mục con nội bộ như `elementProp`): **82 thành phần**.

| File                | Số thành phần | Số request (HTTP Request) |
| ------------------- | ------------- | ------------------------- |
| 01-smoke.jmx        | 14            | 6                         |
| 02-backend-load.jmx | 30            | 13                        |
| 03-ai-service.jmx   | 19            | 4                         |
| 04-analysis-e2e.jmx | 19            | 4                         |
| **Tổng**            | **82**        | **27**                    |

## 2. Chuẩn bị môi trường

Test chạy trên **database riêng trong Docker**, không động vào database thật trên Neon.

### 2.1. Database test (PostgreSQL trong Docker)

| Thông số     | Giá trị                             |
| ------------ | ----------------------------------- |
| Container    | `sca-perf-db` (image `postgres:16`) |
| Cổng         | `5433`                              |
| Tên database | `sca_perf`                          |
| Người dùng   | `postgres`                          |

Mở CMD chạy lệnh:
`docker run -d --name sca-perf-db -e POSTGRES_PASSWORD=perf12345 -e POSTGRES_DB=sca_perf -p 5433:5432 -v sca-perf-data:/var/lib/postgresql/data postgres:16`

- Sau khi khởi động lại máy, bật lại container: `docker start sca-perf-db`.

- Tải DBeaver (giống như quản lý SQL server, mục đích tải về để tạo bảng và add dữ liệu mẫu trong db ảo ở docker): https://dbeaver.io/download/
- Mở DBeaver, chọn Connect to a database > PostgreSQl > Next > Next.
  <img src='./image/README/1796625428632.png'>
- Mở file `testing/performance/data/schema.sql` chạy trong DBeaver để tạo các bảng.
- Nạp dữ liệu bằng `testing/performance/data/seed-dbeaver.sql` chạy trong DBeaver để nạp dữ liệu.

### 2.2. Chạy Backend (nhưng với các biến môi trường khác)

```powershell
cd backend
$env:SPRING_DATASOURCE_URL="jdbc:postgresql://localhost:5433/sca_perf"
$env:SPRING_DATASOURCE_USERNAME="postgres"
$env:SPRING_DATASOURCE_PASSWORD="perf12345"
$env:AI_SERVICE_BASE_URL="http://127.0.0.1:8000"
$env:AI_SERVICE_API_KEY="local-test"
$env:SPRING_JPA_SHOW_SQL="false"
$env:SERVER_SERVLET_SESSION_COOKIE_SECURE="false"
.\mvnw.cmd spring-boot:run
```

`SPRING_JPA_SHOW_SQL=false` là bắt buộc: nếu để bật, backend in SQL ra console và làm lệch kết quả.

### 2.3. Chạy AI service

```powershell
cd ai-service
python run.py
```

---

## 3. Giải thích chi tiết từng file .jmx

### Quy ước chung cho cả 4 file

| Thành phần                                   | Công dụng                                                                                                 |
| -------------------------------------------- | --------------------------------------------------------------------------------------------------------- |
| **Test Plan**                                | Gốc của kịch bản, chứa ghi chú lệnh chạy                                                                  |
| **User Defined Variables**                   | Biến host và port. Lấy từ dòng lệnh bằng `${__P(tên,mặc định)}` nên không cần sửa file khi đổi môi trường |
| **Thread Group**                             | Nhóm người dùng ảo (mỗi "thread" là một người dùng ảo)                                                    |
| **HTTP Cookie Manager**                      | Giữ cookie phiên như trình duyệt                                                                          |
| **HTTP Header Manager**                      | Gắn header cho mọi request trong nhóm                                                                     |
| **Response Assertion**                       | Kiểm tra mã trả về phải bằng **200**, nếu không thì request bị tính là lỗi                                |
| **Constant Timer**                           | Nghỉ 1000 ms (`-Jthink=` để đổi) trước mỗi request, để người dùng ảo hành xử như người thật đọc trang     |
| **View Results Tree**                        | Xem chi tiết từng request khi debug. **Đang TẮT**, chỉ bật khi debug với 1 đến 2 người dùng ảo            |
| **Throughput Controller** (chế độ phần trăm) | Chạy một nhóm request trong X% số vòng lặp                                                                |

Điều kiện chung: chạy theo **thời gian** (vòng lặp vô hạn, dừng khi hết `duration`). Gặp lỗi thì vẫn chạy tiếp để thống kê được tỉ lệ lỗi.

> Các Throughput Controller đếm **độc lập** với nhau. 40% + 40% + 20% không phải là chia một vòng thành ba nhánh. Một vòng có thể chạy cả ba nhóm, hoặc không nhóm nào.

---

### 3.1. `01-smoke.jmx`: kiểm tra nhanh

| Thông số          | Giá trị                                         |
| ----------------- | ----------------------------------------------- |
| Người dùng ảo     | **1**                                           |
| Ramp-up           | 1 giây                                          |
| Số vòng           | **1 vòng** duy nhất (không chạy theo thời gian) |
| Nghỉ giữa request | Không                                           |

Gồm 6 request, chạy tuần tự:

| #   | Request                                | Kiểm tra                                           |
| --- | -------------------------------------- | -------------------------------------------------- |
| 1   | `GET /api/health` (backend)            | Backend sống                                       |
| 2   | `GET /api/admin/statistics`            | API quản trị, gắn header `X-Admin-Auth: perf-test` |
| 3   | `POST /api/admin/login`                | Đăng nhập admin                                    |
| 4   | `POST /api/analysis/predict` (backend) | Backend gọi AI được                                |
| 5   | `GET /health` (AI)                     | AI sống                                            |
| 6   | `POST /predict` (AI)                   | AI phân tích được một bình luận                    |

**Dùng khi nào:** chạy trước mọi lần test lớn. Nếu có một request đỏ thì không cần chạy tiếp, vì hệ thống chưa sẵn sàng.

---

### 3.2. `02-backend-load.jmx`: backend và database

Giả lập nhiều quản trị viên mở các trang của Admin Portal. Đây là file chính để tìm điểm chậm trong backend và database.

#### Thread Group 1: "Admin doc du lieu" (tải chính)

| Thông số          | Mặc định                  | Tham số `-J` | Giá trị khi chạy bằng script                         |
| ----------------- | ------------------------- | ------------ | ---------------------------------------------------- |
| Số người dùng ảo  | **20**                    | `threads`    | load 20 · stress 20/50/100/200 · spike 100 · soak 20 |
| Ramp-up           | 30 giây                   | `rampup`     | load 20 · stress 20 · spike 5 · soak 20 giây         |
| Thời gian chạy    | **120 giây**              | `duration`   | load 120 · stress 90 · spike 60 · soak 1200 giây     |
| Nghỉ giữa request | 1000 ms                   | `think`      | giữ nguyên                                           |
| Header            | `X-Admin-Auth: perf-test` |              |                                                      |

Mỗi người dùng ảo lặp lại chuỗi sau cho đến hết thời gian:

| Nhóm                  | Tần suất    | Request                                                                                                         |
| --------------------- | ----------- | --------------------------------------------------------------------------------------------------------------- |
| **Dashboard**         | Mọi vòng    | `GET /api/admin/statistics`, `/toxic-posts-alerts?limit=3`, `/audit-logs?limit=5`, `/ai-health?testInfer=false` |
| **Trang Người dùng**  | 40% số vòng | `GET /api/admin/users`, `/users/{id}`, `/users/{id}/activity` (id ngẫu nhiên từ 1 đến `user_max`)               |
| **Trang Đăng ký VIP** | 40% số vòng | `GET /api/admin/vip-plans`, `/subscriptions`, `/subscriptions/stats`, `/subscriptions/payments`                 |
| **Health**            | 20% số vòng | `GET /api/health`                                                                                               |

Trung bình một vòng gửi khoảng **7 request** (4 + 0,4×3 + 0,4×4 + 0,2×1).

#### Thread Group 2: "Dang nhap admin (BCrypt)"

| Thông số            | Giá trị                                                            |
| ------------------- | ------------------------------------------------------------------ |
| Người dùng ảo       | **2** (cố định, tham số `login_threads`, không đổi theo `threads`) |
| Ramp-up / thời gian | Dùng chung `rampup` và `duration` với nhóm 1                       |
| Request             | `POST /api/admin/login` (xóa cookie mỗi vòng)                      |

Nhóm này tách riêng vì BCrypt cố ý chậm và tốn CPU. Gộp chung thì thời gian đăng nhập sẽ làm lệch số liệu của các trang đọc dữ liệu.

#### Tham số tùy chỉnh

| Tham số `-J`                   | Mặc định        | Ý nghĩa                                                    |
| ------------------------------ | --------------- | ---------------------------------------------------------- |
| `threads`                      | 20              | Số người dùng ảo nhóm 1                                    |
| `rampup`                       | 30              | Thời gian tăng dần (giây)                                  |
| `duration`                     | 120             | Thời gian chạy (giây)                                      |
| `think`                        | 1000            | Nghỉ giữa request (ms)                                     |
| `login_threads`                | 2               | Số người dùng ảo đăng nhập                                 |
| `user_max`                     | 1000            | ID người dùng lớn nhất. **Phải khớp số người dùng đã nạp** |
| `backend_host`, `backend_port` | localhost, 8080 | Địa chỉ backend                                            |

#### Các điểm nghẽn dự đoán

| Request                        | Lý do nghi ngờ                                                       |
| ------------------------------ | -------------------------------------------------------------------- |
| `GET /api/admin/users`         | Truy vấn N+1, và bảng `posts` chưa có chỉ mục theo `threads_user_id` |
| `GET /api/admin/subscriptions` | Tải toàn bộ danh sách đăng ký rồi mới xử lý                          |
| `GET /api/admin/audit-logs`    | Đọc toàn bộ nhật ký rồi mới cắt theo `limit`                         |
| `GET /api/admin/statistics`    | Đọc toàn bộ bảng `analysis_results`                                  |
| `POST /api/admin/login`        | BCrypt cố ý chậm                                                     |

Đây là các dự đoán suy ra từ việc đọc code. Kết quả chạy mới là bằng chứng.

---

### 3.3. `03-ai-service.jmx`: AI service gọi trực tiếp

Đo riêng sức chịu tải của mô hình PhoBERT (chạy bằng CPU nên tải thấp hơn nhiều so với backend).

| Thông số          | Mặc định                                                     | Tham số `-J`         | Giá trị khi chạy bằng script                     |
| ----------------- | ------------------------------------------------------------ | -------------------- | ------------------------------------------------ |
| Số người dùng ảo  | **2**                                                        | `threads`            | load 2 · stress 2/4/8/16 · spike 16 · soak 2     |
| Ramp-up           | 20 giây                                                      | `rampup`             | load 20 · stress 20 · spike 5 · soak 20 giây     |
| Thời gian chạy    | **120 giây**                                                 | `duration`           | load 120 · stress 90 · spike 60 · soak 1200 giây |
| Nghỉ giữa request | 1000 ms                                                      | `think`              |                                                  |
| Header            | `Content-Type: application/json; charset=UTF-8`, `X-API-Key` | `ai_key`             |                                                  |
| Địa chỉ           | `127.0.0.1:8000`                                             | `ai_host`, `ai_port` |                                                  |

Mỗi vòng lặp:

| Request                    | Tần suất    | Nội dung gửi                           | Kiểm tra thêm                 |
| -------------------------- | ----------- | -------------------------------------- | ----------------------------- |
| `GET /health`              | 10% số vòng |                                        |                               |
| `POST /predict`            | Mọi vòng    | 1 bình luận lấy từ `data/comments.csv` | Phản hồi có `sentiment.label` |
| `POST /predict/batch` (8)  | 50% số vòng | 8 bình luận                            | `total` = 8                   |
| `POST /predict/batch` (32) | 20% số vòng | 32 bình luận                           | `total` = 32                  |

Trung bình một vòng gửi khoảng **1,8 request**. Ngoài mã 200, bài còn kiểm tra nội dung kết quả, để phát hiện trường hợp AI trả 200 nhưng dữ liệu sai. Timeout là 60 giây (batch 32: 120 giây).

Mỗi người dùng ảo đọc một dòng tiếp theo trong `comments.csv` (UTF-8, không BOM, phân tách bằng `|`), nên các request không gửi cùng một nội dung giống hệt.

---

### 3.4. `04-analysis-e2e.jmx`: đường đi trọn vẹn

Cùng cấu trúc với 03, chỉ khác là gửi qua **backend**: JMeter → backend (`:8080`) → AI service (`:8000`). So sánh với 03 sẽ cho biết backend thêm bao nhiêu độ trễ.

| Thông số                          | Giá trị                                                                                                |
| --------------------------------- | ------------------------------------------------------------------------------------------------------ |
| Người dùng ảo, ramp-up, thời gian | Giống 03 (mặc định 2 / 20 giây / 120 giây, stress 2/4/8/16)                                            |
| Header                            | `Content-Type: application/json; charset=UTF-8` (không cần `X-API-Key`, vì backend tự thêm khi gọi AI) |

| Request                         | Tần suất    | Kiểm tra thêm            |
| ------------------------------- | ----------- | ------------------------ |
| `GET /api/health/ai`            | 10% số vòng |                          |
| `POST /api/analysis/predict`    | Mọi vòng    | `sentiment.label` có mặt |
| `POST /api/analysis/batch` (8)  | 50% số vòng | `total` = 8              |
| `POST /api/analysis/batch` (32) | 20% số vòng | `total` = 32             |

Trung bình một vòng gửi khoảng **1,8 request**.

---

## 4. Cách chạy

### Chạy file test 01-smoke.jmx trong jmeter trước để kiểm tra các service đã kết nối với nhau chưa
#### Mở jmeter > Open file 01-smoke.jmx > Mở cây đến cái View Results Tree > Gõ Ctrl + R > Append to existing file
#### Kết quả <img src='./image/README/1796626562213.png'>

### 4.1. Cách khuyên dùng: script `run-test.ps1`

Chuyển vào thư mục này rồi chạy:

```powershell
cd "d:\DAI HOC\Project1\btl\social-comment-analyzer\testing\performance"

.\run-test.ps1 -Target backend -Mode load      # file 02-backend-load.jmx,
.\run-test.ps1 -Target backend -Mode stress    # file 02-backend-load.jmx, 20 -> 50 -> 100 -> 200
.\run-test.ps1 -Target ai      -Mode load      # file 03-ai-service.jmx
.\run-test.ps1 -Target ai      -Mode stress    # file 03-ai-service.jmx, 2 -> 4 -> 8 -> 16
.\run-test.ps1 -Target e2e     -Mode load      # 04-analysis-e2e.jmx
.\run-test.ps1 -Target e2e     -Mode stress    # 04-analysis-e2e.jmx, 2 -> 4 -> 8 -> 16
```

| Tham số     | Giá trị                           | Ý nghĩa                                      |
| ----------- | --------------------------------- | -------------------------------------------- |
| `-Target`   | `backend`, `ai`, `e2e`            | Chọn file 02, 03 hoặc 04                     |
| `-Mode`     | `load`, `stress`, `spike`, `soak` | Chọn chế độ (mặc định `load`)                |
| `-Threads`  | số nguyên                         | Chỉ chạy đúng mức này thay cho bảng mặc định |
| `-Duration` | giây                              | Ghi đè thời gian chạy                        |
| `-OutDir`   | đường dẫn                         | Thư mục lưu kết quả (mặc định `results\`)    |

Ví dụ: `.\run-test.ps1 -Target backend -Mode load -Threads 10 -Duration 60`

**Mức tải và thời lượng theo chế độ:**

| Target              | load             | stress           | spike | soak             |
| ------------------- | ---------------- | ---------------- | ----- | ---------------- |
| backend (02)        | 20 người dùng ảo | 20, 50, 100, 200 | 100   | 20               |
| ai (03) và e2e (04) | 2                | 2, 4, 8, 16      | 16    | 2                |
| Thời gian mỗi mức   | 120 s            | 90 s             | 60 s  | 1200 s (20 phút) |
| Ramp-up             | 20 s             | 20 s             | 5 s   | 20 s             |

Chế độ stress chạy các mức nối tiếp, nghỉ **20 giây** giữa hai mức. Với backend, tổng khoảng 7 đến 8 phút (cộng thời gian tạo báo cáo).

Script tự làm thêm: kiểm tra backend và AI đang chạy, khởi động nóng mô hình AI bằng 3 lần gọi thử (với 03 và 04), và tạo báo cáo HTML.

### 4.2. Cách thủ công bằng lệnh JMeter

```powershell
jmeter -n -t 02-backend-load.jmx -l results\thu.jtl -e -o results\thu-report `
       -Jthreads=20 -Jrampup=30 -Jduration=120
```

Thư mục sau `-o` phải **chưa tồn tại hoặc còn trống**.

### 4.3. Chạy smoke test

```powershell
jmeter -n -t 01-smoke.jmx -l results\smoke.jtl
```

Hoặc mở `01-smoke.jmx` trong giao diện JMeter, bấm nút Start (Ctrl+R) và xem View Results Tree.

### 4.4. Thứ tự đề xuất

1. `01-smoke.jmx`: mọi thứ xanh thì đi tiếp
2. `backend load` → `backend stress`
3. `ai load` → `ai stress`
4. `e2e load` → `e2e stress`
5. Tùy chọn: `spike`, `soak`

### 4.5. Quy tắc để số liệu đáng tin

- **Không chạy hai kịch bản cùng lúc.**
- **Không dùng giao diện JMeter để chạy tải.** Giao diện làm chính máy đo bị chậm. Chỉ dùng nó để sửa file và debug với tải nhỏ.
- Đóng DBeaver, trình duyệt nặng và các ứng dụng chiếm CPU.
- Chạy stress của AI/e2e (mức 16) sau cùng, vì có thể làm CPU đầy.
- Giữ cố định cấu hình máy giữa các lần chạy để so sánh được.

---

## 5. Kết quả nhận được và cách đọc

### 5.1. Trong lúc chạy

Console in một dòng tóm tắt mỗi 30 giây:

```
summary +  412 in 00:00:30 =  13.7/s Avg:  1260 Min: 3 Max: 5100 Err: 0 (0.00%) Active: 20 Started: 20 Finished: 0
```

| Cột      | Ý nghĩa                            |
| -------- | ---------------------------------- |
| `/s`     | Số request mỗi giây                |
| `Avg`    | Thời gian phản hồi trung bình (ms) |
| `Err`    | Số request lỗi và tỉ lệ            |
| `Active` | Số người dùng ảo đang chạy         |

### 5.2. Sau khi chạy

Trong thư mục `results\` có, cho mỗi lần chạy:

| File                                                       | Nội dung                              |
| ---------------------------------------------------------- | ------------------------------------- |
| `<target>-<mode>-t<threads>-<thời gian>.jtl`               | Dữ liệu thô, mỗi request một dòng     |
| `<target>-<mode>-t<threads>-<thời gian>-report\index.html` | **Báo cáo HTML, mở bằng trình duyệt** |

### 5.3. Đọc báo cáo `index.html`

| Phần             | Nội dung                                                                |
| ---------------- | ----------------------------------------------------------------------- |
| APDEX            | Điểm hài lòng (1,0 là tốt nhất)                                         |
| Requests Summary | Tỉ lệ request đạt và lỗi                                                |
| **Statistics**   | **Bảng quan trọng nhất**: mỗi dòng là một request                       |
| Errors           | Thống kê lỗi theo loại                                                  |
| Charts           | Biểu đồ thời gian phản hồi theo thời gian, số người dùng ảo, throughput |

Các cột của bảng **Statistics**:

| Cột                    | Ý nghĩa                                 |
| ---------------------- | --------------------------------------- |
| Samples                | Số lần request được gửi                 |
| KO / Error %           | Số lỗi và tỉ lệ lỗi                     |
| Average, Median        | Trung bình, trung vị (ms)               |
| 90th / 95th / 99th pct | 90%, 95%, 99% request nhanh hơn mức này |
| Min, Max               | Nhanh nhất, chậm nhất                   |
| Throughput             | Số request xử lý mỗi giây               |

Nên ưu tiên cột **95th pct** hơn Average, vì Average che đi những request rất chậm.

### 5.4. Cách đánh giá

1. **Error %** phải bằng 0 ở chế độ `load`. Có lỗi thì xem mục Errors trước.
2. Tìm request có 95th pct cao nhất. Đó là điểm nghẽn.
3. Ở chế độ `stress`, so sánh các báo cáo của từng mức. Tìm mức mà thời gian tăng vọt hoặc lỗi bắt đầu xuất hiện: đó là **điểm gãy**.
4. So sánh 03 với 04 cùng mức tải: phần chênh lệch là độ trễ do backend thêm vào.

Ngưỡng đạt hay không đạt **chưa được nhóm thống nhất**. Một đề xuất để bàn: lỗi 0% và 95th pct dưới 2 giây ở mức `load`.

### 5.5. Số liệu tham khảo từ lần chạy thử

Đây là các lần chạy ngắn chỉ để kiểm tra kịch bản hoạt động, **không phải kết quả chính thức**.

| File | Cấu hình                 | Số request | Lỗi | Đáng chú ý (thời gian trung bình)                                                                                                                                                              |
| ---- | ------------------------ | ---------- | --- | ---------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------- |
| 02   | 5 người dùng ảo, 20 giây | 91         | 0   | `/api/admin/users` 2.454 ms · `/api/admin/subscriptions` 1.818 ms · `/statistics` 137 ms · `/toxic-posts-alerts` 151 ms · `/audit-logs` 132 ms · `/users/{id}/activity` 237 ms · `login` 51 ms |
| 03   | 2 người dùng ảo, 30 giây | 44         | 0   | `/predict` 173 ms · batch 8: 329 ms · batch 32: 1.206 ms                                                                                                                                       |
| 04   | 2 người dùng ảo, 30 giây | 42         | 0   | `/api/analysis/predict` 241 ms · batch 8: 287 ms · batch 32: 1.403 ms                                                                                                                          |

### 5.6. Bảng ghi kết quả chính thức (điền sau khi chạy)

| Kịch bản  | Số người dùng ảo | Số request | Error % | Throughput (req/s) | Avg (ms) | 95th (ms) | Request chậm nhất | Nhận xét |
| --------- | ---------------- | ---------- | ------- | ------------------ | -------- | --------- | ----------------- | -------- |
| 02 load   | 20               |            |         |                    |          |           |                   |          |
| 02 stress | 50               |            |         |                    |          |           |                   |          |
| 02 stress | 100              |            |         |                    |          |           |                   |          |
| 02 stress | 200              |            |         |                    |          |           |                   |          |
| 03 load   | 2                |            |         |                    |          |           |                   |          |
| 03 stress | 4                |            |         |                    |          |           |                   |          |
| 03 stress | 8                |            |         |                    |          |           |                   |          |
| 03 stress | 16               |            |         |                    |          |           |                   |          |
| 04 load   | 2                |            |         |                    |          |           |                   |          |
| 04 stress | 4 / 8 / 16       |            |         |                    |          |           |                   |          |

---

## 6. Lưu ý và hạn chế

- **Dữ liệu không bị lệch giữa các lần chạy.** Toàn bộ request là đọc dữ liệu, chỉ riêng đăng nhập admin cập nhật `last_login_at`. Không cần nạp lại dữ liệu. Muốn đưa DB về trạng thái gốc, chạy lại `seed-dbeaver.sql`.
- **Đổi số người dùng trong DB thì phải đổi `-Juser_max=N`**, nếu không các request chi tiết người dùng sẽ trỏ vào ID không tồn tại.
- **File 02 dùng header `X-Admin-Auth` để đi tắt qua đăng nhập.** Backend chỉ kiểm tra header này khác rỗng. Vì vậy kịch bản đo hiệu năng của các API quản trị, không đo cơ chế xác thực.
- **Chưa có kịch bản cho API người dùng thường** (`/api/posts`, `/api/overview`, `/api/statistics/...`). Các API này cần đăng nhập Threads OAuth thật nên không tự động hóa được. Muốn thêm, phải lấy `JSESSIONID` thủ công (có thể làm thành `05-user-session.jmx`).
- **Chưa đo hiệu năng giao diện (frontend).** Có thể dùng Lighthouse nếu cần.
- **AI service chạy CPU** nên kết quả AI phụ thuộc cấu hình máy của bạn. Ghi lại CPU, RAM khi báo cáo.
- **Báo cáo và `jmeter.log`** đã nằm trong `.gitignore`; không có file nào trong `results\` được đẩy lên git.
- **Không ghi mật khẩu thật vào tài liệu hay lệnh.** Dùng `<PLACEHOLDER>` như trong mục 2.2.
