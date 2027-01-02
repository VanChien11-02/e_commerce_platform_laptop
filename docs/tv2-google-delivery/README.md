# TV2 — Giao hàng qua Google

> Báo cáo increment tại thời điểm triển khai. Xem [bàn giao TV2 hiện tại](../tv2-handoff/README.md) và [hợp đồng API đã cập nhật](../tv2-handoff/API.md) để dùng đúng luồng/DTO mới nhất; các số kiểm thử bên dưới là lịch sử của increment này.

Đã có provider **GOOGLE**: backend kiểm tra địa chỉ bằng Geocoding và lấy quãng đường đường bộ bằng Routes, sau đó áp bảng phí của cửa hàng. Giao diện yêu cầu bấm **Kiểm tra địa chỉ**, không gọi Google theo từng lần gõ. Luồng quote, COD/QR, chống gửi lặp và snapshot phí giữ nguyên.

**Chưa có Google Cloud project/key trong phiên làm việc này.** Mã tích hợp đã kiểm bằng HTTP server giả lập đúng hợp đồng Google; chưa xác minh địa chỉ Việt Nam, billing, quyền key hoặc kết quả tuyến từ Google thật. Preview chính vẫn chạy FIXTURE, không âm thầm chuyển sang Google và không giả kết quả là dữ liệu Google đã xác minh.

## Luồng

```mermaid
sequenceDiagram
    actor K as Khách
    participant UI as Checkout
    participant API as Backend
    participant GEO as Google Geocoding
    participant ROUTE as Google Routes
    participant DB as PostgreSQL
    K->>UI: Nhập địa chỉ đầy đủ, bấm kiểm tra
    UI->>API: delivery-options(shippingAddress)
    API->>API: Kiểm input, quota local và slot đồng thời
    API->>GEO: Geocode, giới hạn Việt Nam
    GEO-->>API: Một địa điểm chính xác hoặc lỗi
    API->>ROUTE: Origin placeId -> destination placeId, DRIVE
    ROUTE-->>API: distanceMeters
    API-->>UI: Cách giao, phí, quãng đường tham khảo hoặc lý do khóa
    K->>UI: Chọn phương thức giao
    UI->>API: preview(cart, voucher, address, method)
    API->>GEO: Kiểm tuyến lại trước khi cấp quote
    API->>ROUTE: Lấy quãng đường
    API->>DB: Tính hàng/voucher và lưu giá đã chốt
    Note over API,DB: Không lưu khoảng cách/nội dung Google vào quote hoặc đơn
    UI->>API: Đặt COD/QR với quoteId và expectedQuote
    API->>DB: Kiểm quote/giá/tồn, tạo đơn nguyên tử
    API-->>UI: Đơn có phí giao đã chốt, không gọi Google lúc place
```

Mọi Google request kết thúc trước transaction giữ khóa buyer/voucher/SKU. Place dùng quote còn hạn5 phút, kiểm giá/tồn/voucher và phiên bản chính sách như trước. Provider lỗi sau khi đã cấp quote không tự làm mất giá cam kết còn hiệu lực.

## Cách bật khi có Cloud project

1. Tạo/chọn Google Cloud project và bật billing; bật **Geocoding API** và **Routes API**. Tạo key riêng cho backend, giới hạn key theo hai API và IP egress của server phù hợp. Không dùng HTTP-referrer restriction cho key server, không đặt key trong `VITE_*`, Git, ảnh hay chat.
2. Lấy place ID đúng điểm cửa hàng bằng [Place ID finder](https://developers.google.com/maps/documentation/javascript/examples/places-placeid-finder). Điểm hiển thị mẫu hiện là227 Nguyễn Văn Cừ, TP.HCM; operator cần xác nhận place ID khớp vị trí thực. Không dùng placeholder trong môi trường thật.
3. Đặt các biến backend sau bằng cấu hình local bí mật. Có mẫu ở [backend/.env.example](../../backend/.env.example); file này chỉ tham khảo, Spring Boot không tự đọc nó. Với Docker Compose, điền root `.env` đã được Git bỏ qua; Compose đã ánh xạ các biến.
4. Cài quota trong Google Cloud và cảnh báo ngân sách, rồi khởi động lại backend. Thử một địa chỉ thực biết rõ, một địa chỉ mơ hồ và một điểm ngoài vùng; kiểm trên Google Cloud Metrics/Billing và F5 đơn để đối chiếu phí. Đây là bước nghiệm thu live còn cần làm khi có key.

| Biến | Giá trị / ý nghĩa |
| --- | --- |
| `DELIVERY_PROVIDER` | `NONE` mặc định, `FIXTURE` cho dev/it, hoặc `GOOGLE` |
| `DELIVERY_GOOGLE_API_KEY` | Key backend, bắt buộc với GOOGLE |
| `DELIVERY_GOOGLE_ORIGIN_PLACE_ID` | ID vị trí cửa hàng, bắt buộc với GOOGLE |
| `DELIVERY_GOOGLE_TIMEOUT_MS` |2500 mặc định, cho phép500–5000 mỗi HTTP request |
| `DELIVERY_GOOGLE_MAX_REQUESTS_PER_MINUTE` |20 mặc định, đếm bảo thủ số HTTP request |
| `DELIVERY_GOOGLE_MAX_REQUESTS_PER_DAY` |200 mặc định, theo ngày UTC |
| `DELIVERY_GOOGLE_MAX_CONCURRENT` |2 lượt resolve đồng thời mặc định, tối đa8 |
| `DELIVERY_ORIGIN_ADDRESS` | Địa chỉ hiển thị của cửa hàng |
| `DELIVERY_POLICY_VERSION` | Tăng phiên bản khi thay bảng phí/điểm xuất phát/place ID |

GOOGLE thiếu/sai định dạng key hoặc origin ID làm startup thất bại rõ ràng. Không tự dùng fixture hay giao miễn phí. Nếu muốn chạy khi chưa có key, dùng NONE (chỉ nhận tại cửa hàng) hoặc FIXTURE có nhãn trong dev/it.

Một lượt kiểm tra địa chỉ rồi lấy một quote có thể dùng tối đa **4 Google HTTP calls**; đổi voucher/cách giao để lấy quote mới có thể phát sinh2 calls nữa. Lỗi geocode có thể dùng ít hơn nhưng vẫn được giữ ngân sách bảo thủ. Không tự retry hoặc đi theo redirect. Bộ đếm trong app là theo process, reset khi restart và không cộng gộp nhiều instance; **Google Cloud quota mới là giới hạn bền vững cho chi phí**, cảnh báo ngân sách không phải cơ chế tự cắt dịch vụ.

## Địa chỉ, phí và lỗi

Chỉ chấp nhận đúng một geocode ở Việt Nam, không partial match, có place ID, loại street_address/premise/subpremise và độ chính xác ROOFTOP hoặc RANGE_INTERPOLATED. Địa chỉ quá ngắn, mơ hồ, nhiều kết quả, centroid hoặc ngoài Việt Nam được yêu cầu nhập lại. Đây là kiểm tra kỹ thuật theo Google, không thay thế việc cửa hàng xác nhận khả năng giao tới địa chỉ thực.

Routes dùng DRIVE/TRAFFIC_UNAWARE, không lấy tuyến thay thế; field mask chỉ `routes.distanceMeters`. Quãng đường phải là số nguyên dương hợp lệ. Thiếu route, số âm/lẻ/quá lớn, JSON sai, response lớn hơn64KiB, timeout,403/429/5xx đều khóa giao tận nơi bằng lý do đã làm sạch. Không trả raw vendor error, URL có key hoặc response Google về UI/log. Google key chỉ nằm trong request backend tới endpoint HTTPS cố định; endpoint không cấu hình được từ client/env.

Phí tiêu chuẩn20.000đ/5km đầu +3.000đ/km vượt, tối đa50km; nhanh35.000đ/3km đầu +5.000đ/km vượt, tối đa20km, làm tròn phần vượt lên. Đây là chính sách mẫu của nhóm, không phải giá Google hay hãng vận chuyển. Không có route thì phí unavailable=`null`; chỉ pickup được miễn phí một cách độc lập.

## Dữ liệu và giao diện

- Google distance chỉ dùng tạm cho tính phí và hiển thị options có attribution **Google Maps**. Không lưu raw response, formatted_address, tọa độ, route geometry hoặc Google distance vào DB/localStorage/log.
- Quote và đơn lưu **phí thương mại do cửa hàng chốt**, phương thức, ETA mẫu, địa chỉ do khách nhập, provider và policyVersion; `delivery.distanceMeters=null` với GOOGLE. FIXTURE vẫn giữ khoảng cách mẫu để tương thích ca cũ. Không cần migration mới.
- Ledger do server phát và ràng buộc owner/context; Google quote không nhận khoảng cách/fee do client tự khai. Khi đặt, kiểm fee thuộc bảng phí và cùng version/origin/provider, cùng giá đã cấp; không gọi Google lại trong transaction.
- Sửa địa chỉ hủy hiệu lực check/options/quote ngay; phải kiểm tra lại đúng nội dung mới. Không tự đổi cách giao đã chọn hoặc dùng response cũ đến muộn. Không refetch options khi focus và không giữ cache options sau khi rời query.
- Trước check có thông tin địa chỉ sẽ được gửi tới Google; cạnh dữ liệu tuyến có attribution và link điều khoản/quyền riêng tư Google. Trước khi công khai dịch vụ, nhóm cần cung cấp trang điều khoản và chính sách riêng tư của website phù hợp với việc gửi địa chỉ đến Google và điều khoản Maps Platform.

## Kiểm chứng

Kiểm thử provider thực hiện HTTP thật đến **local synthetic upstream**, kiểm URL encoding/country filter, POST/header/field mask, các geocode không chính xác, route sai kiểu/giá trị, quota/redirect/error redaction, timeout trước/sau header, giới hạn body, budget rollover và concurrency. PostgreSQL kiểm options→quote→đơn, không network khi có transaction/ở bước place, phí và snapshot redaction, F5/replay, owner/forged fee và provider failure/pickup.

Browser dùng server test-classpath `GoogleBrowserPreview`, schema `google_browser_*` trong DB thử được chặn tên, host `.3`, key tổng hợp và HTTP upstream giả lập. Banner trong ảnh ghi rõ chưa gọi Google thật. Runner `backend/src/test/browser/google-delivery-smoke.mjs` kiểm explicit check, edit invalidation, phí theo response mới, quota trước place vẫn dùng quote, snapshot không lưu Google distance, quota/partial-match và mobile. Không có key/project/billing thật trong kiểm thử này.

## Tham khảo chính thức

- [Geocoding request và precision/partial match](https://developers.google.com/maps/documentation/geocoding/requests-geocoding)
- [Compute Routes, headers và field mask](https://developers.google.com/maps/documentation/routes/compute_route_directions)
- [Geocoding policies](https://developers.google.com/maps/documentation/geocoding/policies) · [Routes policies](https://developers.google.com/maps/documentation/routes/policies)
- [Google Maps API security best practices](https://developers.google.com/maps/api-security-best-practices)

Đã đối chiếu tài liệu02/01/2027. Hạn chế lưu dữ liệu Google và attribution là lý do snapshot chỉ lưu phí của cửa hàng. Phần dọn quote và nghiệm thu/bàn giao TV2 tổng thể vẫn thuộc đầu việc3–4; QR đã có trong [increment trước](../tv2-checkout-qr/README.md).

## Bằng chứng và kết quả

![Google mode với upstream HTTP giả lập, kiểm địa chỉ rồi chốt phí](images/google-options.png)

![Quota khóa giao tận nơi, nhận tại cửa hàng vẫn có](images/google-quota.png)

<details><summary>Giao diện390px</summary>

![Google delivery trên màn hình nhỏ](images/google-mobile.png)

</details>

Nghiệm thu local02/01/2027: backend `mvnw verify -Pintegration` đạt **231 unit +199 integration tests**; frontend **169 tests** và production build đạt. Node25 dùng `NODE_OPTIONS=--no-experimental-webstorage`, chạy một worker để tránh timeout import khi máy đang chạy nhiều JVM. Còn cảnh báo bundle khoảng788kB. `docker compose config --quiet` đạt. Browser bốn nhóm ca ở trên đạt, không page error/overflow390px; mỗi ảnh đều ghi rõ upstream giả lập, **không phải bằng chứng Google live**.

Rà soát cuối đã phát hiện và xử lý hai lỗi quan trọng: các nút refresh quote có thể gọi tay dù query bị disabled, và JDK HTTP client có thể retry kết nối ngoài budget. Query function cùng mọi nút refresh nay kiểm lại deliveryReady; browser regression kiểm cả Áp dụng cùng voucher và Thử lại sau khi sửa địa chỉ. Transport dùng Apache HttpClient5 do Spring Boot quản lý phiên bản, tắt automatic retries/redirects; worker, queue, thời gian và body đều có giới hạn. Ca upstream đóng kết nối trước header đã tái hiện2 requests trước sửa và đúng1 sau sửa. Ví dụ env giữ nguyên toàn bộ biến DB/JWT/mail/demo cũ rồi bổ sung delivery.

Sau sửa từ rà soát, toàn bộ **231 unit +199 integration backend,169 frontend, production build, Compose config** và browser Google giả lập đều đạt lại. Không còn phát hiện Critical/Important chưa xử lý hoặc Minor hoãn lại trong increment này. Nghiệm thu live Google vẫn chưa thực hiện vì chưa có key/project.
