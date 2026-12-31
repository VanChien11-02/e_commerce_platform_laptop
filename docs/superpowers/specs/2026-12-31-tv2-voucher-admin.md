# TV2 · Quản trị voucher thật

Phạm vi người dùng đã chọn: một PR xem, tạo, sửa và bật/tắt voucher trên PostgreSQL, có giao diện để review. Giỏ, preview và checkout thuộc các phần tiếp theo của #9.

## Hợp đồng

- `GET /api/v1/admin/vouchers` → 200, mảng voucher theo ID giảm dần.
- `POST /api/v1/admin/vouchers` → 201, voucher đã lưu.
- `PUT /api/v1/admin/vouchers/{id}` → 200, thay toàn bộ cấu hình.
- `PATCH /api/v1/admin/vouchers/{id}/active` nhận `{ "active": true/false }` → 200. Gửi lặp giữ cùng kết quả.
- Chỉ ADMIN; thao tác ghi dùng Bearer và CSRF chung. Lỗi theo `ApiError`; 404 `VOUCHER_NOT_FOUND`, 409 `VOUCHER_CODE_EXISTS` kèm `fieldErrors.code`.
- JSON ghi: `code`, `discountType`, `discountValue`, `maxDiscount`, `minOrderSubtotal`, `usageLimit`, `usageLimitPerUser`, `startsAt`, `endsAt`, `active`. Không nhận ID/adminId/title trong body.
- JSON đọc thêm `id`, `usageCount`. Count theo cùng điều kiện của `voucher_discount`, không lưu bộ đếm mới.

## Quy tắc

- Chuẩn hóa code trim + uppercase, 1–40 ký tự ASCII `A-Z0-9_-`; mã chuẩn hóa là duy nhất.
- Giá trị tiền là số nguyên VND không vượt `Number.MAX_SAFE_INTEGER` (9007199254740991). Tiền giảm và trần dương; đơn tối thiểu không âm.
- PERCENTAGE từ 1 đến 100, trần có thể null. FIXED yêu cầu trần null.
- Hai giới hạn lượt null nghĩa là không giới hạn; nếu có phải là số nguyên dương trong miền integer PostgreSQL.
- Bắt đầu trước kết thúc; dùng Instant/ISO-8601. Giao diện nhập rõ giờ Việt Nam UTC+7, hiển thị lại cùng múi giờ kể cả máy ở múi giờ khác.
- Bật/tắt chỉ cập nhật cột active để không ghi đè cấu hình vừa sửa. Không xóa voucher hoặc sửa snapshot đơn cũ.

## Giao diện và tích hợp

- Tái sử dụng trang hiện tại, TanStack Query cho đọc/ghi; trạng thái tải, rỗng, lỗi, thử lại; khóa lưu/đóng khi đang gửi và hiển thị lỗi từng trường.
- Bỏ ô mô tả vì schema chưa có title; tên hiển thị được suy ra từ code. Không migration schema.
- Mở riêng menu/URL voucher khi auth và voucher đều thật; demo vẫn hoạt động. Thay đổi router/layout chung giữ tối thiểu để dễ ghép PR #13, ghi rõ điểm phối hợp.
- Cấu hình review: `VITE_REAL_MODULES=auth,user,voucher`.

## Nghiệm thu

Tạo LAP300 giảm 300000 cho đơn từ 15000000, sửa, bật/tắt và F5 còn dữ liệu. Thử mã trùng, phần trăm 101, khoảng ngày sai, null/zero/số lẻ/thừa trường, ID không có, vai trò CUSTOMER và thiếu CSRF. Test PostgreSQL dùng database `laptop_store_test` tách riêng. Không sửa dữ liệu demo để chạy test.
