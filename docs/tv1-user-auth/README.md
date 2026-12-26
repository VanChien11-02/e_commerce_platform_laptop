# Chạy và demo tài khoản TV1

[Bàn giao TV2–TV5](PHOI-HOP.md) · [Kết quả kiểm thử](NGHIEM-THU.md) · [Hợp đồng 11 API](../HUONG-DAN-TICH-HOP-API-FRONTEND.md) · [Postman](../postman/TV1.postman_collection.json)

React mặc định dùng dữ liệu mẫu. Để thử đăng ký, phiên đăng nhập, hồ sơ và quản lý tài khoản trên PostgreSQL, bật đồng thời `auth,user`. **Ngừng một khách đang hoạt động hiện trả 503** khi chưa xác minh được đơn và khoản hoàn. Các bước bên dưới dùng máy cá nhân. OTP qua email thuộc Task 10, chờ xác nhận sau khi xem xét Task 09.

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

Máy mới sẽ có V1–V4 thành công, 2 CUSTOMER và 1 ADMIN. Khi khởi động lại, khóa ký tạm của `dev` thay đổi. Phiên còn hạn có thể refresh. Xem [cấu hình khóa và cookie khi triển khai](../HUONG-DAN-TICH-HOP-API-FRONTEND.md) trước khi dùng môi trường khác. Không đưa profile thử hoặc mật khẩu demo lên máy chủ thật.

## 2. Demo hai phiên độc lập

1. Dùng hai trình duyệt hoặc hai hồ sơ có kho cookie riêng, cùng mở `http://localhost:5173`. Hai tab của cùng hồ sơ dùng chung cookie.
2. Tại [đăng ký](http://localhost:5173/register), tạo một khách tạm với email mới, số điện thoại 9–20 chữ số. Thử xác nhận sai rồi sửa lại. Tại [đăng nhập](http://localhost:5173/login) ở trình duyệt thứ hai, thử sai mật khẩu rồi đăng nhập cùng khách. Mỗi ô mật khẩu mặc định che. Dùng Tab rồi Enter hoặc Space trên nút mắt, kiểm tra chỉ một ô đổi trạng thái, dữ liệu và lỗi nhập vẫn còn.
3. Đăng xuất ở trình duyệt thứ nhất. Trình duyệt thứ hai vẫn đọc và sửa được [hồ sơ](http://localhost:5173/profile). Đăng nhập lại ở trình duyệt thứ nhất và kiểm tra thay đổi. Đổi mật khẩu của khách tạm ở trình duyệt thứ hai. Tải lại hồ sơ ở cả hai nơi, đăng nhập lại bằng mật khẩu mới. Mật khẩu cũ phải bị từ chối.
4. Khách không được vào [quản lý tài khoản](http://localhost:5173/admin/users). Đăng nhập ADMIN, tìm khách tạm, xem chi tiết rồi thử ngừng. Khi báo chưa kiểm tra được giao dịch, tải lại để xác nhận khách vẫn hoạt động. Dùng dữ liệu riêng ở mục 3 để thử khôi phục.

Không dùng ID PostgreSQL cho giỏ hàng hoặc đơn mẫu. Muốn diễn tập bán hàng bằng dữ liệu mẫu, bỏ `VITE_REAL_MODULES` ở nơi đã đặt và tạo lại frontend bằng `docker compose up -d --no-deps frontend`. Dừng bằng `docker compose down` để giữ volume. Đóng cửa sổ PowerShell sau buổi thử.

## 3. Chạy Postman trên database thử riêng

Mở PowerShell **mới**, chọn project Compose riêng và cổng trống trước khi chạy lại mục 1 trong cùng cửa sổ. Các lệnh Compose tiếp theo trong cửa sổ này sẽ dùng project vừa chọn.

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

Script chuẩn bị gọi riêng `GET /health` để lấy cookie CSRF, sau đó tự cập nhật header từ cookie mới. Các bước 01–07 tạo khách ngẫu nhiên, dùng hai phiên, kiểm tra hồ sơ và đổi mật khẩu. Bước 08 đăng nhập ADMIN trước khi tìm kiếm. Bước 09 xác nhận đúng khách vừa tạo. Bước 10 mong đợi 503 và kiểm tra lại trạng thái. Bước 11 tìm đúng khách đã ngừng theo `restoreEmail`, khôi phục, kiểm tra lại rồi đăng xuất ADMIN.

ID, token và mật khẩu khách tạm chỉ phục vụ lượt chạy. Không đồng bộ, xuất môi trường, cookie hoặc báo cáo thô. Xem [OpenAPI trên cổng thử](http://127.0.0.1:18080/v3/api-docs) để đối chiếu. Khi cần làm lại từ đầu, dừng project thử bằng `docker compose down`, tạo tên project mới và lặp lại mục 1. Volume cũ vẫn còn. Xem [khôi phục bản sao và tái kiểm thử](NGHIEM-THU.md) nếu cần giữ dữ liệu cũ.
