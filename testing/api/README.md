# Hướng dẫn cấu hình & chạy API Test (`testing/api`)

## Xử lý lỗi `401 Unauthorized` ở nhóm `K. AI Service truc tiep` (BUG-006)
File [`SocialCommentAnalyzer.postman_environment.json`](SocialCommentAnalyzer.postman_environment.json) **cố ý để trống `aiApiKey` và `userCookie`** để không commit secret lên Git. Vì vậy khi chạy trực tiếp các request có xác thực `X-API-Key` (`K3`, `K5`, `K6`, `K7`, `K8`, `TC-AI-003/004/005/008`), cần truyền key theo 1 trong 2 cách:

### Cách 1: Chạy trên Postman Desktop
1. Import [`SocialCommentAnalyzer.postman_collection.json`](SocialCommentAnalyzer.postman_collection.json) và [`SocialCommentAnalyzer.postman_environment.json`](SocialCommentAnalyzer.postman_environment.json).
2. Mở Environment **Social Comment Analyzer - Production**, điền `AI_SERVICE_API_KEY` vào cột **Current value** của biến `aiApiKey` (để trống **Initial value**) → bấm **Save**.
3. *(Nếu muốn lưu file riêng ở máy)*: Export thành `*.local.postman_environment.json` (đã được ignore trong `.gitignore`).

### Cách 2: Chạy bằng Newman CLI
```powershell
npx newman run testing/api/SocialCommentAnalyzer.postman_collection.json `
  -e testing/api/SocialCommentAnalyzer.postman_environment.json `
  --env-var "aiApiKey=<AI_SERVICE_API_KEY_CUA_BAN>"
```
