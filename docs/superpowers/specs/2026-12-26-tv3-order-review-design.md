# Thiết kế Backend Module Order & Review — Vai trò TV3 (Vòng đời đơn hàng, Giao nhận, Bảo hành & Đánh giá)

- **Ngày:** 2026-12-26
- **Nhánh làm việc:** `feature/tv3-order-review` (tách từ `main`)
- **Phạm vi:** Hoàn thiện trọn vẹn Backend cho hai module `com.laptopstore.order` và `com.laptopstore.review` (tạo đơn với bản sao cấu hình/giá, khóa `users` chống trùng đồng thời theo `(userId, requestKey)`, máy trạng thái 7 bước có khóa chống tranh chấp, giao nhận, hoàn hàng phân loại máy đạt/lỗi, tra cứu bảo hành từ `order_warranties`, quản trị & gửi đánh giá sau giao, cùng các cổng tích hợp với TV1, TV2, TV4 và TV5), nối các trang Order/Review trên frontend (`OrdersPage`, `OrderDetailPage`, `AdminOrdersPage`, `ReviewPage`, `ProductReviewsSection`) sang hàm đọc/ghi API tại `frontend/src/features/order/api.ts` và `frontend/src/features/review/api.ts` (giữ nguyên chế độ mock mặc định), và bộ kiểm thử tự động (Unit, `@WebMvcTest` và kiểm thử tích hợp/đồng thời PostgreSQL qua Maven Failsafe).
- **Tài liệu đối chiếu:** [Phân công 5 thành viên](../../PHAN-CONG-THANH-VIEN.md) · [Đơn hàng & tồn kho](../../NGHIEP-VU-DON-HANG-TON-KHO.md) · [Thanh toán QR](../../NGHIEP-VU-THANH-TOAN-QR.md) · [Thiết kế 18 bảng](../../THIET-KE-DATABASE.md) · [Hướng dẫn tích hợp API Frontend](../../HUONG-DAN-TICH-HOP-API-FRONTEND.md) · [V1__initial_schema.sql](../../../backend/src/main/resources/db/migration/V1__initial_schema.sql)

---

## 1. Quyền sở hữu bảng & Ranh giới module

Theo mục 4 của [PHAN-CONG-THANH-VIEN.md](../../PHAN-CONG-THANH-VIEN.md):

- **Bảng do TV3 sở hữu & ghi (`JPA @Entity`):**
  - `orders` (`Order`) — đọc cột sinh tự động `total_due` ở chế độ chỉ đọc (`insertable = false, updatable = false`).
  - `order_items` (`OrderItem`) — bản sao bất biến `product_name`, `sku`, `configuration`, `warranty_months`, `unit_price`, `quantity`; `line_total` chỉ đọc.
  - `order_status_history` (`OrderStatusHistory`) — mỗi trạng thái chỉ đi qua tối đa một lần (`UNIQUE (order_id, status)`), `actor_id` có thể `NULL` khi hệ thống tự hủy đơn QR quá hạn.
  - `reviews` (`Review`) — cột `rating` kiểu `smallint` (ánh xạ `Short` trong Java để vượt `spring.jpa.hibernate.ddl-auto=validate`), ràng buộc `UNIQUE (order_item_id)`.
- **View & bảng liên module chỉ đọc / đi qua Port:**
  - `order_warranties`, `order_money`, `sku_inventory`, `users`, `product_variants` (chỉ đọc qua `JdbcTemplate`).
  - `stock_movements` (bảng của TV5): đi qua cổng `OrderInventoryPort` (`JdbcOrderInventoryAdapter` gắn `@Fallback` để chạy độc lập và dễ nối sang `InventoryService` của TV5 khi tích hợp).
  - `bank_transactions` (bảng của TV4): đi qua cổng `OrderRefundPort` (`JdbcOrderRefundAdapter` gắn `@Fallback` khớp chữ ký `OrderRefundHook` của TV4).
- **Tích hợp TV1:**
  - Dùng chung `com.laptopstore.common.exception` (`GlobalExceptionHandler`, `AppException`, `ApiError`, `ErrorCode`) cùng `OrderErrorCode` và `ReviewErrorCode`.
  - `OrderActorResolver` lấy danh tính từ `CurrentUserProvider.require()` và hồ sơ hoạt động từ `UserAccountApi.activeProfile(userId)`.
  - `OrderAccountClosureQuery` implement trực tiếp `AccountClosureChecksAdapter.OrderReader`.
  - Mở công khai `GET /api/v1/products/{productId}/reviews` và `GET /api/v1/products/{productId}/reviews/summary` trong `SecurityConfig.java`.
- **Không sửa** `V1__initial_schema.sql` hay `backend/pom.xml` trên nhánh này.

---

## 2. Thứ tự khóa chống Deadlock & Đồng hồ máy chủ

Mọi thao tác ghi chạy trong `@Transactional(isolation = Isolation.READ_COMMITTED)` và tuân thủ thứ tự khóa toàn cục thống nhất với TV4 và TV5:

1. Trong luồng tạo đơn / checkout (`OrderCreationService`): khóa bản ghi `users` (`UserAccountApi.lockForSession(userId)` — `FOR UPDATE` + kiểm tra `deleted_at IS NULL`) trước khi kiểm tra `(userId, requestKey)` qua `lockBuyerAndFindExistingOrder(userId, requestKey)`, thực hiện trước bước áp voucher hoặc giữ kho để hai request đồng thời cùng `requestKey` trả về cùng `orderId`.
2. Trong vòng đời đơn hàng (`OrderService`, `OrderPaymentFacade`): khóa dòng `orders` (`SELECT ... FROM orders WHERE id = ? FOR UPDATE`, hoặc `FOR UPDATE SKIP LOCKED` khi quét hết hạn QR).
3. Khóa các dòng `product_variants` thuộc `order_items` của đơn theo `variant_id ASC` (`ORDER BY v.id FOR UPDATE OF v`).
4. Khóa các dòng `bank_transactions` liên quan theo `id ASC` (`FOR UPDATE`) khi gọi `OrderRefundPort`.
5. Lấy thời điểm hiện hành từ PostgreSQL qua `OrderClock` (`SELECT clock_timestamp()`, cắt về microsecond để khớp chính xác kiểu `timestamptz` và ràng buộc `+15m`/`+30m` của QR).

---

## 3. Máy trạng thái & Quy tắc nghiệp vụ

```text
PENDING ──→ CONFIRMED ──→ SHIPPING ──→ DELIVERED
   │            │             │
   └──→ CANCELLED ←──┘        └──→ RETURNING ──→ RETURNED
```

| Thao tác | Vai trò | Điều kiện & Hệ quả |
|---|---|---|
| Tạo đơn (`OrderCreationService`) | Nội bộ cho TV2 (`checkout`) | Khóa dòng `users` trước khi kiểm tra `(userId, requestKey)` (`lockBuyerAndFindExistingOrder` gọi trước voucher/giữ kho). Idempotent kể cả khi hai request chạy đồng thời cùng key. Ánh xạ vi phạm `orders_transfer_code_key` sang `409 TRANSFER_CODE_CONFLICT`. Chốt bản sao giá, cấu hình, số tháng bảo hành trên `order_items`. Ghi đồng thời `orders` (`PENDING`), `order_items` và lịch sử `PENDING`. |
| Xác nhận COD (`confirm`) | `ADMIN` | Chỉ áp dụng `COD` + `PENDING`. Khóa đơn, gọi `OrderInventoryPort.requireStock` cho toàn bộ đơn (báo rõ mã SKU thiếu nếu không đủ, không giữ bất kỳ dòng nào), chuyển `CONFIRMED`, ghi lịch sử. |
| Hủy đơn (`cancel`) | Chủ đơn hoặc `ADMIN` | Chủ đơn chỉ được hủy `PENDING` COD hoặc `PENDING` QR khi chưa báo chuyển (`reportedAt == null`), `paymentStatus == UNPAID` và `dbNow < payBy`. Admin hủy được `PENDING` và `CONFIRMED` (`CONFIRMED` bắt buộc có lý do). Không tạo `stock_movements`; với đơn QR đã đối chiếu tiền, gọi `OrderRefundPort` chuyển khoản thu sang `PENDING` hoàn trong cùng giao dịch. |
| Bàn giao (`ship`) | `ADMIN` | Chỉ áp dụng `CONFIRMED`. Đơn QR bắt buộc `paymentStatus == PAID`. Gọi `OrderInventoryPort.exportForOrder` ghi `EXPORT` (`delta = -quantity`), chuyển `SHIPPING`, lưu `trackingCode` (nếu có), ghi lịch sử. `available_qty` không đổi. |
| Giao thành công (`deliver`) | `ADMIN` | Chỉ áp dụng `SHIPPING`. Ghi `delivered_at = dbNow` một lần. COD chuyển `payment_status = PAID`, `paid_at = dbNow`; QR giữ nguyên `paid_at` cũ (không thu hai lần). Kích hoạt tra cứu bảo hành trong `order_warranties`. |
| Giao thất bại (`returning`) | `ADMIN` | Chỉ áp dụng `SHIPPING`. Bắt buộc có lý do (lưu ở `order_status_history.reason` của trạng thái `RETURNING`). Không thu COD, không bắt đầu bảo hành, không cộng kho. |
| Nhận hàng quay về (`returned`) | `ADMIN` | Chỉ áp dụng `RETURNING`. Kiểm tra danh sách khớp trọn bộ SKU trong đơn và từng dòng thỏa `goodQty + damagedQty == item.quantity` (thiếu máy thì từ chối `400 RETURN_QTY_MISMATCH`, giữ `RETURNING`). Nếu `damagedQty > 0` bắt buộc có lý do. Gọi `OrderInventoryPort.returnForOrder` ghi `RETURN` (`delta = goodQty`, `damaged_qty = damagedQty`). Với đơn QR, gọi `OrderRefundPort` đánh dấu chờ hoàn tiền. |
| Xác nhận QR / Hết hạn / Báo chuyển (`OrderPaymentFacade`) | Nội bộ cho TV4 (`payment`) | Cung cấp đầy đủ 11 thao tác khớp `OrderPaymentPort` của TV4 để chỉ module `order` ghi trạng thái trên `orders` và `order_status_history`. |
| Kiểm tra đóng tài khoản (`OrderAccountClosureQuery`) | Nội bộ cho TV1 (`user`) | Implement `AccountClosureChecksAdapter.OrderReader`. `hasPendingOrders(Long userId)` trả `true` nếu khách còn đơn thuộc `PENDING`, `CONFIRMED`, `SHIPPING` hoặc `RETURNING`; `false` với `DELIVERED`, `CANCELLED`, `RETURNED`. |
| Tra cứu bảo hành (`OrderWarrantyService`) | Chủ đơn / `ADMIN` | Đọc trực tiếp từ view `order_warranties` (chỉ có dòng thuộc đơn `DELIVERED`, ngày bắt đầu/hết hạn theo `Asia/Ho_Chi_Minh` dựa trên số tháng đã chốt lúc mua). |
| Đánh giá (`ReviewService`) | Chủ đơn / Công khai / `ADMIN` | Chỉ chủ đơn mới được gửi đánh giá cho dòng thuộc đơn `DELIVERED`, tối đa 1 đánh giá / `order_item_id` (`409 ALREADY_REVIEWED`). Danh sách đánh giá theo mẫu chỉ trả `visible = true`. Admin có quyền xem toàn bộ và ẩn/hiện (`PATCH .../visibility`). |

---

## 4. Hợp đồng REST API (`/api/v1`)

### Khách hàng (đã đăng nhập; kiểm tra quyền sở hữu)
- `GET /api/v1/orders?status=` — Danh sách đơn hàng của người dùng hiện tại.
- `GET /api/v1/orders/{orderId}` — Chi tiết đơn hàng (chủ đơn hoặc `ADMIN`, khách khác nhận `403`).
- `POST /api/v1/orders/{orderId}/cancel` — Hủy đơn (`{ "reason": "..." }`).
- `GET /api/v1/orders/{orderId}/warranties` — Tra cứu bảo hành theo từng dòng của một đơn.
- `GET /api/v1/warranties` — Danh sách toàn bộ máy đang/đã bảo hành của tài khoản hiện tại.
- `GET /api/v1/orders/{orderId}/reviews` — Các đánh giá đã gửi của đơn.
- `POST /api/v1/orders/{orderId}/reviews` — Gửi đánh giá (`{ "orderItemId", "rating", "body" }`) → `201 Created`.
- `GET /api/v1/products/{productId}/reviews` — Công khai (không cần đăng nhập): trả `PublicReviewResponse` chỉ gồm trường hiển thị (`id`, `userName`, `sku`, `configuration`, `rating`, `body`, `createdAt`), không lộ `userId`, `orderId`, `orderItemId`, `productId`, `visible`; chỉ trả đánh giá `visible = true`.
- `GET /api/v1/products/{productId}/reviews/summary` — Công khai (không cần đăng nhập): tổng số đánh giá và điểm trung bình theo mẫu.

### Quản trị (`/api/v1/admin/**` — yêu cầu `ROLE_ADMIN`)
- `GET /api/v1/admin/orders?status=&paymentMethod=&keyword=` — Hàng đợi đơn ưu tiên `PENDING` lâu nhất và `RETURNING` lên đầu.
- `GET /api/v1/admin/orders/{orderId}` — Chi tiết đơn hàng quản trị.
- `POST /api/v1/admin/orders/{orderId}/confirm` — Xác nhận đơn COD và giữ trọn SKU.
- `POST /api/v1/admin/orders/{orderId}/cancel` — Quản trị hủy đơn `PENDING`/`CONFIRMED`.
- `POST /api/v1/admin/orders/{orderId}/ship` — Bàn giao vận chuyển (`{ "trackingCode": "..." }`).
- `POST /api/v1/admin/orders/{orderId}/deliver` — Xác nhận giao thành công & kích hoạt bảo hành.
- `POST /api/v1/admin/orders/{orderId}/returning` — Ghi nhận giao thất bại (`{ "reason": "..." }`).
- `POST /api/v1/admin/orders/{orderId}/returned` — Kiểm tra và chốt nhận hàng quay về (`{ "lines": [{ "variantId", "goodQty", "damagedQty", "note" }] }`, hỗ trợ thêm alias `"reason"`).
- `GET /api/v1/admin/warranties?orderCode=&sku=` — Tra cứu bảo hành cho quản trị viên.
- `GET /api/v1/admin/reviews?productId=&visible=` — Danh sách toàn bộ đánh giá.
- `PATCH /api/v1/admin/reviews/{reviewId}/visibility` — Ẩn/hiện đánh giá (`{ "visible": true|false }`).

---

## 5. Chiến lược kiểm thử

1. **Unit tests (`mvn test`, chạy cả trong CI không cần DB):** `OrderServiceTest`, `OrderCreationServiceTest`, `OrderPaymentFacadeAndClosureTest`, `ReviewServiceTest`, `OrderActorResolverTest`, `ApiErrorTest`.
2. **WebMvc tests (`mvn test`):** `OrderAndReviewControllerTest` và `CatalogAccessTest` (`@WebMvcTest` + `SecurityConfig` + `common.exception.GlobalExceptionHandler`) kiểm tra public GET Review 200 OK khi chưa đăng nhập, 401/403 (phân biệt `ACCESS_DENIED` vs `CSRF_INVALID`), validation 400 và chuẩn JSON `ApiError`.
3. **PostgreSQL Integration & Concurrency tests (`mvn -Pintegration verify` qua Maven Failsafe, profile `it`, kế thừa `IntegrationDatabase`, bắt buộc `TEST_DB_URL` trỏ `laptop_store_test`):**
   - `OrderReviewPostgresIT`: kiểm chứng Hibernate `ddl-auto: validate` trên schema Flyway V1–V5, toàn bộ ca nghiệm thu 03–12 (Ca 04 hai luồng tranh A32, Ca 07 hai luồng hủy vs bàn giao, Ca 10 máy lỗi cách ly, Ca 11 thời gian tương đối theo đồng hồ DB kèm ca QR hết hạn, Ca 12 bảo hành bất biến), hai request checkout đồng thời cùng `requestKey` trả về cùng `orderId`, và luồng JWT thật (khách xem đơn mình, khách B bị 403, Admin xử lý đơn kèm CSRF, GET Review công khai).
   - `OrderAccountClosureIT` (và `AccountClosureConcurrencyIT` dùng bean `OrderAccountClosureQuery` thật): kiểm chứng kết nối `OrderReader` cùng `RefundReader` (`409 USER_HAS_PENDING_ORDERS` khi còn 4 trạng thái xử lý, `204` khi hết đơn và không còn khoản chờ hoàn, `503` khi thiếu reader).
