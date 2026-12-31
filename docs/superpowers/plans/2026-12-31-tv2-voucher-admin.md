# Voucher Admin Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:executing-plans to implement this plan task-by-task.

**Goal:** Hoàn thành một luồng quản trị voucher thật có thể review qua giao diện.

**Architecture:** Controller/service/JDBC repository trong voucher dùng schema và lỗi chung. Frontend query/mutation qua adapter mock/real; mở riêng menu/route voucher.

**Tech Stack:** Java 21, Spring Boot, PostgreSQL 17, React/TypeScript, TanStack Query, Vitest.

**Spec:** `docs/superpowers/specs/2026-12-31-tv2-voucher-admin.md`.

## Global Constraints

- Không migration V1–V6 hoặc sửa schema; không trộn ID mock/real.
- Tiền nguyên VND tối đa 9007199254740991; code tối đa 40; giờ UI UTC+7.
- Giữ phạm vi bốn API quản trị; không thêm checkout/preview.

## Review Focus

- Test PostgreSQL: xung đột mã chuẩn hóa không ghi dở dữ liệu.
- Test API: PATCH gửi lặp không đảo trạng thái hoặc đổi cấu hình khác.
- Test frontend: payload ghi không chứa id/title/adminId, PATCH có active rõ ràng.
- Test form: ngày giờ không bị lệch khi máy khác UTC+7 và số tiền/lượt không hợp lệ.
- Test route: auth thật + voucher mock không mở dữ liệu mẫu bằng danh tính thật.

## Task 1 · API và dữ liệu

Files: `voucher/{controller,dto,repository,service,exception}/`, `voucher/VoucherAdminPostgresIT.java`, `ApiErrorTest.java`.

Interfaces: `SaveVoucherRequest` và `VoucherResponse` theo spec; `AdminVoucherService.list/create/update/setActive`; repository JDBC chỉ ghi vouchers.

- [x] Viết kiểm thử CRUD, lỗi, JWT/CSRF, quyền và replay PATCH; quan sát 4 test thất bại do 404 trước triển khai.
- [x] Viết bốn API, validate và ánh xạ đúng constraint `vouchers_code_key`.
- [x] Chạy unit và PostgreSQL test; kiểm count theo đơn, cập nhật không đổi snapshot cũ.

## Task 2 · Adapter, form và màn hình

Files: `features/voucher/{api,types,voucherForm,pages/AdminVouchersPage}` và các test tương ứng.

Interfaces: `listAdminVouchers`, `saveAdminVoucher`, `setAdminVoucherActive`; form đổi ISO ↔ UTC+7; admin DTO có usageCount, không title ghi.

- [x] Viết và chạy test payload, PATCH, mock parity và ngày/số không hợp lệ (RED).
- [x] Nối query/mutation, ngày hiệu lực, lỗi từng ô, khóa khi gửi và làm mới danh sách (GREEN).
- [x] Chạy toàn bộ Vitest và TypeScript/Vite build: 117 test đạt.

## Task 3 · Menu, nghiệm thu và bàn giao

Files: `app/routes.tsx`, `layouts/AdminLayout.tsx`, kiểm thử route/menu và `docs/tv2-voucher-admin/README.md`.

Interfaces: chỉ mở voucher khi auth + voucher thật; giữ các module khác như main; ghi điểm phối hợp canOpen của #13.

- [x] Viết test tổ hợp cờ và route trước khi mở tính năng.
- [x] Chạy server review, thử ADMIN/CUSTOMER và lưu bằng PostgreSQL 17.6.
- [x] Maven verify, SQL smoke, Chromium và review độc lập; kết quả trong `docs/tv2-voucher-admin/README.md`.

## Ghi nhận thực thi

- Giao diện dùng đúng các trường của DTO; không có xung đột interface giữa API, form và repository.
- Docker Desktop lỗi Inference manager. Dùng PostgreSQL portable cục bộ, chỉ lắng nghe loopback, database test và review tách biệt.
- Lần chạy toàn bộ đầu tiên phát hiện locale C trên Windows không hỗ trợ tìm tên tiếng Việt trong test TV1; dùng cụm test ICU Unicode để kiểm chứng lại, không sửa code ngoài phạm vi.
- Test tranh mã ban đầu truy vấn chuỗi chưa viết hoa, đã sửa assertion theo hợp đồng chuẩn hóa.
- Ruling: giữ giây/microsecond gốc khi sửa thông tin khác; form cho nhập đến millisecond. Lý do: tránh thay đổi ngầm thời gian hiệu lực từ API.
- Giữ nhánh để người dùng review; chưa tích hợp vào main hoặc xuất bản GitHub.
