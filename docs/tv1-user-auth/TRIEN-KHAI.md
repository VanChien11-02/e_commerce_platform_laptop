# Bàn giao TV1 · Tài khoản, xác thực và phân quyền

Nhánh `feature/tv1-backend` · [Kết quả theo từng đợt nghiệm thu](NGHIEM-THU.md)

## Task 11 · Lỗi API và đổi mật khẩu

- Mỗi module dùng một enum thực hiện `ErrorCode`. [Quy ước chung](../HUONG-DAN-XU-LY-LOI-BACKEND.md) mô tả `AppException`, các lỗi MVC và định dạng `ApiError`. Các lỗi xác thực và phân quyền từ filter vẫn đi qua hai handler của Security.
- [PasswordChange](../../backend/src/main/java/com/laptopstore/user/service/PasswordChange.java) dùng chung cho đổi mật khẩu khi đăng nhập và đặt lại qua OTP. Sau khi xác minh mật khẩu hiện tại hoặc quyền đặt lại, User so sánh mật khẩu mới đã chuẩn hóa với hash đang lưu trên bản ghi đã khóa. Trùng mật khẩu trả 400 `PASSWORD_SAME_AS_CURRENT`, giữ hash, phiên và quyền đặt lại. Thành công mới cập nhật hash và phát sự kiện thu hồi quyền. Không lưu lịch sử mật khẩu và không thêm migration.
- Khi xác minh OTP thất bại, service trả kết quả để lưu số lần sai trước khi controller ném `AppException`. Khi mật khẩu trùng, service có thể ném lỗi ngay vì không có thay đổi nào cần lưu.

TV1 đã kết nối giao diện tài khoản với 14 thao tác API trên PostgreSQL. Có thể kiểm tra đăng ký, đăng nhập, hồ sơ, quyền quản trị và khôi phục mật khẩu qua email. **Ngừng tài khoản đang hoạt động còn chờ TV3 và TV4** cung cấp dữ liệu đơn hàng và khoản hoàn. Trong lúc chưa xác minh được giao dịch, hệ thống giữ nguyên tài khoản và các phiên.

[Chạy bằng Docker](README.md) · [Biên bản kiểm thử](NGHIEM-THU.md) · [Bàn giao TV2–TV5](PHOI-HOP.md) · [Hợp đồng API](../HUONG-DAN-TICH-HOP-API-FRONTEND.md) · [Nâng cấp dữ liệu](../TV1-MIGRATION.md)

## 1. Chạy thử trên máy thành viên

1. Dùng Docker Desktop và một database riêng. Nếu dùng dữ liệu cũ, sao lưu trước khi khởi động. Không nạp thêm `schema.sql` vào database do Flyway quản lý.
2. Theo [hướng dẫn khởi động](README.md#1-khởi-động-docker), bật `VITE_REAL_MODULES=auth,user`. Profile `dev` cho phép tự đăng ký. Dùng `dev,demo` và đặt ba mật khẩu cục bộ nếu cần hai khách mẫu và một admin. Tài khoản mẫu đã có sẽ giữ mật khẩu hiện tại.
3. Kiểm tra [health trực tiếp](http://localhost:8080/api/v1/health) và [qua Vite](http://localhost:5173/api/v1/health). Cả hai phải trả `{"status":"UP"}`. Đối chiếu thêm lịch sử Flyway V1–V5. Health không xác nhận gửi thư hay kết nối database.
4. Mở [đăng nhập](http://localhost:5173/login) bằng hai hồ sơ trình duyệt độc lập để thử hai phiên. Dùng [quản lý tài khoản](http://localhost:5173/admin/users) để kiểm tra quyền ADMIN.
5. Gửi thư mặc định tắt. Muốn thử [quên mật khẩu](http://localhost:5173/forgot-password), làm theo [cấu hình Gmail](README.md#4-khôi-phục-mật-khẩu-qua-gmail) và đăng ký một địa chỉ nhận thư do người thử kiểm soát. Các địa chỉ `@example.test` chỉ dành cho dữ liệu mẫu.

### Giao diện trên điện thoại

Hai ảnh được chụp với tài khoản thử. Các ô OTP và mật khẩu chưa nhập dữ liệu.

| Xác minh email | Đặt mật khẩu mới |
|---|---|
| ![Màn hình xác minh OTP](../demo/tv1/task10/verify.png) | ![Màn hình đặt mật khẩu mới](../demo/tv1/task10/reset.png) |

## 2. Mười bốn thao tác API

Tiền tố chung là `/api/v1`. Trước thao tác ghi, gọi `GET /health` để nhận cookie CSRF, sau đó gửi giá trị mới nhất của `XSRF-TOKEN` qua header `X-XSRF-TOKEN`. Bảy POST của auth không cần Bearer. Các API hồ sơ và quản trị cần access token hợp lệ.

| Nghiệp vụ | Phương thức và đường dẫn | Kết quả cần kiểm tra |
|---|---|---|
| Tạo tài khoản | `POST /auth/register` | 201, vai trò CUSTOMER. Email trùng trả 409. |
| Mở phiên | `POST /auth/login` | 200, nhận access token và cookie refresh. |
| Làm mới phiên | `POST /auth/refresh` | 200, thay refresh token. Dùng lại token cũ làm phiên đó bị thu hồi. |
| Đăng xuất | `POST /auth/logout` | 204, phiên khác của cùng người dùng vẫn hoạt động. |
| Yêu cầu mã | `POST /auth/forgot-password` | 202 với thông báo chung khi bật mail, kể cả email không có tài khoản. |
| Xác minh | `POST /auth/verify-otp` | 204, trả cookie HttpOnly và header `X-Reset-Request` cho tab hiện tại. |
| Đặt mật khẩu mới | `POST /auth/reset-password` | 204 khi cookie khớp mã yêu cầu, thu hồi mọi phiên và yêu cầu đăng nhập lại. |
| Đọc hồ sơ | `GET /users/me` | 200, chỉ trả hồ sơ của người đang đăng nhập. |
| Sửa hồ sơ | `PUT /users/me` | 200, cập nhật tên, điện thoại và địa chỉ. |
| Đổi mật khẩu | `PUT /users/me/password` | 204, mật khẩu hiện tại phải đúng. Các phiên cũ mất hiệu lực. |
| Danh sách khách | `GET /admin/users` | ADMIN tìm kiếm, lọc, phân trang. CUSTOMER nhận 403. |
| Chi tiết khách | `GET /admin/users/{id}` | ADMIN đọc đúng khách được chọn. |
| Ngừng tài khoản | `DELETE /admin/users/{id}` | Khi thiếu kiểm tra giao dịch, trả 503 `ACCOUNT_CHECK_UNAVAILABLE` và không thay đổi dữ liệu. |
| Khôi phục | `POST /admin/users/{id}/restore` | 204 với khách đã ngừng. Phiên cũ vẫn bị thu hồi. |

Ví dụ yêu cầu mã dùng `POST /api/v1/auth/forgot-password` với JSON sau.

```json
{
  "email": "khach@example.test"
}
```

Ví dụ trên chỉ kiểm tra phản hồi API. Thay địa chỉ mẫu khi thử hộp thư thật. Mã 202 cho biết máy chủ đã nhận yêu cầu, không bảo đảm email đã được chuyển phát.

## 3. Cách các phần phối hợp

- **Danh tính và phiên.** Spring Security kiểm tra chữ ký JWT RS256, phiên trong `auth_sessions` và trạng thái tài khoản trên mỗi request được bảo vệ. React giữ access token trong bộ nhớ và dùng cookie HttpOnly khi làm mới. `auth_refresh_history` lưu bản băm để phát hiện token cũ bị dùng lại.
- **Tài khoản.** Khóa chính của `users` vẫn là BIGINT. Tài khoản đang hoạt động có `deleted_at IS NULL`. Ngừng tài khoản giữ lại liên kết đến đơn hàng. Mật khẩu mới được bỏ khoảng trắng ở hai đầu trước khi kiểm tra độ dài từ 8 ký tự Unicode đến 72 byte UTF-8 và băm BCrypt.
- **Quên mật khẩu.** Ba màn hình lần lượt nhận email, xác minh mã và đặt mật khẩu. Một người dùng có tối đa một dòng trong `password_reset_requests`, không có cột trạng thái hay bảng lịch sử OTP. Mã gồm 6 chữ số, hạn 5 phút, tối đa 5 lần nhập sai. Sau 60 giây có thể yêu cầu gửi lại, tối đa 5 lần trong 15 phút cho một tài khoản.
- **Quyền đặt lại.** OTP đúng cấp quyền dùng một lần trong 5 phút. Cookie và mã yêu cầu riêng của tab phải khớp. Đổi hoặc đặt lại mật khẩu sẽ hủy quyền khôi phục và các phiên trong cùng giao dịch. Thư thông báo chỉ được gửi sau khi giao dịch thành công.
- **SMTP.** Spring Mail gửi bất đồng bộ qua STARTTLS. Khi tắt mail, ba API khôi phục trả 503 `MAIL_SERVICE_UNAVAILABLE` với yêu cầu hợp lệ. Đăng nhập và đổi mật khẩu trong hồ sơ vẫn sử dụng được. Không đưa mật khẩu ứng dụng Gmail, khóa OTP hoặc cookie vào Git.

## 4. Kiểm tra trước khi tích hợp

| Người phụ trách | Việc cần xác nhận |
|---|---|
| TV1 và người review | Đối chiếu [kết quả nghiệm thu](NGHIEM-THU.md), chạy [collection 11 yêu cầu](../postman/TV1.postman_collection.json) trên dữ liệu thử và kiểm tra riêng ba API email. Chờ job **Build and test** của commit mới nhất đạt trước khi merge. |
| TV2 | Kiểm tra chủ giỏ hàng, voucher và checkout với hai khách khác nhau. |
| TV3 và TV4 | Cung cấp `OrderReader` và `RefundReader`. Thử cả lúc còn giao dịch, đã giải quyết xong và dịch vụ kiểm tra không khả dụng. |
| TV4 và TV5 | Thống nhất thứ tự migration trước khi chạy chung. [PR #3 của TV5](https://github.com/VanChien11-02/e_commerce_platform_laptop/pull/3) cũng có V2. Kiểm tra lịch sử từng môi trường trước khi xử lý và giữ nguyên migration đã áp dụng. |
| TV5 | Kiểm tra quyền xem danh mục công khai, quyền nhập kho và danh tính người ghi kho. |

Xem [ma trận phối hợp](PHOI-HOP.md) để kiểm tra quyền sở hữu dữ liệu và các trường hợp xử lý đồng thời. Kết quả của nhánh TV1 chưa thay thế nghiệm thu liên module.
