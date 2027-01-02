# Hợp đồng API TV2 hiện tại

Đọc cùng [bàn giao và nghiệm thu](README.md). Tiền tố `/api/v1`. Swagger khi bật `API_DOCS_ENABLED=true`: `/swagger-ui/index.html`; JSON `/v3/api-docs`. Hợp đồng dưới đây đối chiếu bằng `Tv2HandoffPostgresIT.publishedTv2ContractContainsAll15OperationsAndRequiredConsentFields`, xuất bản OpenAPI subset vào `backend/target/tv2-openapi.json` khi chạy test.

## 15 thao tác do TV2 cung cấp

| Method và path | Vai trò · kết quả |
| --- | --- |
| GET `/cart` | CUSTOMER · 200 mảng dòng giỏ mình |
| POST `/cart/items` | CUSTOMER · `{variantId,quantity}`; 201 mới, 200 cộng dòng cũ |
| PATCH `/cart/items/{id}` | CUSTOMER · `{quantity}` là số lượng tuyệt đối; 200 |
| DELETE `/cart/items/{id}` | CUSTOMER · 204, lặp vẫn 204; không xóa dòng người khác |
| GET `/admin/vouchers` | ADMIN · 200 mảng voucher và usageCount |
| POST `/admin/vouchers` | ADMIN · 201 voucher mới |
| PUT `/admin/vouchers/{id}` | ADMIN · 200 thay cấu hình, giữ snapshot đơn cũ |
| PATCH `/admin/vouchers/{id}/active` | ADMIN · `{active:true/false}`; 200 đặt trạng thái |
| GET `/checkout/delivery-settings` | CUSTOMER · 200 provider, điểm xuất phát, version, TTL, điểm fixture khi bật FIXTURE |
| POST `/checkout/delivery-options` | CUSTOMER · `{shippingAddress}`; 200 các cách nhận khả dụng, phí hoặc lý do không giao được |
| POST `/checkout/preview` | CUSTOMER · 200 quote đã phát hành, chưa giữ kho/tiêu voucher |
| POST `/checkout/orders` | CUSTOMER · 200 đơn COD/QR mới hoặc replay cùng key/nội dung |
| GET `/checkout/orders/by-request-key/{requestKey}` | CUSTOMER · 200 đơn của mình hoặc 404 chưa thấy kết quả |
| GET `/admin/checkout/maintenance` | ADMIN · 200 cấu hình phí/dọn quote và số liệu tổng hợp |
| POST `/admin/checkout/quotes/cleanup` | ADMIN · `{dryRun:true/false}` bắt buộc là boolean; 200 một lượt |

Không có `POST /vouchers/preview` ở backend. Checkout thật gửi mã voucher cùng các dòng giỏ tới `/checkout/preview`; server tự tính subtotal. Helper cũ `checkVoucherPreview` phục vụ checkout demo không phải hợp đồng để nối UI thật. Các cờ nguồn checkout phải đồng bộ để không đi vào đường demo với voucher thật.

API riêng cần Bearer JWT. Mọi thao tác ghi cần cookie `XSRF-TOKEN` và header `X-XSRF-TOKEN` tương ứng; GET health khởi tạo cookie. Dùng HTTP client TV1 để refresh phiên/CSRF; không tự retry POST cộng giỏ hoặc tạo giao dịch mới. Không gửi `userId`, `adminId`, giá hay tổng tiền để quyết định quyền/tính tiền.

## Preview và xác nhận báo giá

IDs trong ví dụ chỉ minh họa; lấy `cartItemId` từ GET cart và giữ quote mới từ chính response. Voucher phải đang hiệu lực. Với PICKUP, dùng `originAddress` từ delivery-settings; home delivery dùng địa chỉ đã kiểm tra.

```json
{
  "cartItemIds": [7],
  "voucherCode": "LAP300",
  "deliveryMethod": "STANDARD",
  "shippingAddress": "Điểm lab 5.001m — TP.HCM"
}
```

Response thành công có `quoteId`, `serverNow`, `expiresAt`, `items`, `subtotal`, `discountAmount`, `shippingFee`, `totalDue`, `voucherCode`, `availablePaymentMethods`, `delivery`. Trích số tiền đã kiểm trên A15-32:

```json
{
  "subtotal": 17900000,
  "discountAmount": 300000,
  "shippingFee": 23000,
  "totalDue": 17623000
}
```

`items` gồm `cartItemId,variantId,sku,productName,configuration,warrantyMonths,quantity,unitPrice,lineTotal`. `delivery` gồm `quoteId,method,provider,originAddress,destinationAddress,distanceMeters,fee,etaLabel,policyVersion`. Google snapshot có `distanceMeters:null`; phí của cửa hàng vẫn được chốt. TTL mặc định 300 giây, không phải thời hạn giữ kho.

Body đặt hàng phải gồm **quoteId, deliveryMethod và expectedQuote.shippingFee**, cùng các trường khác dưới đây. Tạo từ response `q` vừa hiển thị cho khách:

```javascript
const request = {
  requestKey: crypto.randomUUID(), // lưu trước POST; giữ cùng key nếu chưa biết kết quả
  quoteId: q.quoteId,
  deliveryMethod: q.delivery.method,
  shippingAddress: q.delivery.destinationAddress,
  cartItemIds: q.items.map(i => i.cartItemId),
  recipientName: 'Khách nghiệm thu',
  recipientPhone: '0901234567',
  paymentMethod: 'COD', // hoặc QR khi server cho phép và trong giờ
  voucherCode: q.voucherCode,
  expectedQuote: {
    items: q.items.map(({cartItemId, variantId, quantity, unitPrice}) =>
      ({cartItemId, variantId, quantity, unitPrice})),
    discountAmount: q.discountAmount,
    shippingFee: q.shippingFee,
    totalDue: q.totalDue
  }
}
```

`expectedQuote` ghi nhận sự đồng ý của khách, không phải nguồn giá tin cậy. Backend đọc lại tài khoản, giỏ, giá, voucher, tồn và chính sách quote. Giá đổi trả 409: UI lấy báo giá mới, giữ giỏ và yêu cầu **Đồng ý thông tin mới** trước khi đặt lại. Chọn 1–100 dòng, không trùng; snapshot lưu cấu hình/SKU/giá/bảo hành tại lúc đặt. Chỉ xóa các dòng đã mua khi transaction thành công.

## Replay và mất phản hồi

Lưu `requestKey` trước POST. Mất phản hồi sau commit: GET theo key, nếu thấy đơn thì dùng đơn đó; nếu kiểm tra lỗi thì giữ trạng thái chưa rõ và không tạo key/POST mới. Cùng key và cùng payload trả cùng đơn, kể cả giỏ đã xóa, voucher hết lượt, quote hết hạn hoặc đổi chính sách. Dùng lại key cho nội dung khác trả 409. Quote đã dùng không thể tạo đơn thứ hai bằng key mới.

COD đặt thành PENDING/UNPAID, chưa giữ máy; TV3 xác nhận mới giữ. QR trong giờ 08:00 đến trước 20:30 Việt Nam, giữ đủ máy ngay khi tạo; TV4 cấp hạn chuyển 15 phút/hạn giữ 30 phút sau khi khóa kho. Báo đã chuyển không xác nhận PAID và không gia hạn. Hình QR hiện là minh họa đồ án.

## Lỗi cần hiển thị

| HTTP · code | Hành vi UI |
| --- | --- |
| 400 `VALIDATION_ERROR`, `MALFORMED_JSON`, `CHECKOUT_INVALID_SELECTION` | Sửa input; không tự đổi ID, quantity hoặc loại thanh toán |
| 401 lỗi phiên; 403 `ACCESS_DENIED` / `CSRF_INVALID` | Theo cơ chế TV1; không giả thành đặt thành công |
| 404 `CART_ITEM_NOT_FOUND`, `CHECKOUT_QUOTE_NOT_FOUND` | Tải lại giỏ/quote của mình |
| 404 `CHECKOUT_ATTEMPT_NOT_FOUND` | Chưa thấy kết quả theo key; giữ cách xử lý kết quả chưa rõ |
| 409 `CHECKOUT_QUOTE_CHANGED`, `CHECKOUT_QUOTE_EXPIRED`, `DELIVERY_POLICY_CHANGED` | Lấy quote mới và yêu cầu đồng ý lại |
| 409 `CHECKOUT_QUOTE_USED`, `CHECKOUT_REQUEST_KEY_REUSED` | Kiểm tra đơn cũ/kết quả theo key, không tạo key mới tự động |
| 409 `VOUCHER_NOT_APPLICABLE`, `VOUCHER_LIMIT_REACHED` | Giữ giỏ, sửa/bỏ mã và xem lại tổng |
| 409 `STOCK_UNAVAILABLE`, `CART_STOCK_UNAVAILABLE`, `CART_VARIANT_UNAVAILABLE` | Giữ dữ liệu, cho giảm số lượng/chọn lại SKU |
| 409 `DELIVERY_NOT_CONFIGURED`, `DELIVERY_UNAVAILABLE` | Không tự coi phí giao là 0; khách chủ động chọn pickup nếu muốn |
| 409 `CART_ACCOUNT_UNAVAILABLE` | Checkout đọc lại thấy người mua không còn hoạt động; không ghi đơn |
| 400 `QR_OUTSIDE_HOURS`; 409 `PENDING_QR_EXISTS` | Giữ lựa chọn, thông báo điều kiện; không tự chuyển COD |

Giới hạn tiền an toàn JavaScript là `9007199254740991`. Giỏ giá quá giới hạn có thể trả tiền null để vẫn sửa/xóa được; checkout từ chối tổng không an toàn. JSON ID/quantity/tiền không nhận chuỗi số hoặc số lẻ. Xem [chi tiết giỏ](../tv2-cart/README.md), [voucher](../tv2-voucher-admin/README.md), [QR](../tv2-checkout-qr/README.md) và [bảo trì](../tv2-quote-maintenance/README.md).

## Điểm nối do thành viên khác cung cấp

| Chủ API | Điểm nối đã sử dụng |
| --- | --- |
| TV1 | auth/user/JWT/CSRF; khóa và đọc lại CUSTOMER trong checkout; ngừng tài khoản tranh chấp với checkout |
| TV5 | GET products/detail/metadata cho bộ chọn SKU thật trong giỏ; ADMIN suppliers/imports để tạo tồn; kiểm/khóa SKU từ checkout |
| TV3 | Tạo/lưu đơn trong transaction, GET orders/detail, khách cancel và admin confirm/ship/deliver/pickup |
| TV4 | GET `/orders/{id}/payment`, POST `/orders/{id}/payment/report`, ADMIN record transaction/verify/expire/refund |

Các endpoint ngoài TV2 không cộng vào 15 thao tác ở trên. Quyền sở hữu, CSRF và quy tắc trạng thái tiếp tục thuộc hợp đồng module tương ứng; bàn giao không tuyên bố toàn bộ UI các thành viên đã hoàn tất.
