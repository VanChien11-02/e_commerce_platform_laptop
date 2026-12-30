# Chạy và demo tài khoản TV1

**Task 11.** Xem [quy ước xử lý lỗi](../HUONG-DAN-XU-LY-LOI-BACKEND.md). Khi thử đổi mật khẩu, nhập đúng mật khẩu hiện tại rồi dùng lại chính mật khẩu đó ở ô mới, có thể thêm khoảng trắng hai đầu. Lỗi xuất hiện dưới ô mật khẩu mới và các phiên vẫn hoạt động. Thử lại với mật khẩu khác để kiểm tra thu hồi phiên. Nếu dùng OTP, bạn có thể sửa mật khẩu mới mà không phải xin lại mã khi quyền đặt lại còn hiệu lực.

[Tổng quan triển khai](TRIEN-KHAI.md) · [Bàn giao TV2–TV5](PHOI-HOP.md) · [Kết quả kiểm thử](NGHIEM-THU.md) · [Hợp đồng 14 API](../HUONG-DAN-TICH-HOP-API-FRONTEND.md) · [Postman 11 yêu cầu](../postman/TV1.postman_collection.json)

React mặc định dùng API tài khoản thật (`auth,user`). Có thể thử đăng ký, phiên, hồ sơ và quản lý tài khoản trên PostgreSQL mà không cần bật đơn hàng hoặc thanh toán. Khi ngừng khách, backend luôn kiểm tra [đơn đang xử lý và khoản chờ hoàn](PHOI-HOP.md#điều-kiện-ngừng-khách-hàng). Mục 4 hướng dẫn bật gửi thư cho ba API khôi phục mật khẩu. Bộ Postman chạy được khi tắt email.

## 1. Khởi động Docker

Mở Docker Desktop và PowerShell tại thư mục chứa [compose.yaml](../../compose.yaml). Dùng cửa sổ mới để giới hạn thời gian giữ biến môi trường. Muốn giữ nguyên cấu hình một máy đã có sẵn ba biến mật khẩu, bỏ qua vòng lặp nhập lại.

```powershell
$env:SPRING_PROFILES_ACTIVE = 'dev,demo'
$env:VITE_REAL_MODULES = 'auth,user'
foreach ($key in 'DEMO_CUSTOMER_A_PASSWORD','DEMO_CUSTOMER_B_PASSWORD','DEMO_ADMIN_PASSWORD') {
    $secret = Read-Host "Nhập $key" -AsSecureString
    [Environment]::SetEnvironmentVariable($key, [PSCredential]::new($key, $secret).GetNetworkCredential().Password, 'Process')
}
docker compose config --quiet
docker compose up -d --build --wait --wait-timeout 300
docker compose ps
```

| Tài khoản cục bộ | Vai trò | Biến mật khẩu |
|---|---|---|
| customer-a@example.test | CUSTOMER | `DEMO_CUSTOMER_A_PASSWORD` |
| customer-b@example.test | CUSTOMER | `DEMO_CUSTOMER_B_PASSWORD` |
| admin@example.test | ADMIN | `DEMO_ADMIN_PASSWORD` |

Chọn ba mật khẩu thử khác nhau sau khi bỏ khoảng trắng hai đầu, mỗi mật khẩu từ 8 ký tự Unicode đến 72 byte UTF-8. Lưu riêng trên máy, tránh in cấu hình Compose đã nội suy. Backend chỉ tạo bộ tài khoản khi có đúng hai profile `dev,demo`. [Bộ khởi tạo](../../backend/src/main/java/com/laptopstore/user/service/DemoAccountService.java) bỏ qua email đã tồn tại, giữ nguyên mật khẩu, vai trò và trạng thái. Đổi biến môi trường không đặt lại mật khẩu. Chỉ dùng `dev` nếu muốn bỏ bước tạo tài khoản.

Kiểm tra [API trực tiếp](http://localhost:8080/api/v1/health) và [qua Vite](http://localhost:5173/api/v1/health) đều trả `{"status":"UP"}`. Nếu đã đổi cổng, thay theo [hướng dẫn Docker](../DOCKER.md). Kiểm tra riêng PostgreSQL vì health chỉ xác nhận tiến trình API.

```powershell
docker compose exec db psql -X -U laptop_store -d laptop_store -c "SELECT version, success FROM flyway_schema_history ORDER BY installed_rank"
docker compose exec db psql -X -U laptop_store -d laptop_store -c "SELECT role, count(*) FROM users WHERE email IN ('customer-a@example.test','customer-b@example.test','admin@example.test') AND deleted_at IS NULL GROUP BY role"
```

Máy mới sẽ có V1–V6 thành công, 2 CUSTOMER và 1 ADMIN. Khi khởi động lại, khóa ký tạm của `dev` thay đổi. Phiên còn hạn có thể refresh. Xem [cấu hình khóa và cookie khi triển khai](../HUONG-DAN-TICH-HOP-API-FRONTEND.md) trước khi dùng môi trường khác. Không đưa profile thử hoặc mật khẩu demo lên máy chủ thật.

## 2. Demo hai phiên độc lập

1. Dùng hai trình duyệt hoặc hai hồ sơ có kho cookie riêng, cùng mở `http://localhost:5173`. Hai tab của cùng hồ sơ dùng chung cookie.
2. Tại [đăng ký](http://localhost:5173/register), tạo một khách tạm với email mới, số điện thoại 9–20 chữ số. Thử xác nhận sai rồi sửa lại. Tại [đăng nhập](http://localhost:5173/login) ở trình duyệt thứ hai, thử sai mật khẩu rồi đăng nhập cùng khách. Mỗi ô mật khẩu mặc định che. Dùng Tab rồi Enter hoặc Space trên nút mắt, kiểm tra chỉ một ô đổi trạng thái, dữ liệu và lỗi nhập vẫn còn.
3. Đăng xuất ở trình duyệt thứ nhất. Trình duyệt thứ hai vẫn đọc và sửa được [hồ sơ](http://localhost:5173/profile). Đăng nhập lại ở trình duyệt thứ nhất và kiểm tra thay đổi. Đổi mật khẩu của khách tạm ở trình duyệt thứ hai. Tải lại hồ sơ ở cả hai nơi, đăng nhập lại bằng mật khẩu mới. Mật khẩu cũ phải bị từ chối.
4. Khách không được vào [quản lý tài khoản](http://localhost:5173/admin/users). Giữ một phiên khách tạm đang mở. Ở trình duyệt khác, đăng nhập ADMIN rồi ngừng khách này khi không còn giao dịch vướng mắc. Kiểm tra phản hồi 204 và phiên khách mất hiệu lực. Khôi phục tài khoản rồi thử lại, khách phải đăng nhập mới.
5. Với khách thử còn đơn đang xử lý hoặc chỉ còn khoản chờ hoàn, kiểm tra 409 và thông báo tương ứng. Nếu bộ kiểm tra không khả dụng, API trả 503. Cả hai trường hợp phải giữ nguyên tài khoản và phiên.

Để đổi chế độ, bỏ biến ở mục 1 bằng `Remove-Item Env:VITE_REAL_MODULES -ErrorAction SilentlyContinue` trong cửa sổ PowerShell thử. Chọn một dòng trong file môi trường Compose rồi [tạo lại frontend](../DOCKER.md#chọn-chế-độ-frontend) và tải lại trang.

- `VITE_REAL_MODULES=auth,user,order` mở đơn thật. Thêm `,review` để thử đánh giá từ đơn.
- `VITE_REAL_MODULES=` chạy demo bán hàng bằng ID mẫu. Bỏ dòng này để trở về mặc định.

Profile `dev,demo` chỉ tạo tài khoản backend. Không dùng ID PostgreSQL cho giỏ hoặc đơn mẫu. Dừng bằng `docker compose down` để giữ volume. Đóng cửa sổ PowerShell sau buổi thử.

## 3. Chạy Postman trên database thử riêng

Mở PowerShell **mới**, chọn project Compose riêng và cổng trống trước khi chạy lại mục 1 trong cùng cửa sổ. Các lệnh Compose tiếp theo trong cửa sổ này sẽ dùng project vừa chọn. Dùng file môi trường thử riêng qua `COMPOSE_ENV_FILES` và giữ `MAIL_ENABLED=false` khi chạy collection.

```powershell
$env:COMPOSE_PROJECT_NAME = 'tv1-test-' + [guid]::NewGuid().ToString('N')
$env:LAPTOP_API_PORT = '18080'
$env:LAPTOP_WEB_PORT = '15173'
$env:LAPTOP_DB_PORT = '15433'
```

Sau khi chạy mục 1, kiểm tra `docker compose ps` đúng project và cổng 18080. Tạo một khách đã ngừng để thử khôi phục, chỉ trên database này. Giá trị `fixture` là chuỗi đánh dấu thay cho hash, tài khoản này không dùng để đăng nhập. Chạy lại đoạn này trước mỗi lượt để có email mới.

```powershell
if ($env:COMPOSE_PROJECT_NAME -notmatch '^tv1-test-[a-f0-9]{32}$') { throw 'Cần project thử riêng' }
$fixture = "tv1-restore-$([guid]::NewGuid())@example.org"
docker compose exec -T db psql -X -v ON_ERROR_STOP=1 -U laptop_store -d laptop_store -c "INSERT INTO users(email,full_name,password_hash,deleted_at) VALUES ('$fixture','TV1 restore','fixture',now())"
if ($LASTEXITCODE -ne 0) { throw 'Không tạo được khách thử' }
$fixture
```

Nhập [collection TV1](../postman/TV1.postman_collection.json) vào Postman. Chọn môi trường chỉ lưu cục bộ với `baseUrl` bằng `http://127.0.0.1:15173/api/v1` qua Vite hoặc `http://127.0.0.1:18080/api/v1` trực tiếp, `adminEmail` bằng `admin@example.test`, `adminPassword` lấy từ mật khẩu ADMIN của project thử và `restoreEmail` bằng email vừa in. Bật cookie, dùng kho cookie sạch và chạy cả bộ theo thứ tự 01–11 trong Collection Runner.

Script chuẩn bị gọi riêng `GET /health` để lấy cookie CSRF, sau đó tự cập nhật header từ cookie mới. Các bước 01–07 tạo khách ngẫu nhiên, dùng hai phiên, kiểm tra hồ sơ và đổi mật khẩu. Bước 08 đăng nhập ADMIN trước khi tìm kiếm. Bước 09 xác nhận đúng khách vừa tạo. Bước 10 chỉ ngừng khách tạm vừa tạo, kiểm tra 204 rồi đọc lại để xác nhận `deletedAt` đã có giá trị. Bước 11 tìm đúng khách đã ngừng theo `restoreEmail`, khôi phục, kiểm tra lại rồi đăng xuất ADMIN.

ID, token và mật khẩu khách tạm chỉ phục vụ lượt chạy. Không đồng bộ, xuất môi trường, cookie hoặc báo cáo thô. Xem [OpenAPI trên cổng thử](http://127.0.0.1:18080/v3/api-docs) để đối chiếu. Khi cần làm lại từ đầu, dừng project thử bằng `docker compose down`, tạo tên project mới và lặp lại mục 1. Volume cũ vẫn còn. Xem [khôi phục bản sao và tái kiểm thử](NGHIEM-THU.md) nếu cần giữ dữ liệu cũ.

## 4. Khôi phục mật khẩu qua Gmail

**Mặc định tắt gửi thư.** Chế độ mock ẩn liên kết. Với API thật và `MAIL_ENABLED=false`, ba POST khôi phục trả 503 cho yêu cầu hợp lệ. Đăng ký không yêu cầu OTP. Tài khoản CUSTOMER và ADMIN đang hoạt động dùng chung quy trình. Ba địa chỉ demo `@example.test` không nhận thư thật.

### Cấu hình

Khi nghiệm thu #7, dùng máy chủ SMTP thử có xác thực và STARTTLS, tài khoản và khóa thử riêng. Đặt `MAIL_HOST`, `MAIL_PORT` và thông tin đăng nhập theo máy chủ thử. Không dùng hộp thư cá nhân.

Nếu cần thử Gmail riêng ngoài đợt nghiệm thu, chuẩn bị hộp thư dành cho LaptopStore. Bật xác minh hai bước rồi tạo [mật khẩu ứng dụng theo hướng dẫn Google](https://support.google.com/accounts/answer/185833?hl=vi) nếu tài khoản hỗ trợ. Không đưa mật khẩu đăng nhập Gmail vào ứng dụng. Cấu hình ở môi trường backend hoặc Compose, xem [biến mẫu](../../.env.example). Giữ bí mật ngoài Git, log, biến `VITE_*` và ảnh chụp. Khi dùng Compose, chỉ chạy `docker compose config --quiet` để kiểm tra cú pháp.

| Biến | Cách đặt |
|---|---|
| `MAIL_ENABLED` | Chỉ chuyển từ `false` sang `true` sau khi điền đủ cấu hình. |
| `MAIL_HOST`, `MAIL_PORT` | Mặc định `smtp.gmail.com`, `587`. Bắt buộc xác thực SMTP và STARTTLS có kiểm tra tên máy chủ. Mỗi lần kết nối, đọc và ghi có thời hạn 5 giây. |
| `MAIL_USERNAME`, `MAIL_PASSWORD` | Email gửi và mật khẩu ứng dụng. |
| `MAIL_FROM_NAME` | Tên hiển thị mặc định `LaptopStore`. |
| `OTP_SECRET_KEY` | Khóa ngẫu nhiên độc lập với SMTP và JWT. Dùng Base64 chuẩn của ít nhất 32 byte, giữ ổn định giữa lần khởi động và các máy chủ. |

Ví dụ PowerShell cho Gmail tạo khóa trong tiến trình hiện tại, không in giá trị. Chỉ tạo khi chưa có khóa. Đổi khóa làm các OTP cũ không còn xác minh được.

```powershell
$bytes = New-Object byte[] 32
$rng = [System.Security.Cryptography.RandomNumberGenerator]::Create()
try { $rng.GetBytes($bytes) } finally { $rng.Dispose() }
$env:OTP_SECRET_KEY = [Convert]::ToBase64String($bytes)
[Array]::Clear($bytes, 0, $bytes.Length)
$env:MAIL_USERNAME = Read-Host 'Email gửi của LaptopStore'
$secret = Read-Host 'Mật khẩu ứng dụng Gmail' -AsSecureString
$env:MAIL_PASSWORD = [PSCredential]::new('smtp', $secret).GetNetworkCredential().Password
$env:MAIL_ENABLED = 'true'
$env:VITE_REAL_MODULES = 'auth,user'
docker compose config --quiet
docker compose up -d --build --wait backend frontend
```

Thiếu cấu hình bắt buộc khi bật sẽ chặn khởi động. Backend chỉ liên hệ SMTP khi có thư cần gửi. Health UP chưa chứng minh gửi thư thành công. Nếu muốn tắt, đặt `MAIL_ENABLED=false` và tạo lại dịch vụ backend.

### Thử ba bước

1. Chỉ thử gửi thật với email do người thử kiểm soát và đã đăng ký. Tại [đăng nhập](http://localhost:5173/login), chọn **Quên mật khẩu?** rồi gửi yêu cầu. HTTP 202 xác nhận đã nhận yêu cầu. Email lạ, đã ngừng, đang chờ hoặc vượt giới hạn tài khoản vẫn nhận thông báo chung.
2. Nhập hoặc dán đủ sáu chữ số, giữ cả số 0 ở đầu. Mã có hạn 5 phút, sai 5 lần thì mất hiệu lực. Mỗi lần gửi mới thay mã cũ. Có thể đổi email hoặc yêu cầu gửi lại sau 60 giây. Giới hạn 5 lần gửi trong 15 phút cho mỗi tài khoản. Khi đã xác minh, yêu cầu gửi mới không thay quyền đặt lại còn hạn.
3. Tải lại trang sau khi xác minh, nhập mật khẩu mới và xác nhận trong cùng tab. Kiểm tra hai nút mắt độc lập. Thử lại khi mật khẩu mới trùng mật khẩu hiện tại. Mật khẩu được bỏ khoảng trắng hai đầu, tối thiểu 8 ký tự Unicode và tối đa 72 byte UTF-8. Thành công sẽ quay lại đăng nhập, thu hồi mọi phiên của tài khoản và gửi thư thông báo không chứa mật khẩu hay OTP.

### Giới hạn vận hành

- Mỗi tiến trình nhận tối đa 30 yêu cầu gửi mã hợp lệ trong 15 phút cho mỗi địa chỉ kết nối, kể cả email lạ. Bộ nhớ giữ tối đa 10.000 địa chỉ. Khi đầy, địa chỉ mới nhận 429 cho đến khi có chỗ trống. Khởi động lại làm mất bộ đếm IP. Sau Vite hoặc reverse proxy, nhiều khách có thể chia sẻ một hạn mức vì backend không tự tin cậy header do khách cung cấp.
- Gửi sau khi giao dịch đã hoàn tất, bằng 2–4 luồng và hàng đợi 32 tác vụ. Khi lỗi SMTP hoặc hàng đợi đầy, mã của lượt gửi đó bị hủy nếu còn chờ. Số lượt vẫn được tính, chờ 60 giây từ lần yêu cầu trước khi thử lại. Không tự gửi lại. Việc đổi mật khẩu đã hoàn tất vẫn có hiệu lực nếu thư báo lỗi.
- Trong đợt thử trước, TV1 đã nhận email OTP qua Gmail thật. Mỗi máy muốn gửi thư cần cấu hình riêng. Xem [hợp đồng API và cookie](../HUONG-DAN-TICH-HOP-API-FRONTEND.md) và [kết quả kiểm thử](NGHIEM-THU.md).
