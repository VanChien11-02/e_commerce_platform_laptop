# Bàn giao xác thực và phân quyền cho TV2–TV5

## Task 11 · Lịch sử phối hợp sau PR #4

Các đầu việc dưới đây ghi lại thời điểm trước khi tích hợp các nhánh nghiệp vụ. Xem mục tiếp theo để thử phiên bản hiện tại.

1. Đọc [hướng dẫn xử lý lỗi](../HUONG-DAN-XU-LY-LOI-BACKEND.md). Chuyển import sang `com.laptopstore.common.exception`. Khi tích hợp PR #3 và #5, gỡ các bản trùng của `ApiError`, `AppException` và `GlobalExceptionHandler` trong `com.laptopstore.common` sau khi chuyển hết nơi sử dụng. Chỉ đổi tên bean vẫn để nhiều handler tranh xử lý cùng một lỗi.
2. **TV2 và TV3** khai báo enum riêng cho nghiệp vụ phụ trách. TV3 kiểm tra rollback đơn khi trừ kho thất bại và giữ hợp đồng `OrderReader` bên dưới.
3. **TV4** ánh xạ các ràng buộc đã biết sang `DUPLICATE_BANK_REF`, `DUPLICATE_REFUND_REF`, `TRANSFER_LOCKED` trong module thanh toán. Kiểm tra kết quả đối soát nào cần commit và giữ hợp đồng `RefundReader`.
4. **TV5** bổ sung enum cho danh mục và tồn kho, kiểm thử lỗi tham số, lỗi xung đột và quyền admin. Kiểm tra lại ba GET công khai. TV4 và TV5 tiếp tục thống nhất thứ tự khóa khi cùng cập nhật tồn kho.
5. Kiểm tra ứng dụng khởi động, định dạng lỗi, trạng thái dữ liệu và CI trên nhánh tích hợp của từng thành viên.

## Tích hợp xác thực

[Chạy hai khách và một admin](README.md) · [Kết quả nghiệm thu](NGHIEM-THU.md) · [Phân công](../PHAN-CONG-THANH-VIEN.md)

Đây là quy ước tích hợp của nhóm. Xem [cấu hình cho #8–#11](../HUONG-DAN-TICH-HOP-API-FRONTEND.md#2-cấu-hình-module) trước khi thử từng màn hình. Backend kiểm tra danh tính và quyền cả khi frontend chưa mở tính năng.

## Dùng danh tính từ backend

Tiêm [CurrentUserProvider](../../backend/src/main/java/com/laptopstore/common/identity/CurrentUserProvider.java) qua constructor. Sau khi Spring Security xác thực, gọi `var actor = currentUserProvider.require()`. Dùng `actor.userId()` kiểu Long để lọc tài nguyên và ghi người thực hiện. `actor.role()` là CUSTOMER hoặc ADMIN. `actor.sessionId()` định danh phiên, không dùng làm mã khách hàng.

- [SecurityConfig](../../backend/src/main/java/com/laptopstore/config/SecurityConfig.java) giới hạn `/api/v1/admin/**` cho ADMIN. Giỏ hàng, voucher phía khách, checkout, đơn hàng, thanh toán phía khách, bảo hành và đánh giá riêng yêu cầu CUSTOMER. Đường dẫn chưa khai báo mặc định yêu cầu đăng nhập. Cùng TV1 chốt chính xác từng GET công khai trước khi mở.
- Kiểm tra quyền sở hữu trong truy vấn nghiệp vụ, ví dụ tìm đơn theo cả mã đơn và ID khách hiện tại. Không nhận ID chủ giỏ, chủ đơn hay người ghi kho từ client để cấp quyền. Thử sai vai trò với CSRF hợp lệ để phân biệt `403 ACCESS_DENIED` với `403 CSRF_INVALID`.
- React dùng [httpClient](../../frontend/src/shared/api/httpClient.ts) và đường dẫn tương đối. Khi thử thủ công, gọi `GET /api/v1/health` trước, giữ cookie và gửi `X-XSRF-TOKEN` từ cookie `XSRF-TOKEN` mới nhất cho thao tác ghi. Gửi `Authorization: Bearer <accessToken>` cho API cần đăng nhập, bỏ header này trên bảy POST auth. Thiếu danh tính ở API riêng trả 401.
- Khi đổi mật khẩu, đặt lại mật khẩu hoặc ngừng tài khoản, TV1 thu hồi cả phiên, OTP và quyền đặt lại trong cùng giao dịch. Các module khác kiểm tra phiên ở mỗi lần gọi API bảo vệ. Khôi phục tài khoản không mở lại các quyền cũ.

## Phối hợp migration

Bản đầu của [PR #3 của TV5](https://github.com/VanChien11-02/e_commerce_platform_laptop/pull/3) tại `c52030a` từng trùng số V2 với TV1. Hiện [V2–V5](../../backend/src/main/resources/db/migration/) dành cho tài khoản và V6 tạo dữ liệu danh mục. TV4 và TV5 đối chiếu lịch sử trên từng môi trường, giữ nguyên file đã áp dụng và chốt số mới trước khi thêm migration.

## Mỗi thành viên cần bàn giao gì?

| Thành viên | Việc cần phối hợp | Ca cần chạy trên endpoint thật |
|---|---|---|
| TV1 | Cung cấp phiên, hồ sơ, cấu hình quyền, hai khách A/B và ADMIN. Phối hợp mở các GET đã thống nhất. | Logout một phiên giữ phiên khác. Đổi mật khẩu và ngừng thành công phải thu hồi mọi phiên cũ. Sau khôi phục chỉ đăng nhập mới có hiệu lực. |
| TV2 · cart, voucher, checkout | Tách giỏ theo chủ, khóa và kiểm tra lại CUSTOMER đang hoạt động trong giao dịch đặt hàng trước khi ghi đơn. | A và B có giỏ riêng. B không đọc hay sửa được dòng của A. ADMIN gọi checkout nhận 403. Thử tranh chấp checkout và ngừng theo cả hai thứ tự lấy khóa. |
| TV3 · order, review | Kiểm tra chủ đơn khi xem, hủy và đánh giá. Dùng `OrderReader` khi ngừng khách. Chỉ tải đánh giá công khai với ID sản phẩm thật trên API thật. | A thao tác được khi đơn đủ điều kiện. B thử trên đơn A nhận 403 hoặc 404 theo hợp đồng, dữ liệu giữ nguyên và phản hồi không lộ thông tin A. |
| TV4 · payment, database | Đối chiếu `RefundReader` với khoản chờ hoàn có liên kết đơn và kiểm tra giao dịch chưa gắn đơn. | Đơn CANCELLED có khoản chờ hoàn vẫn chặn ngừng với 409. Sau khi hoàn, nếu không còn vướng mắc, ngừng trả 204. Đối chiếu tài khoản và lịch sử phiên. |
| TV5 · catalog, inventory | TV1 đã mở `GET /api/v1/products`, `GET /api/v1/products/{slug}` và `GET /api/v1/catalog/metadata`. TV5 nối giao diện với controller và ghi người thao tác kho từ danh tính đã xác thực. | Khách chưa đăng nhập xem được danh sách, chi tiết và bộ lọc. CUSTOMER gọi nhập kho nhận 403, tồn không đổi. ADMIN nhập thành công và lịch sử ghi đúng ID admin. |

## Điều kiện ngừng khách hàng

[AccountClosureChecksAdapter](../../backend/src/main/java/com/laptopstore/config/AccountClosureChecksAdapter.java) dùng hai bộ đọc đã tích hợp trong giao dịch ngừng khách. Các kiểm tra này độc lập với `VITE_REAL_MODULES`.

1. [OrderAccountClosureQuery](../../backend/src/main/java/com/laptopstore/order/service/OrderAccountClosureQuery.java) của TV3 tìm đơn PENDING, CONFIRMED, SHIPPING hoặc RETURNING. Nếu có, trả 409 `USER_HAS_PENDING_ORDERS`. DELIVERED, CANCELLED và RETURNED không tự chặn.
2. Khi không còn đơn chặn, [PaymentRefundReader](../../backend/src/main/java/com/laptopstore/payment/repository/PaymentRefundReader.java) của TV4 tìm khoản có `refund_status = 'PENDING'` qua `order_id → orders.user_id`, kể cả đơn đã hủy. Nếu có, trả 409 `USER_HAS_PENDING_REFUND`. Giao dịch chưa gắn đơn không khớp truy vấn này. Không suy đoán người mua từ nội dung chuyển khoản.
3. Thiếu một trong hai bộ đọc hoặc lỗi kiểm tra dẫn đến 503 `ACCOUNT_CHECK_UNAVAILABLE`. Cả 409 và 503 đều giữ nguyên tài khoản và phiên. Khi đủ điều kiện, ngừng trả 204, giữ email và liên kết đơn. Khôi phục không mở lại phiên cũ.

TV2–TV4 cần thống nhất khóa dòng tài khoản trước những thay đổi ảnh hưởng điều kiện ngừng. Đọc lại trạng thái sau khi chờ khóa. Nếu checkout ghi đơn chặn trước, yêu cầu ngừng phải thấy đơn đó. Nếu ngừng trước, checkout không được tạo đơn mới. Mỗi module chỉ ghi bảng mình quản lý.

Khi bàn giao, gửi cho TV1 commit, method, đường dẫn, vai trò, dữ liệu thử, JSON thành công và lỗi đã che thông tin riêng. Ghi giờ chạy, HTTP status và số dòng thay đổi vào [ma trận nghiệm thu](NGHIEM-THU.md). Không gửi token, cookie, mật khẩu hoặc bản sao database.
