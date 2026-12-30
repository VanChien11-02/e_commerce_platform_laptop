# Nghiệm thu TV1 · Tài khoản và phiên đăng nhập

[Triển khai và demo](README.md) · [Bàn giao TV2–TV5](PHOI-HOP.md) · [Collection](../postman/TV1.postman_collection.json) · [Kiểm thử hợp đồng](../../backend/src/test/java/com/laptopstore/auth/Tv1AcceptanceIT.java)

## Nghiệm thu Docker cho issue 7

Ngày 30/12/2026, kiểm tra trên nhánh `feat/tv1-issue-7-module-access`, mã ứng dụng tại `a26cfc5`. Docker Compose dùng project, volume, cổng và mật khẩu thử riêng. Spring Boot kết nối PostgreSQL 17, Flyway áp dụng V1–V6. Các test tích hợp dùng DB riêng `laptop_store_test`. Các mục dưới Task 11 trở đi lưu kết quả lịch sử. Để chạy phiên bản hiện tại, xem [hướng dẫn TV1](README.md) và [ma trận module](../HUONG-DAN-TICH-HOP-API-FRONTEND.md#2-cấu-hình-module).

| Phạm vi | Kết quả local |
|---|---|
| Backend | Maven từ chối chạy khi thiếu `TEST_DB_URL`. Với DB thử, 215 unit test và 142 test tích hợp đạt, không bỏ qua ca nào. SQL smoke test đạt. |
| Frontend | 147/147 test đạt. TypeScript và Vite build thành công. Gói JS chính 746,07 kB sau minify, còn cảnh báo ngưỡng 500 kB. |
| Postman | Newman chạy đủ 11 bước, đạt 29/29 kiểm tra. Bước 10 dùng khách mới đủ điều kiện, nhận 204 rồi đọc lại đúng ID có `deletedAt`. Bước 11 khôi phục khách thử riêng theo `restoreEmail`. |

### Trình duyệt và quyền truy cập

Tạo lại riêng frontend và kiểm tra giá trị `VITE_REAL_MODULES` trong container ở từng lượt. Chromium gọi API qua Vite.

| Cấu hình | Kết quả quan sát |
|---|---|
| Bỏ biến | Container nhận `auth,user`. Khôi phục được phiên sau khi tải lại hồ sơ. Không hiện lối vào đơn hàng. Mở URL đơn trực tiếp báo chưa khả dụng. |
| Giá trị rỗng | Demo ẩn quên mật khẩu. Trang sản phẩm có giỏ và đánh giá mẫu, không gọi API nghiệp vụ thật. Trang chủ hiện mã LAP300 và thông tin COD/QR. Đã thêm sản phẩm vào giỏ và đặt thành công một đơn COD mẫu. |
| `auth,user,order` và `auth,user,order,review` | Khách đăng nhập trở về đúng `/orders?tab=mine`, tải lại được. Admin vào trang xử lý đơn qua menu. Truy cập sai vai trò hiện 403. Không gọi API đánh giá từ ID sản phẩm mẫu hay API thanh toán từ route bị khóa. |

Với `auth,user,order,review`, trang chủ ẩn mã LAP300 và thông tin COD/QR khi chưa mở checkout. Ảnh trên dữ liệu thử gồm [đơn hàng khách trên desktop](images/issue-7-orders.png) và [menu quản trị trên mobile](images/issue-7-admin-mobile.png). Task 7.3 đã kiểm tra riêng thao tác đánh giá từ đơn đã giao và chuyển tài khoản.

### Xác thực và ngưng tài khoản

- Đăng ký khách mới, sửa địa chỉ, tải lại để kiểm tra dữ liệu, đăng xuất rồi đăng nhập lại thành công.
- Khi tắt SMTP, yêu cầu hợp lệ nhận 503 `MAIL_SERVICE_UNAVAILABLE`. Giao diện giữ bước nhập email. Khi bật SMTP thử có xác thực và STARTTLS, ba bước nhận lần lượt 202, 204, 204. Dùng lại mã và quyền đặt lại đều nhận 400. Phiên cũ nhận 401. Đăng nhập bằng mật khẩu mới thành công. Không gửi thư qua Gmail.
- Dùng hai khách thử có dữ liệu đơn tạo trực tiếp trong DB cô lập. Cùng một đơn trả 200 cho chủ đơn và 403 cho khách khác. Admin thực hiện các thao tác dưới đây từ trang quản lý tài khoản.

| Dữ liệu khách | Kết quả |
|---|---|
| Có đơn đang xử lý | 409 `USER_HAS_PENDING_ORDERS`. Giao diện hiện lý do và phiên khách vẫn gọi được hồ sơ. |
| Đơn đã hủy, còn khoản chờ hoàn | 409 `USER_HAS_PENDING_REFUND`. Giao diện hiện lý do và phiên khách còn hiệu lực. |
| Sau khi đánh dấu khoản hoàn đã xử lý trong DB thử | Ngưng nhận 204, `deletedAt` có giá trị, phiên cũ nhận 401. Khôi phục nhận 204, `deletedAt` về null, phiên cũ vẫn nhận 401 và khách đăng nhập mới được. |

Việc tạo đơn và chuyển trạng thái hoàn tiền ở đây chỉ nhằm chuẩn bị dữ liệu kiểm tra điều kiện ngưng tài khoản. Luồng checkout và giao diện đối soát QR thuộc #9 và #11.

## Task 11 · Chuẩn hóa lỗi và kiểm tra mật khẩu trùng

Kiểm tra backend `9c12a0a` và frontend `6f264a7` trên `feature/tv1-backend`. Xem [hợp đồng lỗi](../HUONG-DAN-XU-LY-LOI-BACKEND.md) và [việc cần phối hợp](PHOI-HOP.md).

| Hạng mục | Kết quả |
|---|---|
| Trước thay đổi tại `4b6e9ae` | 47 unit test và 83 integration test backend, 81 test frontend. |
| Maven `-Pintegration clean verify` với PostgreSQL 17 riêng | 57/57 unit test và 84/84 integration test đạt. Không bỏ qua ca nào. Chạy thiếu `TEST_DB_URL` bị từ chối đúng dự kiến. Máy chạy JDK 24 với release 21, bản Docker dùng Java 21. |
| Frontend | 83/83 test và build đạt ở cả chế độ mock và `VITE_REAL_MODULES=auth,user`. Vite cảnh báo gói JS khoảng 738 kB sau minify. |
| Docker độc lập, SMTP tắt | Cả ba service healthy. Health qua Vite trả `UP`. OpenAPI có 14 thao tác TV1 ngoài health, `ApiError` đủ bốn trường. Flyway V1–V5 thành công. Smoke test SQL đạt và rollback. |
| Request qua Vite | JSON sai cú pháp trả 400 `MALFORMED_JSON`. Gửi thừa trường role lúc đăng ký trả 400 `VALIDATION_ERROR`. Đăng ký hợp lệ trả 201. |
| Phiên và mật khẩu qua Vite | Sai mật khẩu hiện tại trả 400 `WRONG_PASSWORD`. Mật khẩu trùng có khoảng trắng trả 400 `PASSWORD_SAME_AS_CURRENT`. Cả hai trả lỗi đúng trường. Đọc hồ sơ sau đó vẫn trả 200. Đổi thành công trả 204, JWT cũ nhận 401 `SESSION_REVOKED`. |

MockMvc kiểm tra lỗi MVC, lỗi nghiệp vụ của hai module giả lập, lỗi xác thực và rollback. Kiểm thử PostgreSQL xác nhận OTP sai vẫn được ghi nhận và quyền reset còn dùng được sau khi từ chối mật khẩu trùng. Giao diện có kiểm thử kết xuất React và hành vi mock. Lượt này chưa thao tác trực tiếp trên trình duyệt, chưa thử lại Gmail thật và chưa tích hợp nhánh TV4, TV5.

## Kết quả trước Task 11

Ngày 26/12/2026 (UTC+7), kiểm tra mã ứng dụng tại `b3e263d` trên nhánh `feature/tv1-backend`. **Đạt trong phạm vi TV1.** Các bài thử cần dịch vụ thật của TV2–TV5 còn chờ tích hợp ở mục 3. Xem [tổng quan triển khai](TRIEN-KHAI.md) và kiểm tra trạng thái [CI](../../.github/workflows/ci.yml) trên chính PR trước khi merge.

| Phạm vi | Cách kiểm tra | Kết quả |
|---|---|---|
| Java 21 và PostgreSQL 17 | `mvn -B -ntp -Pintegration clean verify` với database thử riêng | 36/36 unit test và 83/83 integration test đạt, không bỏ qua ca nào. |
| React | `npm test` và `npm run build` với mock mặc định và `VITE_REAL_MODULES=auth,user` | 81/81 ca đạt ở mỗi cấu hình. TypeScript và Vite build thành công. Vite cảnh báo gói JS chính khoảng 737 kB sau minify. |
| Cài mới bằng Docker | Kiểm tra Compose, Flyway, OpenAPI và `GET /api/v1/health` qua Vite | V1–V5 thành công, 21 bảng nghiệp vụ và 3 view, đủ 14 thao tác TV1 ngoài health. Vite nhận `UP`. |
| Dữ liệu | [Smoke test SQL](../../database/smoke-test.sql) trên database tạm đã chạy Flyway | Các kiểm tra đạt và giao dịch kết thúc bằng rollback. |
| Gmail thật | TV1 cấu hình hộp thư riêng và kiểm tra thủ công | TV1 xác nhận đã nhận được email OTP của LaptopStore. Không lưu ảnh hộp thư, địa chỉ gửi hoặc mã xác minh trong repo. |

Lượt chạy tự động dùng môi trường tách biệt với Gmail thật. Kết quả SMTP thử, trình duyệt và Postman dưới đây được ghi ở các mốc triển khai tương ứng.

## Task 10 · Kiểm thử riêng cho khôi phục mật khẩu

Trên máy phát triển, 43/43 ca Java đạt trong lượt chạy tập trung với PostgreSQL `laptop_store_test`. Gồm 12 ca [PasswordResetIT](../../backend/src/test/java/com/laptopstore/auth/PasswordResetIT.java), 5 ca cấu hình và giới hạn, 4 ca hợp đồng TV1 và 22 ca đăng ký. Các ca mới kiểm tra 14 thao tác OpenAPI, hai lượt xác minh và đặt lại đồng thời, hoàn tác khi thu hồi thất bại, mã hết hạn, lỗi gửi đến muộn và khôi phục tài khoản. Bộ gửi thử chỉ nhận thư trong bộ nhớ. Hai tệp Vitest cho khôi phục và phiên đạt 18/18 ca.

Lượt kiểm tra độc lập dùng backend đang chạy và máy chủ SMTP thử cô lập.

| Thử nghiệm | Kết quả |
|---|---|
| Nâng cấp V4 → V5 | Giữ nguyên khách hàng và phiên đăng nhập hiện có. |
| Cài mới trên PostgreSQL | Smoke SQL đạt. Có 21 bảng và 59 index, bỏ qua lịch sử Flyway. |
| OpenAPI | Xác nhận 14 thao tác TV1. |
| JavaMail qua STARTTLS, xác thực SMTP | Đặt lại mật khẩu cho cả CUSTOMER và ADMIN. Khi SMTP từ chối gửi, mã tương ứng mất hiệu lực. |
| Hai yêu cầu đồng thời | Hai lượt xác minh cùng OTP nhận 204 và 400. Hai lượt đặt mật khẩu bằng cùng quyền cũng nhận 204 và 400. |

Trên Chromium, đã thử nhập sai rồi nhập lại OTP, tải lại trang đặt mật khẩu, xác nhận lệch, dùng lại mật khẩu cũ và đăng nhập bằng mật khẩu mới. Khi mô phỏng phản hồi xác minh đến sau thao tác đổi email, giao diện giữ email mới. Khi quyền đặt lại hết hạn, người dùng có thể yêu cầu mã khác.

Bộ Postman giữ 11 yêu cầu cũ. Ba API mới được kiểm tra riêng theo [hướng dẫn khôi phục mật khẩu](README.md#4-khôi-phục-mật-khẩu-qua-gmail). Các số liệu V4 và 11 API ở mục 1–2 dưới đây ghi nhận trước Task 10.

## 1. Khởi động và dữ liệu

PostgreSQL 17.11, schema `public`. Số index gồm cả khóa chính, bỏ qua bảng `flyway_schema_history` và index của bảng đó.

| Giờ | Ca chạy | Kết quả |
|---|---|---|
| 09:12 | Nâng cấp V1 → V4 trên database thử bằng image cục bộ Task 08 với cùng các migration | Từ 18 bảng và 52 index lên 20 bảng và 57 index. Giữ 2/2 khách, 1/1 tài khoản bị khóa chuyển sang có `deleted_at`, 1/1 đơn vẫn liên kết đúng. Health trực tiếp UP, smoke SQL PASS. |
| 13:17 | Khởi động từ database trống với backend Docker Java 21 tại `8650861` | Flyway V1–V4 thành công. 20 bảng, 57 index, trong đó 37 index ngoài khóa chính. Hai CUSTOMER và một ADMIN mẫu đang hoạt động. Smoke SQL PASS. |
| 13:17 | `GET /v3/api-docs` trực tiếp | OpenAPI 3.1.0 có 11 thao tác TV1. Bốn POST auth không yêu cầu Bearer, bảy thao tác hồ sơ và quản trị có Bearer. Có header CSRF và cookie refresh theo từng thao tác. |
| Sau khi chạy Newman | Sao lưu bằng `pg_dump -Fc` và khôi phục sang database thử khác bằng `pg_restore` | Mã thoát 0. Cả hai bản đều có V1–V4, 20 bảng, 57 index, 10 người dùng, 12 phiên và 0 đơn. Số người dùng bao gồm dữ liệu thử phát sinh. |

Đếm lại trong psql trên database thử. Kiểm tra danh sách phiên bản Flyway và số dòng liên kết trước khi cho phép sử dụng bản nâng cấp.

```sql
SELECT count(*) AS tables
FROM pg_tables WHERE schemaname = 'public' AND tablename <> 'flyway_schema_history';
SELECT count(*) AS indexes, count(*) FILTER (WHERE NOT i.indisprimary) AS non_pk
FROM pg_index i JOIN pg_class t ON t.oid = i.indrelid
WHERE t.relnamespace = 'public'::regnamespace AND t.relname <> 'flyway_schema_history';
```

## 2. API và trình duyệt

Lần thử đầu gặp 403 do chưa đọc cookie từ header và trùng tên biến trong Newman. Lúc 13:21, Newman 6.2.3 chạy hai lượt sau khi sửa collection ở `c0d848b`, qua Vite trên API thật. Cả hai lượt đạt 29/29 kiểm tra. Bộ đếm bên ngoài Newman ban đầu chỉ tính 11 request đã lưu nên trả mã thoát 1. Lượt cuối trả mã thoát 0 sau khi sửa bộ đếm để tính cả 8 request hỗ trợ, tổng cộng 19 request mỗi lượt.

Lúc 13:30, chạy lại bản `446bd3f` qua Vite với `baseUrl` bắt buộc lấy từ môi trường thử. Newman đạt **30/30 kiểm tra** trên 11 request đã lưu và 8 request hỗ trợ, mã thoát 0. Bước 05 xác nhận địa chỉ đã lưu khi đăng ký trước khi bước 06 xóa địa chỉ. PostgreSQL ghi nhận đúng một khách vừa cập nhật có địa chỉ NULL và một khách thử riêng được khôi phục.

Đường dẫn trong bảng tính từ `/api/v1`.

| Bước | Thao tác | Kết quả quan sát |
|---|---|---|
| 01–03 | POST `/auth/register`, `/auth/login`, `/auth/refresh` | 201, 200, 200. Đúng CUSTOMER tạm và có cookie phiên. |
| 04–05 | POST `/auth/logout`, GET `/users/me` | Logout 204, phiên vừa thoát nhận 401, phiên đăng ký còn đọc được hồ sơ với 200. |
| 06–07 | PUT `/users/me`, PUT `/users/me/password` | 200 khi cập nhật tên và xóa địa chỉ, 204 khi đổi mật khẩu, JWT cũ nhận 401. |
| 08–09 | GET `/admin/users`, GET `/admin/users/{id}` | 200 và 200, ADMIN tìm và mở đúng khách tạm. |
| 10 | DELETE `/admin/users/{id}` | 503 `ACCOUNT_CHECK_UNAVAILABLE`, đọc lại thấy khách vẫn hoạt động. Chưa có kết quả ngừng thành công trên dịch vụ thật. |
| 11 | POST `/admin/users/{id}/restore` | 204 trên khách thử riêng đã có `deleted_at`. Xác nhận đúng một tài khoản được khôi phục. ADMIN đăng xuất 204. |

- **13:20 · API qua Vite.** Đạt 11/11 ca lỗi. Thiếu xác thực khi đọc hồ sơ, refresh sai và đăng nhập sai trả 401. Đăng ký và đăng xuất thiếu CSRF trả 403. Dữ liệu sửa hồ sơ và đổi mật khẩu sai trả 400. CUSTOMER gọi cả bốn API quản trị đều nhận 403. Thử thêm email trùng nhận 409. Đổi mật khẩu thành công trả 204, hai JWT cũ nhận 401 `SESSION_REVOKED`, mật khẩu cũ 401, mật khẩu mới 200, logout 204.
- **Khoảng 13:21–13:24 · Chromium 159.0.8154.6 và Edge 159.0.4402.78.** Đã thử sáu ô mật khẩu bằng bàn phím và chuột, kiểm tra hiện/ẩn độc lập và chiều rộng 390 px. Trang đăng nhập đã bỏ ghi chú cũ. Truy cập hồ sơ sau đăng nhập thành công, khách gọi API quản trị nhận 403. Đăng xuất một trình duyệt vẫn dùng được trình duyệt kia, PostgreSQL còn đúng một phiên hoạt động của A.
- **Kiểm tra riêng trên project dev `laptop-store`.** Sau khi khởi động lại, 3/3 tài khoản demo vẫn hoạt động. Giao diện `auth,user` tại `http://localhost:5173` hiển thị một nút mắt khi đăng nhập và hai nút khi đăng ký, không còn ghi chú cũ. `GET /api/v1/health` qua cổng 5173 trả UP. `GET /v3/api-docs` qua cổng 8080 có `bearerAuth`.
- **React trong Docker.** Vitest đạt 74/74 kiểm tra trong 8 tệp ở mỗi chế độ mặc định và `auth,user`. Cả hai bản build đạt. Vite cảnh báo kích thước gói khoảng 730 kB trước gzip.
- **13:26 · Java 21 trong Docker.** Lệnh `mvn -Pintegration verify` đạt 31/31 kiểm thử thường và 63/63 kiểm thử tích hợp, gồm ba ca `Tv1AcceptanceIT`. Không lỗi, không bỏ qua ca nào. Thời gian chạy 2 phút 49 giây. Kiểm thử bảo vệ database từ chối chạy khi thiếu `TEST_DB_URL`.
- **Java trên PostgreSQL.** `Tv1AcceptanceIT` đạt 3/3 khi chạy riêng. Kiểm thử đối chiếu method, body, schema phản hồi, quyền, cookie và CSRF, kiểm tra logout từng phiên, đổi mật khẩu và khôi phục cùng ID. Các ca ngừng 204 và chặn giao dịch 409 dùng bộ đọc trong kiểm thử cô lập.

## 3. Ma trận còn chờ

| Phối hợp | Điều kiện cần để đánh dấu đạt | Trạng thái |
|---|---|---|
| TV1, TV3, TV4 | Ngừng thật trả 204, mọi phiên cũ 401, email vẫn duy nhất. Khôi phục đúng ID, chỉ phiên đăng nhập mới hoạt động. | Đã kiểm tra các phần riêng. Chờ hai bộ đọc thật để chạy trọn luồng. |
| TV2 | A và B có giỏ riêng, B không đọc hoặc sửa giỏ A. ADMIN không được checkout (403). Thử cả hai thứ tự tranh chấp checkout với ngừng. | Chưa chạy trên API giỏ và checkout. |
| TV3 | B xem, hủy hay đánh giá đơn A nhận 403 hoặc 404, không lộ dữ liệu và không ghi thay đổi. | Chưa chạy trên API đơn và đánh giá. |
| TV4 | Đơn CANCELLED còn chờ hoàn chặn ngừng với 409. Sau hoàn và hết điều kiện chặn, ngừng trả 204. | Chưa chạy trên API thanh toán. |
| TV5 | Khách xem sản phẩm công khai. CUSTOMER nhập kho nhận 403. ADMIN nhập thành công, lịch sử kho đúng người. | Chưa chạy trên API danh mục và kho. |

Ghi thêm commit từng module, giờ, status và kết quả DB đã ẩn thông tin riêng khi chạy lại. Chỉ tích hợp qua PR sau khi CI đạt.

## 4. Tái kiểm thử và khôi phục

Dùng [project Compose thử riêng](README.md#3-chạy-postman-trên-database-thử-riêng). Chạy từ thư mục gốc với ba dịch vụ đã sẵn sàng. Tạo `laptop_store_test` đúng một lần trên project này. [IntegrationDatabase](../../backend/src/test/java/com/laptopstore/IntegrationDatabase.java) yêu cầu đúng tên database, URL không có tùy chọn và đủ ba biến. Mỗi nhóm kiểm thử dùng schema riêng.

```powershell
docker compose exec -T db createdb -U laptop_store laptop_store_test
docker compose exec -T backend sh -ec 'export TEST_DB_URL=jdbc:postgresql://db:5432/laptop_store_test TEST_DB_USERNAME=laptop_store TEST_DB_PASSWORD="$DB_PASSWORD" && mvn -B -ntp -Pintegration verify'
docker compose exec -T -e VITE_REAL_MODULES= frontend npm test
docker compose exec -T -e VITE_REAL_MODULES= frontend npm run build
docker compose exec -T -e VITE_REAL_MODULES=auth,user frontend npm test
docker compose exec -T -e VITE_REAL_MODULES=auth,user frontend npm run build
Get-Content -Raw -Encoding UTF8 database/smoke-test.sql | docker compose exec -T db psql -X -v ON_ERROR_STOP=1 -U laptop_store -d laptop_store
```

Kiểm tra mã thoát sau từng lệnh, số lượng và số ca bị bỏ qua trong Surefire và Failsafe. Smoke SQL rollback dữ liệu nhưng bộ đếm ID có thể tăng. Để thử lại hai hướng cài mới và nâng cấp, xem [UserMigrationIT](../../backend/src/test/java/com/laptopstore/user/UserMigrationIT.java).

**Khôi phục không ghi đè.** Trước khi thử nâng cấp, tạo bản sao cục bộ của database thử. Dừng ghi trong lúc đối chiếu. Lệnh sau lưu trong container DB và khôi phục sang database mới, giữ nguyên database nguồn. Dùng tên mới mỗi lượt. Tệp trong `/tmp` sẽ mất khi xóa container, vì vậy cần hoàn thành đối chiếu trước khi chạy `docker compose down`.

```powershell
$tag = [guid]::NewGuid().ToString('N')
$copy = "tv1_restore_$tag"
$backup = "/tmp/tv1_$tag.dump"
docker compose exec -T db pg_dump -U laptop_store -Fc -f $backup laptop_store
if ($LASTEXITCODE -ne 0) { throw 'Sao lưu thất bại' }
docker compose exec -T db createdb -U laptop_store $copy
if ($LASTEXITCODE -ne 0) { throw 'Không tạo được database mới' }
docker compose exec -T db pg_restore -U laptop_store --exit-on-error --no-owner -d $copy $backup
if ($LASTEXITCODE -ne 0) { throw 'Khôi phục thất bại' }
docker compose exec -T db psql -X -U laptop_store -d $copy -c "SELECT version, success FROM flyway_schema_history ORDER BY installed_rank"
```

Kiểm tra lại số bảng, index, khách và liên kết đơn trên bản sao. Muốn chạy ứng dụng với bản sao, dùng [backend trực tiếp](../KHOI-DONG-DU-AN.md) với `DB_URL` trỏ tới cổng PostgreSQL của project thử và tên trong `$copy`. Không đưa dump, log thô, mật khẩu hoặc token vào Git. Nếu Flyway báo sai checksum, đối chiếu lại bản migration gốc với TV4 trước khi chạy tiếp.
