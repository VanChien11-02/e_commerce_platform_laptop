# TV2 · Review quản trị voucher

> Báo cáo increment tại thời điểm triển khai. Xem [bàn giao TV2 hiện tại](../tv2-handoff/README.md) và [hợp đồng API đã cập nhật](../tv2-handoff/API.md) để dùng đúng luồng/DTO mới nhất; các số kiểm thử bên dưới là lịch sử của increment này.

Phạm vi đầu tiên của issue #9: danh sách, tạo, sửa và đặt trạng thái voucher qua API thật. Không đổi schema/migration và không thay snapshot của đơn cũ.

## Chạy bằng Docker

Mở Docker Desktop. Tại thư mục có `compose.yaml`, đặt môi trường trước khi tạo dịch vụ. Ba mật khẩu thử phải khác nhau, ít nhất 8 ký tự và tối đa 72 byte UTF-8. Không đưa chúng vào Git.

```powershell
$env:VITE_REAL_MODULES='auth,user,voucher'
$env:SPRING_PROFILES_ACTIVE='dev,demo'
$env:DEMO_ADMIN_PASSWORD='<mật khẩu admin thử>'
$env:DEMO_CUSTOMER_A_PASSWORD='<mật khẩu khách A thử>'
$env:DEMO_CUSTOMER_B_PASSWORD='<mật khẩu khách B thử>'
docker compose up -d --build --wait
```

Mở `http://localhost:5173/admin/vouchers`, đăng nhập `admin@example.test`. Dùng `customer-a@example.test` để kiểm tra 403. Initializer chỉ tạo email chưa tồn tại; đổi biến môi trường không đổi mật khẩu tài khoản đã có.

Chỉ bật `auth,user` thì voucher vẫn bị ẩn/chặn. Giá trị rỗng vẫn là demo. API voucher thật yêu cầu auth thật; `voucher` đơn lẻ không mở menu/URL trên nhánh main hiện tại.

## Kịch bản review

1. Tạo `LAP300`, loại giảm tiền, giá trị `300000`, đơn tối thiểu `15000000`, hiệu lực theo giờ Việt Nam. Mỗi giới hạn lượt có thể bỏ trống để không giới hạn.
2. Tải lại: voucher vẫn có trong danh sách PostgreSQL.
3. Sửa thành 10%, trần `500000`, lưu và tải lại. Hai mốc hiệu lực không đổi nếu chỉ sửa ưu đãi; độ chính xác thời gian từ API được giữ lại.
4. Tắt mã và tải lại. API PATCH gửi lại `{ "active": false }` vẫn giữ trạng thái tắt, không đảo về bật.
5. Tạo mã trùng, nhập phần trăm `101`, số lẻ, hoặc kết thúc trước bắt đầu. Lỗi hiện trong biểu mẫu; dữ liệu cũ không đổi.
6. Khách hàng mở URL quản trị nhận 403. Gọi API ghi thiếu CSRF cũng nhận 403 với mã riêng.

![Danh sách voucher thật](images/voucher-admin-desktop.png)

![Biểu mẫu mobile và lỗi từng trường](images/voucher-admin-mobile.png)

## Bốn API

Tất cả dùng tiền tố `/api/v1`, Bearer ADMIN. Thao tác ghi cần cookie `XSRF-TOKEN` và header `X-XSRF-TOKEN` tương ứng. Có thể lấy cookie bằng `GET /api/v1/health`. Swagger: `/swagger-ui/index.html` khi `API_DOCS_ENABLED=true`.

| Phương thức | Đường dẫn | Thành công |
| --- | --- | --- |
| GET | `/admin/vouchers` | 200, mảng theo ID giảm dần |
| POST | `/admin/vouchers` | 201, đối tượng vừa lưu |
| PUT | `/admin/vouchers/{id}` | 200, đối tượng đã thay cấu hình |
| PATCH | `/admin/vouchers/{id}/active` | 200, trạng thái được đặt rõ ràng |

Ví dụ body tạo/sửa, thời gian minh họa cần thay cho buổi review:

```json
{
  "code": "LAP300",
  "discountType": "FIXED",
  "discountValue": 300000,
  "maxDiscount": null,
  "minOrderSubtotal": 15000000,
  "usageLimit": 50,
  "usageLimitPerUser": 2,
  "startsAt": "2027-01-01T08:00:00+07:00",
  "endsAt": "2027-02-01T08:00:00+07:00",
  "active": true
}
```

Response có các trường trên cùng `id`, `usageCount`. Không gửi `id`, `title`, `adminId` trong body; server từ chối trường lạ. Code được trim và viết hoa. UI không còn ô mô tả vì schema chưa có title. Tiền là số nguyên VND không vượt `9007199254740991`; giới hạn lượt là số nguyên dương hoặc null. PERCENTAGE từ 1–100, trần tùy chọn; FIXED yêu cầu trần null.

Lỗi dùng `{status,code,message,fieldErrors}`: 400 `VALIDATION_ERROR`, 404 `VOUCHER_NOT_FOUND`, 409 `VOUCHER_CODE_EXISTS` với `fieldErrors.code`. Các mã xác thực, quyền và CSRF do hạ tầng chung xử lý.

`usageCount` đọc từ đơn, loại CANCELLED/RETURNED và QR PENDING đã hết hạn giữ, cùng quy tắc `voucher_discount`. Admin đổi voucher không sửa mã hoặc số giảm đã chụp trên đơn. Không thêm bộ đếm sử dụng.

## Kiểm thử tự động

Frontend:

```powershell
Set-Location frontend
npm.cmd ci
npm.cmd test
npm.cmd run build
```

Với Node 25.9 trên Windows, Web Storage thử nghiệm tạo localStorage chưa đầy đủ; đặt `$env:NODE_OPTIONS='--no-experimental-webstorage'` khi chạy Vitest. Docker dùng Node 22 nên không cần bước này. Không lưu biến này vào cấu hình ứng dụng.

Backend dùng PostgreSQL 17 và database thử riêng `laptop_store_test`:

```powershell
$env:TEST_DB_URL='jdbc:postgresql://127.0.0.1:5433/laptop_store_test'
$env:TEST_DB_USERNAME='laptop_store'
$env:TEST_DB_PASSWORD='<mật khẩu DB test>'
Set-Location backend
.\mvnw.cmd -B -ntp -Pintegration verify
```

Test tạo schema riêng, không dùng database demo. Database cần locale hỗ trợ chuyển chữ hoa/thường Unicode để test tìm tên tiếng Việt của module user chạy đúng; locale C thuần trên Windows không có tính chất này.

## Phối hợp PR #13

Nhánh này tách từ main `436727a`. Main chặn trang admin ngoài users trong `app/routes.tsx` và lọc menu trong `AdminLayout.tsx`. Thay đổi hai chỗ này chỉ thêm điều kiện `canOpenVoucherAdmin()` cho voucher, giữ phần khác nguyên trạng.

Nếu #13 merge trước, chuyển điều kiện voucher vào `shared/auth/moduleAccess.ts` của TV1: tính năng voucher mở khi `auth`, `user`, `voucher` đều thật. Giữ kiểm thử cả menu và URL; không chỉ thêm tên cờ. Có thể giữ helper hiện tại làm đầu mối hoặc thay bằng policy chung sau khi đồng bộ nhánh.

## Kết quả tại máy phát triển

- Frontend: 117 test đạt, TypeScript/Vite build đạt. Còn cảnh báo gói JS chính khoảng 746 kB vượt mốc 500 kB.
- Chromium: tạo 201, tải lại còn dữ liệu, sửa 200, tắt 200, tải lại vẫn tắt, trùng mã 409 và lỗi ô code; mobile 390px không tràn ngang; form chặn 101%; CUSTOMER nhận 403. Không ghi nhận page error trong kịch bản này.
- PostgreSQL chạy cục bộ, phiên bản 17.6. Docker Desktop tại máy lỗi Inference manager nên chưa chạy lại Docker Compose trong lần bàn giao này.
- Maven `-Pintegration verify`: 215 unit test và 149 test tích hợp đạt, không bỏ qua; riêng voucher có 7 test tích hợp gồm hai request tranh cùng mã và kiểm tra snapshot đơn cũ.
- SQL smoke trên database riêng sau V1–V6 đạt, toàn bộ dữ liệu smoke rollback.
- Review độc lập: không có lỗi Critical; lỗi Important về mất phần giây khi sửa đã được thêm test hồi quy và sửa. Bộ test cuối cùng bao gồm cửa sổ hiệu lực ở độ chính xác microsecond.
