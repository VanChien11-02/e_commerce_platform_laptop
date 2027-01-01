# Nghiệm thu TV3 · Đơn hàng, bảo hành và đánh giá (Issue #10)

[Hướng dẫn chuẩn bị dữ liệu và cấu hình](README.md) · [Fixture tạo đơn](fixtures/seed-acceptance-orders.sql) · [Fixture dọn dữ liệu](fixtures/cleanup-acceptance-orders.sql) · [Kiểm thử tích hợp Issue #10](../../backend/src/test/java/com/laptopstore/order/Tv3Issue10AcceptanceIT.java)

Ngày kiểm tra: **31/12/2026 (UTC+7)** · Nền `main` tại `436727a` (sau PR #6) · Nhánh `feature/tv3-issue-10-acceptance`.
Mọi dữ liệu trong biên bản chỉ dùng tài khoản thử nghiệm cục bộ (`customer-a@example.test`, `customer-b@example.test`, `admin@example.test`), không chứa thông tin cá nhân thật, mật khẩu, cookie hay token.

## 1. Kết quả kiểm thử tự động

| Phạm vi | Lệnh / Môi trường | Kết quả |
|---|---|---|
| Backend unit test | `mvn -B -ntp test` (Java 21) | **215/215 đạt**, 0 lỗi, 0 bỏ qua. |
| Backend integration test (PostgreSQL 17) | `mvn -B -ntp -Pintegration verify` trên database thử riêng `laptop_store_test` | **143/143 đạt**, 0 lỗi, 0 bỏ qua (bao gồm `Tv3Issue10AcceptanceIT` mới phủ trọn ma trận TV1–TV3–TV4–TV5). |
| Frontend trên nhánh TV3 | `npm test` và `npm run build` | **96/96 đạt** (11 tệp), TypeScript + Vite build thành công (`dist/assets/index-*.js` ~745 kB). |
| Frontend kết hợp PR #13 (#7 của TV1) | Áp dụng bản vá TV3 lên `origin/feat/tv1-issue-7-module-access` trong worktree tạm | Áp dụng sạch **0 xung đột merge**, **147/147 Vitest đạt** (15 tệp). |
| Database smoke & fixture SQL | PostgreSQL 17 sau Flyway V1–V6 (`dev,demo`) | `database/smoke-test.sql` PASS & rollback; `seed-acceptance-orders.sql` chạy lặp 2 lần idempotent (8 đơn của 2 khách, 4 SKU tồn kho); `cleanup-acceptance-orders.sql` dọn sạch về 0 đơn fixture. |

## 2. Phát hiện và chỉnh sửa trong module `order`

Trong quá trình rà soát giao diện nghiệm thu Issue #10, phát hiện 3 thiếu sót nhỏ trong `frontend/src/features/order/` và đã sửa trực tiếp trên nhánh này (không đụng phần route/menu chung của TV1 ở PR #13):

1. **Thiếu bộ lọc trạng thái hoàn hàng:** `AdminOrdersPage` thiếu tab lọc `RETURNED` sau khi chốt nhận lại hàng; `OrdersPage` thiếu tab `RETURNING` (`Chờ hàng về`) và `RETURNED` (`Đã hoàn hàng`).
2. **Chưa hiển thị khoản tiền thực nhận / chờ hoàn / đã hoàn từ `order.money`:** `OrderDetailPage` và modal chi tiết trên `AdminOrdersPage` trước đó chỉ hiển thị `Thu hộ khi giao`, chưa hiện `Tổng tiền đã nhận`, `Chờ hoàn tiền` và `Đã hoàn tiền` khi hủy hoặc hoàn đơn QR đã thu tiền.
3. **Làm sạch trạng thái modal và chuỗi lý do:** Xóa `modalError` cũ khi mở lại modal hủy/giao thất bại trên `AdminOrdersPage`, xóa lý do cũ khi mở lại modal hủy trên `OrderDetailPage`, và `.trim()` lý do trước khi gửi API.

## 3. Nghiệm thu trực tiếp trên trình duyệt và API thật (`VITE_REAL_MODULES=auth,user,order,review`)

Chạy backend với `SPRING_PROFILES_ACTIVE=dev,demo` trên PostgreSQL 17 cô lập và frontend kết hợp route từ PR #13 (#7) ở cổng cục bộ với `VITE_REAL_MODULES=auth,user,order,review`.

| Hạng mục nghiệm thu | Thao tác đã chạy | Kết quả quan sát & đối chiếu PostgreSQL |
|---|---|---|
| Cách ly dữ liệu giữa hai khách (`/orders`, `/orders/:id`) | Đăng nhập Khách A, mở `Đơn hàng` từ menu và URL trực tiếp; thử truy cập `/orders/16` (đơn của Khách B) và `/admin/orders` | Khách A chỉ thấy 5 đơn `TV3-ACC-A-*` (0 đơn `TV3-ACC-B-*`). Truy cập `/orders/16` nhận HTTP `403 ORDER_ACCESS_DENIED` và không lộ thông tin Khách B. Truy cập `/admin/orders` bị chặn `HTTP 403`. |
| Admin xử lý đơn và bền vững sau tải lại (`/admin/orders`) | Đăng nhập Admin, vào `Xử lý đơn hàng` từ menu và tải lại URL trực tiếp; xử lý `TV3-ACC-A-COD-PEND` qua `Xác nhận & Giữ hàng` → `Bàn giao vận chuyển` → `Giao thành công`, tải lại trang | Trạng thái sau tải lại giữ nguyên `DELIVERED` / `PAID`; `order_status_history` đủ 4 mốc (`PENDING → CONFIRMED → SHIPPING → DELIVERED`); `A15-16` giảm `on_hand` từ 9 xuống 8. |
| Hủy đơn QR trước hạn `pay_by` bởi khách | Khách A hủy `TV3-ACC-A-QR-PEND` trên `/orders/15`, tải lại trang | Đơn chuyển `CANCELLED` với lý do lưu bền vững; `sku_inventory` của `A15-16` nhả `temporary_qty` từ 1 về 0. |
| Hủy đơn QR đã thanh toán bởi Admin & khoản chờ hoàn | Admin hủy `TV3-ACC-A-QR-PAID` trên `/admin/orders`, tải lại và mở modal chi tiết | Đơn chuyển `CANCELLED`; `C16-16G` nhả `confirmed_qty` từ 1 về 0 (`available_qty`: 8 → 9); `bank_transactions` (`BANK-TV3-ACC-01`) chuyển `refund_status = PENDING`, `refund_amount = 26900000`; modal hiển thị `Chờ hoàn tiền: 26.900.000 đ` và lịch sử ghi rõ nhả giữ hàng + chuyển chờ hoàn. |
| Giao thất bại & nhận hàng quay về (`RETURNING → RETURNED`) | Admin đánh dấu giao thất bại trên `TV3-ACC-A-COD-SHIP` (2 máy `A15-32`), sau đó chốt nhận lại `1 đạt` + `1 lỗi` kèm biên bản; tải lại và lọc tab `RETURNED` | Đơn hiển thị dưới tab `RETURNED` với lịch sử 5 mốc; `A15-32` tăng `on_hand` và `available_qty` từ 8 lên 9 (chỉ cộng 1 máy đạt, 1 máy lỗi bị cách ly). |
| Bảo hành, quyền đánh giá & chặn đánh giá lặp | Khách A mở `/orders/11` (`TV3-ACC-A-DEL`) và `/orders/11/review`, gửi đánh giá 5 sao cho `A15-16`, tải lại trang; đối chiếu API công khai `GET /api/v1/products/1/reviews` và `/summary` qua Vite proxy | Thẻ bảo hành hiện `Đang bảo hành` (12 tháng) cho đúng đơn `DELIVERED`. Sau khi gửi và tải lại, dòng `A15-16` chuyển sang `Bạn đã đánh giá dòng sản phẩm này` (khóa form, API chặn trùng `409 ALREADY_REVIEWED`). Đánh giá gắn đúng `product_id = 1` (`dell-a15-gen13`), `reviewCount = 1`, `averageRating = 5.0`, không lộ `userId`/`orderId`. |
| Phối hợp TV1 (ngưng tài khoản) | Admin gọi `DELETE /api/v1/admin/users/{id}` qua Vite proxy cho Khách A (hết đơn xử lý, còn khoản chờ hoàn) và Khách B (còn đơn `PENDING`) | Khách A nhận `409 USER_HAS_PENDING_REFUND`; Khách B nhận `409 USER_HAS_PENDING_ORDERS`. Trong `Tv3Issue10AcceptanceIT`, sau khi hoàn tất hoàn tiền qua TV4, lệnh ngưng tài khoản trả `204 No Content`. |
| Phối hợp TV4 (duyệt QR & hết hạn QR) | Kiểm tra đơn quá hạn `TV3-ACC-B-QR-EXPIRE` trên backend đang chạy và luồng duyệt/hết hạn trong `Tv3Issue10AcceptanceIT` | Tác vụ nền `QrExpiryScheduler` của TV4 tự động chuyển `TV3-ACC-B-QR-EXPIRE` sang `CANCELLED` / `EXPIRED` qua `OrderPaymentFacade.expireQrOrder` với lịch sử hệ thống (`actor_id IS NULL`). Luồng báo chuyển + ghi nhận giao dịch + duyệt `verify` chuyển `CONFIRMED` / `PAID` đạt trong `Tv3Issue10AcceptanceIT` và `OrderModuleIntegrationIT`. |

### Ảnh bằng chứng đã che/không chứa dữ liệu cá nhân thật

![Chi tiết đơn QR đã thanh toán sau khi Admin hủy — hiển thị khoản chờ hoàn và lịch sử trạng thái](images/issue-10-admin-qr-cancel-refund.png)

## 4. Hạng mục còn chờ phụ thuộc từ module khác

- **Phụ thuộc #7 (TV1 — PR #13 đang mở):** Việc mở menu và route `/orders`, `/orders/:id`, `/orders/:id/review`, `/admin/orders` trên `main` thuộc PR #13. Đã xác nhận nhánh TV3 gộp sạch không xung đột với PR #13 và chạy đạt trọn bộ 12 bước trình duyệt.
- **Phụ thuộc #8 (TV5 — chưa có PR):** Trang chi tiết sản phẩm (`ProductDetailPage`) trên `main` hiện vẫn dùng ID mẫu nên `ProductReviewsSection` chưa bật API thật tại trang này. Backend `GET /api/v1/products/{productId}/reviews` và `/summary` đã được nghiệm thu với `product_id = 1` (`dell-a15-gen13`) thật từ V6; khi #8 nối catalog sang API thật sẽ đối chiếu lại `product.id` trên `ProductDetailPage` và bật `canOpen('productReviews')` cùng TV1.
