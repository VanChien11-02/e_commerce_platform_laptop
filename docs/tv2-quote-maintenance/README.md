# TV2 — Đầu việc 3: bảng phí và bảo trì báo giá checkout

> Báo cáo increment tại thời điểm triển khai. Xem [bàn giao TV2 hiện tại](../tv2-handoff/README.md) và [hợp đồng API đã cập nhật](../tv2-handoff/API.md) để dùng đúng luồng/DTO mới nhất; các số kiểm thử bên dưới là lịch sử của increment này.

Backend đã có cấu hình bảng phí giao hàng, tự nhận diện khi chính sách thay đổi và API admin để xem/chạy dọn báo giá cũ. Đây là phần vận hành phía máy chủ; giao diện checkout tiếp tục dùng các API hiện có.

## Dữ liệu nào được dọn?

```mermaid
flowchart TD
    A[Job mỗi giờ hoặc ADMIN yêu cầu] --> B[Lấy giờ PostgreSQL, trừ thời gian lưu giữ]
    B --> C{Báo giá chưa tạo đơn và đã quá mốc?}
    C -->|Không| K[Giữ nguyên]
    C -->|Có| D{dryRun?}
    D -->|Có| E[Chỉ đếm, không xóa]
    D -->|Không| F[Khóa tối đa một batch, SKIP LOCKED]
    F --> G[Xóa các dòng đủ điều kiện đã khóa]
    F --> H[Dòng đang khóa: để lần sau]
    G --> I[Trả số đếm sau khi commit]
```

- Chỉ xóa `checkout_quotes` có `order_id IS NULL` và `expires_at <= cutoff`. Mặc định `cutoff = giờ PostgreSQL − 24 giờ`.
- Giữ tất cả quote đã tạo đơn, kể cả đã hết TTL hoặc dùng chính sách cũ. Gửi lại cùng `requestKey` vẫn cần payload gốc; khôi phục kết quả theo key và snapshot đơn được giữ nguyên.
- Mỗi lần dọn tối đa 200 dòng, một transaction riêng ở `READ_COMMITTED`. Không lặp đến khi hết backlog. Dùng partial index của V7, không thêm migration.
- `FOR UPDATE SKIP LOCKED` bỏ qua dòng đang được checkout/worker khác khóa. Hai worker có thể xử lý các batch rời nhau. Dòng bị bỏ qua sẽ chờ lượt sau.
- Không xóa đơn, dòng đơn, giỏ, voucher, lịch sử hay biến động kho. Quote chưa dùng bị dọn sẽ trả `CHECKOUT_QUOTE_NOT_FOUND` khi khách đặt bằng quote đó; khách lấy báo giá mới.

## API để review

Cần đăng nhập ADMIN bằng cơ chế JWT hiện có. POST cần cookie CSRF và header `X-XSRF-TOKEN`. Swagger local: `http://127.0.0.1:18080/swagger-ui/index.html` khi preview đang chạy.

| API | Kết quả |
| --- | --- |
| `GET /api/v1/admin/checkout/maintenance` | Cấu hình, giờ DB/cutoff, số quote đủ điều kiện, kết quả lượt gần nhất, phiên bản và bảng phí hiện tại |
| `POST /api/v1/admin/checkout/quotes/cleanup` với `{"dryRun":true}` | Chỉ đếm; `deleted=0` |
| Cùng POST với `{"dryRun":false}` | Xóa tối đa một batch |

Không truyền body/flag, truyền `null`, chuỗi `"false"`, số `0` hoặc field lạ đều trả 400. CUSTOMER trả 403, chưa đăng nhập trả 401; thiếu CSRF trên POST trả 403.

Ví dụ trích từ HTTP integration test trên schema riêng: có ba quote hết hạn hơn 24 giờ, một quote mới hết hạn một giờ và một quote còn hiệu lực. Cấu hình test đặt `batchSize=2` để thấy giới hạn:

```json
{
  "dryRun": false,
  "scannedAt": "2027-01-02T01:41:17.004213Z",
  "cutoff": "2027-01-01T01:41:17.004213Z",
  "eligibleBefore": 3,
  "deleted": 2,
  "eligibleAfter": 1
}
```

Chạy tiếp xóa một dòng, chạy lần nữa xóa không dòng nào; hai quote mới hơn vẫn còn. Các số đếm là thông tin quan sát, có thể thay đổi do traffic đồng thời và gồm cả dòng đang khóa. `eligibleAfter` không phải cam kết luôn bằng `eligibleBefore − deleted` trong môi trường nhiều worker.

Response chỉ gồm số liệu tổng hợp và chính sách của cửa hàng. Không có quote/user ID, payload, địa chỉ khách, Google key hoặc origin place ID. `lastRun` là lượt chạy thành công gần nhất trong bộ nhớ của từng tiến trình, gồm cả dry-run; restart sẽ mất, không phải audit log bền vững. Job lỗi ghi cảnh báo đã lược nội dung SQL và chờ lượt sau, không ghi đè kết quả thành công bằng một kết quả giả.

## Bảng phí có thể cấu hình

Giữ nguyên mức phí/ETA **mẫu** đã dùng, chưa coi đây là bảng giá thương mại được nhóm phê duyệt. Đơn vị tiền VND, quãng đường mét. Phần vượt số mét bao gồm được làm tròn lên mỗi 1.000m.

| Phương thức | Mức mẫu |
| --- | --- |
| Nhận tại cửa hàng | 0đ; ETA sau khi cửa hàng xác nhận sẵn sàng |
| Tiêu chuẩn | 20.000đ cho 5.000m đầu + 3.000đ/km vượt; tối đa 50.000m; 1–2 ngày |
| Giao nhanh | 35.000đ cho 3.000m đầu + 5.000đ/km vượt; tối đa 20.000m; 2–4 giờ |

Ví dụ tiêu chuẩn: 5.000m → 20.000đ; 5.001m → 23.000đ; 12.200m → 20.000 + 8 × 3.000 = 44.000đ.

| Biến môi trường | Mặc định / giới hạn |
| --- | --- |
| `DELIVERY_STANDARD_BASE_FEE`, `DELIVERY_EXPRESS_BASE_FEE` | 20000 / 35000; phải dương |
| `DELIVERY_STANDARD_INCLUDED_METERS`, `DELIVERY_EXPRESS_INCLUDED_METERS` | 5000 / 3000; từ 0 đến max của phương thức |
| `DELIVERY_STANDARD_EXTRA_PER_KM`, `DELIVERY_EXPRESS_EXTRA_PER_KM` | 3000 / 5000; phải dương |
| `DELIVERY_STANDARD_MAX_METERS`, `DELIVERY_EXPRESS_MAX_METERS` | 50000 / 20000; không quá 1.000.000m |
| `DELIVERY_STANDARD_ETA_LABEL`, `DELIVERY_EXPRESS_ETA_LABEL` | `1–2 ngày` / `2–4 giờ`; không rỗng, tối đa 120 ký tự |
| `DELIVERY_PICKUP_ETA_LABEL` | `Sau khi cửa hàng xác nhận sẵn sàng`; cùng giới hạn label |
| `CHECKOUT_QUOTE_CLEANUP_ENABLED` | `true`; chỉ điều khiển job tự động, không tắt API admin |
| `CHECKOUT_QUOTE_RETENTION_HOURS` | 24; từ 1 đến 720 giờ sau khi hết TTL |
| `CHECKOUT_QUOTE_CLEANUP_BATCH_SIZE` | 200; từ 1 đến 1000 dòng/lần |
| `CHECKOUT_QUOTE_CLEANUP_DELAY_MS` | 3600000; từ 60000 đến 86400000ms |

Tổng phí tối đa phải nằm trong giới hạn số nguyên an toàn `9.007.199.254.740.991`; cấu hình không hợp lệ chặn startup. Sửa biến môi trường rồi restart backend. Spring Boot không tự đọc `backend/.env.example`; dùng environment của tiến trình hoặc root `.env` khi chạy Compose.

Phiên bản hiệu lực gồm `DELIVERY_POLICY_VERSION` và fingerprint của bảng phí/ETA, provider, địa chỉ và place ID điểm xuất phát. Không đưa API key vào fingerprint. Thay phí/ETA/điểm xuất phát sẽ làm quote chưa đặt đơn bị từ chối với `DELIVERY_POLICY_CHANGED`, kể cả quên đổi version thủ công; đổi key hoặc TTL không làm đổi chính sách giá. Việc triển khai fingerprint lần đầu cũng yêu cầu khách lấy lại các quote cũ chưa dùng. Snapshot đơn đã đặt không đổi; Google vẫn chỉ lưu phí do cửa hàng phát hành, không lưu quãng đường Google trong quote/đơn.

Job chạy lần đầu sau đủ một chu kỳ và chờ một chu kỳ sau khi lượt trước kết thúc. Cờ QR expiry và cleanup độc lập; tắt `PAYMENT_SCHEDULER_ENABLED` không bị việc bật cleanup vô tình kích hoạt job QR. Profile `it` tắt cả hai job để kiểm thử có kiểm soát.

## Kiểm chứng và phạm vi

Các ca mới kiểm tra phí tùy chỉnh/làm tròn/vùng giao/ETA, cấu hình sai/tràn số, fingerprint, boolean bắt buộc, quyền/CSRF, dry-run, batch, đúng mốc cutoff và lệch 1 microsecond, khóa dòng thật, hai worker, giữ consumed quote, gửi lại/khôi phục đơn sau hết hạn và đổi policy, và không đụng giỏ/kho khi dọn quote chưa dùng.

Lệnh chạy tại backend, với `TEST_DB_*` trỏ DB riêng `laptop_store_test`:

```powershell
.\mvnw.cmd verify -Pintegration
```

Xác minh 02/01/2027: **238 unit + 207 integration backend**, **169 frontend** đều qua; frontend build và `docker compose config --quiet` thành công. Build vẫn có cảnh báo bundle trên 500kB. Lượt frontend đầu chạy đồng thời Maven bị timeout 5 giây ở `adminOrderAccess`; giữ nguyên code/test và chạy riêng lại qua 169/169. Bằng chứng HTTP tổng hợp được test xuất vào `backend/target/quote-maintenance-{status,run}-evidence.json`; không dùng dữ liệu preview chung để thử xóa.

Chưa có Google Cloud project/key thật và chưa gọi ngân hàng thật. Phần này không thêm UI quản trị vận hành; admin dùng Swagger/API. Nghiệm thu và bàn giao TV2 tổng thể thuộc đầu việc 4.
