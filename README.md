# Website bán laptop đa thương hiệu

Đồ án cuối kỳ môn **Thương mại điện tử** · Nhóm 5 thành viên · Kế hoạch 14 ngày

Cửa hàng bán lẻ trực tiếp cho người tiêu dùng (B2C). Khách lọc laptop theo giá, hãng và thông số, chọn một cấu hình có sẵn, đặt hàng rồi theo dõi giao nhận và thời hạn bảo hành. Cửa hàng quản lý giá và tồn kho theo từng mã cấu hình (SKU).

**[Chạy dự án và bắt đầu viết code](docs/KHOI-DONG-DU-AN.md)** · Docker Compose mặc định bật đủ **10 module API thật** (`auth,user,catalog,cart,voucher,checkout,order,review,payment,inventory`, gồm cả trang Tổng quan `/admin`, duyệt đánh giá `/admin/reviews`, bảo trì & tích hợp `/admin/maintenance` và đăng ký ưu đãi cuối tuần). Đặt `VITE_REAL_MODULES=` để chạy chế độ demo dữ liệu mẫu. Xem [hướng dẫn TV1](docs/tv1-user-auth/README.md) và [cấu hình module](docs/HUONG-DAN-TICH-HOP-API-FRONTEND.md#2-cấu-hình-module).

[Triển khai TV1 và 14 API](docs/tv1-user-auth/TRIEN-KHAI.md) · [Phối hợp TV2–TV5](docs/tv1-user-auth/PHOI-HOP.md) · [Kiểm thử và giới hạn tích hợp](docs/tv1-user-auth/NGHIEM-THU.md) · [Postman TV1](docs/postman/TV1.postman_collection.json)

**[Checkout Lab: 25 ca giao dịch, hai khách A/B và waterfall request](labs/checkout/README.md)** · Chạy trên PostgreSQL riêng; có nút tạo tình huống đổi giá/tồn/voucher/TTL, gây lỗi mạng và giao hàng tính phí bởi backend. Xem [delivery checkout: luồng, API và các ca nên review](docs/tv2-delivery/README.md). Preview dùng fixture; [provider Google đã có mã tích hợp](docs/tv2-google-delivery/README.md), chờ Cloud project/key để nghiệm thu tuyến thật. Checkout QR đã có ở ứng dụng, xem báo cáo QR; console lab chưa bổ sung runner QR.

[Bảng phí và bảo trì báo giá checkout](docs/tv2-quote-maintenance/README.md) · Cấu hình phí/ETA, phiên bản chính sách tự đổi, dọn quote cũ theo batch và API admin chạy thử; giữ quote đã tạo đơn để khôi phục giao dịch.

**[Bàn giao và nghiệm thu TV2 hiện tại](docs/tv2-handoff/README.md)** · [15 thao tác API, DTO và ví dụ checkout đầy đủ](docs/tv2-handoff/API.md), ma trận kiểm thử, ảnh A32/COD/QR, lệnh nghiệm thu trên database riêng và các giới hạn tích hợp còn lại.

**[AI Customer Support Chatbox (Google Gemini API + Zalo)](docs/AI-CHATBOX.md)** · Trợ lý tư vấn bán laptop nổi ở góc dưới bên phải cửa hàng, truy vấn sản phẩm/giá/tồn kho thật từ PostgreSQL, so sánh laptop trực quan, nhớ ngữ cảnh hội thoại và chuyển tiếp nhân viên qua Zalo. Cấu hình `GEMINI_API_KEY`, `GEMINI_MODEL`, `AI_CHAT_ENABLED`, `ZALO_SUPPORT_URL`, `ZALO_SUPPORT_PHONE` trong `.env` (chỉ ở backend, xem [.env.example](.env.example)).

## Quy định Git bắt buộc

**Mỗi nhiệm vụ phải bắt đầu trên một nhánh mới từ `main` đã cập nhật.** Không code, commit hoặc push trực tiếp lên `main`. Push nhánh của mình, mở pull request vào `main` và chỉ merge khi **Build and test** của commit mới nhất đã đạt.

Xem [các lệnh Git mẫu và cách xử lý khi CI lỗi](docs/PHAN-CONG-THANH-VIEN.md#git-ci) và [workflow GitHub Actions](.github/workflows/ci.yml).

## Chạy nhanh bằng Docker

Sau khi clone, mở Docker Desktop ở chế độ Linux containers rồi chạy từ thư mục có [compose.yaml](compose.yaml). Chỉ cần Docker kèm Compose, không cần cài riêng Java, Maven, Node.js hay PostgreSQL.

```sh
docker compose up -d --build --wait
```

Hoặc trên Windows PowerShell, dùng lệnh khởi chạy demo 1 bước để tự tạo sẵn 3 tài khoản thử (`admin@example.test`, `customer-a@example.test`, `customer-b@example.test`), lô tồn kho đầu kỳ `DEMO-INIT-01` và voucher `LAP300` (tự nạp cấu hình Gmail OTP / Google Maps / tài khoản QR từ `.env` nếu có; thêm `-ResetDb` để làm sạch DB trước khi bảo vệ):

```powershell
.\scripts\start-demo.ps1
```

Mở [cửa hàng](http://localhost:5173/), [trang quản trị](http://localhost:5173/admin), [Swagger](http://localhost:8080/swagger-ui/index.html) hoặc [kiểm tra API](http://localhost:8080/api/v1/health). PostgreSQL dùng cổng `5433` trên máy. Dừng bằng `docker compose down` để giữ dữ liệu. Xem [hướng dẫn Docker](docs/DOCKER.md) để đổi cổng, cập nhật code và chạy kiểm thử.

## Cấu trúc dự án

| Phần | Điểm bắt đầu |
|---|---|
| Backend | [Package theo nghiệp vụ](backend/src/main/java/com/laptopstore/) · [Cấu hình](backend/src/main/resources/application.yml) · `GET /api/v1/health` |
| Frontend | [Các module React](frontend/src/features/) · [Router](frontend/src/app/routes.tsx) · [HTTP client](frontend/src/shared/api/httpClient.ts) |
| PostgreSQL | [Flyway migrations](backend/src/main/resources/db/migration/) · Khởi động Spring Boot với database trống lần đầu |

**[Phân công 5 thành viên và mốc bàn giao](docs/PHAN-CONG-THANH-VIEN.md)** · TV1 phụ trách toàn bộ frontend, tài khoản và bảo mật. TV2–TV5 phụ trách backend theo nghiệp vụ và có thể chỉnh giao diện tương ứng.

## Cơ sở dữ liệu

[Thiết kế PostgreSQL và 4 sơ đồ ERD](docs/THIET-KE-DATABASE.md) · [Lược đồ minh họa ban đầu](database/schema.sql) · [Kiểm thử SQL](database/smoke-test.sql)

Database ứng dụng áp dụng Flyway **V1–V8** (23 bảng và 3 view, chưa tính bảng lịch sử Flyway): gồm 21 bảng sau V5, dữ liệu danh mục V6, `checkout_quotes` (V7) và `newsletter_subscriptions` (V8). [Sơ đồ tổng quan](images/07-quan-he-du-lieu.svg) và `schema.sql` mô tả 18 bảng ban đầu, trước khi thêm hai bảng phiên đăng nhập và bảng [khôi phục mật khẩu qua email](docs/tv1-user-auth/README.md#4-khôi-phục-mật-khẩu-qua-gmail). Chỉ nạp `schema.sql` vào database thử riêng để kiểm tra thiết kế ban đầu. Xem mục 7 trong tài liệu thiết kế.

## Quy trình bán hàng

![Quy trình đặt hàng, xác nhận COD hoặc QR, xuất kho, giao hàng và xử lý hủy](images/01-don-hang.svg)

| Quyết định | Quy tắc áp dụng |
|---|---|
| Cấu hình | Mỗi mẫu có một trang chi tiết và có thể thuộc nhiều danh mục. Mỗi SKU tham chiếu CPU và GPU có sẵn. Mọi tiêu chí lọc phải khớp trên cùng một SKU. Khách chỉ chọn phiên bản đã được cửa hàng khai báo. |
| COD | Nhận đơn cả ngày. Giữ đủ hàng khi cửa hàng xác nhận đơn. Thu tiền khi giao thành công. |
| Chuyển khoản QR | Chỉ cấp mã mới từ 08:00 đến trước 20:30 giờ Việt Nam. Khách có 15 phút chuyển, giữ tối đa 30 phút khi chờ duyệt. Giữ đủ hàng trước khi hiển thị QR. Quản trị viên kiểm tra khoản ghi có và xác nhận thủ công. Nút “Tôi đã chuyển khoản” chỉ gửi thông báo, không gia hạn giữ máy. |
| Kho | Quản lý một kho, nhập trực tiếp theo nhà cung cấp và mã lô. Xuất khi bàn giao cho vận chuyển. Khi giao thất bại, chỉ nhập lại hàng đã nhận và kiểm tra đạt. |
| Địa chỉ và voucher | Điền sẵn địa chỉ từ hồ sơ, lưu riêng địa chỉ giao trên đơn. Mỗi đơn dùng tối đa một mã giảm tiền hoặc phần trăm, có thể giới hạn lượt. |
| Hoàn tiền | Admin ghi nhận tối đa một lần hoàn toàn bộ hoặc một phần cho từng khoản chuyển. Tiền về sau hủy được xử lý trên đơn gốc. |
| Bảo hành | Tính từ ngày giao thành công theo thời hạn đã lưu cho từng mặt hàng khi đặt. Khách tra cứu trong đơn và liên hệ cửa hàng bằng mã đơn cùng SKU. |

**Số có thể bán = Tồn đạt chuẩn − Số giữ tạm cho QR − Số giữ cho đơn đã xác nhận chưa xuất.**

Khi duyệt QR, hệ thống chuyển lượng đã giữ tạm sang giữ cho đơn đã xác nhận. Máy chỉ rời kho một lần khi bàn giao.

## Tài liệu và sơ đồ

| Đọc theo thứ tự | Nội dung | Sơ đồ |
|---|---|---|
| [1. Định hướng đồ án](docs/DINH-HUONG-DO-AN.md) | Phạm vi, chi phí một đơn, phân công, tiến độ và kịch bản bảo vệ | [Vòng đời đơn hàng](images/01-don-hang.svg) |
| [2. Cấu hình bán sẵn](docs/NGHIEP-VU-CAU-HINH.md) | Bộ lọc, biến thể, giỏ hàng và dữ liệu cần giữ khi đặt | [Mẫu và SKU](images/02-cau-hinh.svg) · [Tổng quan 18 bảng](images/07-quan-he-du-lieu.svg) |
| [3. Đơn hàng và tồn kho](docs/NGHIEP-VU-DON-HANG-TON-KHO.md) | Trạng thái đơn, kiểm kê, xử lý hủy và giao thất bại | [Nhập, giữ và xuất kho](images/03-nhap-va-giu-kho.svg) |
| [4. Chuyển khoản QR](docs/NGHIEP-VU-THANH-TOAN-QR.md) | Đối chiếu thủ công, hết hạn giữ, giao dịch sai lệch và hoàn tiền | [Thanh toán](images/04-thanh-toan-qr.svg) · [Báo chuyển](images/05-bao-chuyen-khoan.svg) · [Giờ nhận QR](images/06-qr-ngoai-gio.svg) |

## Tình huống để nhóm kiểm tra cùng nhau

Giả sử trong giờ trực, kho còn một A32 và hai A16. Một đơn COD mua A32 đang chờ xác nhận. Khách khác đặt A32 qua QR với giá 17.900.000 đ và mã giảm 300.000 đ.

1. Khi QR xuất hiện, cửa hàng đã giữ chiếc A32 cuối. Đơn COD chưa thể xác nhận. Hai chiếc A16 vẫn còn bán.
2. Khách báo đã chuyển 17.600.000 đ. Thời hạn giữ không thay đổi. Quản trị viên đối chiếu với bảng kê mẫu trước khi xác nhận.
3. Nếu khoản thu khớp trong hạn, giao máy với tiền thu hộ bằng 0 đ. Nếu hết hạn mà chưa duyệt, nhả máy và lưu hồ sơ để xử lý khoản tiền có thể đến muộn.

Các con số và khung giờ trong tài liệu là dữ liệu minh họa. Buổi demo dùng bảng kê mẫu, không chuyển tiền thật và không cần kết nối ngân hàng.

## Báo cáo tham khảo

Hai báo cáo do giảng viên cung cấp để tham khảo cách phân tích nghiệp vụ. Các số trang trong tài liệu tính từ trang bìa PDF.

- [OneShop – Sàn mỹ phẩm](docs/BaoCaoTMDT1.pdf)
- [Website bán đồ công nghệ](docs/BAOCAO_TMĐT2.pdf)
