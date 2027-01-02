# TV2 — Checkout QR

> Báo cáo increment tại thời điểm triển khai. Xem [bàn giao TV2 hiện tại](../tv2-handoff/README.md) và [hợp đồng API đã cập nhật](../tv2-handoff/API.md) để dùng đúng luồng/DTO mới nhất; các số kiểm thử bên dưới là lịch sử của increment này.

Khách đã có thể chọn **COD hoặc QR** trên checkout thật. QR tạo đơn và giữ đủ các SKU trước khi mở trang thanh toán; trang này đọc API TV4, giữ nguyên mã/hạn khi F5, cho báo đã chuyển và theo dõi kết quả đối chiếu. Đây là đầu việc1 trong bốn việc còn lại của TV2, tiếp nối [delivery checkout](../tv2-delivery/README.md).

**Phạm vi đồ án:** hình QR và tài khoản nhận được ghi rõ là minh họa, không dùng chuyển tiền thật. Hình không phải mã VietQR có thể quét để chuyển khoản. Đơn, giá/voucher, giữ kho, báo chuyển và đối chiếu API dùng dữ liệu thật trong PostgreSQL; không có kết nối ngân hàng. Admin vẫn đối chiếu thủ công qua nghiệp vụ TV4.

![Trang thanh toán QR đọc dữ liệu API](images/qr-payment.png)

## Luồng chạy

```mermaid
sequenceDiagram
    actor K as Khách
    participant UI as Checkout / thanh toán
    participant TV2 as Checkout TV2
    participant TV4 as Chính sách / API QR
    participant TV5 as Kho SKU
    participant TV3 as Đơn hàng
    K->>UI: Chọn QR, xem báo giá và đặt
    UI->>TV2: requestKey + quoteId + paymentMethod=QR
    TV2->>TV2: Khóa người mua, tìm đơn cũ theo key
    alt Đã tạo cùng nội dung
        TV2-->>UI: Cùng đơn, mã và hạn cũ
    else Lần đặt mới
        TV2->>TV4: prepareBeforeStockLock (trước khóa voucher/SKU)
        TV4->>TV4: Kiểm giờ; xử lý đơn QR cũ đã hết giữ
        TV2->>TV2: Khóa voucher và kiểm lại báo giá
        TV2->>TV5: Khóa SKU tăng dần, kiểm đủ cả đơn
        TV2->>TV4: issueTermsAfterStockLock, kiểm giờ lần nữa
        TV4-->>TV2: Mã chuyển, createdAt, payBy, holdUntil
        TV2->>TV3: Tạo QR PENDING + snapshot + lịch sử
        TV2->>TV2: Dùng quote, xóa dòng giỏ đã mua, commit
        TV2-->>UI: Đơn QR đã giữ hàng
    end
    UI->>TV4: GET orders/id/payment
    TV4-->>UI: Thông tin nhận, hạn server và quyền thao tác
    K->>TV4: POST payment/report
    TV4-->>UI: Chờ đối chiếu, hạn giữ không đổi
    Note over TV4,TV3: Admin đối chiếu khoản ghi có và xác nhận thủ công
    TV4->>TV3: Xác nhận đã trả khi tiền khớp và còn giữ
    TV3-->>UI: PAID; lúc nhận máy không thu thêm
```

QR mở **08:00 đến trước20:30 giờ Việt Nam**; có15 phút chuyển và30 phút giữ máy. Các mốc do TV4 phát sau khi đã khóa kho, không lấy từ client. Quote giá vẫn có TTL riêng5 phút. Đổi COD/QR không đổi giá nên dùng chung quote còn hợp lệ; server luôn kiểm lại QR khi đặt.

`prepareBeforeStockLock` của TV4 có transaction độc lập để xử lý đơn QR cũ hết hạn trước khi TV2 giữ khóa voucher/SKU. Đây là hành vi chủ ý: đơn cũ có thể đã được hủy dù lần đặt mới thất bại. Với lần đặt mới, tạo đơn, dùng quote, lượt voucher và xóa giỏ vẫn cùng transaction; thiếu một SKU hoặc voucher không hợp lệ không để lại giữ hàng một phần.

Giữ hàng được tính từ đơn QR và `holdUntil` trong view kho, không ghi xuất kho lúc đặt. Cùng requestKey/nội dung trả đơn cũ trước khi kiểm giờ/TTL; gửi lại ngoài giờ cũng không tạo mã/hạn mới. Mỗi khách tối đa một QR đang chờ theo TV4. Không tự đổi phương thức đã chọn từ QR sang COD khi hết giờ.

## Giao diện và API

Bật `VITE_REAL_MODULES=auth,user,cart,voucher,checkout,order,payment`. Nếu chưa bật payment thật, COD vẫn dùng được và QR bị khóa. Route thanh toán chỉ mở khi nguồn auth/order/payment đồng bộ, không dùng ID thật để đọc đơn mẫu. Backend không cần migration mới sau V7.

| API | Cách dùng hiện tại |
| --- | --- |
| `POST /api/v1/checkout/preview` | Payload giao hàng giữ nguyên; `availablePaymentMethods` gồm COD và QR nếu đang trong giờ |
| `POST /api/v1/checkout/orders` | Chấp nhận `paymentMethod: "COD"` hoặc `"QR"`; giữ nguyên các trường quote/context/expectedQuote bắt buộc |
| `GET /api/v1/checkout/orders/by-request-key/{key}` | Khôi phục cả COD/QR; QR thành công điều hướng đến trang thanh toán |
| `GET /api/v1/orders/{id}/payment` | DTO thanh toán của TV4: bankInfo, serverNow, payBy/holdUntil, qrVisible/canReport/canCancelUnpaid, items và trạng thái |
| `POST /api/v1/orders/{id}/payment/report` | Trả `ReportTransferResponse`, **không phải Order**; không đánh dấu PAID hoặc gia hạn |
| `POST /api/v1/orders/{id}/cancel` | Khách xác nhận chưa chuyển và hủy trong điều kiện TV3 cho phép |
| `POST /api/v1/admin/orders/{id}/pickup` | Hỗ trợ cả COD và QR đã xác nhận PAID; QR bàn giao không thu COD, không đổi paidAt |

Các lỗi cần xử lý: `QR_OUTSIDE_HOURS`400; `PENDING_QR_EXISTS`409; `STOCK_UNAVAILABLE`409; lỗi voucher và quote hiện có. Báo chuyển quá payBy trả `QR_PAYBY_EXPIRED`400. Đọc/báo đơn người khác bị403. Thông báo lỗi không tự chuyển COD hay tự POST đơn mới.

Trang `/orders/{id}/payment` poll5 giây, có nút cập nhật, khóa thao tác khi đang gửi hoặc tải trạng thái thất bại. Đồng hồ lấy mốc server và trừ elapsed đơn điệu từ lúc bắt đầu request, tính cả thời gian truyền. QR bị ẩn khi đã báo, hết payBy, hết giữ hoặc có khoản cần đối chiếu thêm. UI không mời chuyển thêm khi PAID/hủy/hết giữ. F5 và mất response sau commit tra cùng đơn, không cấp QR lần nữa.

## Cách review phần chức năng

1. Đăng nhập CUSTOMER, thêm SKU thật có tồn vào giỏ, vào checkout và chọn cách nhận máy.
2. Trong giờ QR, chọn **Chuyển khoản QR**, áp voucher nếu cần và **Đặt đơn QR**. Ngoài giờ, lựa chọn này bị khóa theo server, COD vẫn hoạt động.
3. Xem số tiền, nội dung và hai hạn. F5: cùng orderId, mã chuyển và hạn; giỏ chỉ mất dòng đã mua.
4. Bấm **Tôi đã chuyển khoản**: sang chờ đối chiếu, không còn hình QR. Số tiền chưa được coi là đã trả, hạn giữ không đổi.
5. Dùng API TV4 bằng ADMIN để ghi khoản mẫu rồi xác nhận; trang khách tự cập nhật PAID. Với pickup, Admin vào **Xử lý đơn hàng → Bàn giao tại cửa hàng**, xác nhận **Đã giao máy, không thu thêm**.

API đối chiếu có sẵn: `POST /admin/payments/transactions` nhận `receivingAccount,bankReference,amount,creditedAt,content`; `POST /admin/payments/orders/{id}/verify` nhận `transactionIds`. Các API ghi dùng JWT/CSRF hiện có. Đây là điểm tích hợp TV4 được kiểm chứng; màn hình quản trị đối soát/hoàn tiền TV4 là phạm vi riêng.

<details><summary>Ảnh báo chuyển, ngoài giờ, hết hạn, bàn giao và điện thoại</summary>

![Sau báo chuyển, không gia hạn hay tự xác nhận tiền](images/qr-reported.png)

![Ngoài giờ vẫn có COD, QR không tự được mở](images/qr-outside-hours.png)

![Hết giữ không mời chuyển tiếp](images/qr-expired.png)

![QR pickup đã giao và không thu thêm COD](images/qr-pickup.png)

![Thanh toán trên màn hình390px](images/qr-mobile.png)

</details>

## Kiểm chứng và giới hạn

Backend có `QrCheckoutPostgresIT` cho tạo/giữ QR, hai khách tranh chiếc cuối, cùng key đồng thời, lượt voucher cuối, rollback nhiều SKU, dọn QR cũ trước khóa SKU, giờ đóng trong lúc chờ khóa, replay ngoài giờ, report/ownership/deadline và paid QR pickup. Giữ các kiểm thử COD/delivery trước đó.

`backend/src/test/browser/qr-smoke.mjs` dùng Playwright/pg từ toolchain đã cài trong `labs/checkout`; không cần mở console lab. Browser gọi HTTP thật trên server thử `QrBrowserPreview` chỉ thuộc **test classpath**, schema `qr_browser_*` trong database được chặn tên `laptop_store_test`, host `.3:18082/15176`, đồng hồ file thử và scheduler tắt. Clock thử không có trong JAR ứng dụng. Không đổi đồng hồ production hoặc đồng hồ hệ điều hành. File cấu hình/clock/credentials ngoài Git ở `../.tools/qr-browser-*`.

Browser kiểm chọn QR+voucher→giữ kho→thanh toán, F5, lỗi refresh khóa thao tác, báo chuyển lặp, API đối chiếu, pickup qua UI admin, ownership,20:30, payBy/hold expiry, mất response sau commit, màn hình390px và page errors. Các trường hợp liên quan đến thời gian được chạy bằng clock thử, không giả là đã chạy tại giờ thật.

Google thật, dọn quote và nghiệm thu/bàn giao TV2 tổng thể vẫn là các đầu việc2–4 đã tách. Increment này không thay chính sách đối soát/hoàn tiền của TV4, không kết nối ngân hàng và không chuyển tiền thật.

Nghiệm thu local02/01/2027: `mvnw verify -Pintegration` đạt **219 unit +195 integration tests** (trong đó12 ca checkout QR). Frontend **166 tests** và production build đạt; Node25 dùng tạm `NODE_OPTIONS=--no-experimental-webstorage`, chạy `npm test -- --maxWorkers=2` để tránh timeout import khi máy đồng thời chạy nhiều JVM/Vite. Còn cảnh báo bundle khoảng787kB. Browser integration qua6 nhóm kiểm tra, không page error và không tràn ngang390px. Không gọi ngân hàng/chuyển tiền thật trong kiểm thử.

Preview thông thường `http://127.0.0.1:15173` dùng giờ thật, nên QR bị khóa nếu đang ngoài08:00–20:30. Bằng chứng trong giờ và các mốc hạn ở trên được tạo trên server test riêng; không giả đổi giờ môi trường chính để mở QR.

Rà soát độc lập cuối không có Critical/Important. Một điểm nhỏ được ghi nhận để làm tiếp: khi countdown vừa qua payBy/holdUntil, UI ẩn QR và thao tác ngay, nhưng chưa chủ động refresh một lần tại đúng mốc; dữ liệu trạng thái server cập nhật ở lần poll kế tiếp (tối đa khoảng5 giây). Không cấp lại hạn hoặc cho server chấp nhận thanh toán hết hạn. Kiểm tra hồi quy25 ca COD/delivery,13 toolkit,2 receipt và lifecycle cũng đạt trên backend mới.

Các phần giữ ngoài phạm vi: QR ngân hàng có thể quét/chuyển tiền thật (hiện là minh họa đồ án); toàn bộ UI đối soát/hoàn tiền của TV4 (đã kiểm điểm nối API); Google thật và dọn quote (đầu việc2–3); runner QR trong console lab (người dùng tạm bỏ qua lab). Các giới hạn này không được tính là chức năng đã triển khai.
