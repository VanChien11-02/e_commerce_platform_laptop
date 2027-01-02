# Checkout Lab

Lab để **thử và quan sát 25 tình huống giao dịch thật**: COD, voucher, variant, phí giao hàng, quote hết hạn và async. PostgreSQL riêng, hai phiên khách A/B, admin và timeline HTTP. Tuyến đường là fixture do backend quản lý, chưa gọi Google và không chuyển tiền thật. Xem [luồng/API giao hàng và hướng review](../../docs/tv2-delivery/README.md).

![Bảng điều khiển và kết quả một ca](../../docs/tv2-checkout-lab/images/lab-overview.png)

## Bắt đầu

Máy hiện tại đã có PostgreSQL local tại `127.0.0.1:55433`, Java, Node và Chrome. Từ root repo:

```powershell
.\labs\checkout\Start-Lab.ps1
```

Mở **http://127.0.0.2:15174/__lab/**. Nếu cần cấu hình máy khác, copy `.env.example` thành `.env` trong thư mục lab trước lần start đầu. Yêu cầu Node >=22.12, Java21+, PostgreSQL với quyền tạo DB/schema và Chrome/Edge hoặc Chromium của Playwright. Backend JAR đã build và dependency frontend phải có; start sẽ build JAR nếu thiếu, và cài riêng dependency lab nếu thiếu.

DB phải tên **laptop_store_checkout_lab**. Init tạo marker riêng ở schema `checkout_lab`; từ chối DB sai tên, marker sai hoặc DB đã có dữ liệu nhưng chưa có marker. Config và mật khẩu ngẫu nhiên ở `.runtime/config.json`, được Git bỏ qua. Không chia sẻ file này hoặc xóa marker/runtime khi các tiến trình còn chạy.

| Thành phần | Địa chỉ |
| --- | --- |
| Console/gateway | `127.0.0.2:15174` |
| Vite nội bộ | `127.0.0.2:15175` |
| Backend lab | `127.0.0.2:18081` |
| Database riêng | `laptop_store_checkout_lab` |

Host `.2` tránh dùng chung refresh cookie với preview `.1` (cookie không tách theo port). Start/stop xác minh cả PID, thời điểm tạo và command line đầy đủ; frontend còn phải bind `.2:15175`. Runtime giữ PID JVM thực tế và định danh Java launcher trên Windows. Owner journal được upsert nguyên bộ trước mỗi bước chờ health, không làm mất các helper nếu restart dở. Biến môi trường terminal cha được khôi phục. Preview `.1:15173/18080` tiếp tục chạy độc lập.

```powershell
.\labs\checkout\Stop-Lab.ps1
```

Stop đóng cửa sổ lab, dừng các helper do lab tạo, giữ DB và toàn bộ lịch sử batch. Nếu đang chạy ca thì chờ hoàn tất rồi stop. Không dùng `taskkill` hoặc dừng mọi Java/Node.

## Ba lượt nên thử trước

**1. Variant và đổi giá:** chọn L03 → **Nạp tình huống mới** → **Mở khách A**. Chọn **Nhận tại cửa hàng**, chờ checkout có báo giá. Trên console, chọn SKU RAM16/SSD512 rồi **Đổi giá**. Quay lại A và đặt COD. Quan sát 409, giỏ còn nguyên, nút đồng ý báo giá mới. Dùng tab Dữ liệu để xem giá catalog và chưa có đơn.

**2. Async:** chọn L09 → **Chạy tự động** (có thể bỏ tick cửa sổ để chạy headless). Mở **Dòng thời gian**: response mới có thể về trước response cũ. Waterfall giữ thứ tự request để nhìn rõ phần chờ màu cam; UI vẫn giữ SKU/tổng mới. Kết quả ghi cặp event IDs và thứ tự response.

**3. Mất phản hồi sau commit:** chạy L08. Gateway cho backend tạo đơn rồi gửi response bị cắt giữa body, đồng thời chặn lookup tạm thời. UI khóa đặt tiếp. Khi mở lại lookup và F5, ứng dụng tìm đúng đơn cũ. L17 khác ở chỗ TCP reset xảy ra trước header: trình duyệt có thể tự retry ở tầng mạng; lab đo số POST thay vì giả định luôn chỉ có một HTTP request. Cả hai đều phải chỉ tạo một đơn.

**Nạp** luôn tạo batch mới, không xóa batch cũ. **Chạy tự động** cũng tạo batch mới để tránh phụ thuộc thao tác tay trước đó. Các nút mở A/B dùng browser context riêng và đăng nhập sẵn; không cần đọc mật khẩu. Cửa sổ A/B không chia sẻ cookie hay token. Có thể mở Admin để quan sát/xác nhận đơn của lab; đây là DB lab, không phải tài khoản quản trị thật.

## Danh mục ca

| Nhóm | Ca thật |
| --- | --- |
| Variant / snapshot | L01 đúng SKU; L02 mua một phần; L03 thay giá; L04 ngừng bán; L05 tồn giảm; L10 giỏ cũ hơn preview |
| Race / transaction | L06 voucher cuối; L07 cùng key đồng thời; L11 chiếc COD cuối; L15 hủy–confirm; L16 đóng tài khoản–checkout |
| Retry / lỗi mạng | L08 đứt response sau commit; L13 cùng key khác nội dung; L17 TCP reset và retry của trình duyệt |
| Quyền / thời gian | L12 ownership và trường tiền tự khai; L14 voucher hết hạn sau preview |

L11: hai COD PENDING chưa giữ hàng là đúng baseline. Chỉ một confirm được phép giữ chiếc cuối. L15: khách chỉ tự hủy COD khi còn PENDING; nếu confirm thắng trước, cancel có thể trả **403 ORDER_CANCEL_FORBIDDEN**, trạng thái CONFIRMED và lượng giữ vẫn phải khớp. Nếu cancel thắng, confirm trả409. Không chấp nhận500 hay tồn âm.

G01 chọn delivery/phí, G03 hết hạn quote, G04 địa chỉ/phương thức với response đảo thứ tự, G05 lỗi provider đã có runner. D01 làm tròn quãng đường, D02 ngoài vùng, D03 chống giả phí/context và D04 bàn giao pickup cũng chạy thật. G02/G06 chưa có runner trong console này. [Checkout QR](../../docs/tv2-checkout-qr/README.md) đã nối ứng dụng và có kiểm thử riêng; nhãn khoảng trống ở đây chỉ nói phạm vi runner lab, không nói ứng dụng còn từ chối QR.

Các ngoại lệ cần giữ khi nối giao hàng/thanh toán tiếp theo: đổi phương thức khi request cũ còn chạy; báo giá hết hạn hoặc đổi bảng phí giữa hai bước; địa chỉ mơ hồ hay ngoài vùng; voucher không được làm tổng thanh toán âm; QR thiếu/thừa tiền hoặc hai khoản thu cùng nội dung; mã giao dịch ngân hàng bị gửi lại; duyệt đúng lúc hết giữ; hoàn tiền sau hủy không được giao/giữ máy trở lại. Hạn QR/quote phải theo thời gian server, không theo đồng hồ người dùng. Các ca tiền này thuộc checklist phối hợp TV4, chưa được tính vào25 runner hiện tại.

## Giao hàng và chuẩn bị Google

Tab **Giao hàng · mô phỏng** có fixture gần/xa, biên20/50km, địa chỉ mơ hồ, không có tuyến, timeout và quota. Cũng có thể nhập số mét để thử làm tròn. Tab này là máy tính thử độc lập. Trong checkout, chọn địa chỉ mẫu từ backend rồi chọn cách giao; backend chốt phí vào quote và lưu vào đơn. Tất cả tuyến vẫn ghi **Mô phỏng — chưa gọi Google**. Nhập số mét ở máy tính không điều khiển được phí checkout.

| Lựa chọn mẫu | Chính sách | Ví dụ12,2km |
| --- | --- | --- |
| Nhận tại cửa hàng | Miễn phí | 0đ |
| Tiêu chuẩn | 20.000đ/5km đầu +3.000đ/km vượt, tối đa50km | 44.000đ |
| Nhanh | 35.000đ/3km đầu +5.000đ/km vượt, tối đa20km | 85.000đ |

Làm tròn lên số km vượt mốc. 5.001m → tiêu chuẩn23.000đ. Không có route hợp lệ → giao tận nơi không khả dụng, không tự miễn phí; nhận tại cửa hàng vẫn độc lập. Google chỉ cung cấp dữ liệu tuyến đường, bảng phí do cửa hàng đặt.

Khi có Google Cloud project, bật billing/API thích hợp, giới hạn API key theo backend, quota và môi trường. Dùng Routes Compute Routes lấy `distanceMeters` đường bộ; không gửi key qua `VITE_*`. Gọi Google ngoài transaction khóa tồn/voucher. Quote hiện đã gắn địa chỉ, phương thức, phí, phiên bản chính sách và expiresAt; khi nối Google bổ sung định danh placeId từ kết quả đã xác thực, vẫn bỏ quote cũ khi đổi địa chỉ. Không tự fallback sang fixture trong chế độ Google.

Tài liệu Google đã đối chiếu: [Compute Routes](https://developers.google.com/maps/documentation/routes/compute_route_directions), [API key và billing](https://developers.google.com/maps/documentation/routes/get-api-key). Không cần tạo Google key để dùng lab hiện tại.

## Kiểm chứng, kết quả và dữ liệu riêng

```powershell
Set-Location labs/checkout
npm.cmd test
npm.cmd run smoke
node --test test/receipts.live.mjs
.\test\lifecycle.ps1
# Chỉ chạy các ca quan tâm:
npm.cmd run smoke -- G01 G03 G04 G05 D01 D02 D03 D04
# Smoke UI console, ảnh và cửa sổ A/B:
node test/console-smoke.mjs
```

Mỗi runner dùng API thật, đối chiếu order/cart/stock/voucher, ghi expected/actual/checks/timeline và snapshot trước–sau. Kết quả `failed` cũng lưu bằng chứng. Artifacts ở `.runtime/evidence/<case>-<run>/`; tổng hợp CLI ở `.runtime/smoke-results.json`. Timeline giới hạn500 request, console hiển thị200 request gần nhất. Chỉ log method/path/IDs/số lượng/tổng xác nhận và8 ký tự đầu của requestKey để nhận biết retry; không log Authorization/cookie/password/địa chỉ hay toàn bộ payload.

Lỗi được đặt **trước forward** hoặc **sau backend trả**, không lẫn hai thời điểm. Fault có TTL, số lượt và giới hạn delay; nạp batch mới sẽ xóa fault. Nút **Bỏ mọi fault** dùng trong thao tác tay. Gateway từ chối Host/Origin/control token sai và không làm HTTP proxy cho URL tùy ý.

Không commit `.env`, `.runtime`, mật khẩu hay node_modules. Không kết nối lab vào DB lớp/nhóm đang dùng. Bảng phí và tuyến đường mẫu không phải giá của hãng vận chuyển hoặc dữ liệu Google đã xác minh.

![Timeline thực tế](../../docs/tv2-checkout-lab/images/lab-timeline.png)

## Thử giao hàng bằng tay

Nạp G01 → mở A → chọn điểm giao mẫu → chọn tiêu chuẩn/nhanh → kiểm phí và đặt COD → F5 đơn. Dùng G03 rồi nút **Cho báo giá hết hạn (DB)** để thử server từ chối quote cũ. UI vẫn đếm TTL đã được phát cho đến khi nhận lỗi; server luôn có quyền quyết định cuối. Ca G03 tự động kiểm riêng đồng hồ DB và tiến riêng clock đơn điệu UI trong khi response bị giữ để quan sát báo giá đến muộn qua TTL, không tiến timeout mạng, không sửa payload và không coi clock browser là bằng chứng server hết hạn.

Muốn thay code backend: stop lab, build lại JAR rồi start để snapshot JAR mới được nạp. Start khi lab đang chạy sẽ giữ helper hiện tại. Lab bật `DELIVERY_PROVIDER=FIXTURE` trong profile dev; cấu hình ứng dụng mặc định NONE chỉ cho pickup.
