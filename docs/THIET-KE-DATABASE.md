# Thiết kế dữ liệu PostgreSQL cho cửa hàng laptop

**Ứng dụng sau Flyway V5 có 21 bảng và 3 view** · Spring Boot, React và PostgreSQL · Một cửa hàng, một kho, giao trọn đơn

[SQL minh họa ban đầu](../database/schema.sql) · [Kiểm thử trên dữ liệu mẫu](../database/smoke-test.sql) · [Quy tắc SKU](NGHIEP-VU-CAU-HINH.md) · [Luồng đơn và kho](NGHIEP-VU-DON-HANG-TON-KHO.md) · [Đối chiếu QR](NGHIEP-VU-THANH-TOAN-QR.md)

![Sơ đồ tổng quan 18 bảng](../images/07-quan-he-du-lieu.svg)

## 1. Cách đọc mô hình

Sơ đồ tổng quan và `database/schema.sql` giữ mốc 18 bảng ban đầu để tái hiện kiểm thử độc lập và so sánh nâng cấp. Ứng dụng dùng [Flyway](../backend/src/main/resources/db/migration/). Sau V5 có 21 bảng, 59 index gồm 21 khóa chính, không tính `flyway_schema_history` và index của nó. Xem [số liệu trước và sau nâng cấp](tv1-user-auth/NGHIEM-THU.md). TV4 điều phối migration tiếp theo và xác nhận phạm vi cập nhật bản minh họa.

Bắt đầu từ `products` → `product_variants` → `order_items` → `orders`. Khi bán máy, tra kho theo SKU, tra tiền theo đơn. Bốn sơ đồ chi tiết bên dưới chỉ hiện các thuộc tính chính. Bảng lặp lại trên hai sơ đồ vẫn dùng chung một khóa chính.

| Câu hỏi | Đề xuất cho 14 ngày | Lý do và giới hạn |
|---|---|---|
| Bán dòng máy hay cấu hình? | Mỗi dòng đơn tham chiếu đúng một `product_variants.id`. | Một mẫu có thể còn 5 máy nhưng chỉ còn 1 máy RAM 32 GB. |
| Thông số máy lưu ở đâu? | Mỗi SKU tham chiếu CPU và GPU. RAM, SSD và màu nằm trên SKU. | Dùng chung tên linh kiện khi lọc, chỉ bán cấu hình đã khai báo. |
| Lưu giỏ ở đâu? | Một giỏ hiện hành theo tài khoản, mỗi SKU một dòng `cart_items`. | Không cần bảng đầu giỏ nếu chưa hỗ trợ nhiều giỏ, chia sẻ giỏ hay giỏ khách vãng lai trên server. |
| Lưu địa chỉ, giá và thời hạn thế nào? | Chép thông tin giao và thông tin từng máy vào đơn khi đặt. | Sửa hồ sơ hoặc danh mục không làm thay đổi giao dịch trước đó. |
| Cần bảng giữ hàng riêng không? | Tính lượng giữ từ trạng thái đơn, hạn QR và số lượng từng dòng. | Cả đơn cùng được giữ, hủy hoặc xuất. Cần xem lại nếu sau này tách kiện hay giao từng phần. |
| Dữ liệu nào quyết định số máy trong kho? | Tổng biến động vật lý theo SKU. Chỉ máy đạt chuẩn được cộng. | Có nhật ký kiểm tra. Quy mô lớp học cho phép cộng trực tiếp. |
| Một đơn có thể nhận nhiều khoản tiền không? | Có. Một dòng ngân hàng chỉ được áp cho tối đa một đơn duy nhất. | Có thể nhận tiền thiếu rồi nhận phần bù, nhận trùng hoặc chưa tìm thấy đơn. |
| Bảo hành và đánh giá gắn ở đâu? | Tính bảo hành theo dòng đã giao. Đánh giá gắn với dòng đơn, tổng hợp về mẫu. | Không theo dõi serial. Nếu một dòng mua 2 máy thì chung hạn bảo hành và một lượt đánh giá. |

**Quy ước chung.** Trong 18 bảng ban đầu, ID nội bộ dùng `bigint identity`, riêng `product_categories` dùng khóa ghép. Mã hiển thị như A32, DH1042 và LT1042 có ý nghĩa khác nhau. Tiền lưu số nguyên VND, không dùng số thực. Thời điểm dùng `timestamptz`. Xác định ngày kinh doanh theo `Asia/Ho_Chi_Minh`. Dữ liệu danh mục được ngừng bán bằng `active`. Không xóa dây chuyền đơn, thu tiền, biến động kho hoặc lịch sử.

Mục 2 có 10 bảng tài khoản, giỏ và danh mục cùng hai bảng phiên và một bảng khôi phục mật khẩu. Mục 3 thêm 5 bảng bán hàng. Mục 4 thêm 2 bảng kho. Mục 5 thêm 1 bảng đối chiếu. Tra kiểu dữ liệu, chỉ mục và ràng buộc đầy đủ trong migration.

## 2. Tài khoản, giỏ và danh mục

- V2 thay `users.active` bằng `deleted_at`. NULL là đang hoạt động. Khách từng bị khóa nhận mốc thời gian chạy migration vì V1 thiếu giờ khóa. Email vẫn duy nhất kể cả khi ngừng.
- V3 lưu phiên theo UUID và hash refresh hiện tại. V4 lưu hash đã xoay theo phiên để nhận biết dùng lại token cũ. TV1 quản lý cả hai bảng.
- [V5](../backend/src/main/resources/db/migration/V5__create_password_reset_requests.sql) lưu tối đa một yêu cầu đặt lại mật khẩu cho mỗi tài khoản. OTP được bảo vệ bằng HMAC-SHA256 gắn với `user_id` và `request_id`. Xác minh thành công thay cặp OTP và hạn bằng SHA-256 của token ngẫu nhiên và hạn riêng. Mỗi cặp cùng có giá trị hoặc cùng NULL. Khi thu hồi, cả hai cặp đều NULL và giữ bộ đếm gửi. Không thêm trạng thái vào `users`.

```mermaid
erDiagram
    users ||--o{ cart_items : owns
    users ||--o{ auth_sessions : opens
    users ||--o| password_reset_requests : requests
    auth_sessions ||--o{ auth_refresh_history : rotates
    product_variants ||--o{ cart_items : selected
    brands ||--o{ products : labels
    products ||--o{ product_categories : classified
    categories ||--o{ product_categories : groups
    cpus ||--o{ product_variants : powers
    gpus ||--o{ product_variants : renders
    products ||--o{ product_images : shows
    products ||--o{ product_variants : offers
    users {
        bigint id PK
        text email UK
        text password_hash
        text address
        varchar role
        timestamptz deleted_at
    }
    password_reset_requests {
        bigint user_id PK, FK
        uuid request_id
        text otp_hash
        timestamptz otp_expires_at
        smallint failed_attempts
        text reset_token_hash UK
        timestamptz reset_expires_at
        timestamptz last_sent_at
        smallint send_count
        timestamptz window_started_at
    }
    auth_sessions {
        uuid id PK
        bigint user_id FK
        text refresh_token_hash UK
        timestamptz created_at
        timestamptz expires_at
        timestamptz revoked_at
    }
    auth_refresh_history {
        text token_hash PK
        uuid session_id FK
    }
    product_categories {
        bigint product_id PK, FK
        bigint category_id PK, FK
    }
    cpus {
        bigint id PK
        text brand
        text series
        text model
    }
    gpus {
        bigint id PK
        text brand
        text model
        varchar type
    }
    cart_items {
        bigint id PK
        bigint user_id FK
        bigint variant_id FK
        int quantity
    }
    products {
        bigint id PK
        bigint brand_id FK
        text slug UK
        text name
    }
    product_variants {
        bigint id PK
        bigint product_id FK
        varchar sku UK
        bigint cpu_id FK
        int ram_gb
        int ssd_gb
        bigint gpu_id FK
        text color
        bigint list_price
        bigint sale_price
        int warranty_months
    }
```

| Bảng | Vai trò và quy tắc |
|---|---|
| `users` | Hai vai trò CUSTOMER và ADMIN. Email duy nhất sau khi bỏ khoảng trắng hai đầu và hạ chữ hoa. Dùng tài khoản đã đăng nhập khi đặt hàng. |
| `users.address` | Một địa chỉ tùy chọn để điền sẵn. Khách sửa được lúc thanh toán. Lưu riêng người nhận, điện thoại và địa chỉ trên đơn. |
| `brands`, `categories`, `product_categories` | Mỗi mẫu một hãng, có thể thuộc nhiều danh mục. Khóa ghép ngăn gán trùng. Khi mở bán, dịch vụ yêu cầu ít nhất một danh mục. |
| `cpus`, `gpus` | CPU theo hãng, dòng, model. GPU theo hãng, model và loại INTEGRATED hoặc DEDICATED. Chuẩn bị dữ liệu mẫu trước, chọn qua ID. |
| `products`, `product_images` | Tên, mô tả, màn hình, khối lượng và ảnh dùng chung. Vị trí ảnh duy nhất theo mẫu, vị trí nhỏ nhất làm ảnh bìa. Nếu khác thế hệ hoặc ngoại hình đáng kể thì tách mẫu. |
| `product_variants` | SKU duy nhất toàn cửa hàng. Một bộ CPU, RAM, SSD, GPU, màu chỉ được khai báo một lần trong cùng mẫu. Dùng `cpu_id` và `gpu_id` để nhận diện linh kiện. Quy ước 1 TB hiển thị tương ứng 1024 GB trong dữ liệu mẫu. |
| `cart_items` | Khóa duy nhất theo khách và phiên bản. Thêm lại cùng SKU thì cộng số lượng sau khi kiểm tra kho. Không lưu giá cố định, không giữ máy. |

### Truy vấn mẫu để lọc và chọn sẵn cấu hình

Ví dụ lọc đúng 32 GB RAM, 512 GB SSD và giá dưới 18 triệu. Lọc SKU trước rồi chọn bản rẻ nhất của từng mẫu. Dùng `variant_id` trả về để chọn sẵn khi mở trang chi tiết. Giá voucher không làm thay đổi thứ tự danh mục.

```sql
WITH matched AS (
    SELECT DISTINCT ON (p.id)
           p.id AS product_id, p.name, v.id AS variant_id, v.sku,
           coalesce(v.sale_price, v.list_price) AS price
    FROM products p
    JOIN product_variants v ON v.product_id = p.id
    JOIN sku_inventory s ON s.variant_id = v.id
    WHERE p.active AND v.active AND s.available_qty > 0
      AND v.ram_gb = 32 AND v.ssd_gb = 512
      AND coalesce(v.sale_price, v.list_price) < 18000000
    ORDER BY p.id, coalesce(v.sale_price, v.list_price), v.id
)
SELECT * FROM matched ORDER BY price, product_id;
```

## 3. Đặt hàng và bảo hành

```mermaid
erDiagram
    users ||--o{ orders : places
    vouchers o|--o{ orders : discounts
    orders ||--|{ order_items : contains
    product_variants ||--o{ order_items : sold_as
    orders ||--|{ order_status_history : records
    users o|--o{ order_status_history : changes
    order_items ||--o| reviews : reviewed
    vouchers {
        bigint id PK
        varchar code UK
        varchar discount_type
        bigint discount_value
        bigint max_discount
        int usage_limit
        int usage_limit_per_user
    }
    orders {
        bigint voucher_id FK
        bigint id PK
        varchar order_code UK
        bigint user_id FK
        uuid request_key
        varchar status
        varchar payment_method
        varchar payment_status
        bigint total_due
        timestamptz delivered_at
    }
    order_items {
        bigint id PK
        bigint order_id FK
        bigint variant_id FK
        text product_name
        text configuration
        bigint unit_price
        int quantity
        int warranty_months
    }
    reviews {
        bigint id PK
        bigint order_item_id FK
        int rating
        text body
    }
```

| Bảng | Vai trò và quy tắc |
|---|---|
| `vouchers` | Một mã trên toàn đơn, áp dụng trước phí giao. Mã phải đang bật, đủ tiền hàng tối thiểu và nằm trong khoảng từ `starts_at` đến trước `ends_at`. |
| `orders` | Lưu mã đơn, người mua, địa chỉ lúc đặt, tiền hàng, mã voucher và tiền giảm thực tế, phí giao, phương thức, trạng thái, các mốc QR và mã vận chuyển. Mỗi cặp khách và `request_key` chỉ tạo một đơn. |
| `order_items` | Mỗi SKU chỉ xuất hiện một lần trong đơn. Chép tên, SKU, chuỗi mô tả đầy đủ cấu hình, giá một máy sau giảm trực tiếp và số tháng bảo hành. `line_total` do PostgreSQL tính. |
| `order_status_history` | Ghi cả lúc tạo đơn và mỗi lần chuyển bước. `actor_id` trống khi tác vụ tự động xử lý. Chỉ đi qua mỗi trạng thái một lần. Hẹn giao lại vẫn là SHIPPING. |
| `reviews` | Điểm 1–5, nội dung, trạng thái hiển thị. Mỗi dòng đơn tối đa một đánh giá. Kiểm tra chủ đơn và trạng thái DELIVERED trong dịch vụ. |

**Tiền hàng.** Backend tính `subtotal` từ tổng các dòng trước voucher. PostgreSQL tính `total_due = subtotal - discount + shipping_fee`. Với một A32, 17.900.000 − 300.000 + 0 = 17.600.000 đ. Không tin giá do React gửi. Bản này yêu cầu tiền giảm nhỏ hơn tiền hàng.

<a id="voucher"></a>

### Quy tắc voucher

- FIXED giảm số tiền VND trong `discount_value`. PERCENTAGE dùng số phần trăm nguyên từ 1 đến 100, làm tròn xuống đến đồng rồi áp trần `max_discount` nếu có. Ví dụ 10% của 17.900.000 đ, trần 500.000 đ thì khách được giảm 500.000 đ. Từ chối nếu sau tính toán tiền giảm bằng 0 hoặc từ tiền hàng trở lên.
- Đề xuất tính lượt ngay khi đặt, kể cả COD còn chờ để giữ mức giảm đã báo. Nhả lượt khi CANCELLED, RETURNED hoặc QR đang chờ đã hết hạn. RETURNING còn tính lượt cho đến khi nhận lại hàng. Đơn giao thành công luôn tính lượt. COD chờ quá lâu cần admin rà và hủy nếu khách bỏ đơn.
- `usage_limit` là trần toàn mã, `usage_limit_per_user` là trần mỗi khách. NULL nghĩa là không giới hạn tương ứng. Trước khi lưu đơn, gọi `voucher_discount(voucher_id, user_id, subtotal)` để khóa dòng voucher, đếm trên đơn và tính tiền giảm. Lưu giá trị trả về và mã vào đơn trong cùng giao dịch. Gọi lại khi đặt thật dù đã xem trước trong giỏ. Mã hết lượt thì yêu cầu khách xác nhận lại tổng tiền.

### Sau khi đặt

**Trạng thái.** PENDING → CONFIRMED → SHIPPING → DELIVERED. Từ PENDING hoặc CONFIRMED có thể sang CANCELLED. Nếu giao thất bại và bên vận chuyển trả hàng thì SHIPPING → RETURNING → RETURNED. Từ chối chuyển ngược, nhảy bước hoặc sửa dòng đã chốt. Cập nhật trạng thái và lịch sử trong cùng giao dịch. Lưu lý do hủy, giao thất bại hoặc xử lý hàng lỗi.

**Bảo hành.** View `order_warranties` chỉ trả về dòng đã giao. Hạn bằng ngày giao tại Việt Nam cộng số tháng trên dòng đơn. Ví dụ giao 15/03/2026, bảo hành 12 tháng thì dùng đến hết 15/03/2027. Lọc theo người đăng nhập ở backend khi khách tra cứu.

## 4. Nhập hàng và kho

```mermaid
erDiagram
    suppliers o|--o{ stock_movements : supplies
    product_variants ||--o{ stock_movements : tracks
    order_items o|--o{ stock_movements : ships_or_returns
    users ||--o{ stock_movements : performs
    stock_movements {
        bigint id PK
        bigint variant_id FK
        bigint supplier_id FK
        varchar reference_code
        bigint unit_cost
        bigint order_id FK
        varchar kind
        int delta
        int damaged_qty
        bigint actor_id FK
    }
```

| Bảng | Quy tắc |
|---|---|
| `suppliers` | Mã, tên, liên hệ và trạng thái. Không theo dõi công nợ. |
| `stock_movements` | IMPORT cộng số thực nhận đạt, EXPORT trừ số giao, RETURN cộng máy đạt quay về, ADJUSTMENT ghi chênh lệch có lý do. Khóa ngoại kép gắn xuất và nhận lại với đúng cặp đơn và SKU. |

**Nguồn dữ liệu.** Chỉ tổng `stock_movements.delta` tạo ra số máy đạt chuẩn trong kho. Tạo phiên bản mới chưa nhập thì tồn bằng 0. Mỗi lô nhập dùng chung `reference_code`, mỗi SKU một dòng với `supplier_id` và `unit_cost`. Ghi toàn lô cùng giao dịch, không qua bước duyệt. Khi kiểm kê, ghi chênh lệch bằng ADJUSTMENT, không ghi đè lịch sử. Nếu số thực tế thấp hơn số đang giữ, kiểm tra các đơn liên quan trước khi điều chỉnh.

**View `sku_inventory`.** `on_hand` là tồn đạt chuẩn. `temporary_qty` cộng các dòng QR PENDING còn hạn. `confirmed_qty` cộng các dòng CONFIRMED của cả COD và QR. `available_qty` bằng tồn trừ hai số này.

| Thời điểm với A32 | Trong kho | Giữ tạm | Giữ đã duyệt | Còn bán |
|---|---:|---:|---:|---:|
| Nhập 1 máy, một đơn COD đang chờ | 1 | 0 | 0 | 1 |
| Khách khác tạo QR | 1 | 1 | 0 | 0 |
| Cửa hàng xác nhận đủ tiền | 1 | 0 | 1 | 0 |
| Bàn giao cho vận chuyển | 0 | 0 | 0 | 0 |
| Nếu bị từ chối, máy còn trên đường về | 0 | 0 | 0 | 0 |
| Nhận máy, kiểm tra đạt | 1 | 0 | 0 | 1 |

Nếu chiếc duy nhất bị móp khi quay về, ghi RETURN với `delta = 0`, `damaged_qty = 1` và lý do. Máy không trở về danh sách đang bán. Với đơn gồm nhiều máy, mỗi dòng hoàn thỏa `delta + damaged_qty = quantity`. Chưa nhận đủ thì giữ RETURNING. Bản này chưa quản lý quá trình sửa chữa máy lỗi.

## 5. Thanh toán, đối chiếu và hoàn tiền

```mermaid
erDiagram
    orders o|--o{ bank_transactions : matched_to
    users ||--o{ bank_transactions : records
    users o|--o{ bank_transactions : verifies
    users o|--o{ bank_transactions : refunds_once
    bank_transactions {
        bigint id PK
        text receiving_account
        text bank_reference
        bigint amount
        timestamptz credited_at
        bigint order_id FK
        varchar status
        bigint verified_by FK
        varchar refund_status
        bigint refund_amount
        text refund_reference UK
        timestamptz refunded_at
    }
```

**Ba mã dễ nhầm.** DH1042 là mã đơn. LT1042 là nội dung chuyển khoản duy nhất cửa hàng cấp cho đơn đó. BANK01 là mã ngân hàng cho một lần ghi có. Cặp tài khoản nhận và mã giao dịch là duy nhất. Hai khoản chuyển cùng nội dung vẫn được lưu nếu khác mã giao dịch.

| Đối tượng | Quy tắc |
|---|---|
| `orders.payment_status` | COD dùng UNPAID đến khi giao thành công. QR dùng UNPAID, PENDING_VERIFICATION, PAID, EXPIRED hoặc REVIEW_REQUIRED. Khách báo chuyển chỉ cập nhật `reported_at` lần đầu và đổi sang chờ kiểm tra. |
| `bank_transactions` | UNMATCHED chưa khớp đơn. VERIFIED đã đối chiếu với đúng một đơn QR, ghi `order_id`, `verified_by` và `verified_at`. Không chuyển khoản thu sang đơn khác. Một khoản đã xác minh có thể vẫn chưa đủ giá trị đơn. |
| `bank_transactions.refund_status` | NONE → PENDING → REFUNDED. Mỗi giao dịch hoàn tối đa một lần, toàn bộ hoặc một phần. `refund_amount` không vượt `amount`. Ghi mã, thời gian và người hoàn khi hoàn tất. Trigger `protect_transfer_update` khóa dòng đã hoàn và chặn đổi đơn đã khớp. |
| `order_money` | Hiển thị tổng cần trả, tiền đã khớp, đang chờ hoàn, đã hoàn và số thu hộ khi giao. Khoản chưa phân bổ nằm ngoài view, tra riêng ở `bank_transactions`. Nếu cần tiền thực thu ròng, lấy `received - refunded`. |

Khi tiền đến sau hủy, đối chiếu trên đơn gốc và theo dõi hoàn thủ công. Khách mua lại bằng đơn độc lập. Đơn cũ vẫn hủy. Chỉ số PAID phản ánh lần thu đủ, hiển thị thêm tình trạng hoàn. Nếu cần hoàn thêm sau khi đã hoàn một phần, xử lý ngoại lệ bên ngoài bản demo. Không sửa chứng từ đã hoàn.

**Hạn giữ.** Chỉ tạo QR từ 08:00 đến trước 20:30 theo giờ Việt Nam. Sau khi lấy đủ khóa, dùng **một** giá trị `clock_timestamp()` từ máy chủ cho `created_at`, cộng 15 phút cho `pay_by` và 30 phút cho `hold_until`. SQL kiểm tra khoảng giờ và hai hạn. [Ngoài khung nhận QR](NGHIEP-VU-THANH-TOAN-QR.md#ngoai-gio), vẫn nhận COD. Đơn QR đã cấp giữ hạn cũ dù khách bấm báo hay tải lại trang.

- Mỗi khách tối đa một đơn QR PENDING. Đơn quá hạn có thể vẫn chiếm chỉ mục này cho tới khi đổi trạng thái. Trước khi tạo đơn khác, đóng đơn chờ hết hạn của chính khách trong giao dịch, song song với tác vụ định kỳ. Nếu cần tra soát, vẫn lưu kết quả và giao dịch.
- Với đơn đang chờ, từ `pay_by` ẩn QR, từ `hold_until` giải phóng hàng nếu chưa duyệt. Tác vụ định kỳ ghi CANCELLED và EXPIRED cho đơn hết hạn. Đơn đã duyệt giữ hàng cho đến khi xuất hoặc hủy.
- Thời hạn trong view dùng thời điểm bắt đầu câu truy vấn. Khi **duyệt**, kiểm tra lại bằng `clock_timestamp()` sau khi khóa. Nếu đã tới hạn, không duyệt giữ cũ. Tiền đã nhận vẫn phải lưu để xử lý riêng.

## 6. Hợp đồng giao dịch cho Spring Boot

Một thao tác nghiệp vụ ghi dữ liệu chạy trong một phương thức dịch vụ `@Transactional` ở mức READ COMMITTED. Giữ cùng kết nối đến khi commit hoặc rollback. Dùng khóa trên đơn hiện có trước, nếu áp mã thì khóa voucher, sau đó khóa các SKU theo ID tăng dần. Khi tạo đơn mới, dùng `request_key` để lần gửi lại cùng yêu cầu trả về đơn trước. React không được truyền tổng tiền, quyền admin hay cờ đã thanh toán làm căn cứ duyệt.

| Thao tác | Các bước phải thực hiện cùng nhau |
|---|---|
| Nhập kho | Kiểm tra quyền, nhà cung cấp và các dòng đã gộp theo SKU. Khóa SKU, lưu các dòng IMPORT chung mã lô. Gửi lặp cùng mã và dữ liệu thì trả kết quả cũ. Nếu dữ liệu khác, từ chối toàn lô. |
| Đặt COD | Kiểm tra SKU còn bán, số lượng, giá và voucher, lưu đơn PENDING, dòng đơn, lịch sử và xóa đúng dòng giỏ. Không giữ. |
| Xác nhận COD | Khóa đơn PENDING, đọc các dòng cố định, gọi `require_stock` cho **toàn bộ** đơn, rồi chuyển CONFIRMED và ghi lịch sử. Nếu thiếu một dòng thì rollback. |
| Tạo QR | Kiểm tra giờ nhận và đơn đang chờ của khách, tính giá và voucher, gọi `require_stock` trước khi phát sinh giữ tạm. Kiểm tra giờ lần cuối. Lưu đơn PENDING, chi tiết, hạn, mã chuyển, lịch sử và giỏ. Sau commit mới trả QR. |
| Duyệt QR | Khóa đơn và các SKU đang giữ, khóa khoản thu liên quan, kiểm tra hạn, tổng đã khớp trừ số đã hoàn và chờ hoàn phải bằng tổng cần thu và giao dịch chưa gán sai đơn. Cập nhật xác minh, PAID, CONFIRMED và lịch sử. **Không gọi lại kiểm tra cấp giữ mới** vì máy đã dành cho đơn này. |
| Hủy hoặc hết hạn | Khóa đơn và SKU, kiểm tra quyền và trạng thái mới nhất. Chuyển CANCELLED, ghi lý do, lịch sử và xử lý tiền đã nhận riêng. Không tạo biến động vật lý khi nhả giữ. |
| Bàn giao | Khóa đơn CONFIRMED và SKU, kiểm tra QR đã trả đủ hoặc COD chưa thu. Ghi EXPORT âm đúng số máy từng dòng, chuyển SHIPPING, lưu lịch sử. |
| Kết thúc | Chuyển DELIVERED, ghi giờ giao, thu COD một lần. Hoặc chuyển RETURNING rồi RETURNED và ghi RETURN đúng số đạt, số lỗi, lý do. Kiểm tra số nhận thực tế trước khi ghi kho. |

### Dùng hàm kiểm kho thế nào?

```sql
-- Ví dụ trong một giao dịch đang mở. ID 12 và 17 chỉ để minh họa.
SELECT require_stock(ARRAY[12,17]::bigint[], ARRAY[1,2]::integer[]);
```

Hai mảng tương ứng từng vị trí, đã gộp SKU trùng. Nếu hợp lệ, hàm khóa dòng phiên bản và kiểm tra lượng khả dụng, **không tự tạo đơn hoặc thay đổi tồn**. Sau đó dịch vụ phải ghi phần giữ mới trước khi kết thúc cùng giao dịch. Gọi hàm bằng autocommit rồi mới lưu đơn sẽ làm mất tác dụng của khóa. Khi gặp `STOCK_UNAVAILABLE`, rollback và báo cho khách chọn lại máy. Không tái thử vô hạn.

**Thử đồng thời.** Trong hai phiên trên cùng database thử, để A32 còn 1. Phiên A bắt đầu giao dịch, gọi hàm, ghi đơn QR chờ và một dòng A32, chưa commit. Phiên B bắt đầu giao dịch khác và gọi hàm cho đơn COD cùng SKU. B phải chờ. Khi A commit, B đọc lại tồn và báo thiếu. Nếu A rollback thì B có thể tiếp tục. Luôn kiểm tra lại hạn sau khi chờ khóa đối với QR.

### Ranh giới của bản SQL

- PostgreSQL cưỡng chế khóa ngoại, mã duy nhất, số lượng và tiền hợp lệ trong từng dòng, một SKU mỗi đơn, một đơn QR chờ mỗi khách, giờ nhận đơn QR, hạn chuyển và hạn giữ, chống ghi trùng biến động và nhiều tổ hợp trạng thái sai.
- Spring Boot chịu trách nhiệm kiểm tra vai trò, chủ đơn, thứ tự chuyển trạng thái, hạn giữ, đủ dòng trong đơn, tổng tiền, số lượng nhập/xuất bằng số nguồn, đối chiếu tiền, trần hoàn, quyền đánh giá và không sửa lịch sử. Ghi trực tiếp bỏ qua dịch vụ có thể làm sai những quy tắc liên bảng, kể cả gây tồn âm.
- Dùng `Long` cho ID và tiền, `Instant` cho thời điểm, enum lưu chuỗi. Không gửi entity tài khoản hoặc giao dịch ngân hàng trực tiếp cho React. Đánh dấu `line_total` và `total_due` chỉ đọc khi ánh xạ JPA. Nếu chuyển DDL sang Flyway, để công cụ migration quản lý transaction và bỏ BEGIN/COMMIT ngoài cùng. Không để Hibernate tự đổi lược đồ song song.

## 7. Kiểm tra bản thiết kế

Khi chạy ứng dụng, dùng [hướng dẫn khởi động](KHOI-DONG-DU-AN.md). Flyway áp dụng V1–V5 theo thứ tự. Các lệnh dưới đây dành cho thử nghiệm SQL độc lập của thiết kế ban đầu, không nạp lại lược đồ trên database đã chạy Flyway.

Trong một database **trống chỉ dành cho thử nghiệm**, chạy từ thư mục gốc bằng tài khoản có quyền tạo bảng và hàm. Thay `laptop_test` bằng tên database thử của nhóm. SQL dùng schema mặc định của kết nối.

```sh
psql -X -v ON_ERROR_STOP=1 -d laptop_test -f database/schema.sql
psql -X -v ON_ERROR_STOP=1 -d laptop_test -f database/smoke-test.sql
```

Chỉ chạy lệnh đầu một lần trên database trống. Lệnh sau chạy lại được trên lược đồ thử không có dữ liệu khác. Kịch bản tạo dữ liệu minh họa trong giao dịch rồi rollback, bộ đếm ID vẫn có thể tăng. Tìm thông báo PASS và kiểm tra mã thoát 0.

**Phạm vi đã thử trên PostgreSQL 18.7.** Nạp lược đồ, danh mục nhiều nhóm, lọc cùng SKU, nhập trùng, voucher, giờ cấp và giữ QR, COD tranh máy cuối, giao dịch trùng, giao thành công và bảo hành, quá hạn, hoàn hàng COD có máy lỗi, tiền đến muộn, hoàn toàn bộ hoặc một phần và chặn ghi đè lần hoàn. Ca hai kết nối QR thắng COD được thử riêng ngoài tập lệnh smoke test. Đây là kiểm tra cơ sở dữ liệu. Tác vụ định kỳ, phân quyền và kiểm thử tích hợp Spring Boot/React còn ở bước triển khai sau.

## 8. Phân công quản lý dữ liệu

Xem mục 4 trong [phân công thành viên](PHAN-CONG-THANH-VIEN.md) để tra người phụ trách ghi từng bảng và cách phối hợp khi đặt hàng, duyệt QR, xuất kho hoặc nhận hàng quay về. Khi một thao tác liên quan nhiều module, dùng chung giao dịch theo mục 6.
