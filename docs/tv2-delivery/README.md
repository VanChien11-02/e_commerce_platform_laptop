# TV2 — Giao hàng và báo giá checkout

> Báo cáo increment tại thời điểm triển khai. Xem [bàn giao TV2 hiện tại](../tv2-handoff/README.md) và [hợp đồng API đã cập nhật](../tv2-handoff/API.md) để dùng đúng luồng/DTO mới nhất; các số kiểm thử bên dưới là lịch sử của increment này.

> Cập nhật tiếp theo: [checkout QR và trang thanh toán thật](../tv2-checkout-qr/README.md) đã được triển khai. Các ghi chú COD-only/QR chưa tích hợp dưới đây mô tả mốc delivery trước increment QR. [Provider Google](../tv2-google-delivery/README.md) đã có mã tích hợp, chờ key để nghiệm thu live; dọn quote vẫn còn chờ.

Checkout thật cho chọn **nhận tại cửa hàng, giao tiêu chuẩn hoặc giao nhanh**. Backend tính phí, phát báo giá có hạn và lưu snapshot giao hàng trên đơn. Lab dùng tuyến đường mẫu, **chưa gọi Google**. Thanh toán checkout hiện hỗ trợ COD; QR tiếp tục là đầu việc phối hợp TV4.

Mở [Checkout Lab](http://127.0.0.2:15174/__lab/) sau khi chạy `./labs/checkout/Start-Lab.ps1`. [Hướng dẫn lab](../../labs/checkout/README.md) có 25 ca chạy thật và hai checklist QR chưa tích hợp.

## Thử theo thứ tự này

| Ca | Quan sát |
| --- | --- |
| G01 | Phí giao tiêu chuẩn/giao nhanh được chốt và lưu lại khi tải đơn |
| G04 | Đổi địa chỉ, rồi đổi cách giao khi response cũ còn chạy; đơn giữ đúng phí mới |
| G03 | Quote hết hạn: DB từ chối; UI khóa đặt, cần lấy lại báo giá và đồng ý |
| G05 / D02 | Lỗi tuyến, quota, timeout, địa chỉ mơ hồ hoặc ngoài vùng không biến thành giao miễn phí |
| D01 / D03 | Làm tròn 5.001m; chặn sửa phí, địa chỉ, phương thức và quote người khác |
| D04 | Admin bàn giao tại quầy, thu COD, xuất kho đúng một lần và bắt đầu bảo hành |
| L08 / L09 / L17 | Mất phản hồi sau commit, response đảo thứ tự, TCP retry vẫn chống trùng đơn |

Mỗi lần **Chạy tự động** dùng batch mới. Có thể bỏ tick mở cửa sổ để chạy nền; tab Dòng thời gian và Dữ liệu hiển thị request, phí giao và quote đã dùng cho đơn nào. Với thử tay, **Nạp tình huống mới → Mở khách A → chọn cách nhận máy** trước khi chờ báo giá. Nút **Cho báo giá hết hạn (DB)** chỉ tác động quote chưa dùng của A/B trong batch hiện tại.

![Checkout chọn giao nhanh, phí được chốt qua API](images/checkout-delivery.png)

<details><summary>Ảnh hết hạn, async và bàn giao tại cửa hàng</summary>

![Báo giá hết hạn khóa nút đặt](images/quote-expired.png)

![Địa chỉ và phương thức mới vẫn đúng khi response cũ về sau](images/delivery-async.png)

![Đơn pickup sau bàn giao COD và kích hoạt bảo hành](images/pickup-delivered.png)

![Quota khóa giao tận nơi](images/delivery-unavailable.png)

![Checkout trên màn hình 390px](images/checkout-mobile.png)

</details>

## Luồng và tính nhất quán

```mermaid
sequenceDiagram
    participant UI as Checkout
    participant API as Backend
    participant Route as Route provider
    participant DB as PostgreSQL
    UI->>API: delivery-settings / delivery-options(address)
    API->>Route: Giải quyết địa chỉ và road distance
    Route-->>API: Khoảng cách hoặc không khả dụng
    API-->>UI: Các lựa chọn và phí dự kiến
    UI->>API: preview(cartIds, voucher, method, address)
    API->>Route: Tính tuyến trước transaction
    API->>DB: Khóa buyer/voucher/SKU, tính hàng và lưu quote
    API-->>UI: quoteId + expiresAt + delivery snapshot + tổng
    UI->>API: orders(requestKey, quoteId, context, expectedQuote)
    API->>DB: Khóa buyer/quote; kiểm giá, TTL trước và sau khóa SKU
    alt Quote còn hợp lệ
        API->>DB: Tạo đơn + delivery snapshot + dùng quote + xóa dòng giỏ
        API-->>UI: Một orderId
    else Quote hoặc dữ liệu đã thay đổi
        API-->>UI: 409, rollback; xem và đồng ý báo giá mới
    end
    UI->>API: by-request-key khi mất phản hồi / F5
    API-->>UI: Đơn cũ; không tạo lại
```

Không gọi dịch vụ tuyến đường trong transaction giữ khóa hàng/voucher. Quote gắn với khách, dòng giỏ và giá/cấu hình, voucher, địa chỉ, phương thức và phiên bản chính sách. TTL mặc định 300 giây theo DB; kiểm tra lại sau thời gian chờ khóa. Đồng hồ đơn điệu trên UI tính từ lúc bắt đầu request, trừ cả thời gian chờ phản hồi; quyết định cuối vẫn ở server. Cách tính bảo thủ có thể yêu cầu làm mới sớm khi request bị chậm, không cấp lại đủ TTL lúc response đến. Replay cùng requestKey/payload trả đúng đơn cũ kể cả sau TTL; quote chỉ tạo tối đa một đơn.

Đổi địa chỉ hoặc phương thức làm vô hiệu dữ liệu hiển thị cũ ngay. Query có khóa đầy đủ theo ngữ cảnh và AbortSignal; response cũ về muộn không ghi đè báo giá mới. Làm mới quote hết hạn không tự đặt hàng, khách phải đồng ý thông tin mới.

COD PENDING chưa giữ máy. Confirm mới giữ kho. Với PICKUP, `/ship` bị chặn; `/pickup` dành cho admin trên COD CONFIRMED, thực hiện xuất kho và giao thành công/PAID/bảo hành trong cùng transaction. Giữ các trạng thái cũ để tương thích TV3; UI ghi rõ bàn giao tại cửa hàng. Đơn cũ có `delivery=null` hiển thị là chưa có snapshot, không tự suy diễn phương thức giao.

## API thay đổi

Các API checkout chỉ cho CUSTOMER và lấy chủ sở hữu từ JWT. POST cần CSRF theo TV1. Trường lạ bị 400.

| API | Nội dung |
| --- | --- |
| `GET /api/v1/checkout/delivery-settings` | Điểm xuất phát, provider, phiên bản chính sách, TTL và địa chỉ fixture nếu bật |
| `POST /api/v1/checkout/delivery-options` | `{shippingAddress}` → options với `available`, `fee`, khoảng cách, ETA, lý do; phí không khả dụng là `null` |
| `POST /api/v1/checkout/preview` | `{cartItemIds,voucherCode,deliveryMethod,shippingAddress}` → quote có `quoteId`, `serverNow`, `expiresAt`, `delivery`, `shippingFee`, `totalDue` |
| `POST /api/v1/checkout/orders` | Payload cũ bổ sung bắt buộc `quoteId`, `deliveryMethod`, `expectedQuote.shippingFee`; địa chỉ phải khớp quote |
| `GET /api/v1/orders/{id}` | Thêm `delivery` snapshot: method, provider, origin/destination, distanceMeters, fee, ETA, policyVersion, quoteId |
| `POST /api/v1/admin/orders/{id}/pickup` | Admin bàn giao COD tại quầy; không nhận số tiền hoặc khoảng cách client tự khai |

`deliveryMethod`: `PICKUP`, `STANDARD`, `EXPRESS`. `expectedQuote` gồm `items[{cartItemId,variantId,quantity,unitPrice}]`, `discountAmount`, `shippingFee`, `totalDue`. Đây là xác nhận của người mua; server luôn tính lại và so sánh. Không nhận `userId`, `distanceMeters` hay `fee` ở cấp payload đặt hàng.

Các lỗi mới: `CHECKOUT_QUOTE_NOT_FOUND` (404, gồm quote khác chủ); `CHECKOUT_QUOTE_EXPIRED`, `CHECKOUT_QUOTE_USED`, `DELIVERY_POLICY_CHANGED`, `DELIVERY_UNAVAILABLE`, `DELIVERY_NOT_CONFIGURED` (409). Thay context/giá trả `CHECKOUT_QUOTE_CHANGED`; cùng key khác nội dung trả `CHECKOUT_REQUEST_KEY_REUSED`. Không làm tròn lỗi tuyến thành 0đ.

## Chính sách mẫu và cấu hình

Điểm xuất phát **227 Nguyễn Văn Cừ, TP.HCM**. Đây là quyết định triển khai mẫu để review, không phải yêu cầu từ giảng viên.

| Cách nhận | Phí mẫu | Giới hạn |
| --- | --- | --- |
| Tại cửa hàng | 0đ, không cần route | Chờ cửa hàng xác nhận sẵn sàng |
| Tiêu chuẩn | 20.000đ/5km đầu + 3.000đ/km vượt, làm tròn lên | 50km, ETA 1–2 ngày |
| Nhanh | 35.000đ/3km đầu + 5.000đ/km vượt, làm tròn lên | 20km, ETA 2–4 giờ |

`DELIVERY_PROVIDER=NONE` mặc định: chỉ pickup, không tự giao miễn phí. `FIXTURE` cần bật tường minh và profile `dev` hoặc `it`; cấu hình ngoài môi trường này làm startup thất bại. Lab tự bật FIXTURE. Không cần key Google.

Các biến backend: `DELIVERY_ORIGIN_ADDRESS`, `DELIVERY_POLICY_VERSION`, `DELIVERY_QUOTE_TTL_SECONDS` (30–900). Đổi chính sách phải đổi version, quote cũ bị từ chối, snapshot đơn đã tạo giữ nguyên. Các địa chỉ fixture được backend trả trong settings; khoảng cách không đến từ client. Địa chỉ tự gõ ngoài danh mục chưa được giải quyết trong chế độ này.

Flyway **V7** thêm `checkout_quotes` và `orders.delivery_snapshot` JSONB; check ràng buộc phí snapshot bằng phí đơn, đích bằng địa chỉ đơn. Không sửa migrations cũ. Khởi động backend tự migrate; database cũ giữ nguyên lịch sử.

## Phạm vi tiếp theo

Nối Google Routes cần Cloud project, billing và key hạn chế ở backend, xử lý địa chỉ/geocoding, timeout/quota và giới hạn chi phí. Trong increment này chỉ hoàn thiện chỗ cắm provider và hành vi khi route lỗi. QR chưa có lựa chọn hoạt động trong checkout; G02/G06 thể hiện rõ khoảng trống, không đánh dấu đạt.

Chưa có tác vụ dọn quote hết hạn; cần retention khi triển khai lâu dài. Lab local không chuyển tiền thật. Bảng phí/ETA cần nhóm thống nhất trước demo chính thức.

## Nghiệm thu local 02/01/2027

Backend `mvnw verify -Pintegration`: **219 unit + 183 integration tests**, không lỗi; PostgreSQL chạy toàn bộ V1–V7. SQL smoke trên DB thử riêng đạt và rollback. Frontend **155 tests** và production build đạt; còn cảnh báo bundle khoảng776kB. Máy dùng Node25 nên lệnh test đặt tạm `NODE_OPTIONS=--no-experimental-webstorage` rồi khôi phục, tránh native localStorage của Node ảnh hưởng test môi trường không có DOM.

Lab **25/25 runner**, 13 toolkit tests, 2 receipt trực tiếp, PowerShell lifecycle, delivery UI và console UI đều đạt. Browser kiểm cả390px không tràn ngang, không page error. G03 kiểm DB-expiry thật và tiến riêng clock đơn điệu UI khi response đang bị giữ, không tiến timeout mạng hoặc sửa payload; G04 đảo thứ tự response cả options và preview; D04 kiểm UI admin + một EXPORT, PAID và bảo hành sau F5. Chưa gọi Google hoặc chuyển tiền thật.

Rà soát độc lập toàn bộ increment phát hiện một lỗi quan trọng về TTL: thời gian truyền response chưa được trừ trên UI. Đã sửa bằng mốc request-start gắn với quote cho cả countdown và kiểm tra trước submit; unit và browser regression tái hiện lỗi rồi đạt sau sửa. Không còn phát hiện Critical/Important chưa xử lý, không có Minor hoãn lại.

Các quyết định giữ phạm vi: Google thật/geocoding/key/billing chờ tích hợp nên địa chỉ thật tùy ý chưa được định tuyến; QR/payment-window chờ TV4 nên checkout hiện chỉ COD; dọn quote hết hạn chờ chính sách retention nên bảng quote sẽ tăng dần nếu dùng lâu. Các giới hạn này được hiển thị hoặc ghi rõ, không được tính là ca đã tích hợp.
