# TV2 — Giỏ → báo giá → đơn COD thật

> Báo cáo increment tại thời điểm triển khai. Xem [bàn giao TV2 hiện tại](../tv2-handoff/README.md) và [hợp đồng API đã cập nhật](../tv2-handoff/API.md) để dùng đúng luồng/DTO mới nhất; các số kiểm thử bên dưới là lịch sử của increment này.

> Đây là tài liệu mốc COD ban đầu. Hợp đồng hiện tại bổ sung deliveryMethod, quoteId, TTL và shippingFee; có migration V7. Xem [delivery checkout](../tv2-delivery/README.md) để chạy/review phiên bản hiện tại; payload preview/đặt đơn bên dưới là lịch sử trước V7.

Phần này tiếp nối [quản trị voucher](../tv2-voucher-admin/README.md) và [giỏ hàng](../tv2-cart/README.md). Khách có thể chọn một phần giỏ, áp voucher, nhập thông tin nhận hàng, tạo COD và xem đơn đã lưu qua API TV3. QR là đầu việc tiếp theo.

## Nhìn luồng chạy

```mermaid
flowchart TD
    A[Giỏ thật trong PostgreSQL] --> B[Chọn những dòng cần mua]
    B --> C[POST checkout/preview]
    C --> D[Giá catalog hiện tại + tồn khả dụng + voucher_discount]
    D --> E[Khách xem tổng tiền và nhập địa chỉ]
    E --> F[Lưu requestKey UUID theo tài khoản trong sessionStorage]
    F --> G[POST checkout/orders]
    G --> H{Báo giá còn khớp?}
    H -- Không --> I[409 · Giữ nguyên giỏ · Xem và đồng ý thông tin mới]
    I --> C
    H -- Có --> J[OrderCreationService: đơn + snapshot + lịch sử]
    J --> K[Xóa đúng các dòng đã mua trong cùng transaction]
    K --> L[Chi tiết đơn TV3 · PENDING / UNPAID]
    G -. Mất phản hồi / F5 .-> M[GET orders/by-request-key/UUID]
    M --> L
```

COD chỉ kiểm tra tồn ở thời điểm đặt, **chưa giữ hoặc xuất máy**. Cửa hàng kiểm tra lại tồn khi xác nhận. Preview không tiêu lượt voucher; lượt dùng được tính từ đơn theo chính sách SQL hiện có.

![Chọn một phần giỏ, voucher và báo giá thật](images/checkout-desktop.png)

![Đơn COD sau khi lưu và tải lại](images/order-cod.png)

<details>
<summary>Ảnh báo giá thay đổi và màn hình điện thoại</summary>

![Đổi voucher sau preview: chặn đặt và yêu cầu xác nhận mới](images/quote-changed.png)

![Checkout 390px](images/checkout-mobile.png)

</details>

## Cách review nhanh

1. Chạy PostgreSQL, backend có dữ liệu catalog/tồn và tài khoản CUSTOMER/ADMIN. Không cần migration mới. Đăng nhập và CSRF dùng cơ chế TV1 hiện tại.
2. Bật frontend: `$env:VITE_REAL_MODULES='auth,user,cart,voucher,checkout,order'`; đặt `API_TARGET` trỏ backend rồi chạy `npm.cmd run dev`.
3. Với CUSTOMER, vào `/cart`, dùng **Thêm laptop** để lấy SKU thật. Thêm hai cấu hình; chọn **Tiến hành đặt hàng**, bỏ chọn một dòng.
4. Áp mã được ADMIN tạo tại `/admin/vouchers`, nhập địa chỉ, xem báo giá và đặt COD. Kết quả mở `/orders/{id}`. F5 vẫn giữ đơn, `/orders` hiển thị lịch sử; dòng không chọn còn trong giỏ.
5. Để thử xung đột, sau preview sửa giá trị voucher ở cửa sổ ADMIN rồi đặt đơn. Backend trả 409 và không ghi đơn/xóa giỏ. Khách phải xem báo giá mới và bấm **Đồng ý thông tin mới**.

Preview local của phiên làm việc: frontend `http://127.0.0.1:15173`, backend `http://127.0.0.1:18080`, Swagger `/swagger-ui/index.html`. Mật khẩu review ngẫu nhiên nằm ngoài repo trong `../.tools/voucher-review-credentials.json`; không dùng cho triển khai. Hai PostgreSQL local review/test tách biệt, không cần bật Docker cho preview này.

Đã chuẩn bị giỏ có hai SKU cho `customer-a@example.test` và mã **TV2COD** (giảm 1.000.000đ cho hàng từ 10.000.000đ, hiệu lực bảy ngày từ lúc chuẩn bị). Tồn/giá vẫn kiểm tra lại trên máy chủ; dữ liệu preview chỉ phục vụ review local.

## API và quyền sở hữu

Cả ba API chỉ cho CUSTOMER, lấy user từ phiên JWT. Hai POST cần `X-XSRF-TOKEN`. Không nhận `userId`, giá tự khai hoặc tổng tiền tự khai ngoài phần xác nhận `expectedQuote`; trường lạ trả 400.

| API (prefix `/api/v1`) | Đầu vào | Kết quả |
| --- | --- | --- |
| `POST /checkout/preview` | `{cartItemIds:[7], voucherCode:"SALE"}` | 200 báo giá, không thay dữ liệu |
| `POST /checkout/orders` | Payload dưới đây | 200 đơn mới hoặc đơn cũ khi gửi lặp |
| `GET /checkout/orders/by-request-key/{uuid}` | UUID lần gửi trước | 200 đơn của mình; 404 `CHECKOUT_ATTEMPT_NOT_FOUND` nếu chưa có |

```json
{
  "requestKey": "b94d6167-0d37-4a2c-8b4b-7b3a11a60131",
  "cartItemIds": [7],
  "recipientName": "Nguyễn An",
  "recipientPhone": "0901234567",
  "shippingAddress": "123 Đường A, TP.HCM",
  "paymentMethod": "COD",
  "voucherCode": "SALE",
  "expectedQuote": {
    "items": [{"cartItemId": 7, "variantId": 12, "quantity": 2, "unitPrice": 20000000}],
    "discountAmount": 1000000,
    "totalDue": 39000000
  }
}
```

`preview` trả `items` (cartItemId, variantId, sku, productName, configuration, warrantyMonths, quantity, unitPrice, lineTotal), `subtotal`, `discountAmount`, `shippingFee:0`, `totalDue`, `voucherCode`, `serverNow`, `availablePaymentMethods:["COD"]`. Code được trim/viết hoa; không áp voucher gửi null. Đơn trả DTO `OrderResponse` hiện có của TV3.

`expectedQuote` thể hiện khách đồng ý giá nào; backend luôn lấy số lượng từ giỏ, snapshot từ catalog và tính lại voucher. Không khớp trả `CHECKOUT_QUOTE_CHANGED` 409. Chọn tối đa 100 dòng, không trùng; thiếu/khác chủ trả `CART_ITEM_NOT_FOUND` 404. QR trả `CHECKOUT_PAYMENT_UNAVAILABLE` 409. Voucher hết hạn/không đủ điều kiện trả `VOUCHER_NOT_APPLICABLE`, hết quota trả `VOUCHER_LIMIT_REACHED`, thiếu tồn trả `STOCK_UNAVAILABLE` (đều 409). Tiền vượt miền số nguyên an toàn của JavaScript trả `CART_TOTAL_TOO_LARGE`.

## Transaction và chống trùng

```mermaid
sequenceDiagram
    participant UI as Checkout
    participant TV2 as CheckoutService
    participant DB as PostgreSQL
    participant TV3 as OrderCreationService
    UI->>TV2: POST cùng requestKey và expectedQuote
    TV2->>DB: Khóa buyer đang hoạt động
    TV2->>TV3: Tìm đơn cùng buyer + requestKey
    alt Đã có cùng nội dung nghiệp vụ
        TV3-->>UI: Trả lại đơn cũ
    else Chưa có
        TV2->>DB: Lấy giỏ thuộc buyer, khóa voucher
        TV2->>DB: Khóa SKU tăng dần, kiểm tồn, lấy snapshot
        TV2->>DB: voucher_discount và đối chiếu expectedQuote
        TV2->>TV3: createOrder trong cùng transaction
        TV3->>DB: Lưu đơn + dòng snapshot + lịch sử đầu tiên
        TV2->>DB: Xóa đúng dòng đã chọn; COMMIT
        TV2-->>UI: Đơn COD đã lưu
    end
```

- Gửi lại cùng key/nội dung trả đơn cũ trước khi xét lại giỏ đã xóa hoặc quota đã hết. Cùng key nhưng thay người nhận/địa chỉ/phương thức/voucher/giá/số lượng trả `CHECKOUT_REQUEST_KEY_REUSED` 409. Đối chiếu theo nội dung đơn đã lưu; ID dòng giỏ cũ không được lưu vào đơn.
- Buyer lock dùng chung với cart và đóng tài khoản; voucher lock bảo vệ quota giữa nhiều khách; SKU lock theo dịch vụ inventory hiện có. Mọi lỗi rollback cả đơn, lịch sử và xóa giỏ.
- Giao diện chỉ lưu UUID theo user trong sessionStorage trước khi gửi, không lưu địa chỉ. Sau lỗi mạng hoặc F5, tra kết quả trước khi cho gửi tiếp; không tự POST lại. Nếu không tra được, khóa nút đặt và cho **Kiểm tra lại kết quả**. Chỉ xóa UUID khi đã biết đơn tồn tại.
- Frontend yêu cầu auth/cart/voucher/checkout/order cùng thật hoặc cùng demo để mở checkout; auth/order cùng nguồn để mở đơn. Dữ liệu thật không đi qua mockStore. Demo giữ trang cũ riêng.

## Kiểm chứng và phạm vi còn lại

Chạy `npm.cmd test` và `npm.cmd run build` trong frontend; trên Node 25/Windows đặt `NODE_OPTIONS=--no-experimental-webstorage`. Chạy `mvnw.cmd -B -ntp -Pintegration verify` trong backend với `TEST_DB_URL/USERNAME/PASSWORD` trỏ DB `laptop_store_test`. Không chạy hai tiến trình Maven cùng thư mục `target`.

Các ca PostgreSQL bao phủ preview, COD một/nhiều dòng, snapshot, giá/số lượng/voucher đổi, quota toàn cục/cá nhân, hạn/min/cap, rollback, ownership/role/CSRF, đầu vào số nguyên và thông tin nhận hàng, gửi đồng thời cùng key, tra kết quả và tranh chấp đóng tài khoản. Kịch bản Chromium kiểm tra cả mất phản hồi POST sau khi máy chủ đã commit rồi F5, xác nhận chỉ có một đơn cho lần gửi đó.

Kết quả nghiệm thu 01/01/2027:

- Backend: **215 unit + 171 integration test**, không bỏ qua; riêng checkout có 13 ca PostgreSQL mới. Đã ổn định fixture hết hạn của `JwtSecurityIT` bằng mốc JVM đã qua một giây; không đổi xử lý xác thực.
- Frontend: **143 test** đạt, TypeScript/Vite build đạt. Còn cảnh báo bundle khoảng 767 kB lớn hơn 500 kB.
- SQL smoke V1–V6 trên DB riêng đạt và rollback dữ liệu.
- Chromium: COD subset, voucher đổi → 409 → đồng ý lại, F5 chi tiết đơn, A/B và ADMIN bị chặn, hồ sơ không đổi, tồn không bị giữ, mobile 390px không tràn, mất phản hồi sau commit → F5 khôi phục đúng key/đơn; không có page error.
- Rà soát độc lập phát hiện dòng hiển thị lấy từ GET giỏ có thể cũ hơn preview. Đã tái hiện bằng test thất bại và sửa các dòng được chọn để hiển thị snapshot báo giá. Test SSR và Chromium với giỏ cũ một máy/giá cũ so với preview hai máy/giá hiện tại đều đạt sau sửa. QR, catalog storefront và ghép PR đang chờ được giữ ngoài phạm vi theo spec.

Chưa triển khai checkout QR và điều phối giữ máy TV4. Catalog storefront vẫn là phần tích hợp của TV5/TV1; nút **Thêm laptop** ở giỏ lấy SKU thật để review độc lập. Chưa merge các PR khác, chưa push nhánh. Không thêm thư viện hoặc thay schema.
