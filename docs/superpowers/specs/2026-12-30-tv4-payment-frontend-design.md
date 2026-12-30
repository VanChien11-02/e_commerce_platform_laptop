# Thiết kế tích hợp Frontend Payment với API thật — Issue #11 (TV4)

**Ngày:** 2026-12-30  
**Nhánh:** `feature/tv4-payment-frontend` (tách từ `main` tại `436727a`)  
**Issue:** `#11` (`[TV4] Tích hợp frontend QR, đối soát và hoàn tiền với API thanh toán trong PR riêng`)

## Mục tiêu & Phạm vi
- Chuyển hoàn toàn 2 màn hình `OrderPaymentPage` (`/orders/:id/payment`) và `AdminPaymentsPage` (`/admin/payments`) cùng các modal/panel con (`QrPaymentPanel`, `BankMatchModal`, `RefundModal`) sang **TanStack Query (`useQuery` + `useMutation`)** gọi 8 endpoint thật của backend PR #5.
- Đồng bộ 100% kiểu DTO TypeScript với backend (`OrderPaymentDetailResponse`, `QrOrderQueueItemResponse`, `BankTransactionResponse`, `VerifyQrOrderResponse`, `ReportTransferResponse`, `ExpireOverdueResponse`).
- Giữ nguyên khả năng chạy chế độ demo khi `isModuleMockEnabled('payment')` bật bằng cách ánh xạ `mockStore` về đúng cùng bộ DTO thật (không tách 2 giao diện riêng).
- **Ngoài phạm vi PR này (thuộc Issue #7 TV1):** không chỉnh `RouteGuards.tsx`, `routes.tsx`, `StoreLayout.tsx`, `AdminLayout.tsx`, không chỉnh `backend/` hay `frontend/package.json`.

## Phương án kiến trúc
- **Đã chọn — Dual Mock/Real Adapter + TanStack Query (khớp mẫu TV3 PR #6):** `features/payment/api.ts` cung cấp đủ 8 hàm đọc/ghi trả cùng một bộ kiểu DTO; `paymentViewModel.ts` tính trạng thái hiển thị, độ lệch đồng hồ server (`serverNow`), bộ đếm ngược, lịch refetch khi chạm `payBy`/`holdUntil` và phân loại phản hồi 5 `VerifyQrOutcome`.
- **Lý do không tách 2 nhánh UI mock/real:** Dễ gây lệch hành vi giữa demo và API thật khi đổi cờ `VITE_REAL_MODULES`.

## Quyết định chính
1. **Dữ liệu nguồn chân lý từ server:** `QrPaymentPanel` hiển thị `bankInfo` (tài khoản, chủ tài khoản, số hỗ trợ), `money`, `matchedTransactions`, `totalDue`, `transferCode`, `payBy`, `holdUntil` từ `GET /api/v1/orders/{id}/payment`; quyết định hiện QR / nút báo chuyển / nút hủy chưa chuyển bằng `qrVisible`, `canReport`, `canCancelUnpaid` (tự động hết hạn theo `serverNow` + lệch đồng hồ và tự refetch khi chạm `payBy`/`holdUntil`).
2. **Xử lý đủ 5 `VerifyQrOutcome` (Cách A):** `CONFIRMED` → toast `success`; `UNDERPAID_REVIEW_REQUIRED` / `EXPIRED_LATE_PAYMENT` / `CANCELLED_LATE_PAYMENT` / `DUPLICATE_PAYMENT_PENDING_REFUND` → toast `info` kèm `response.message` từ server; mọi thao tác đều invalidate cả `['payment']` và `['orders']` (và giữ state đúng sau khi tải lại trang).
3. **Chống thao tác lặp & hỗ trợ đầy đủ đối soát:** khóa nút gửi khi `isPending` trong `QrPaymentPanel`, `BankMatchModal`, `RefundModal`, `AdminPaymentsPage`; cho phép admin lọc hàng đợi QR (`status`, `paymentStatus`) và giao dịch (`status`, `refundStatus`, `keyword`), ghi nhận tiền chuyển trùng ngay cả trên đơn QR đã `CONFIRMED`/`SHIPPING`/`DELIVERED`, dùng `new Date().toISOString()` cho `creditedAt` ở chế độ API thật.
4. **Kiểm thử & nghiệm thu:** `api.test.ts` (định tuyến đủ 8 endpoint + CSRF qua `session.request` + parity mock/real) + `paymentViewModel.test.ts` (Vitest) + `npm run build` + xác minh tích hợp `PaymentPostgresIT` (bao gồm `409 USER_HAS_PENDING_REFUND` chặn ngưng tài khoản TV1 cho đến khi hoàn tiền xong) và `smoke-test.sql`.
