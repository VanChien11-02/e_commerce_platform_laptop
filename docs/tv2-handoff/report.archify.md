# TV2: bộ bàn giao và nghiệm thu {#tv2-handoff}

TV2 đã có luồng mua hàng bằng API thật từ **giỏ theo SKU đến đơn COD hoặc QR**. Bộ bàn giao gồm hợp đồng API, demo, ảnh và kiểm thử trên PostgreSQL riêng.

- Đổi giá cần khách đồng ý lại; mất phản hồi không tạo đơn thứ hai.[](source:checkout)
- Checkout và ngừng tài khoản đã kiểm ở cả hai thứ tự lấy khóa.[](source:acceptance)
- QR cập nhật tại hai mốc hạn, giữ nguyên hạn do server cấp.[](source:payment)

@answer scope="Nhánh TV2 · 02/01/2027 · đã đồng bộ main · nghiệm thu local" span=12
@meta locale=en style=clean quality_profile=showcase feedback_links=false
@source checkout title="Checkout: replay, kiểm lại quote và tạo đơn nguyên tử" path=backend/src/main/java/com/laptopstore/checkout/service/CheckoutService.java lines=44:80
@source acceptance title="Nghiệm thu HTTP thật và tranh chấp tài khoản" path=backend/src/test/java/com/laptopstore/checkout/Tv2HandoffPostgresIT.java lines=88:162
@source payment title="QR cập nhật khi qua hạn, không lặp mỗi tick" path=frontend/src/features/payment/pages/RealOrderPaymentPage.tsx lines=18:43
@source contract title="15 thao tác API và ví dụ đầy đủ" path=docs/tv2-handoff/API.md lines=1:39

## Một giao dịch đi qua đâu? {#flow}

@sequence id=purchase-flow title="Báo giá trước, đặt thật sau"
| actor ui | Khách và giao diện | frontend |
| actor tv2 | Checkout TV2 | backend |
| actor team | Đơn, kho, QR | backend |
| actor db | PostgreSQL | database |
| ui | tv2 | Chọn dòng giỏ, voucher, cách nhận |
| tv2 | db | Lưu quote và TTL sau tính giá |
| tv2 | ui | QuoteId, phí và tổng phải trả | return |
| ui | tv2 | RequestKey và báo giá đã đồng ý |
| tv2 | db | Khóa người mua, đọc đơn cũ và quote |
| tv2 | team | Kiểm kho, chính sách QR và tạo đơn |
| team | db | Ghi đơn, snapshot và lịch sử |
| tv2 | db | Dùng quote, xóa riêng dòng đã mua |
| tv2 | ui | Cùng đơn khi gửi lặp hoặc khôi phục | return |

Backend kiểm lại tài khoản và quote, chỉ gọi tạo đơn khi key chưa có kết quả. Tạo đơn, dùng quote và xóa giỏ cùng transaction. Một bước thất bại thì giữ giỏ; COD chưa giữ máy khi đặt, QR giữ đủ máy ngay khi tạo.

@callout level=note title="15 thao tác TV2 đã đối chiếu OpenAPI"
| Cart4, quản trị voucher4, delivery/checkout5 và bảo trì2. Voucher tính trong checkout/preview, không có endpoint vouchers/preview riêng. |
| Gửi quoteId, deliveryMethod và expectedQuote.shippingFee khi đặt; không lấy subtotal hay userId từ trình duyệt làm nguồn tin cậy. |

## Demo A32 cho thấy điều gì? {#demo}

| Dữ liệu | Kết quả |
| --- | --- |
| A15-32 | RAM32GB, SSD512GB, giá17.900.000đ |
| A15-16T | RAM16GB, SSD1TB; dòng riêng vẫn còn khi chỉ mua A15-32 |
| Voucher cố định | Giảm300.000đ; subtotal do server tính |
| Giao tiêu chuẩn5.001m fixture | Phí23.000đ; chưa phải tuyến Google thật |
| Tổng ban đầu | 17.900.000 −300.000 +23.000 =17.623.000đ |
| Giá đổi thành18.900.000đ | Trả409; cần đồng ý lại tổng18.623.000đ |

Tên A32 trong kịch bản được ánh xạ rõ sang SKU seed A15-32. Bộ chọn trong giỏ đọc catalog thật; không dùng ID từ catalog mẫu để đặt hàng thật.

Giỏ, checkout và trang QR đã chụp trên desktop và màn hình390px. Browser thử cả mất phản hồi sau commit, F5, phân quyền và chỉ xóa dòng đã mua.

## Tranh chấp tài khoản được xử lý ra sao? {#races}

@workflow id=account-race title="Ai lấy khóa người mua trước?"
| role backend | Thao tác |
| role security | Quyết định |
| role database | Kết quả |
| start | Hai yêu cầu đồng thời | backend |
| lock | Ai giữ khóa trước? | security |
| order | Checkout ghi đơn | backend |
| closed | Ngừng tài khoản | backend |
| blockClose | Ngừng trả409 | database |
| blockOrder | Checkout trả409 | database |
| start > lock | |
| lock > order | Checkout |
| lock > closed | Ngừng |
| order > blockClose | Đã thấy đơn |
| closed > blockOrder | Đọc lại trạng thái |

Hai ca mới dùng endpoint checkout và bộ đọc đơn/hoàn tiền thật, quan sát khóa PostgreSQL. Không dùng thao tác mô phỏng để kết luận đã nghiệm thu tích hợp.

Ở nhánh ngừng trước, checkout không tạo đơn, không dùng quote và không xóa giỏ. Ở nhánh đặt trước, tài khoản và phiên vẫn hoạt động vì yêu cầu ngừng bị chặn.

## Phạm vi nào đã được kiểm? {#scope}

Lượt đồng bộ main qua238 unit và214 integration backend,287 frontend và13 nhóm browser. Build thành công; đã kiểm thêm UI admin TV4, khối tiền khách và catalog thật vào giỏ. Các lượt trước đã kiểm Compose config và JAR không chứa server/clock thử.

| Hạng mục | Trạng thái |
| --- | --- |
| Giỏ, voucher, COD/QR, snapshot và recovery | Đã có API và kiểm thử local |
| QR qua hạn và API lỗi | Đọc ngay một lần; không gia hạn hay tạo vòng lặp |
| Google | Đã kiểm với upstream HTTP local; chưa nghiệm thu Google thật |
| Dọn quote và bảng phí | Đã kiểm cutoff, batch, khóa dòng, worker đồng thời |
| QR ngân hàng | Hình minh họa đồ án; không chuyển tiền thật |
| UI đối soát/hoàn tiền, catalog và inventory | Đã ghép từ main của TV1/TV4/TV5; mua thật qua bộ chọn trong giỏ |

Bảng phí và ETA vẫn là chính sách mẫu cần nhóm chốt. Console lab đang tạm bỏ qua. Nghiệm thu local không thay thế CI và review PR của nhóm.

Menu và route dùng chung chính sách TV1 sau đồng bộ. Trang QR giữ xử lý lỗi/hạn của TV2 và có số liệu đối chiếu/hoàn tiền TV4; không dùng dữ liệu giỏ mẫu cho ID catalog thật.

Lượt trước từng timeout khi import router lạnh. Lượt ghép này chạy riêng sau backend, qua287 ca với timeout mặc định; build còn cảnh báo bundle846kB. Review không có lỗi chặn; Minor còn lại là chưa in nội dung từng giao dịch trên trang khách.

## Review và chạy lại thế nào? {#review}

Lệnh browser Windows tạo schema thử riêng, dùng clock thử và provider Google giả lập. Không dừng tiến trình khác hoặc xóa dữ liệu preview chung.

```powershell title="Chạy tại repo sau khi cấu hình DB thử trên55434"
.\scripts\verify-tv2-browser.ps1 -Suite All
```

```powershell title="Backend, tại backend với DB riêng laptop_store_test"
.\mvnw.cmd verify -Pintegration
```

Runtime chứa credentials nằm trong backend/target đã ignore. Chỉ chia sẻ báo cáo/screenshot đã kiểm; không gửi token, cookie hay mật khẩu.

- [ ] Đọc hợp đồng API và lấy IDs/quote mới từ server.
- [ ] Demo A15-32 với voucher, phí và một ca giá đổi.
- [ ] Xem F5/recovery và QR báo chuyển không gia hạn.
- [ ] Chốt bảng phí và phạm vi phối hợp còn lại trước khi merge.
