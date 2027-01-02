# Đầu việc 3: phí giao hàng và dọn báo giá {#tv2-maintenance}

Backend đã cho phép **cấu hình bảng phí** và dọn báo giá cũ theo từng batch. Báo giá đã tạo đơn luôn được giữ để khách gửi lại yêu cầu hoặc khôi phục kết quả.

- Mức phí và ETA mẫu giữ nguyên; đổi chính sách buộc khách lấy báo giá mới.[](source:tariffs)
- Dọn quote chưa dùng sau 24 giờ kể từ khi hết hạn; không xóa đơn hay giỏ.[](source:cleanup)
- ADMIN có thể xem thống kê và chạy thử trước khi yêu cầu xóa.[](source:api)

@answer scope="TV2 · đầu việc 3 · 02/01/2027 · PostgreSQL thử riêng" span=12
@meta locale=en style=editorial quality_profile=showcase feedback_links=false
@source tariffs title="Bảng phí, kiểm tra cấu hình và fingerprint" path=backend/src/main/java/com/laptopstore/checkout/delivery/DeliveryTariffs.java lines=13:55
@source cleanup title="Lượt dọn trong transaction riêng" path=backend/src/main/java/com/laptopstore/checkout/maintenance/QuoteMaintenanceService.java lines=14:51
@source api title="API admin và boolean bắt buộc" path=backend/src/main/java/com/laptopstore/checkout/maintenance/AdminCheckoutMaintenanceController.java lines=18:38

## Báo giá nào được giữ lại? {#retention}

@workflow id=quote-flow title="Một lượt dọn báo giá"
| role backend | Xử lý |
| role security | Điều kiện |
| role database | Kết quả |
| start | Lấy giờ DB | backend |
| eligible | Chưa dùng, quá hạn lưu? | security |
| keep | Giữ nguyên | database |
| dry | Chạy thử? | security |
| count | Chỉ trả số đếm | database |
| batch | Khóa một batch | backend |
| remove | Xóa dòng đã khóa | database |
| later | Dòng bận: lượt sau | database |
| start > eligible | Trừ 24 giờ |
| eligible > keep | Không |
| eligible > dry | Có |
| dry > count | Có |
| dry > batch | Không |
| batch > remove | Khóa được | emphasis |
| batch > later | Đang bị khóa | dashed |

Mặc định một lượt xóa tối đa 200 dòng. Job tự động chạy mỗi giờ, lần đầu sau đủ một giờ; API admin có thể chạy riêng.

@callout level=note title="Giữ khả năng khôi phục giao dịch"
| Quote đã gắn đơn không bị dọn, dù hết TTL hoặc dùng policy cũ. Gửi lại cùng requestKey trả về đơn cũ. |
| Dòng đang bị checkout khóa được bỏ qua bằng SKIP LOCKED, không chờ khóa đó. |

## Phí giao hàng thay đổi thế nào? {#pricing}

| Phương thức | Mức mẫu hiện tại |
| --- | --- |
| Tại cửa hàng | 0đ; sau khi xác nhận sẵn sàng |
| Tiêu chuẩn | 20.000đ cho 5km đầu; thêm 3.000đ/km; tối đa 50km |
| Giao nhanh | 35.000đ cho 3km đầu; thêm 5.000đ/km; tối đa 20km |

Phần quãng đường vượt được làm tròn lên từng km. Tiêu chuẩn 5.001m tính 23.000đ; 12.200m tính 20.000 + 8 × 3.000 = 44.000đ.

Đổi phí, ETA hoặc điểm xuất phát làm thay phiên bản hiệu lực tự động. Quote chưa đặt đơn cần lấy lại; snapshot của đơn đã tạo giữ nguyên.

@callout level=warning title="Đây là chính sách mẫu"
| Các mức phí giữ baseline trước đó, chưa coi là bảng giá thương mại được nhóm phê duyệt. Cấu hình sai chặn startup. |
| Chưa có Google Cloud project/key thật; preview chính dùng FIXTURE. Phần này không xác minh tuyến Google thật. |

## Review bằng API nào? {#admin-api}

Đăng nhập ADMIN; POST dùng JWT cùng cookie và header CSRF hiện có. Không đưa mật khẩu hoặc token vào báo cáo.

| Thao tác | Đường dẫn |
| --- | --- |
| Xem cấu hình và số liệu | GET `/api/v1/admin/checkout/maintenance` |
| Chạy thử hoặc dọn một batch | POST `/api/v1/admin/checkout/quotes/cleanup` |

```json title="Body chạy thử"
{"dryRun":true}
```

```json title="Body yêu cầu dọn"
{"dryRun":false}
```

Kết quả HTTP test: năm quote gồm ba quote quá hạn lưu, một mới hết hạn một giờ và một còn hiệu lực. Batch test đặt hai dòng.

```json title="Response trích từ test"
{"dryRun":false,"eligibleBefore":3,"deleted":2,"eligibleAfter":1}
```

Chạy tiếp xóa một dòng; lượt sau xóa không dòng nào. Hai quote mới hơn vẫn còn. Số đếm có thể thay đổi khi có worker đồng thời.

## Kiểm tra những tình huống nào? {#verification}

| Tình huống | Kết quả đã kiểm |
| --- | --- |
| Khách thường hoặc thiếu CSRF | Bị chặn quyền |
| Thiếu dryRun, null, chuỗi hoặc số | Trả 400, không mặc định xóa |
| Dry-run và giới hạn batch | Không xóa khi thử; dọn đúng giới hạn |
| Mốc cutoff và lệch 1 microsecond | Chỉ dọn dòng tại hoặc trước mốc |
| Khóa dòng thật, hai worker | Bỏ qua dòng bận, batch không trùng |
| Quote đã tạo đơn và policy cũ | Giữ payload; gửi lại và khôi phục đúng đơn |
| Quote chưa dùng bị dọn | Lấy báo giá mới; giỏ và kho giữ nguyên |

Toàn bộ backend qua 238 unit và 207 integration; frontend qua 169 ca, build và Compose config thành công. Build còn cảnh báo bundle trên 500kB.

Lượt frontend chạy chung Maven bị timeout 5 giây ở adminOrderAccess; chạy riêng lại qua toàn bộ, giữ nguyên code và test.

lastRun lưu trong bộ nhớ từng tiến trình, mất sau restart và gồm cả dry-run; chưa phải audit log bền vững. Không thêm màn hình admin vận hành ở đầu việc này.

- [ ] Xem bảng phí trong GET maintenance và đối chiếu mức mẫu.
- [ ] Dùng schema thử riêng nếu muốn thử POST xóa thật.
- [ ] Phê duyệt bảng phí thương mại trước khi triển khai thật.
- [ ] Tiếp tục đầu việc 4: nghiệm thu và bàn giao toàn bộ TV2.
