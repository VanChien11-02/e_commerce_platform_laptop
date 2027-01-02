# Hướng dẫn chuẩn bị dữ liệu và nghiệm thu TV3 (`order`, `review`)

Tài liệu này phục vụ **Issue #10** (sau khi PR #6 đã vào `main` tại `436727a`), trước khi TV2 nối checkout thật (#9) và phối hợp cùng TV1 (#7), TV4 (#5/#11), TV5 (#3/#8).

[Biên bản nghiệm thu](NGHIEM-THU.md) · [Fixture tạo đơn thử](fixtures/seed-acceptance-orders.sql) · [Fixture dọn dữ liệu](fixtures/cleanup-acceptance-orders.sql) · [Tài khoản demo TV1](../tv1-user-auth/README.md) · [Hướng dẫn Docker](../DOCKER.md)

## 1. Cấu hình module (`VITE_REAL_MODULES`)

| Cấu hình | Phạm vi hoạt động (sau khi merge #7 của TV1) |
|---|---|
| `VITE_REAL_MODULES=auth,user,order` | Tài khoản thật, quản lý khách, danh sách đơn (`/orders`), chi tiết đơn và bảo hành (`/orders/:id`), xử lý đơn quản trị (`/admin/orders`). Ẩn nút đánh giá và QR. |
| `VITE_REAL_MODULES=auth,user,order,review` | Mở thêm trang đánh giá từ dòng đơn thật đã giao (`/orders/:id/review`). |
| Sau khi TV5 hoàn tất #8 (`catalog`) | Đối chiếu `productId` thật trả về từ `GET /api/v1/products/{slug}` với `GET /api/v1/products/{productId}/reviews` trước khi bật `productReviews` trên `ProductDetailPage`. |

> **Lưu ý nhánh hiện tại:** Trên `main` (`436727a`), `RequireCustomer` và router quản trị chưa mở route theo module; TV1 mở khóa các route và menu chung tại **#7 (PR #13)**. Khi kiểm thử giao diện đầy đủ trước khi #7 vào `main`, cần chạy thử cùng thay đổi route từ #7 trong môi trường kiểm thử cục bộ.

## 2. Khởi động Docker và chuẩn bị dữ liệu thử

Mở PowerShell tại thư mục gốc chứa [compose.yaml](../../compose.yaml) (nên dùng project Compose thử riêng để tránh đụng dữ liệu cá nhân):

```powershell
$env:COMPOSE_PROJECT_NAME = 'tv3-acc-' + [guid]::NewGuid().ToString('N').Substring(0, 8)
$env:LAPTOP_API_PORT = '18080'
$env:LAPTOP_WEB_PORT = '15173'
$env:LAPTOP_DB_PORT = '15433'
$env:SPRING_PROFILES_ACTIVE = 'dev,demo'
$env:VITE_REAL_MODULES = 'auth,user,order,review'

foreach ($key in 'DEMO_CUSTOMER_A_PASSWORD','DEMO_CUSTOMER_B_PASSWORD','DEMO_ADMIN_PASSWORD') {
    $secret = Read-Host "Nhập $key" -AsSecureString
    [Environment]::SetEnvironmentVariable($key, [PSCredential]::new($key, $secret).GetNetworkCredential().Password, 'Process')
}

docker compose up -d --build --wait --wait-timeout 300
```

Sau khi ba dịch vụ `db`, `backend`, `frontend` đều `healthy` (Flyway chạy V1–V6 và `DemoAccountInitializer` tạo xong 2 khách + 1 admin), nạp bộ fixture đơn hàng TV3:

```powershell
Get-Content -Raw -Encoding UTF8 docs/tv3-order-review/fixtures/seed-acceptance-orders.sql |
    docker compose exec -T db psql -X -v ON_ERROR_STOP=1 -U laptop_store -d laptop_store
```

### Bộ dữ liệu tạo ra (8 đơn của 2 khách + tồn kho V6 thật)

| Mã đơn | Khách | PTTT | Trạng thái ban đầu | Mục đích kiểm thử |
|---|---|---|---|---|
| `TV3-ACC-A-DEL` | Khách A | COD | `DELIVERED` / `PAID` | Tra bảo hành (`A15-16`, `B14-16`), gửi đánh giá, chặn đánh giá lặp, kiểm tra review công khai theo `productId` thật V6. |
| `TV3-ACC-A-COD-PEND` | Khách A | COD | `PENDING` / `UNPAID` | Khách A tự hủy COD hoặc Admin chạy trọn vòng `confirm → ship → deliver`; đồng thời chặn TV1 ngưng tài khoản (`409 USER_HAS_PENDING_ORDERS`). |
| `TV3-ACC-A-COD-SHIP` | Khách A | COD | `SHIPPING` / `UNPAID` | Admin đánh dấu giao thất bại (`RETURNING`), sau đó kiểm tra hàng hoàn (`RETURNED`, ví dụ 1 máy đạt nhập kho + 1 máy lỗi cách ly). |
| `TV3-ACC-A-QR-PAID` | Khách A | QR | `CONFIRMED` / `PAID` | Kèm giao dịch ngân hàng `BANK-TV3-ACC-01` (`VERIFIED`). Admin hủy đơn QR để kiểm tra nhả tồn, sinh `refund_status = 'PENDING'`, hiển thị khoản chờ hoàn và chặn TV1 ngưng tài khoản (`409 USER_HAS_PENDING_REFUND`). |
| `TV3-ACC-A-QR-PEND` | Khách A | QR | `PENDING` / `UNPAID` | Giữ tạm 1 máy `A15-16`. Kiểm tra khách hủy trước `pay_by` nhả tồn giữ tạm, hoặc phối hợp TV4 báo chuyển khoản + duyệt `verify` chuyển sang `CONFIRMED` / `PAID`. |
| `TV3-ACC-B-COD-PEND` | Khách B | COD | `PENDING` / `UNPAID` | Kiểm tra cách ly dữ liệu hai khách (`/orders`, `/orders/:id`, hủy đơn). |
| `TV3-ACC-B-QR-EXPIRE` | Khách B | QR | `PENDING` / `UNPAID` (quá `hold_until`) | Phối hợp TV4 kiểm tra hết hạn QR sang `CANCELLED` / `EXPIRED` và nhả tồn giữ tạm (xem lưu ý tác vụ nền bên dưới). |
| `TV3-ACC-B-DEL` | Khách B | COD | `DELIVERED` / `PAID` | Kiểm tra Khách A bị chặn 403 khi xem bảo hành hoặc gửi đánh giá vào đơn đã giao của Khách B. |

> **Lưu ý khung giờ QR:** Ràng buộc PostgreSQL `V1__initial_schema.sql` yêu cầu `created_at` của đơn QR nằm trong `08:00..20:30` giờ Việt Nam (`Asia/Ho_Chi_Minh`). Khi chạy fixture trong khung `08:00..20:29`, `TV3-ACC-A-QR-PEND` lấy đúng thời điểm hiện tại (`pay_by = +15 phút`, `hold_until = +30 phút`); nếu chạy trước `08:00` script đặt `09:00` cùng ngày, còn từ `20:30` trở đi đặt `09:00` ngày kế tiếp theo giờ Việt Nam để vẫn hợp lệ ràng buộc DB.
>
> **Lưu ý tác vụ nền hết hạn QR (`PAYMENT_SCHEDULER_ENABLED`):** Mặc định `PAYMENT_SCHEDULER_ENABLED=true`, tác vụ nền `QrExpiryScheduler` của TV4 sẽ tự động quét và đóng `TV3-ACC-B-QR-EXPIRE` trong vòng ~60 giây. Nếu muốn thử gọi tay `POST /api/v1/admin/payments/expire-overdue` và quan sát `expiredCount = 1`, hãy tắt `PAYMENT_SCHEDULER_ENABLED=false` trước khi chạy backend hoặc gọi ngay sau khi nạp fixture.

## 3. Dọn dữ liệu fixture và chạy lại từ đầu

```powershell
Get-Content -Raw -Encoding UTF8 docs/tv3-order-review/fixtures/cleanup-acceptance-orders.sql |
    docker compose exec -T db psql -X -v ON_ERROR_STOP=1 -U laptop_store -d laptop_store
```

Để dọn cả môi trường Docker thử riêng sau khi nghiệm thu:

```powershell
docker compose down -v
```

## 4. Điểm kiểm tra phối hợp với TV5 (#8) khi bật đánh giá trên trang chi tiết

Trước khi #8 hoàn tất, `ProductDetailPage` đọc ID sản phẩm mẫu từ `mockStore` nên TV1 chủ động giữ `canOpen('productReviews') = false`. Khi #8 chuyển trang chi tiết sang API thật (`GET /api/v1/products/{slug}`):

1. Xác nhận `product.id` truyền vào `<ProductReviewsSection productId={product.id} />` khớp với `products.id` trong PostgreSQL (ví dụ `Dell A15 Gen 13` / `dell-a15-gen13`).
2. Kiểm tra ẩn danh gọi `GET /api/v1/products/{productId}/reviews` và `GET /api/v1/products/{productId}/reviews/summary` trả đúng danh sách đánh giá đã gửi từ `/orders/{id}/review`.
3. Phối hợp TV1 cập nhật `canOpen('productReviews')` yêu cầu đồng thời `catalog` và `review`.
