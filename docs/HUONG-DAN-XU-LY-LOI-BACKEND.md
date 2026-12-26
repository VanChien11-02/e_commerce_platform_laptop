# Xử lý lỗi API trong LaptopStore

Dùng [common.exception](../backend/src/main/java/com/laptopstore/common/exception) cho các API Spring MVC. Mỗi module định nghĩa lỗi nghiệp vụ của mình. Bộ xử lý chung chuyển lỗi thành JSON. Các ví dụ Payment và Inventory dưới đây minh họa quy ước nhóm, còn việc tích hợp thuộc TV4 và TV5.

## 1. Đọc response

Khi khách hàng dùng lại mật khẩu hiện tại, API trả HTTP 400.

```json
{
  "status": 400,
  "code": "PASSWORD_SAME_AS_CURRENT",
  "message": "Mật khẩu mới phải khác mật khẩu hiện tại.",
  "fieldErrors": {
    "newPassword": "Mật khẩu mới phải khác mật khẩu hiện tại."
  }
}
```

- `status` trùng HTTP status. `code` ổn định, viết hoa và dùng dấu gạch dưới. Frontend rẽ nhánh theo `code`.
- `message` là câu tiếng Việt an toàn để hiển thị. `fieldErrors` là object dùng tên trường trong request, mỗi trường một thông báo. Trả `{}` nếu không có lỗi từng trường.
- Ưu tiên hiển thị lỗi ngay dưới ô nhập. Nếu không có trường tương ứng, hiển thị `message`. Không dựa vào nội dung câu tiếng Việt để quyết định đăng xuất hoặc gửi lại request.

## 2. Thêm một lỗi cho module mới

Ví dụ TV5 cần trả HTTP 409 khi số lượng còn lại không đủ. Tạo enum trong package exception của module, theo mẫu [UserErrorCode](../backend/src/main/java/com/laptopstore/user/exception/UserErrorCode.java).

```java
import com.laptopstore.common.exception.ErrorCode;
import org.springframework.http.HttpStatus;

public enum InventoryErrorCode implements ErrorCode {
    INSUFFICIENT_STOCK;

    public HttpStatus status() { return HttpStatus.CONFLICT; }
    public String code() { return name(); }
    public String message() { return "Số lượng trong kho không đủ."; }
}
```

Trong service đã kiểm tra tồn kho, có thể gắn lỗi vào trường số lượng.

```java
if (requested > available) {
    var error = InventoryErrorCode.INSUFFICIENT_STOCK;
    throw new AppException(error, Map.of("quantity", error.message()));
}
```

Import `com.laptopstore.common.exception.AppException` và `java.util.Map`. Nếu không có trường cụ thể, dùng `new AppException(error)`. Có thể giữ nguyên nhân nội bộ bằng `new AppException(error, cause)`. Bộ xử lý chỉ xuất thông tin công khai.

Không cần thêm nhánh điều kiện vào [GlobalExceptionHandler](../backend/src/main/java/com/laptopstore/common/exception/GlobalExceptionHandler.java). Khi dùng `name()`, đổi tên hằng cũng đổi mã API, cần phối hợp với frontend. Kiểm tra tên mã chưa được module khác sử dụng.

## 3. Chọn loại lỗi

| Trường hợp | HTTP | Cách xử lý |
|---|---:|---|
| JSON sai cú pháp, ví dụ thiếu dấu đóng | 400 | `MALFORMED_JSON` |
| JSON đọc được nhưng sai kiểu, thừa trường, thiếu tham số hoặc request không hợp lệ | 400 | `VALIDATION_ERROR` |
| Chưa xác thực, token hết hạn hoặc phiên bị thu hồi | 401 | Giữ mã do Security cấp và header xác thực tương ứng |
| Không đủ quyền hoặc CSRF sai | 403 | `ACCESS_DENIED`, `CSRF_INVALID` |
| Không tìm thấy đường dẫn sau khi qua Security | 404 | `RESOURCE_NOT_FOUND` |
| Sai phương thức, Accept hoặc Content-Type | 405, 406, 415 | `METHOD_NOT_ALLOWED`, `NOT_ACCEPTABLE`, `UNSUPPORTED_MEDIA_TYPE` |
| Trạng thái dữ liệu xung đột đã được xác định | 409 | Mã nghiệp vụ cụ thể, ví dụ `EMAIL_EXISTS` |
| Vượt giới hạn request | 429 | `TOO_MANY_REQUESTS` |
| Chưa thể kiểm tra đơn hoặc hoàn tiền | 503 | `ACCOUNT_CHECK_UNAVAILABLE` |
| Lỗi ngoài dự kiến | 500 | `INTERNAL_ERROR` |

Khi kiểm tra nhiều trường thủ công, gom các thông báo an toàn vào `Map<String, String>` rồi ném `ValidationException` của dự án. Với DTO `@RequestBody`, dùng `@Valid` hoặc `@Validated` để Spring MVC chạy Bean Validation trước khi vào service. Nếu kiểm tra thủ công trong service, gọi `Validator` và gom lỗi theo tên trường. Không dùng giá trị đầu vào, thông báo từ JDBC, nội dung token hoặc exception gốc làm thông báo công khai.

## 4. Quyết định commit hay rollback trước khi trả lỗi

`AppException` kế thừa `RuntimeException`. Với cấu hình giao dịch mặc định, exception thoát khỏi phương thức transactional sẽ khiến giao dịch rollback. Dùng cách này nếu việc trừ tồn kho thất bại phải hoàn tác cả việc tạo đơn.

Nếu vẫn cần ghi nhận một lần thử thất bại, hãy trả kết quả nghiệp vụ để giao dịch hoàn tất trước. Ví dụ [PasswordResetService](../backend/src/main/java/com/laptopstore/auth/service/PasswordResetService.java) ghi số lần sai OTP và trả kết quả rỗng. [PasswordResetController](../backend/src/main/java/com/laptopstore/auth/controller/PasswordResetController.java) chỉ ném lỗi sau khi service trả về. Tránh bọc thêm transaction quanh controller vì sẽ thay đổi thời điểm commit.

Chỉ ánh xạ lỗi database khi xác định được đúng ràng buộc. Ví dụ [UserAccountService](../backend/src/main/java/com/laptopstore/user/service/UserAccountService.java) kiểm tra SQLSTATE `23505` cùng tên `users_email_ci`. Các vi phạm khác đi tiếp đến xử lý lỗi nội bộ. Không chuyển mọi lỗi database thành 409.

## 5. Phạm vi Spring Security

[ApiAuthenticationEntryPoint](../backend/src/main/java/com/laptopstore/security/handler/ApiAuthenticationEntryPoint.java) và [ApiAccessDeniedHandler](../backend/src/main/java/com/laptopstore/security/handler/ApiAccessDeniedHandler.java) dùng chung `ApiError` khi request bị từ chối ở filter. Giữ nguyên cookie, CSRF và header phục vụ xác thực. Lỗi trong tác vụ nền hoặc gửi thư sau commit cần xử lý tại chỗ.

## 6. Checklist trước khi bàn giao

- [ ] Cập nhật nhánh từ main sau khi PR #4 được merge. Dùng các lớp trong `com.laptopstore.common.exception`, gỡ bản sao ở `com.laptopstore.common`.
- [ ] Chạy ứng dụng và xác nhận không trùng bean hoặc trùng phương thức xử lý exception.
- [ ] Kiểm tra status HTTP, bốn trường JSON, tên trường frontend, dữ liệu sau commit hoặc rollback và trường hợp không đủ quyền.
- [ ] Bổ sung test theo [GlobalExceptionHandlerTest](../backend/src/test/java/com/laptopstore/common/exception/GlobalExceptionHandlerTest.java) và [ApiErrorTest](../backend/src/test/java/com/laptopstore/common/exception/ApiErrorTest.java). Thêm enum mới vào test kiểm tra mã trùng.
- [ ] Chạy kiểm thử tích hợp trên `laptop_store_test` theo [CI](../.github/workflows/ci.yml). Không chạy test ghi dữ liệu trên database demo.
- [ ] Cập nhật OpenAPI và thông báo các mã lỗi mới cho người làm frontend. Xem [phân công tích hợp](tv1-user-auth/PHOI-HOP.md).
