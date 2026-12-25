# Nâng cấp tài khoản và phiên đăng nhập

V2 giữ nguyên ID và các liên kết đơn hàng. Với tài khoản có `active=false`, V2 dùng thời điểm chuyển đổi làm `deleted_at` vì V1 không lưu ngày khóa. Sau khi đối chiếu số dòng và trạng thái, V2 chỉ bỏ `users.active`. V3 tạo `auth_sessions`. Không sửa V1 hay checksum Flyway.

## Thử nâng cấp và khôi phục

1. Dùng PostgreSQL riêng cho kiểm thử. Dừng ghi vào bản V1 thử, ghi lại số dòng, ID tài khoản bị khóa và đơn gắn với các ID đó. Sao lưu bằng `pg_dump -Fc -d laptop_store_test -f tv1-v1.dump`. Chỉ lưu bản sao ngoài Git. Dùng cấu hình kết nối PostgreSQL của máy thử, không đưa mật khẩu vào lệnh.
2. Trên bản V1 thử, trỏ các biến `DB_*` của ứng dụng tới bản thử rồi khởi động backend để Flyway áp dụng V2 và V3. Đối chiếu `users.id`, `orders.user_id`, số dòng và danh sách `deleted_at IS NOT NULL` với tài khoản đã khóa. Kiểm tra `flyway_schema_history` và chạy `psql -X -v ON_ERROR_STOP=1 -d laptop_store_test -f database/smoke-test.sql` từ thư mục gốc.
3. Nếu cần khôi phục, dừng backend thử. Tạo DB trống khác bằng `createdb laptop_store_restore`, chạy `pg_restore --exit-on-error -d laptop_store_restore tv1-v1.dump`. Đối chiếu dữ liệu, trỏ phiên bản backend tương ứng V1 tới DB vừa khôi phục. Giữ nguyên volume và dữ liệu cũ.

## Kiểm thử tự động

Từ `backend/`, chạy `mvn test` cho unit test. Với bộ tích hợp, đặt riêng `TEST_DB_USERNAME`, `TEST_DB_PASSWORD` và `TEST_DB_URL` dạng `jdbc:postgresql://127.0.0.1:5432/laptop_store_test` rồi chạy `mvn -Pintegration verify`. Tài khoản thử cần quyền tạo schema. Mỗi lần chạy tạo schema mới cho cài mới, nâng cấp từ V1 và repository trong DB thử dùng một lần. Không dùng DB hoặc volume phát triển.
