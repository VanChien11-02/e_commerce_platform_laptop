# Thiết kế Backend Module Payment — Vai trò TV4 (Thanh toán QR, Đối soát & Hoàn tiền)

**Ngày:** 2026-12-26  
**Nhánh làm việc:** `feature/tv4-payment` (tách từ `main`)  
**Phạm vi:** Đợt 1 — Hoàn thiện trọn vẹn Backend module `payment` (API REST, chính sách QR, đối chiếu thủ công, tác vụ hết hạn, hoàn tiền thủ công, hợp đồng nội bộ cho TV2/TV3) và bộ kiểm thử tự động trên PostgreSQL 17. Chưa bật `VITE_REAL_MODULES=payment` trên Frontend trong đợt này.  
**Tài liệu đối chiếu:** [Phân công 5 thành viên](../../PHAN-CONG-THANH-VIEN.md) · [Thanh toán QR & giữ hàng](../../NGHIEP-VU-THANH-TOAN-QR.md) · [Thiết kế 18 bảng](../../THIET-KE-DATABASE.md) · [Hướng dẫn tích hợp API Frontend](../../HUONG-DAN-TICH-HOP-API-FRONTEND.md) · [V1__initial_schema.sql](../../../backend/src/main/resources/db/migration/V1__initial_schema.sql)

---

## 1. Mục tiêu & Lý do (Intent & Why)

Trong nhóm 5 thành viên, TV4 chịu trách nhiệm hai đầu việc:
1. Xây dựng nghiệp vụ **Thanh toán QR, đối chiếu thủ công, tự động đóng đơn quá hạn và hoàn tiền thủ công** (`com.laptopstore.payment`).
2. Điều phối quy ước tích hợp Backend (chuẩn lỗi `ApiError`, điều phối Flyway migration, hợp đồng giao dịch liên module với TV1, TV2, TV3 và TV5).

Hiện tại trên nhánh `main`, Frontend (`frontend/src/features/payment/`) đã có đủ 2 màn hình chạy bằng `mockStore`, nhưng Backend mới ở mức khung (`HealthController`, `SecurityConfig`, Flyway `V1`) — cả `auth` (TV1) và `order` (TV3) đều chưa merge lên `main`, trong khi nhánh `origin/feature/tv5-catalog` đã dựng `common/{ApiError, AppException, GlobalExceptionHandler}`.

Bản thiết kế này cho phép TV4 hoàn thiện và kiểm chứng 100% nghiệp vụ thanh toán QR **trên PostgreSQL 17 thật ngay hôm nay** (bao gồm các ca ngoại lệ và tranh chấp đồng thời 05–12), đồng thời giữ ranh giới module sạch để TV2 (`checkout`) và TV3 (`order`) cắm vào sau mà không xung đột entity hay phá vỡ quy tắc *"chỉ module `order` ghi trạng thái đơn"*.

---

## 2. Phạm vi (Goals, Non-Goals, Anti-Goals)

### Goals (Phải đạt)
- **Đầy đủ nghiệp vụ QR & đối chiếu thủ công:**
  - Chính sách mở phiên QR theo giờ Việt Nam (`Asia/Ho_Chi_Minh`): chỉ cấp mã mới từ `08:00` đến trước `20:30`; dùng **một** mốc `clock_timestamp()` từ PostgreSQL cho `created_at`, `pay_by = +15 phút`, `hold_until = +30 phút`; mã nội dung `transfer_code` duy nhất dạng `^[A-Z0-9]+$`.
  - Khách báo *"Tôi đã chuyển khoản"*: kiểm tra chủ đơn, đơn QR đang `PENDING` và còn trước `pay_by`; chỉ ghi `reported_at` và `payment_status = PENDING_VERIFICATION` ở lần đầu tiên, lần gọi lặp lại trả kết quả hiện tại (idempotent), **không gia hạn `hold_until`**.
  - Ghi nhận giao dịch ngân hàng (`bank_transactions`): mặc định `UNMATCHED`, chặn trùng `(receiving_account, bank_reference)` (`409 CONFLICT`), không dùng ảnh biên lai làm căn cứ duyệt.
  - Đối chiếu & duyệt đơn QR (1 hoặc nhiều khoản thu): hỗ trợ đầy đủ 5 kết cục nghiệp vụ — duyệt đủ (`CONFIRMED`), chuyển thừa (`CONFIRMED` + tự đánh dấu `PENDING` hoàn phần thừa), chuyển thiếu (`UNDERPAID_REVIEW_REQUIRED`), tiền về lúc đơn vừa quá hạn giữ (`EXPIRED_LATE_PAYMENT`), tiền về sau khi đơn đã hủy (`CANCELLED_LATE_PAYMENT`) và chuyển trùng sau khi đơn đã thanh toán (`DUPLICATE_PAYMENT_PENDING_REFUND`).
  - Hoàn tiền thủ công tối đa 1 lần mỗi khoản thu: `NONE → PENDING → REFUNDED`, kiểm tra `0 < refund_amount <= amount`, `refund_reference` duy nhất khi `REFUNDED`, khóa cứng sau khi `REFUNDED` (khớp trigger `protect_transfer_update`).
  - Tự động đóng đơn QR quá hạn giữ: vừa có tác vụ định kỳ `@Scheduled` (mặc định mỗi 60 giây, tắt được qua config khi test) vừa có API `POST /api/v1/admin/payments/expire-overdue`, đồng thời chuyển mọi khoản thu bán phần (`VERIFIED`, `refund_status = NONE`) của đơn hết hạn sang `PENDING` hoàn.
- **Đầy đủ API đọc (`GET`) + ghi (`POST`/`PATCH`)** cho cả khách hàng và quản trị viên, sẵn sàng để Frontend bật `VITE_REAL_MODULES=payment` ở đợt tích hợp sau.
- **Hợp đồng nội bộ rõ ràng cho TV2 & TV3:** `QrPaymentPolicy` (cho `checkout`) và `OrderPaymentPort` (cho `order`) đi kèm adapter JDBC mặc định chạy ngay với PostgreSQL.
- **Kiểm thử tự động 3 lớp:** Unit test, `@WebMvcTest` (chạy trong Docker build/CI không cần DB) và `PaymentPostgresTest` (chạy với PostgreSQL 17 qua `IT_DB_URL`, phủ đủ ca 05–12 + race condition duyệt trùng lúc hết hạn + 2 luồng gắn trùng giao dịch).

### Non-Goals (Ngoài phạm vi Đợt 1)
- Bật `VITE_REAL_MODULES=payment` và chuyển `AdminPaymentsPage` / `OrderPaymentPage` sang `useQuery` (làm ở PR tích hợp sau khi `auth`, `catalog`, `order` lên `main` theo thứ tự phụ thuộc trong [HUONG-DAN-TICH-HOP-API-FRONTEND.md](../../HUONG-DAN-TICH-HOP-API-FRONTEND.md)).
- Sửa `SecurityConfig.java` hoặc triển khai JWT/login (phần việc của TV1).
- Kết nối API ngân hàng thật, webhook tự động, hay sinh ảnh PNG QR phía server (frontend tự render từ thông tin tài khoản + `transferCode` + `totalDue`).
- Tạo Flyway migration mới (lược đồ `V1__initial_schema.sql` đã có đủ bảng `bank_transactions`, `orders`, `order_status_history`, trigger `protect_transfer_update` và view `order_money`).

### Anti-Goals (Tuyệt đối tránh)
- **Không gọi `require_stock`** khi duyệt đơn QR đã giữ tạm (máy đã được giữ cho chính đơn đó từ lúc đặt; gọi lại sẽ tự báo thiếu hàng).
- **Không dùng `Instant.now()` của JVM** làm căn cứ kiểm tra khung giờ `08:00–20:30` hay hạn `hold_until`/`pay_by` sau khóa — luôn lấy `clock_timestamp()` từ PostgreSQL trong giao dịch đang mở.
- **Không khai báo JPA `@Entity` cho `orders`, `order_items`, `order_status_history`** bên trong package `payment` (tránh xung đột ánh xạ và vi phạm quyền sở hữu bảng của TV3).
- **Không để `@Transactional` rollback mất dữ liệu đối chiếu** khi gặp chuyển thiếu hoặc tiền về muộn bằng cách ném `RuntimeException` (dùng phản hồi `200 OK` kèm `outcome`).
- **Không cho phép đổi `bank_transactions.order_id`** sang đơn khác sau khi đã `VERIFIED`, hoặc sửa/hoàn lần hai giao dịch đã `REFUNDED`.

---

## 3. Ràng buộc kỹ thuật (Constraints)

- **Stack:** Java 21, Spring Boot `3.5.16`, PostgreSQL 17, Spring Data JPA (`spring.jpa.hibernate.ddl-auto=validate`, `open-in-view=false`), Flyway (`clean-disabled=true`). Không thêm dependency mới vào `backend/pom.xml`.
- **Chuẩn lỗi dùng chung (`com.laptopstore.common`):** Khớp hoàn toàn cấu trúc đã dùng trên nhánh `origin/feature/tv5-catalog`:
  - `ApiError(int status, String code, String message, Map<String, String> fieldErrors)`
  - `AppException(HttpStatus status, String code, String message)`
  - `GlobalExceptionHandler` (`@RestControllerAdvice`) — bổ sung thêm ánh xạ lỗi PostgreSQL cụ thể (như `TRANSFER_LOCKED` hoặc vi phạm `UNIQUE` mã giao dịch/mã hoàn) về `409 CONFLICT` với mã lỗi tường minh.
- **Xác định người dùng hiện tại trước khi TV1 hoàn thiện JWT:** Controller nhận `org.springframework.security.core.Authentication`; một thành phần nhỏ (`PaymentActorResolver`) tra `users` theo `lower(btrim(email)) = lower(btrim(auth.getName()))` (và fallback nếu `auth.getName()` là chuỗi số `id`), kiểm tra `active = true`. Cách này khớp 100% với `AdminInventoryController` của TV5, chạy mượt với Spring Security test (`user("admin@example.test").roles("ADMIN")`) và tương thích ngay khi TV1 gắn JWT.
- **Tương thích CI (`.github/workflows/ci.yml`):** `backend/Dockerfile` chạy `mvn package` không có PostgreSQL chạy kèm. Mọi test dùng PostgreSQL thật phải gắn `@EnabledIfEnvironmentVariable(named = "IT_DB_URL", matches = ".+")` và không gắn `@Transactional` trên lớp test để kiểm tra khóa đồng thời giữa nhiều kết nối thật.
- **Tương thích kiểm thử 24/7 theo giờ máy chủ DB (Đề xuất kỹ thuật đã chốt):** Mọi nghiệp vụ luôn lấy thời điểm từ PostgreSQL qua cổng `PaymentClock` (bản chạy thật luôn gọi `SELECT clock_timestamp()` của PostgreSQL, **không** dùng đồng hồ JVM). Các truy vấn lọc đơn quá hạn nhận tham số `asOf` từ `PaymentClock.now()`. Riêng trong `PaymentPostgresTest`, cho phép ghi đè `PaymentClock` bằng test bean để chạy kiểm thử biên giờ `08:00–20:30` và ca đồng thời tại mốc `hold_until` ổn định 24/7 (kể cả khi chạy CI/local vào 21:00–07:59 VN) mà không thay đổi ràng buộc `CHECK` trong `V1__initial_schema.sql`.
- **Thứ tự khóa chống deadlock (theo mục 6 [THIET-KE-DATABASE.md](../../THIET-KE-DATABASE.md)):** Mọi thao tác ghi chạm đến đơn và giao dịch ngân hàng phải khóa đúng thứ tự:
  1. Khóa dòng `orders` (`FOR UPDATE` — dùng `FOR UPDATE SKIP LOCKED` trong tác vụ quét hàng loạt).
  2. Khóa các dòng `product_variants` thuộc `order_items` của đơn theo `variant_id ASC` (`FOR UPDATE OF v`) đối với các thao tác thay đổi trạng thái giữ hàng (`CONFIRMED`, `CANCELLED`/`EXPIRED`).
  3. Khóa các dòng `bank_transactions` liên quan theo `id ASC` (`FOR UPDATE`).
  4. Lấy `PaymentClock.now()` (`SELECT clock_timestamp()` trên DB thật) **sau khi đã giữ đủ khóa**.

---

## 4. Các phương án kiến trúc đã cân nhắc (Approaches)

| Phương án | Tóm tắt cách làm | Đánh đổi chính |
|---|---|---|
| **Hướng 1: Port/Adapter tách ranh giới `payment` ↔ `order` + `JdbcTemplate` chuẩn khóa PostgreSQL (Đã chọn)** | `payment` sở hữu JPA entity `BankTransaction`; mọi thao tác đọc/ghi trạng thái trên `orders` & `order_status_history` đi qua `OrderPaymentPort`. Cung cấp sẵn `JdbcOrderPaymentAdapter` gắn `@ConditionalOnMissingBean(OrderPaymentPort.class)` để chạy & test thật trên PostgreSQL ngay lập tức. Khi TV3 làm `order`, TV3 implement `OrderPaymentPort` và Spring tự thay thế adapter tạm. | Thêm 1 interface + 1 adapter JDBC tạm (~150 dòng), nhưng kiểm chứng được 100% nghiệp vụ & đồng thời trên PostgreSQL 17 ngay hôm nay, không trùng entity `orders` và giữ đúng ranh giới quyền ghi bảng của TV3. |
| Hướng 2: `payment` tạo luôn JPA Entity cho `orders`, `order_items`, `order_status_history` | Ánh xạ trực tiếp bảng đơn hàng bằng JPA trong package `payment`. | Xung đột trực tiếp khi merge với TV3, vi phạm phân công sở hữu bảng, khó kiểm soát thứ tự khóa và `clock_timestamp()` DB bằng JPA thuần. |
| Hướng 3: Chỉ làm CRUD/hoàn tiền `bank_transactions` và mock `order` chờ TV3 | Chưa chạm bảng `orders`, chỉ viết unit test giả lập đơn hàng. | Không kiểm chứng được luồng đối chiếu QR, ca duyệt trùng lúc hết hạn (ca 08), tiền về muộn (ca 07) hay `one_pending_qr` trên PostgreSQL cho tới khi TV3 xong. |

**Quyết định:** Chọn **Hướng 1** theo thống nhất của TV4.

---

## 5. Thiết kế chi tiết (Detailed Design)

### 5.1 Cấu trúc package & thành phần

```text
backend/src/main/java/com/laptopstore/
├── common/                              # Đồng bộ 100% chữ ký với nhánh TV5
│   ├── ApiError.java
│   ├── AppException.java
│   └── GlobalExceptionHandler.java
└── payment/
    ├── config/
    │   ├── PaymentProperties.java       # @ConfigurationProperties("app.payment"): bankInfo + scheduler
    │   └── PaymentSchedulingConfig.java # @EnableScheduling điều kiện theo app.payment.scheduler.enabled
    ├── entity/
    │   ├── BankTransaction.java         # JPA @Entity ánh xạ chính xác bảng bank_transactions
    │   ├── BankTransactionStatus.java   # UNMATCHED, VERIFIED
    │   └── RefundStatus.java            # NONE, PENDING, REFUNDED
    ├── port/
    │   ├── OrderPaymentPort.java        # Cổng giao tiếp TV4 -> TV3 (chạy trong cùng @Transactional)
    │   ├── PaymentClock.java            # Nguồn thời gian DB (prod gọi SELECT clock_timestamp())
    │   ├── QrPaymentPolicy.java         # Cổng giao tiếp TV2 -> TV4 (2 pha: trước & sau require_stock)
    │   ├── OrderRefundHook.java         # Cổng giao tiếp TV3 -> TV4 (chuyển PENDING hoàn khi hủy/trả đơn)
    │   ├── LockedQrOrder.java           # Snapshot đơn QR sau khi khóa FOR UPDATE
    │   ├── OrderPaymentDetailView.java  # Mô hình đọc đơn QR + items + order_money
    │   ├── QrOrderQueueItem.java        # Mô hình đọc hàng đợi đơn QR cho admin
    │   └── QrSessionTerms.java          # Kết quả tạo thông số phiên QR (createdAt, payBy, holdUntil, transferCode)
    ├── repository/
    │   ├── BankTransactionRepository.java   # Spring Data JPA + truy vấn khóa FOR UPDATE
    │   ├── JdbcOrderPaymentAdapter.java     # @ConditionalOnMissingBean(OrderPaymentPort.class)
    │   └── PaymentActorResolver.java        # Tra users.id / role / active từ Authentication
    ├── dto/
    │   ├── BankInfoResponse.java
    │   ├── OrderMoneyResponse.java
    │   ├── OrderPaymentDetailResponse.java
    │   ├── QrOrderQueueItemResponse.java
    │   ├── ReportTransferResponse.java
    │   ├── RecordBankTransactionRequest.java
    │   ├── BankTransactionResponse.java
    │   ├── VerifyQrOrderRequest.java
    │   ├── VerifyQrOutcome.java             # CONFIRMED, UNDERPAID_REVIEW_REQUIRED, EXPIRED_LATE_PAYMENT, CANCELLED_LATE_PAYMENT, DUPLICATE_PAYMENT_PENDING_REFUND
    │   ├── VerifyQrOrderResponse.java
    │   ├── UpdateRefundRequest.java
    │   └── ExpireOverdueResponse.java
    ├── service/
    │   ├── QrPaymentPolicyService.java      # Cài đặt QrPaymentPolicy (cho TV2)
    │   └── PaymentService.java              # Toàn bộ use-case nghiệp vụ TV4
    ├── scheduler/
    │   └── QrExpiryScheduler.java           # @Scheduled gọi PaymentService.expireOverdueQrOrders()
    └── controller/
        ├── CustomerPaymentController.java   # /api/v1/orders/{orderId}/payment/**
        └── AdminPaymentController.java      # /api/v1/admin/payments/**
```

### 5.2 Ánh xạ dữ liệu & Quy ước tên trường JSON

- **Bảng `bank_transactions` → Entity `BankTransaction`:**
  - `id` (`Long`), `receivingAccount` (`receiving_account`), `bankReference` (`bank_reference`), `amount` (`Long`), `transferNote` (`transfer_note`), `creditedAt` (`credited_at`, `Instant`), `recordedBy` (`recorded_by`), `recordedAt` (`recorded_at`, `Instant`), `orderId` (`order_id`), `status` (`BankTransactionStatus`), `verifiedBy` (`verified_by`), `verifiedAt` (`verified_at`), `note` (`note`), `refundStatus` (`refund_status`, `RefundStatus`), `refundAmount` (`refund_amount`), `refundReference` (`refund_reference`), `refundedAt` (`refunded_at`), `refundedBy` (`refunded_by`).
- **Quy ước trường JSON cho `transfer_note`:**
  - *(Đề xuất đã chốt cho builder)* Trong `RecordBankTransactionRequest` và `BankTransactionResponse`, dùng tên JSON **`content`** (ánh xạ tới cột `transfer_note` trong DB) để khớp trực tiếp với `RecordBankTxInput` và `BankTransaction` hiện có trên Frontend ([types.ts](../../../frontend/src/shared/mock/types.ts), [mockStore.ts](../../../frontend/src/shared/mock/mockStore.ts)). Các trường thời gian xuất dạng ISO-8601 UTC (`Instant`), tiền là số nguyên `Long` VND.
- **Cấu hình tài khoản nhận mẫu trong `application.yml` (`app.payment.*`):**
  - `bank-name`: `"Vietcombank (VCB)"`
  - `account-number`: `"1029384756"`
  - `receiving-account`: `"VCB-1029384756"`
  - `account-holder`: `"CONG TY LAPTOP STORE DEMO"`
  - `support-phone`: `"1900 1234 (Mô phỏng)"`
  - `scheduler.enabled`: `true` (có thể đặt `false` qua property `PAYMENT_SCHEDULER_ENABLED` hoặc trong test)
  - `scheduler.fixed-delay-ms`: `60000`

### 5.3 Hợp đồng nội bộ với TV2 (`checkout`) và TV3 (`order`)

#### A. `QrPaymentPolicy` (TV2 gọi theo đúng 2 pha trong giao dịch đặt đơn QR để chống deadlock)
Theo mục 6 [THIET-KE-DATABASE.md](../../THIET-KE-DATABASE.md), việc kiểm tra/đóng đơn QR cũ phải chạy **trước** `require_stock(...)` (tránh đảo ngược thứ tự khóa `product_variants` → `orders` gây deadlock AB-BA với `verifyQrOrder`/`expireOverdueQrOrders`), còn chốt mốc giờ tạo đơn phải chạy **sau** `require_stock(...)`:
1. **`void prepareBeforeStockLock(Long userId)`** *(TV2 gọi TRƯỚC `require_stock`)*:
   - Kiểm tra sơ bộ giờ nhận QR theo `PaymentClock.now()` (`08:00 <= dbNow (Asia/Ho_Chi_Minh) < 20:30`); ngoài khung ném `AppException(400, "QR_OUTSIDE_HOURS", ...)`.
   - Tìm đơn QR `PENDING` hiện có của `userId` qua `OrderPaymentPort.findPendingQrOrderIdByUser(userId)`.
   - Nếu có, khóa đơn đó theo đúng thứ tự `orders` → `product_variants` → `bank_transactions`:
     - Nếu `holdUntil <= dbNow`: TV4 tự chuyển các `bank_transactions` đã `VERIFIED` (`refundStatus == NONE`) của đơn cũ sang `PENDING` hoàn, rồi gọi `OrderPaymentPort.expireQrOrder(...)` để đóng đơn cũ (giải phóng chỉ mục `one_pending_qr`).
     - Nếu `holdUntil > dbNow`: ném `AppException(409, "PENDING_QR_EXISTS", ...)`.
2. **`QrSessionTerms issueTermsAfterStockLock(String orderCode)`** *(TV2 gọi SAU `require_stock`, ngay trước `INSERT orders`)*:
   - Lấy lại `Instant dbNow = paymentClock.now()` sau khi chờ khóa kho và kiểm tra lần cuối khung giờ `08:00–20:30` VN (`400 QR_OUTSIDE_HOURS` nếu đã bước sang `20:30`).
   - Tính `payBy = dbNow.plusSeconds(15 * 60)`, `holdUntil = dbNow.plusSeconds(30 * 60)`.
   - Sinh `transferCode` duy nhất (chuẩn hóa `^[A-Z0-9]+$` từ tiền tố `LT` + mã đơn, kiểm tra chưa tồn tại qua `OrderPaymentPort.existsTransferCode(code)`).

#### B. `OrderRefundHook` (Cổng TV3 → TV4 khi hủy đơn QR hoặc nhận lại hàng hoàn — Ca 11 & Ca 12)
- **`int markOrderTransactionsPendingRefund(Long orderId, String reason)`** *(TV3 gọi trong cùng `@Transactional` hủy đơn `CONFIRMED`/`PENDING` hoặc hoàn tất `RETURNED` của đơn QR, sau khi TV3 đã khóa `orders` & `product_variants`)*:
  - Khóa toàn bộ `bank_transactions` có `order_id = orderId` theo `id ASC` (`FOR UPDATE`).
  - Với mọi dòng có `status == VERIFIED` và `refundStatus != REFUNDED` (gồm cả `NONE` lẫn khoản thừa đang `PENDING` một phần): nâng lên `refundStatus = PENDING`, `refundAmount = tx.amount` (gộp toàn bộ số cần trả theo mục 5 [NGHIEP-VU-THANH-TOAN-QR.md](../../NGHIEP-VU-THANH-TOAN-QR.md)) và nối ghi chú `reason`. Tuyệt đối không sửa dòng đã `REFUNDED`.

#### C. `OrderPaymentPort` (Cổng TV4 → TV3, chạy chung `@Transactional` — TV3 chỉ ghi `orders` & `order_status_history`)
Mọi phương thức của `OrderPaymentPort` tham gia transaction hiện hành của `PaymentService` (`bank_transactions` luôn do TV4 cập nhật, TV3 không chạm bảng ngân hàng):
1. `Optional<Long> findPendingQrOrderIdByUser(Long userId)` — tìm `orders.id` có `user_id = userId AND payment_method = 'QR' AND status = 'PENDING'`.
2. `boolean existsTransferCode(String transferCode)` — kiểm tra trùng mã `orders.transfer_code`.
3. `Optional<LockedQrOrder> lockOrderAndVariants(Long orderId)` — khóa `orders` (`FOR UPDATE`), sau đó khóa `product_variants` thuộc `order_items` của đơn theo `variant_id ASC` (`FOR UPDATE OF v`).
4. `List<Long> findOverduePendingQrOrderIds(Instant asOf)` — lấy danh sách `orders.id` có `payment_method = 'QR' AND status = 'PENDING' AND hold_until <= asOf`, sắp xếp `hold_until ASC`.
5. `Optional<LockedQrOrder> tryLockOverdueQrOrderAndVariants(Long orderId)` — khóa `orders` bằng `FOR UPDATE SKIP LOCKED`, nếu khóa được thì khóa `product_variants` theo `variant_id ASC`.
6. `void markReported(Long orderId, Instant reportedAt)` — cập nhật `reported_at = reportedAt`, `payment_status = 'PENDING_VERIFICATION'` (chỉ gọi khi `payment_status = 'UNPAID'` và `reported_at IS NULL`).
7. `void markReviewRequired(Long orderId)` — cập nhật `payment_status = 'REVIEW_REQUIRED'`.
8. `void confirmQrOrderPaid(Long orderId, Instant paidAt, Long adminId, String reason)` — cập nhật `status = 'CONFIRMED'`, `payment_status = 'PAID'`, `paid_at = paidAt` và chèn 1 dòng `order_status_history(order_id, 'CONFIRMED', adminId, reason, paidAt)`.
9. `void expireQrOrder(Long orderId, Instant expiredAt, Long actorId, String reason)` — cập nhật `status = 'CANCELLED'`, `payment_status = 'EXPIRED'`, `cancel_reason = reason` và chèn 1 dòng `order_status_history(order_id, 'CANCELLED', actorId, reason, expiredAt)` (`actorId` là `null` khi tác vụ định kỳ chạy).
10. `Optional<OrderPaymentDetailView> findOrderPaymentDetail(Long orderId)` — đọc thông tin đơn + `order_items` + `order_money`.
11. `List<QrOrderQueueItem> listQrOrdersQueue(String statusFilter, String paymentStatusFilter)` — đọc danh sách đơn `payment_method = 'QR'` kèm `order_money` và tóm tắt SKU, sắp xếp ưu tiên đơn `PENDING` trước, theo `hold_until ASC`, rồi các trạng thái khác theo `created_at DESC`.

### 5.4 Hợp đồng REST API (`/api/v1`)

#### Nhóm Khách hàng (đã đăng nhập; kiểm tra chủ đơn hoặc `ADMIN`)

| Method & Path | Mô tả | Trạng thái & Phản hồi chính |
|---|---|---|
| `GET /api/v1/orders/{orderId}/payment` | Xem thông tin thanh toán QR của đơn (chủ đơn hoặc `ADMIN`) | `200 OK`: `OrderPaymentDetailResponse` gồm thông tin đơn QR (`orderCode`, `status`, `paymentStatus`, `transferCode`, `payBy`, `holdUntil`, `reportedAt`, `totalDue`), `money` (`OrderMoneyResponse` từ view `order_money`), `bankInfo` (`BankInfoResponse`), `serverNow` (từ `PaymentClock.now()`), các cờ UI suy ra nhất quán với [QrPaymentPanel.tsx](../../../frontend/src/features/payment/components/QrPaymentPanel.tsx) và danh sách giao dịch đã khớp dạng rút gọn. Quy tắc cờ: `qrVisible = canReport = canCancelUnpaid = (paymentMethod == QR && status == PENDING && paymentStatus == UNPAID && reportedAt == null && serverNow < payBy)`. Trả `403 FORBIDDEN` nếu không phải chủ đơn/admin, `404` nếu không tồn tại. |
| `POST /api/v1/orders/{orderId}/payment/report` | Khách báo *"Tôi đã chuyển khoản"* | `200 OK`: `ReportTransferResponse` (`orderId`, `orderCode`, `status`, `paymentStatus`, `reportedAt`, `payBy`, `holdUntil`, `alreadyReported`). Thứ tự kiểm tra sau khi khóa đơn: (1) chủ đơn (`403`), `paymentMethod == QR` & `status == PENDING` (`400 INVALID_QR_STATE`); (2) **idempotent trước hạn chuyển:** nếu `reportedAt != null && dbNow < holdUntil` trả ngay `200 OK` với `alreadyReported = true`, không đổi `reportedAt` hay `holdUntil`; (3) nếu `paymentStatus != UNPAID` (kể cả đang `REVIEW_REQUIRED` do admin đã ghi nhận khoản thiếu) → `400 INVALID_QR_STATE` (không ghi đè `REVIEW_REQUIRED`); (4) nếu `dbNow >= payBy` → `400 QR_PAYBY_EXPIRED`; (5) ghi `reported_at = dbNow`, `payment_status = PENDING_VERIFICATION`, trả `alreadyReported = false`. |

#### Nhóm Quản trị (`/api/v1/admin/payments/**` — yêu cầu `ROLE_ADMIN`)

| Method & Path | Mô tả | Trạng thái & Phản hồi chính |
|---|---|---|
| `GET /api/v1/admin/payments/orders` | Hàng đợi đơn QR cho admin (lọc tùy chọn `?status=PENDING\|CONFIRMED\|CANCELLED`, `?paymentStatus=...`) | `200 OK`: `List<QrOrderQueueItemResponse>`, sắp xếp ưu tiên `PENDING` có `holdUntil` gần nhất lên đầu, kèm `order_money` và danh sách SKU. |
| `GET /api/v1/admin/payments/transactions` | Danh sách giao dịch ngân hàng (lọc tùy chọn `?status=UNMATCHED\|VERIFIED`, `?refundStatus=NONE\|PENDING\|REFUNDED`, `?orderId=...`, `?keyword=...`) | `200 OK`: `List<BankTransactionResponse>` (sắp xếp `creditedAt DESC, id DESC`). |
| `POST /api/v1/admin/payments/transactions` | Ghi nhận 1 khoản ghi có từ bảng kê ngân hàng | `201 CREATED`: `BankTransactionResponse` ở trạng thái `UNMATCHED`. Chặn trống `receivingAccount`/`bankReference`, `amount <= 0` (`400`), và chặn trùng `(receivingAccount, bankReference)` (`409 DUPLICATE_BANK_REF`). `receivingAccount` được `trim()`, `bankReference` được `trim().toUpperCase()`. |
| `POST /api/v1/admin/payments/orders/{orderId}/verify` | Đối chiếu 1 hoặc nhiều `transactionIds` với đơn QR `orderId` | `200 OK`: `VerifyQrOrderResponse` (Cách A đã chọn) gồm `outcome`, `message`, `orderId`, `orderCode`, `orderStatus`, `paymentStatus`, `totalDue`, `netMatchedAmount`, `missingAmount`, `overpaidAmount`, `money`, `matchedTransactions`. Xem chi tiết ma trận kết cục ở mục 5.5. |
| `PATCH /api/v1/admin/payments/transactions/{txId}/refund` | Đánh dấu `PENDING` hoàn hoặc chốt `REFUNDED` | `200 OK`: `BankTransactionResponse`. Chấp nhận `NONE → PENDING`, `PENDING → PENDING`, `PENDING → REFUNDED`, và nhảy thẳng `NONE → REFUNDED` (khớp `RefundModal.tsx` & `smoke-test.sql`); bắt buộc `0 < refundAmount <= amount`. Nếu giao dịch đã `REFUNDED` → `409 TRANSFER_LOCKED`. Khi `REFUNDED`: bắt buộc `refundReference` không rỗng, không trùng (`409 DUPLICATE_REFUND_REF`), ghi `refundedBy` & `refundedAt = dbNow`. **Bảo vệ theo trạng thái đơn liên kết (khi `tx.orderId != null`):** khóa đơn (`orders`) trước rồi khóa các `bank_transactions` của đơn theo `id ASC`: (a) đơn `CANCELLED` hoặc `RETURNED` → cho phép hoàn tối đa `tx.amount`; (b) đơn `PENDING` → từ chối `409 ORDER_PENDING_REFUND_FORBIDDEN` (phải đóng/hủy đơn trước khi hoàn); (c) đơn `CONFIRMED`/`SHIPPING`/`DELIVERED`/`RETURNING` → chỉ cho hoàn phần tiền thừa, bảo đảm tổng thực thu ròng `sum(amount - refund_amount) >= order.total_due` (nếu vi phạm → `409 REFUND_EXCEEDS_OVERPAYMENT`). Giao dịch `UNMATCHED` cho phép hoàn trực tiếp tối đa `tx.amount` (vd: tiền chuyển nhầm sai nội dung không khớp đơn nào). |
| `POST /api/v1/admin/payments/expire-overdue` | Admin kích hoạt quét đóng ngay các đơn QR quá hạn giữ 30 phút | `200 OK`: `ExpireOverdueResponse(int expiredCount, List<Long> expiredOrderIds)`. |

### 5.5 Ma trận xử lý giao dịch cho `verifyQrOrder` (Cách A — Commit sạch, 1 `@Transactional`)

Trong 1 giao dịch `@Transactional(isolation = READ_COMMITTED)`:
1. Kiểm tra đầu vào: `transactionIds` không rỗng, không chứa ID trùng lặp (gộp/khử trùng trước khi khóa; nếu trống → `400 NO_TX_SELECTED`).
2. Khóa đơn & SKU: `orderPaymentPort.lockOrderAndVariants(orderId)` → nếu không thấy trả `404 ORDER_NOT_FOUND`; nếu `paymentMethod != QR` trả `400 NOT_QR_ORDER`.
3. Khóa toàn bộ `bank_transactions` liên quan (gồm cả `transactionIds` mới chọn lẫn các giao dịch đã `VERIFIED` trước đó của `orderId`) theo **`id ASC` (`FOR UPDATE`)**.
4. Kiểm tra từng giao dịch mới chọn:
   - Không tồn tại → `404 TX_NOT_FOUND`.
   - Đã `refundStatus == REFUNDED` → `409 TRANSFER_LOCKED`.
   - Đang `refundStatus == PENDING` (giao dịch `UNMATCHED` đã đánh dấu hoàn tiền) → `409 TX_REFUND_IN_PROGRESS`.
   - Đã `orderId != null` hoặc `status == VERIFIED` → `409 TX_ALREADY_USED` (chặn tuyệt đối tái sử dụng giao dịch đã gắn đơn khác, ca 09).
5. Lấy `Instant dbNow = paymentClock.now()` **sau khi giữ đủ khóa**.
6. Phân nhánh theo trạng thái đơn tại thời điểm `dbNow`:
   - **Nhánh 1 — Đơn `PENDING` nhưng `holdUntil <= dbNow` (duyệt trùng / sau lúc hết hạn, ca 07 & ca 08):**
     - Đóng đơn: `orderPaymentPort.expireQrOrder(orderId, dbNow, adminId, "Hết hạn giữ hàng QR (30 phút)")`.
     - Chuyển các khoản đã `VERIFIED` trước đó của đơn mà còn `refundStatus == NONE` sang `PENDING` (`refundAmount = amount`).
     - Gắn các giao dịch mới chọn vào `orderId` (`VERIFIED`, `verifiedBy = adminId`, `verifiedAt = dbNow`), đặt `refundStatus = PENDING`, `refundAmount = amount`, ghi chú tiền về sau khi hết hạn giữ.
     - Trả `200 OK` với `outcome = EXPIRED_LATE_PAYMENT`.
   - **Nhánh 2 — Đơn đã `CANCELLED` (tiền đến sau hủy hoặc sau khi tác vụ hết hạn đã đóng, ca 07 & ca 11):**
     - Không đổi trạng thái đơn, không giữ lại máy.
     - Gắn các giao dịch mới chọn vào `orderId` (`VERIFIED`), đặt `refundStatus = PENDING`, `refundAmount = amount`, ghi chú tiền về sau hủy.
     - Trả `200 OK` với `outcome = CANCELLED_LATE_PAYMENT`.
   - **Nhánh 3 — Đơn đã thanh toán (`CONFIRMED`, `SHIPPING`, `DELIVERED`, `RETURNING`, `RETURNED` — chuyển trùng lần 2, ca 10):**
     - Không đổi trạng thái đơn.
     - Gắn các giao dịch mới chọn vào `orderId` (`VERIFIED`), đặt `refundStatus = PENDING`, `refundAmount = amount`, ghi chú chuyển thừa/chuyển trùng sau khi đơn đã thanh toán đủ.
     - Trả `200 OK` với `outcome = DUPLICATE_PAYMENT_PENDING_REFUND`.
   - **Nhánh 4 — Đơn `PENDING` và còn trong hạn giữ (`holdUntil > dbNow`):**
     - Gắn các giao dịch mới chọn vào `orderId` (`VERIFIED`, `verifiedBy = adminId`, `verifiedAt = dbNow`).
     - Tính `netMatched = sum(tx.amount - tx.refundAmount)` trên toàn bộ giao dịch `VERIFIED` của đơn (cũ + mới).
     - **4a. Nếu `netMatched < totalDue` (chuyển thiếu, ca 10):**
       - `orderPaymentPort.markReviewRequired(orderId)` (giữ nguyên `status = PENDING`, không gia hạn `holdUntil`).
       - Trả `200 OK` với `outcome = UNDERPAID_REVIEW_REQUIRED`, `missingAmount = totalDue - netMatched`.
     - **4b. Nếu `netMatched >= totalDue` (đủ tiền hoặc chuyển thừa, ca 05 & ca 10):**
       - Nếu `excess = netMatched - totalDue > 0`: phân bổ phần `excess` lên các giao dịch **mới chọn** (ưu tiên từ giao dịch cuối ngược về đầu, tối đa không vượt `tx.amount - tx.refundAmount` của từng giao dịch), đặt `refundStatus = PENDING`, cộng `refundAmount`, ghi chú chuyển thừa. Bảo đảm sau phân bổ `sum(amount - refundAmount) == totalDue`.
       - Gọi `orderPaymentPort.confirmQrOrderPaid(orderId, dbNow, adminId, ...)` — chuyển giữ tạm thành giữ đã xác nhận, **không gọi `require_stock`**.
       - Trả `200 OK` với `outcome = CONFIRMED`, `overpaidAmount = excess`.

### 5.6 Luồng tự động đóng đơn quá hạn (`expireOverdueQrOrders`)

- `QrExpiryScheduler` chạy `@Scheduled(fixedDelayString = "${app.payment.scheduler.fixed-delay-ms:60000}")` (chỉ bật khi `app.payment.scheduler.enabled=true`).
- `PaymentService.expireOverdueQrOrders(Long actorId)` thực thi **mỗi đơn quá hạn trong một transaction độc lập (`REQUIRES_NEW`)** để một đơn đang bị khóa bởi admin duyệt không làm kẹt hay rollback toàn bộ lô:
  1. Lấy danh sách ID đơn `PENDING` quá hạn qua `orderPaymentPort.findOverduePendingQrOrderIds(paymentClock.now())`.
  2. Với từng `orderId`, mở transaction mới, gọi `tryLockOverdueQrOrderAndVariants(orderId)` (`FOR UPDATE SKIP LOCKED`).
  3. Lấy `Instant dbNow = paymentClock.now()` sau khi khóa; kiểm tra lại vẫn là `QR`, `PENDING` và `holdUntil <= dbNow`.
  4. Khóa các `bank_transactions` đã `VERIFIED` của đơn đó theo `id ASC`; chuyển mọi dòng có `refundStatus == NONE` sang `PENDING` (`refundAmount = amount`, ghi chú đơn hết hạn giữ).
  5. Gọi `orderPaymentPort.expireQrOrder(orderId, dbNow, actorId, "Hết hạn giữ hàng QR (30 phút)")`.

### 5.7 Chiến lược kiểm thử (Verification Matrix)

1. **Unit & WebMvc tests (chạy luôn trong `mvn test` / Docker CI không cần PostgreSQL):**
   - `QrPaymentPolicyServiceTest`: biên khung giờ `07:59:59` (từ chối), `08:00:00` (chấp nhận), `20:29:59` (chấp nhận), `20:30:00` (từ chối), định dạng `transferCode`.
   - `PaymentServiceTest`: logic phân bổ chuyển thừa nhiều giao dịch, quy tắc hoàn tiền 1 lần, báo chuyển idempotent, các mã lỗi `400`/`403`/`404`/`409`.
   - `PaymentControllerTest` (`@WebMvcTest` + `@Import(SecurityConfig.class)`): kiểm tra phân quyền (`GUEST` → `401`, `CUSTOMER` gọi `/api/v1/admin/payments/**` → `403`, `ADMIN` → `200`/`201`), validation đầu vào và cấu trúc JSON `ApiError`.
2. **PostgreSQL 17 Integration & Concurrency tests (`PaymentPostgresTest`, bật bằng `IT_DB_URL`):**
   - Ca 05: khách quên báo chuyển, admin vẫn đối chiếu đủ tiền trong hạn → `CONFIRMED` + `PAID`, `sku_inventory` chuyển `temporary_qty: 1 → 0`, `confirmed_qty: 0 → 1`, `order_money.collect_on_delivery = 0`.
   - Ca 06: khách báo chuyển (`reported_at` lưu 1 lần, gọi lần 2 không đổi `reported_at`/`hold_until`), không có giao dịch → hết hạn `expire-overdue` đóng đơn `CANCELLED` + `EXPIRED` và nhả `available_qty`.
   - Ca 07: tiền về sau khi đơn hết hạn / đã hủy → `EXPIRED_LATE_PAYMENT` / `CANCELLED_LATE_PAYMENT`, giữ nguyên trạng thái `CANCELLED`, không giữ lại máy, gắn giao dịch `PENDING` hoàn.
   - **Ca 08 (Đồng thời 2 luồng):** luồng 1 gọi `verifyQrOrder` và luồng 2 gọi `expireOverdueQrOrders` cùng lúc ngay sát/tại mốc `hold_until` → đúng 1 kết quả nhất quán, không deadlock, không âm tồn, khoản tiền vẫn được lưu vết.
   - **Ca 09 (Đồng thời 2 luồng):** 2 luồng cùng dùng 1 `bank_transactions.id` để duyệt 2 đơn QR khác nhau → chỉ 1 luồng thành công, luồng còn lại nhận `409 TX_ALREADY_USED`; và ghi trùng `(receiving_account, bank_reference)` nhận `409 DUPLICATE_BANK_REF`.
   - Ca 10: chuyển thiếu (`UNDERPAID_REVIEW_REQUIRED`) rồi chuyển bù khoản thứ 2 trong hạn → `CONFIRMED`; chuyển thừa → `CONFIRMED` + `PENDING` hoàn đúng phần thừa; chuyển thiếu rồi để quá hạn → `expire-overdue` tự chuyển khoản bán phần sang `PENDING` hoàn; chuyển trùng sau `PAID` → `DUPLICATE_PAYMENT_PENDING_REFUND`.
   - Ca hoàn tiền: `NONE → PENDING → REFUNDED` và nhảy thẳng `NONE → REFUNDED`; hoàn tiền giao dịch `UNMATCHED` (và chặn gắn giao dịch đang `PENDING` hoàn vào `verifyQrOrder`); bảo vệ đơn `CONFIRMED`/`DELIVERED` chỉ được hoàn phần tiền thừa (`409 REFUND_EXCEEDS_OVERPAYMENT`); `OrderRefundHook.markOrderTransactionsPendingRefund` cho Ca 11 & Ca 12 (gộp cả phần chuyển dư lên hoàn toàn bộ); vượt `amount` → `400`, trùng `refund_reference` → `409`, sửa sau khi `REFUNDED` → `409 TRANSFER_LOCKED` (kích hoạt trigger PostgreSQL thật).

---

## 6. Phần để lại cho bước lập kế hoạch & triển khai (Left to the Builder)

- Chi tiết đặt tên câu truy vấn SQL trong `JdbcOrderPaymentAdapter` và cấu trúc DTO con (`OrderItemSummary`, `MatchedTransactionSummary`) bên trong `OrderPaymentDetailResponse` và `QrOrderQueueItemResponse`.
- Cách cài đặt lớp test helper tạo dữ liệu fixture cô lập theo UUID trên PostgreSQL (theo đúng mẫu `InventoryPostgresTest` của TV5) để test chạy lặp nhiều lần không làm bẩn DB và không xung đột `smoke-test.sql`.
- Mức chi tiết log vận hành (`SLF4J`) trong `QrExpiryScheduler` và `PaymentService`.
