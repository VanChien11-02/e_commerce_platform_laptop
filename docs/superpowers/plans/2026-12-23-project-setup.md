# Kế hoạch khởi tạo website bán laptop

**Mục tiêu** — Năm thành viên có thể chạy dự án từ một bản clone và phát triển song song theo [phân công](../../PHAN-CONG-THANH-VIEN.md).

**Kiến trúc** — Một backend Spring Boot tổ chức theo nghiệp vụ, một frontend React dùng chung cho khách và admin. PostgreSQL áp dụng [thiết kế 18 bảng](../../THIET-KE-DATABASE.md) qua Flyway.

**Công cụ** — Java 21, Maven, React, TypeScript, Vite, Tailwind CSS, npm.

- [x] Backend · Tạo Maven Wrapper, cấu hình kết nối bằng biến môi trường và migration đầu tiên. Thử trên database trống và chạy lại trên cùng database.
- [x] API · Kiểm thử đường dẫn kiểm tra kết nối và quy tắc bảo vệ API quản trị trước khi triển khai. Tách package theo người phụ trách. Chạy `mvnw test` và `mvnw package` trong backend.
- [x] Frontend · Tạo bộ định tuyến, layout chung cho hai khu vực, thư mục từng nghiệp vụ và HTTP client dùng chung. Kiểm tra đường dẫn, hiển thị khi API trực tuyến hoặc ngoại tuyến và bản build từ `npm ci`.
- [x] Tích hợp · Thử frontend qua proxy tới backend, chạy `database/smoke-test.sql`, đối chiếu tài liệu và hướng dẫn mỗi thành viên bắt đầu công việc.

Phần khởi tạo chỉ cung cấp hạ tầng và các điểm nối. Từng thành viên triển khai luồng nghiệp vụ trong module được giao.
