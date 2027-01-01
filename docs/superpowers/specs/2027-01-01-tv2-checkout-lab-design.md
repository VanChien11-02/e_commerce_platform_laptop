# Checkout Lab — quan sát baseline trước khi mở rộng checkout

Trạng thái: người dùng duyệt và yêu cầu triển khai ngày 01/01/2027, đồng thời yêu cầu tự bổ sung các ngoại lệ giao dịch. Baseline: commit `5443010`.

## Mục đích và quyết định đã có

Người dùng yêu cầu checkout có lựa chọn giao hàng, thanh toán, phí vận chuyển theo Google Maps và một lab để thử/quan sát lỗi variant, async. Đã chọn **dựng lab trước, chuẩn bị Google thật sau** vì chưa có Google Cloud/API key. Chấp nhận điểm xuất phát demo **227 Nguyễn Văn Cừ, TP.HCM**, các lựa chọn nhận tại cửa hàng, giao tiêu chuẩn và giao nhanh với chính sách mẫu có thể chỉnh.

Đầu ra của increment này là lab chạy được trên API/PostgreSQL thật của baseline, có dữ liệu riêng, các tình huống lặp lại được, bảng request và bằng chứng. Các hạn chế checkout hiện tại phải hiện rõ trong lab: chỉ COD, shippingFee=0, chưa có chọn delivery. Không gắn nhãn các hạn chế đó là đã hoàn thiện. Việc đưa delivery, QR và Google vào checkout thực hiện tiếp trên cùng bộ ca nghiệm thu.

## Cách triển khai được chọn

**Môi trường lab riêng + gateway gây lỗi có kiểm soát.** Được chọn vì giữ API nghiệp vụ thật, làm chậm/đảo thứ tự phản hồi/mất phản hồi thật mà không thêm cờ gây lỗi vào mã production.

Đã cân nhắc: gắn bảng điều khiển lỗi vào checkout chính (nhanh nhưng trộn công cụ thử với sản phẩm), hoặc chỉ viết test headless (lặp lại được nhưng khó quan sát trực tiếp). Lab riêng có thêm hai tiến trình nhỏ nhưng phù hợp mục tiêu học và review.

- Thư mục `labs/checkout`, package Node riêng với `pg` và Playwright; không đổi dependency frontend chung.
- PostgreSQL riêng **laptop_store_checkout_lab**, cùng cluster local hoặc máy DB do cấu hình chỉ định. Mọi thao tác seed/mutate xác minh đúng tên DB và marker lab, không dùng DB review/test/production.
- Backend lab `127.0.0.2:18081`; Vite lab `127.0.0.2:15175`; gateway + console `http://127.0.0.2:15174`. IP khác preview `127.0.0.1` tránh refresh cookie va chạm giữa các port.
- Script PowerShell khởi động backend/Vite/gateway ẩn, chờ health; lệnh dừng chỉ nhận đúng PID do script lab tạo và xác minh command line.
- Console `/__lab/`: chọn/nạp tình huống, mở cửa sổ A/B/Admin đã đăng nhập bằng tài khoản lab, gây thay giá/tồn/voucher, bật delay/drop, xem timeline và kết quả kiểm tra.
- Phiên A/B dùng hai BrowserContext độc lập. Tài khoản và mật khẩu ngẫu nhiên được giữ trong runtime local ngoài Git; không ghi vào log/ảnh/report.
- Chỉ bind loopback. API điều khiển yêu cầu cùng Origin và control token, không đưa vào Spring Security hoặc bản build production.

```mermaid
flowchart LR
    U[Console lab + hai cửa sổ A/B] --> G[Gateway loopback: timeline / delay / drop]
    G --> V[Vite: giao diện thật]
    G --> B[Spring Boot baseline thật]
    B --> D[(PostgreSQL lab riêng)]
    U --> R[Runner: seed / thao tác / assert]
    R --> D
    R --> A[Bằng chứng: JSON + ảnh + timeline]
```

## Dữ liệu và reset

Mỗi lần nạp tạo một batch mới, không truncate DB và không xóa đơn/lịch sử cũ. Batch có khách A, B, Admin và một mẫu laptop với 3 SKU phân biệt: RAM16/SSD512, RAM32/SSD512, RAM16/SSD1024; giá/tồn cụ thể theo case. Voucher cố định và phần trăm có mã gắn batch. Tất cả IDs lấy từ kết quả INSERT/API, không giả định số ID seed.

Console chỉ sửa product/variant/voucher thuộc batch hiện tại. Sau khi đặt đơn, không đổi snapshot đơn đã lưu. Tồn được thay bằng stock movement và kiểm ràng buộc; không viết trực tiếp view tồn. RequestKey/quote/cart theo phiên thật.

## Các tình huống phải thử được

| Ca | Chuẩn bị / thao tác | Quan sát và kết quả mong đợi |
| --- | --- | --- |
| L01 — SKU đúng | 3 SKU có giá/tồn khác nhau; chọn RAM32 | Đúng variantId, SKU, giá và cấu hình từ giỏ đến đơn |
| L02 — Một phần giỏ | A có 2 SKU; chỉ mua một | Đơn có một dòng, dòng còn lại ở giỏ |
| L03 — Giá đổi | Preview rồi admin tăng giá SKU | POST 409; giỏ giữ nguyên; phải đồng ý báo giá mới |
| L04 — SKU ngừng bán | Preview rồi tắt variant đang chọn | Không tạo đơn; lỗi hiện rõ; giỏ còn để sửa/xóa |
| L05 — Tồn giảm | Preview cần 2, admin giảm tồn còn 1 | POST thiếu tồn; rollback đơn/lịch sử/xóa giỏ |
| L06 — Voucher cuối | A/B preview cùng voucher còn một lượt rồi cùng đặt | Một thành công, một 409; không dùng vượt quota |
| L07 — Hai lần gửi | Cùng payload và requestKey gửi đồng thời | Một orderId, một đơn, một lần xóa giỏ |
| L08 — Mất phản hồi | Cho POST commit rồi gateway cắt phản hồi và chặn lookup tạm thời; F5 sau khi mở lookup | Nút đặt bị khóa khi chưa xác minh; khôi phục đúng đơn cũ; không POST lặp tự động |
| L09 — Phản hồi cũ về sau | Preview #1 giữ phản hồi 1800ms, #2 trả sau 100ms khi đổi lựa chọn | UI giữ lựa chọn/tổng tiền mới; timeline thấy #2 về trước #1 |
| L10 — Giỏ cũ, quote mới | Thay số lượng giữa GET cart và preview | Dòng chọn hiển thị snapshot quote; số lượng đặt đúng với phần đã hiển thị |
| L11 — Tranh chiếc COD cuối | A/B cùng đặt COD lúc còn một máy | Cả hai có thể PENDING theo baseline; khi admin xác nhận chỉ một giữ máy. Không gọi hai PENDING là lỗi vượt tồn |
| L12 — Quyền và số liệu giả | B thử dòng của A; gửi giá/fee/userId tự khai | B không dùng được dòng A; trường ngoài hợp đồng bị từ chối; không đổi dữ liệu |
| L13 — Cùng key, khác nội dung | Đặt thành công rồi đổi địa chỉ với cùng key | 409, tra lại đúng đơn cũ, không tạo thêm đơn |
| L14 — Voucher hết hạn giữa hai bước | Preview hợp lệ rồi hết hạn trước POST | 409, không tạo đơn hoặc xóa giỏ |
| L15 — Hủy và xác nhận đồng thời | Một COD PENDING; khách hủy và admin confirm cùng lúc | Kết quả tuần tự hợp lệ; không 500, lịch sử không trùng, tồn khớp trạng thái cuối |
| L16 — Đóng tài khoản và đặt đồng thời | Admin đóng tài khoản trong lúc khách đặt COD | Một nhánh thắng hợp lệ, không để tài khoản đã đóng có đơn mới chưa xử lý |
| L17 — TCP reset trước header | Backend đã commit rồi ngắt TCP trước response header | Đo số POST thực tế; nếu trình duyệt tự gửi lại thì key vẫn bảo vệ đúng một đơn |
| G01 — Delivery chưa nối | Thay địa chỉ, tìm lựa chọn delivery | Ghi nhận khoảng trống: chưa có lựa chọn, phí luôn 0; không báo pass tính phí |
| G02 — QR chưa nối checkout | Thử paymentMethod=QR với hợp đồng baseline | 409 CHECKOUT_PAYMENT_UNAVAILABLE; đánh dấu việc cần làm, không ghi là đã hỗ trợ QR |
| G03 — Hạn báo giá | Kiểm tra quoteId/expiresAt và chốt quote hết hạn | Baseline chưa có hợp đồng TTL; ghi nhận khoảng trống |
| G04 — Đổi địa chỉ / chọn giao hàng khi response cũ chưa về | Response địa chỉ A về sau B | Chuẩn bị ca cho delivery; chỉ dữ liệu B được áp, địa chỉ đổi phải vô hiệu phí cũ |
| G05 — Google lỗi/quota/không có đường | Provider không trả route hợp lệ | Chuẩn bị fixture; không tự tính miễn phí, không dùng đường chim bay thay road distance |
| G06 — QR sát giờ đóng / hết giữ / tiền về muộn | Mốc 20:30, hết 15/30 phút, tiền về sau hủy | Chuẩn bị ca cho tích hợp TV4; không hồi sinh đơn hủy hay gia hạn vì báo chuyển |

Mỗi ca có nút **Chuẩn bị**, **Chạy có quan sát**, **Xem kết quả**. Có thể mở A/B để thao tác tay; runner tự động là cách đối chiếu kết quả. Kết quả gồm điều kiện ban đầu, thao tác, expected/actual, order/cart/stock/voucher trước-sau và timeline. Case chưa được triển khai phải hiện **Chưa có runner**, không báo thành công giả.

## Timeline và fault

Mỗi request ghi correlationId, số thứ tự, phương thức/path, thời điểm nhận/forward/backend trả/gửi về browser, status, delay/drop và tóm tắt IDs/số lượng cần thiết. Che Authorization, cookies, passwords, địa chỉ và dữ liệu đăng nhập; không lưu toàn bộ payload tùy ý. Có giới hạn ring buffer.

Phân biệt rõ delay trước backend và delay phản hồi sau commit. L08 phải xác nhận backend đã commit trước khi cắt mạng. L09 làm đảo thứ tự **phản hồi**, không thay kết quả nghiệp vụ. Fault có giới hạn thời gian/lượt, nút bỏ mọi fault và tự tắt khi nạp batch mới. Không tự retry POST đặt hàng.

## Chuẩn bị delivery và Google thật

Lab có bộ địa chỉ/route fixture: gần, trung bình, xa ngoài vùng, địa chỉ mơ hồ, không có đường, timeout và quota error. Mỗi fixture có nhãn **Mô phỏng — chưa gọi Google**. Không hiển thị đường thẳng hay quãng đường mẫu như quãng đường Google đã xác minh.

Hợp đồng dự kiến cho increment sau: backend nhận địa điểm/placeId, gọi Google Routes lấy road distance, áp bảng phí cấu hình; trả delivery options với quoteId, provider, distanceMeters, phí, ETA và expiresAt. Khi đổi địa chỉ/method, vô hiệu quote cũ; không dùng phản hồi cũ; đặt hàng chốt phí phía server và lưu snapshot. Không gọi Google trong transaction đang khóa buyer/voucher/SKU. API key ở backend env, không commit và không đưa vào VITE_*. Không có key thì chế độ Google báo chưa cấu hình, không tự chuyển sang fixture/free shipping.

Chính sách mẫu đề xuất cho lab: nhận tại cửa hàng miễn phí; tiêu chuẩn tối đa 50km, 20.000đ/5km đầu + 3.000đ/km tiếp theo, ETA 1–2 ngày; nhanh tối đa 20km, 35.000đ/3km đầu + 5.000đ/km tiếp theo, ETA 2–4 giờ. Làm tròn km lên ở phần vượt mốc. Đây là giả định chính sách của cửa hàng, Google không báo giá giao vận. Các mức này chỉ là dữ liệu để bàn và chỉnh, chưa áp vào đơn thật.

Payment tiếp theo dùng COD/QR theo phân công hiện có: giờ QR lấy từ server/DB (08:00 đến trước 20:30 VN), 15 phút trả/30 phút giữ, không tự chuyển sang COD, không thực hiện chuyển tiền ngân hàng thật trong lab. QR checkout phải gọi hợp đồng 2 pha của TV4 và lưu đơn qua TV3, không tự ghi trạng thái thanh toán.

## Tiêu chí nghiệm thu increment lab

Một lệnh start in URL/health và hướng dẫn, console chạy thật, nạp batch mới được, A/B độc lập, L01–L12 chạy được với expected/actual, G01/G02 hiện đúng khoảng trống, ít nhất L08/L09 có timeline và bằng chứng quan sát được. Stop không tắt preview đang chạy. Runtime/passwords không vào Git. Test nghiệp vụ của repo giữ xanh; test gateway kiểm tra redaction, rule expiry và forward/drop behavior. Có README chạy tay và script smoke toàn lab.

Phạm vi bổ sung được người thực hiện chọn theo yêu cầu tự cân nhắc ngoại lệ: runner L13–L17; checklist G03–G06. L17 xuất phát từ quan sát thật khi gây TCP reset: Chrome có thể gửi lại POST trước khi ứng dụng nhận lỗi. L08 dùng response bị cắt giữa body để phân biệt với L17. Thêm bộ tính phí mẫu để kiểm tra biên 3/5/20/50km và làm tròn, luôn gắn nhãn chưa gọi Google/chưa áp phí vào đơn.

Không coi lab này là hoàn thành delivery/QR/Google. Sau khi quan sát baseline, dùng chính các ca đó để review từng phần checkout được nâng cấp.
