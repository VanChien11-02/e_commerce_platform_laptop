# Chạy dự án bằng Docker Compose

Cả năm thành viên dùng cùng [compose.yaml](../compose.yaml). Mỗi máy có dữ liệu PostgreSQL riêng. Docker build hai image phục vụ phát triển từ mã nguồn trong Git và tải image PostgreSQL. Nhóm không cần chia sẻ file image hoặc cài SDK trên máy để chạy dự án.

## Lần đầu sau khi clone

1. Mở Docker Desktop ở chế độ Linux containers. Trên Linux có thể dùng Docker Engine kèm Compose.
2. Mở terminal ở thư mục gốc chứa `compose.yaml`. Khi dùng cấu hình mặc định, bỏ qua bước tạo file `.env`.
3. Chạy lệnh sau và đợi cả ba dịch vụ sẵn sàng. Lần đầu cần Internet để tải image và thư viện.

```sh
docker compose up -d --build --wait
docker compose ps
```

| Dịch vụ | Từ máy của bạn | Trong mạng Compose |
|---|---|---|
| `frontend` · React, Vite, Node 24 | [Cửa hàng](http://localhost:5173/) · [Quản trị](http://localhost:5173/admin) | `frontend:5173` |
| `backend` · Spring Boot, Java 21, Maven | [Kiểm tra API](http://localhost:8080/api/v1/health) · [Swagger UI](http://localhost:8080/swagger-ui/index.html) | `backend:8080` |
| `db` · PostgreSQL 17 | `127.0.0.1:5433` | `db:5432` |

Thử mở [API qua frontend](http://localhost:5173/api/v1/health). Kết quả mong đợi là `{"status":"UP"}`. Trình duyệt gọi `/api` trên cùng địa chỉ với frontend. Vite chuyển tiếp tới `http://backend:8080`. Spring Boot đợi PostgreSQL sẵn sàng rồi Flyway tự tạo bảng. Không chạy thêm `schema.sql` và không cần cài pgAdmin.

Compose mặc định chạy backend `dev` và dùng API tài khoản thật (`auth,user`). Bạn có thể đăng ký khách mới. Để tạo hai khách và một admin trong PostgreSQL, dùng `SPRING_PROFILES_ACTIVE=dev,demo` và ba mật khẩu cục bộ theo [hướng dẫn TV1](tv1-user-auth/README.md). Chạy lại `docker compose up -d --build --wait`. Profile này giữ nguyên tài khoản đã có và không đổi chế độ giao diện.

## Chọn chế độ frontend

Đặt `VITE_REAL_MODULES` trong `.env` cạnh `compose.yaml`. Bỏ biến cùng tên trong shell nếu nó ghi đè file. `frontend/.env.local` chỉ dành cho Vite chạy trực tiếp.

- Bỏ dòng cấu hình để dùng mặc định. Thêm `VITE_REAL_MODULES=auth,user,order` để thử đơn hàng hoặc thêm tiếp `,review` để đánh giá từ đơn. Xem [các trang đã mở](HUONG-DAN-TICH-HOP-API-FRONTEND.md#2-cấu-hình-module).
- Để chạy demo bán hàng bằng dữ liệu mẫu, ghi hẳn dòng `VITE_REAL_MODULES=`. Compose dùng `${VITE_REAL_MODULES-auth,user}` nên giữ giá trị rỗng.

Khi đổi chế độ, tạo lại riêng frontend rồi tải lại trang. Lệnh thứ hai in ra một dòng trống ở chế độ demo.

```sh
docker compose up -d --no-deps --force-recreate --wait frontend
docker compose exec -T frontend printenv VITE_REAL_MODULES
```

## Khi đang code

Chỉnh code trên máy trong thư mục vừa clone. Compose gắn trực tiếp hai thư mục `src` ở chế độ chỉ đọc trong container. Các thư viện, `target` và `node_modules` được tạo bên trong image hoặc container.

| Bạn vừa thay đổi | Cách cập nhật |
|---|---|
| React trong `frontend/src` hoặc `frontend/index.html` | Vite phát hiện thay đổi và cập nhật giao diện. |
| Java, `application.yml` hoặc migration mới trong `backend/src` | Chạy `docker compose restart backend`. Maven biên dịch khi khởi động lại. |
| `pom.xml`, Dockerfile backend | Chạy `docker compose up -d --build --wait backend`. |
| `package.json`, file khóa, `vite.config.ts`, `tsconfig.json` hoặc Dockerfile frontend | Chạy `docker compose up -d --build --wait frontend`. Commit cả `package-lock.json` khi đổi thư viện. |
| Vừa pull code và chưa rõ những gì thay đổi | Chạy lại `docker compose up -d --build --wait`. |

Để chạy demo riêng, đặt giá trị rỗng như trên rồi chạy `docker compose up -d --build --no-deps frontend`. Khi thiếu backend, các API thật không hoạt động và giao diện không tự chuyển sang demo. Nếu chỉ cần PostgreSQL để chạy backend trong IDE, dùng `docker compose up -d --wait db` và đặt `DB_URL=jdbc:postgresql://localhost:5433/laptop_store` cùng tài khoản ở mục tiếp theo.

## Cấu hình riêng và dữ liệu

- Cổng chỉ mở trên máy cá nhân. Giá trị mặc định cho database và user là `laptop_store`, mật khẩu mẫu là `laptop_dev_only`. Đây là môi trường thực hành cục bộ, không dùng cấu hình này để đưa lên Internet.
- Để đổi cấu hình, sao chép [file mẫu ở gốc](../.env.example) thành `.env` cạnh `compose.yaml`. Git bỏ qua `.env`. Các file mẫu ở `backend/` và `frontend/` dùng cho chế độ chạy trực tiếp.
- Nếu cổng bị chiếm, đổi `LAPTOP_WEB_PORT`, `LAPTOP_API_PORT` hoặc `LAPTOP_DB_PORT` trong `.env` rồi chạy `docker compose up -d --wait`. Đổi cổng trên máy không ảnh hưởng địa chỉ giữa các container.
- Chọn `LAPTOP_DB_PASSWORD` trước lần đầu tạo database. PostgreSQL giữ mật khẩu trong volume khi khởi tạo. Đổi biến sau đó không tự cập nhật mật khẩu tài khoản đã có.
- Dừng bằng `docker compose down`. Volume `pgdata` vẫn giữ dữ liệu. Chạy lại bằng `docker compose up -d --wait`. Tránh tùy chọn `-v` khi cần giữ dữ liệu.
- Mở psql bằng `docker compose exec db psql -U laptop_store -d laptop_store`. Dùng `\dt` để xem bảng và `\q` để thoát.

## Kiểm thử và tìm lỗi

Để chạy cả kiểm thử tích hợp PostgreSQL, xem [cách tạo database thử riêng, sao lưu và khôi phục](tv1-user-auth/NGHIEM-THU.md). Lệnh `mvn test` dưới đây chỉ chạy nhóm kiểm thử thường.

Chạy ở thư mục gốc khi các dịch vụ đang hoạt động.

```sh
docker compose exec frontend npm test
docker compose exec frontend npm run build
docker compose run --rm --no-deps backend mvn -B test
```

Nếu dịch vụ chưa sẵn sàng, chạy `docker compose ps -a` rồi `docker compose logs --tail 100 db backend frontend`. Kiểm tra Docker Desktop, kết nối tải thư viện, cổng bị chiếm và thông tin kết nối database. Nếu Flyway báo migration bị sửa, khôi phục file đã áp dụng và tạo phiên bản mới cùng TV4. Giữ nguyên volume để bảo toàn dữ liệu.
