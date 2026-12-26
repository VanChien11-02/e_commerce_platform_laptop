# Chạy dự án và bắt đầu viết code

**Cách nhanh nhất cho cả nhóm** là mở Docker Desktop và chạy `docker compose up -d --build --wait` ở thư mục gốc. Xem [hướng dẫn Docker](DOCKER.md), sau đó chuyển thẳng đến mục 4 để nhận phần việc. Các bước 1–3 bên dưới dành cho người muốn cài và chạy trực tiếp trên máy.

Dùng JDK 21, Node.js 22.12+ (nên dùng Node 24), npm và PostgreSQL 15 trở lên. Maven Wrapper trong `backend/` tải Maven ở lần chạy đầu. Mọi lệnh bên dưới chạy từ thư mục gốc trong PowerShell, trừ khi đã chuyển thư mục.

## 1. Chuẩn bị PostgreSQL riêng cho từng người

Dùng một database trống dành riêng cho ứng dụng. Nếu đã có database trống và tài khoản có quyền tạo bảng, dùng thông tin đó ở bước 2. Nếu cần tạo mới, vào `psql -U postgres -d postgres` rồi chạy một lần các lệnh sau. Nhập mật khẩu mới khi psql hỏi.

```sql
CREATE ROLE laptop_store LOGIN;
\password laptop_store
CREATE DATABASE laptop_store OWNER laptop_store;
```

Lệnh `\password` thuộc psql. Trong pgAdmin, tạo login và database bằng giao diện, đặt login làm chủ database.

**Để Flyway khởi tạo database của ứng dụng.** Không nạp trước `database/schema.sql` vào database này. Nếu đã chạy SQL thủ công, giữ nguyên database cũ và dùng một database trống khác. Khi khởi động, Spring Boot áp dụng các [migration V1–V5](../backend/src/main/resources/db/migration/) còn thiếu và ghi nhận phiên bản trong `flyway_schema_history`. [Gửi OTP qua email](tv1-user-auth/README.md#4-khôi-phục-mật-khẩu-qua-gmail) mặc định tắt.

## 2. Chạy backend

Trong cửa sổ PowerShell thứ nhất, đặt biến môi trường cho phiên làm việc. Mật khẩu được nhập ở hộp thoại cục bộ.

```powershell
Set-Location backend
$env:DB_URL = 'jdbc:postgresql://localhost:5432/laptop_store'
$env:DB_USERNAME = 'laptop_store'
$env:DB_PASSWORD = (Get-Credential -UserName $env:DB_USERNAME -Message 'Nhập mật khẩu PostgreSQL').GetNetworkCredential().Password
$env:API_DOCS_ENABLED = 'true'
$env:SPRING_PROFILES_ACTIVE = 'dev'
.\mvnw.cmd spring-boot:run
```

Trên macOS hoặc Linux dùng `sh mvnw spring-boot:run` với biến môi trường tương ứng. Với IDE, khai báo biến trong Run Configuration. [backend/.env.example](../backend/.env.example) liệt kê tên biến, Spring Boot không tự đọc file này.

- [Kiểm tra API](http://localhost:8080/api/v1/health) trả về `{"status":"UP"}` khi ứng dụng chạy. Đây là kiểm tra tiến trình API, không truy vấn database sau mỗi lần gọi.
- [Swagger UI](http://localhost:8080/swagger-ui/index.html) và [OpenAPI](http://localhost:8080/v3/api-docs) chỉ bật khi đặt `API_DOCS_ENABLED=true`. Dùng cho phát triển cục bộ.
- Cổng backend mặc định là 8080. Nếu đã có ứng dụng khác, đặt `$env:SERVER_PORT = '8081'` trước khi chạy và đổi `API_TARGET` của frontend cho khớp.

## 3. Chạy frontend

Trong cửa sổ PowerShell thứ hai từ thư mục gốc, chạy các lệnh sau.

```powershell
Set-Location frontend
npm.cmd ci
npm.cmd run dev
```

Mở địa chỉ Vite in ra, thường là [trang khách](http://localhost:5173/) và [trang quản trị](http://localhost:5173/admin). Cài lại bằng `npm ci` sau khi file khóa thay đổi. Không cần backend để dựng giao diện. Khi backend đã chạy, bấm nút trạng thái API để kiểm tra kết nối.

Vite chuyển tiếp `/api` đến `http://127.0.0.1:8080`. Muốn đổi, tạo `frontend/.env.local` theo [file mẫu](../frontend/.env.example), sửa `API_TARGET` và khởi động lại Vite. Không đưa mật khẩu, khóa ký hay thông tin tài khoản vào frontend.

## 4. Mỗi thành viên bắt đầu ở đâu?

Backend đặt tại `backend/src/main/java/com/laptopstore/`. Mỗi package nghiệp vụ đã có `package-info.java`. Tạo `controller`, `service`, `repository`, `entity` và `dto` bên trong package khi cần. Frontend đặt tại `frontend/src/features/<module>/`. Thay từng `FeaturePage` trong `routes.tsx` của module bằng trang thật. Thêm route mới trong cùng file.

| Người | Module | Việc đầu tiên có thể làm độc lập |
|---|---|---|
| TV1 | Toàn bộ frontend, `auth`, `user`, `config/SecurityConfig.java` | Bàn giao danh tính và vai trò. Nghiệm thu phân quyền cùng TV2–TV5. |
| TV2 | `cart`, `voucher`, `checkout` | Chuẩn bị hợp đồng JSON xem trước đơn, kiểm tra SKU, tính giảm giá và lỗi đổi giá. |
| TV3 | `order`, `review` | Định nghĩa trạng thái, điều kiện chuyển bước và thao tác tạo đơn trong giao dịch của checkout. |
| TV4 | `payment`, cấu hình backend và migration | Chuẩn bị quy tắc giờ QR, hợp đồng đối chiếu với TV3 và điều phối số phiên bản migration. |
| TV5 | `catalog`, `inventory` | Chuẩn bị dữ liệu mẫu A15 và A32, API lọc cùng SKU và kiểm tra tồn. |

React mặc định dùng dữ liệu mẫu. Đặt `VITE_REAL_MODULES=auth,user` trong `frontend/.env.local` trước khi chạy Vite trực tiếp để dùng đăng nhập JWT, hồ sơ và quản lý tài khoản thật. Profile `dev` sinh khóa tạm và không tạo tài khoản. Xem [demo Docker với hai khách và một admin](tv1-user-auth/README.md). Backend yêu cầu ADMIN cho `/api/v1/admin/**`. [Mỗi module kiểm tra quyền sở hữu dữ liệu](tv1-user-auth/PHOI-HOP.md).

## 5. Quy ước tích hợp và kiểm thử

- Dùng [HTTP client](../frontend/src/shared/api/httpClient.ts) với đường dẫn tương đối như `/products`. Client đã thêm `/api/v1`. Dùng React Query cho dữ liệu máy chủ. Phần dùng chung trong `app/`, `layouts/`, `shared/` và `styles/` do TV1 điều phối.
- Khi API thay đổi, cập nhật kiểu dữ liệu, mẫu JSON, màn hình liên quan và kiểm thử. Xem [phân công](PHAN-CONG-THANH-VIEN.md) trước khi sửa phần liên quan nhiều người.
- Giữ nguyên V1–V5. Các thay đổi tiếp theo dùng file mới trong `backend/src/main/resources/db/migration/`. Chốt số phiên bản cùng TV4 trước khi merge. Bản `database/schema.sql` độc lập dùng để minh họa và kiểm thử thiết kế ban đầu.
- Chạy kiểm thử trước khi gửi pull request. Lệnh dưới đây chạy trong từng thư mục tương ứng.

| Thư mục | Lệnh PowerShell | Mục đích |
|---|---|---|
| `backend` | `.\mvnw.cmd test` | Kiểm tra API bằng MockMvc, không cần database |
| `backend` | `.\mvnw.cmd package` | Kiểm thử và đóng gói JAR |
| `backend` | `.\mvnw.cmd -Pintegration verify` | Chạy thêm các lớp IT trên PostgreSQL riêng sau khi [cấu hình TEST_DB_*](tv1-user-auth/NGHIEM-THU.md) |
| `frontend` | `npm.cmd test` | Kiểm tra các đường dẫn React |
| `frontend` | `npm.cmd run build` | Kiểm tra TypeScript và tạo bản build Vite |

Với SQL, dùng một database kiểm thử riêng theo [mục 7 của thiết kế database](THIET-KE-DATABASE.md). Nếu đã áp dụng Flyway đến V5 trên database thử trống, chỉ chạy `database/smoke-test.sql`. Kịch bản rollback dữ liệu mẫu nhưng bộ đếm ID có thể tăng.
