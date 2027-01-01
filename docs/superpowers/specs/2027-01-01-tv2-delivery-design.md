# TV2 — Delivery vào checkout thật

Phạm vi người dùng duyệt: chọn pickup/tiêu chuẩn/nhanh, tính lại khi đổi địa chỉ/phương thức, quote có hạn, backend chốt và lưu phí/phương thức vào đơn, F5 giữ snapshot; kiểm bằng lab. Google key chưa có, dùng route fixture có nhãn rõ trong lab; QR checkout làm sau. Các chi tiết triển khai dưới đây do người thực hiện chọn theo phạm vi đã duyệt và yêu cầu tự cân nhắc ngoại lệ; tiếp tục nhánh riêng `feature/tv2-voucher-admin`, base `b241a24`.

## Cách làm

Chọn báo giá lưu DB thay vì tin fee/distance client hoặc ký toàn bộ payload client. Quote UUID thuộc user, tồn tại5 phút theo đồng hồ DB, ràng buộc cartItemIds + snapshot hàng/voucher + địa chỉ + phương thức + phiên bản bảng phí. Có consumedOrderId để một quote chỉ tạo một đơn. Replay cùng requestKey đi trước bước kiểm TTL/quote cũ, nên mất phản hồi rồi F5 vẫn ra đơn đã tạo.

Route provider chạy **ngoài transaction giữ buyer/voucher/SKU**. Preview gọi resolver trước, sau đó transaction tính hàng/voucher và lưu quote. Khi đặt dùng snapshot phí đã cấp còn hạn, kiểm phiên bản policy, khóa và tính lại hàng/voucher; không gọi provider trong transaction. Kiểm hết hạn cả trước và sau khi chờ khóa kho. Không có fallback miễn phí khi provider lỗi.

Provider mặc định `NONE`: pickup có thể dùng, giao tận nơi báo chưa cấu hình. `FIXTURE` chỉ được bật tường minh trong profile dev/it, lab start đặt `DELIVERY_PROVIDER=FIXTURE`; normal/prod cấu hình sai fixture phải fail startup. Response và đơn đều có nhãn provider; không nói đây là Google đã xác minh. Chưa gọi Google thật trong increment này. Interface resolver để thay provider sau.

## Chính sách mẫu

Origin `227 Nguyễn Văn Cừ, TP.HCM`. Pickup fee0, destination chính là origin. Tiêu chuẩn tối đa50.000m:20.000đ cho5.000m đầu +3.000đ/1.000m vượt, làm tròn phần vượt lên; ETA1–2 ngày. Nhanh tối đa20.000m:35.000đ cho3.000m đầu +5.000đ/km vượt làm tròn lên; ETA2–4 giờ. 5.001m tiêu chuẩn23.000đ;12.200m tiêu chuẩn44.000đ, nhanh85.000đ. ETA là chính sách mẫu, không là thời gian Google đã đo.

Fixture server có địa chỉ mẫu cố định và quãng đường tương ứng: gần2.400m, trung bình12.200m,5.001m,20.001m,50.001m; địa chỉ mơ hồ/không có tuyến/timeout/quota. Client không được gửi distance hoặc fee để tự định giá. Địa chỉ ngoài dataset fixture không được gán quãng đường gần mặc định. Pickup độc lập với route failure.

## Hợp đồng API

- `GET /api/v1/checkout/delivery-settings`: origin, provider, nhãn mô phỏng, các địa chỉ fixture nếu được bật.
- `POST /api/v1/checkout/delivery-options {shippingAddress}`: ba phương thức với available, fee nullable, distanceMeters nullable, etaLabel, reason; địa chỉ/route lỗi vẫn cho biết pickup khả dụng, giao tận nơi bị khóa. CSRF và CUSTOMER như checkout hiện có.
- `POST /checkout/preview`: thêm `deliveryMethod` bắt buộc và `shippingAddress` (pickup dùng origin). Trả DTO cũ cùng `quoteId`, `expiresAt`, `delivery` snapshot. Total = subtotal − discount + fee, trong miền số nguyên JS an toàn.
- `POST /checkout/orders`: thêm `quoteId`, `deliveryMethod`, expectedQuote.shippingFee. Backend đối chiếu toàn bộ ngữ cảnh quote, so với snapshot hàng/voucher mới, kiểm TTL/policy; từ chối fee/địa chỉ/method/selection bị đổi. Không chấp nhận payload legacy tự động free shipping; cập nhật tất cả caller trong repo/lab cùng increment.
- Recovery GET giữ nguyên. Cùng key/nội dung quote trả đơn cũ dù đã hết TTL; cùng key khác quote/ngữ cảnh trả409 và UI tra lại đơn cũ. Quote đã dùng cho key khác trả409.

Mã409 mới phân biệt quote không còn hiệu lực, đã dùng, context thay đổi, policy đổi, provider chưa cấu hình/route không hợp lệ. Ownership quote sai trả404 không lộ quote người khác. Trường lạ/numbers sai trả400. Lỗi đặt giữ nguyên quote chưa consumed, giỏ, đơn và lịch sử.

## Dữ liệu và pickup

Migration V7 thêm `checkout_quotes` (TV2) và `orders.delivery_snapshot` JSONB nullable (ghi qua TV3). Không sửa migration cũ. Đơn cũ delivery=null, UI ghi chưa có thông tin phương thức, không tự gán pickup. Snapshot mới gồm quoteId, method, provider, origin/destination, distanceMeters, fee, etaLabel, policyVersion. Nội dung snapshot không đổi theo catalog, provider hay bảng phí sau đặt.

`CreateOrderCommand` thêm delivery snapshot, giữ overload nội bộ cũ để tests/module TV3/TV4 tạo đơn legacy. `OrderCreationService` kiểm fee/address snapshot khớp lệnh trước khi lưu. `OrderResponse` thêm delivery nullable. Không để checkout tự ghi orders/status.

Pickup COD: đơn PENDING chưa giữ hàng; admin confirm giữ đủ tồn như baseline. `POST /api/v1/admin/orders/{id}/pickup` chỉ dành cho pickup CONFIRMED, khóa order/SKU rồi xuất kho, lưu mốc bàn giao và DELIVERED/PAID trong **một transaction**; thu COD tại quầy và bắt đầu bảo hành. Giữ7 enum trạng thái hiện có; hai mốc lịch sử SHIPPING và DELIVERED trong cùng transaction có nhãn bàn giao tại cửa hàng. Không cấp mã vận đơn. Ship thường từ chối pickup; pickup endpoint từ chối đơn giao tận nơi; customer/đơn khác chủ không tự bàn giao. Gửi lặp không xuất/thu hai lần. Admin UI có xác nhận đã giao máy và thu đúng tiền; customer/admin cùng đọc snapshot.

## Frontend

Checkout có lựa chọn nhận máy, trường địa chỉ/địa chỉ mẫu và cards phí/ETA/khả dụng. Không tự đổi method khi route lỗi. Không chọn method thì không cho đặt. Đổi input làm quote cũ vô hiệu ngay; debounce địa chỉ, query key gắn đầy đủ địa chỉ/method/items/voucher, không dùng response cũ hoặc placeholderData để cho submit. Hiển thị nhãn mock nếu fixture. Provider lỗi khóa giao tận nơi và có retry; không mặc định0đ.

TTL dựa trên expiresAt/serverNow và thời gian đơn điệu đã trôi trong tab, cập nhật khi refetch/F5; server luôn quyết định cuối. Hết hạn khóa đặt, cho lấy báo giá mới và đồng ý thông tin mới. Timer không tự POST hoặc âm thầm đặt lại. Recovery requestKey hiện tại giữ nguyên; không lưu địa chỉ vào sessionStorage. Selected rows dùng snapshot quote như baseline đã sửa.

Demo giữ trang demo cũ; chỉ checkout thật đổi contract. Order/customer/admin hiện method/fee/ETA/address snapshot và nhãn fixture; timeline pickup không ghi nhầm đang giao vận chuyển.

## Kiểm chứng và lab

Backend unit: biên3/5/20/50km, làm tròn, provider NONE/fixture, normalize địa chỉ, không mặc định free, money total an toàn. PostgreSQL HTTP: phí standard/express/pickup, TTL trước/sau chờ SKU lock, quote khác user, context/fee giả, policy đổi, consumed quote và same-key replay sau expiry, rollback khi giá/voucher/tồn đổi, snapshot/F5, pickup confirm→handoff thu COD/warranty, sai method/quyền/replay.

Frontend: whitelist payload, key/context invalidation, TTL, stale options/preview, cards unavailable, order snapshot/pickup labels, demo baseline. Browser/lab: giữ17 ca hiện tại với pickup tường minh; G01/G03/G04/G05 chuyển runner thật; thêm D01 làm tròn5.001m, D02 ngoài vùng, D03 forged fee, D04 pickup bàn giao. Tổng25 runner và2 gap QR còn lại. Chạy đảo response khi đổi địa chỉ/method, hết hạn quote, provider quota không tự fee0, order reload. Run mới full suites, SQL smoke migrationV7 trên DB riêng; một fresh whole-change review cuối. Commit riêng, chưa push/merge.
