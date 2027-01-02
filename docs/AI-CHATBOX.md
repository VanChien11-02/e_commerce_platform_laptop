# AI Customer Support Chatbox (Google Gemini API + Zalo Handoff)

Tài liệu cấu hình, kiến trúc và danh sách API cho trợ lý tư vấn bán laptop **Laptop AI Assistant** trên nhánh `feat/full-project-integration`.

## 1. Kiến trúc tổng quan

- **Frontend (`frontend/src/features/ai-chat/`)**:
  - `AiChatWidget`: nút chat nổi ở góc dưới bên phải toàn bộ cửa hàng (`StoreLayout`), hỗ trợ desktop/tablet/mobile, badge thông báo, cửa sổ chat có header trạng thái Online, 8 câu hỏi nhanh, Enter gửi / Shift+Enter xuống dòng, tạo hội thoại mới, xóa lịch sử và tự cuộn.
  - `AiProductCard`: hiển thị sản phẩm thực tế từ database (ảnh, hãng, mã SKU, trạng thái tồn kho, phân biệt giá niêm yết vs giá khuyến mãi, CPU/GPU/RAM/SSD/màn hình/trọng lượng, lý do AI đề xuất và link trực tiếp tới trang chi tiết `/products/{slug}?sku={sku}&variantId={variantId}`).
  - `AiComparisonTable`: bảng so sánh 2–3 mẫu laptop theo từng tiêu chí kèm kết luận tư vấn.
  - `ZaloConsultButton`: nút chuyển tiếp sang nhân viên tư vấn qua Zalo mở tab mới, không làm mất cuộc trò chuyện hiện tại.
  - `MarkdownText`: bộ hiển thị Markdown cơ bản an toàn (không dùng `dangerouslySetInnerHTML`, chặn URL nguy hiểm).
  - **Không lưu hay sử dụng `GEMINI_API_KEY` ở frontend.**

- **Backend (`backend/src/main/java/com/laptopstore/ai/`)**:
  - `AiLanguageModel` & `GeminiService`: tách riêng tầng AI provider để dễ thay thế sau này; gọi Google Gemini REST API (`v1beta/models/{model}:generateContent`) qua header `x-goog-api-key`, có timeout, retry exponential backoff cho lỗi tạm thời (429/5xx/timeout) và không làm crash backend.
  - `ProductSearchService`: truy vấn PostgreSQL bằng `JdbcTemplate` tham số hóa (không cho AI tự sinh SQL), chỉ trả về các trường thật từ `products`, `brands`, `product_variants`, `cpus`, `gpus`, `sku_inventory`, `product_images`, `categories` và giới hạn số bản ghi gửi lên AI.
  - `RequirementAnalyzer`: trích xuất và gộp ngữ cảnh nhu cầu qua nhiều lượt chat (mục đích sử dụng, ngân sách, hãng, RAM/SSD, GPU rời, trọng lượng nhẹ, phần mềm/game) và phát hiện prompt injection.
  - `ProductRecommendationService`: chấm điểm và đề xuất tối đa 3 laptop phù hợp nhất, đồng thời dựng bảng so sánh chi tiết 2–3 mẫu.
  - `ConversationService`: quản lý bộ nhớ phiên chat có giới hạn số tin nhắn gửi lên Gemini và TTL tự dọn dẹp.
  - `ZaloSupportService`: kiểm tra URL Zalo hợp lệ và tự động kích hoạt gợi ý gặp nhân viên (thương lượng giá, kiểm tra tồn kho cửa hàng, mua số lượng lớn, bảo hành/khiếu nại, hết hàng, không có mẫu khớp, hoặc AI gián đoạn).
  - `AiRateLimiter`: giới hạn số request theo phút/giờ cho từng client.
  - `AIChatController`: cung cấp API trên cả `/api/ai/*` và `/api/v1/ai/*` (được bảo vệ CSRF cho các thao tác POST/DELETE theo `SecurityConfig`).

## 2. Cấu hình biến môi trường

Sao chép `.env.example` thành `.env` ở thư mục gốc dự án và điền các biến sau (chỉ nạp vào container/process **backend**):

```env
# Bật/tắt AI Chatbox
AI_CHAT_ENABLED=true

# Google Gemini API (chỉ đặt ở backend, tuyệt đối không dùng tiền tố VITE_)
GEMINI_API_KEY=your_real_gemini_api_key_here
GEMINI_MODEL=gemini-2.5-flash
GEMINI_TIMEOUT_MS=20000
GEMINI_MAX_RETRIES=2

# Hỗ trợ nhân viên tư vấn qua Zalo (dùng URL chính thức của Zalo/OA hoặc số điện thoại Zalo)
ZALO_SUPPORT_URL=https://zalo.me/0909123456
ZALO_SUPPORT_PHONE=0909 123 456
ZALO_SUPPORT_NAME="Nhân viên tư vấn LaptopStore"
```

### Hướng dẫn lấy Gemini API Key

1. Truy cập Google AI Studio (`https://aistudio.google.com/apikey`).
2. Tạo API Key mới cho project của bạn.
3. Dán vào biến `GEMINI_API_KEY` trong file `.env` (file `.env` đã nằm trong `.gitignore`, không commit lên Git).
4. Có thể đổi model bất kỳ lúc nào bằng biến `GEMINI_MODEL` (mặc định `gemini-2.5-flash`) rồi khởi động lại backend.
5. Nếu chưa cấu hình `GEMINI_API_KEY` hoặc API gặp lỗi/timeout, backend **không crash** mà tự động trả lời ở chế độ fallback dựa trên dữ liệu sản phẩm thật từ PostgreSQL kèm nút chuyển tiếp Zalo.

### Hướng dẫn cấu hình Zalo tư vấn

- Ưu tiên điền `ZALO_SUPPORT_URL` là đường dẫn Zalo chính thức (`https://zalo.me/<so-dien-thoai>` hoặc `https://oa.zalo.me/<oa-id>`).
- Hoặc chỉ cần điền `ZALO_SUPPORT_PHONE` (ví dụ `0909123456`), backend sẽ tự tạo link `https://zalo.me/0909123456`.
- Nếu `ZALO_SUPPORT_URL` không thuộc tên miền `zalo.me`, hệ thống sẽ từ chối để tránh link giả mạo.

## 3. Danh sách API Endpoints

Tất cả endpoint khả dụng ở cả hai prefix `/api/ai` và `/api/v1/ai`. Các request `POST`/`DELETE` yêu cầu CSRF header `X-XSRF-TOKEN` (frontend `httpClient` tự động xử lý).

| Method | Endpoint | Mô tả |
|---|---|---|
| `GET` | `/api/ai/config` | Lấy cấu hình công khai của chatbox (tên trợ lý, câu hỏi nhanh, cấu hình Zalo; **không trả API key**). |
| `POST` | `/api/ai/chat` | Gửi `{ "sessionId": "...", "message": "..." }` để nhận phản hồi AI, tối đa 3 sản phẩm đề xuất, bảng so sánh (nếu có) và gợi ý Zalo. |
| `POST` | `/api/ai/recommendations` | Tìm và xếp hạng tối đa 3 laptop phù hợp theo tiêu chí (query, useCase, minBudget, maxBudget, brand, minRamGb, minSsdGb, dedicatedGpu, maxWeightGrams). |
| `POST` | `/api/ai/compare` | So sánh 2–3 mẫu laptop theo `variantIds`, `productIds`, `skus`, `query` hoặc danh sách đề xuất gần nhất của `sessionId`. |
| `POST` | `/api/ai/conversations/new` | Tạo phiên hội thoại mới (tùy chọn xóa `previousSessionId`). |
| `GET` | `/api/ai/conversations/{sessionId}` | Đọc lịch sử tin nhắn của phiên hội thoại. |
| `DELETE` | `/api/ai/conversations/{sessionId}` | Xóa lịch sử phiên hội thoại. |

## 4. Chạy và kiểm tra

```sh
# 1. Tạo .env từ .env.example và điền GEMINI_API_KEY, ZALO_SUPPORT_URL
cp .env.example .env

# 2. Khởi chạy toàn bộ hệ thống bằng Docker Compose
docker compose up -d --build --wait

# 3. Kiểm tra cấu hình AI công khai (không lộ API key)
curl http://127.0.0.1:8080/api/ai/config

# 4. Chạy kiểm thử tự động backend & frontend
cd backend && mvn -B -ntp test
cd ../frontend && npm test && npm run build
```
