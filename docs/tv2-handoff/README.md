# TV2 — Nghiệm thu và bàn giao hiện tại

Phần TV2 đã có giỏ theo tài khoản/SKU, quản trị voucher, báo giá server và đặt COD/QR qua PostgreSQL. Giao hàng có pickup/tiêu chuẩn/nhanh, provider Google đã có mã tích hợp, bảng phí cấu hình và dọn quote cũ. Trang này là điểm đọc hiện tại; các báo cáo increment lưu lại kết quả ở từng commit.

[Hợp đồng API hiện tại và ví dụ đầy đủ](API.md) · [Nguồn báo cáo Archify](report.archify.md) · [Phân công TV2](../PHAN-CONG-THANH-VIEN.md)

**[Đồng bộ main trước push](SYNC-MAIN.md):** đã ghép các cập nhật TV1/TV3/TV4/TV5, giữ menu/route chung và UI admin đối soát/catalog/inventory mới. Số kiểm thử và giới hạn của lần ghép được ghi riêng; các kết quả increment bên dưới giữ mốc lịch sử.

## Kết quả có thể quan sát

| Phần | Hành vi đã triển khai |
| --- | --- |
| Giỏ thật | Thêm đúng variant, cộng cùng SKU, sửa/xóa, F5 giữ dữ liệu, A/B tách giỏ; chưa giữ máy |
| Voucher | ADMIN tạo/sửa/bật tắt; giảm cố định/phần trăm có trần; checkout tính lại từ giỏ, không tin subtotal client |
| Checkout | Chọn riêng dòng mua, nhận máy, phí, COD/QR; giá thay đổi cần đồng ý lại; gửi lặp/mất response khôi phục cùng đơn |
| Giao dịch | Tài khoản → voucher → SKU theo thứ tự khóa; tạo đơn/dùng quote/xóa giỏ cùng transaction; thất bại giữ giỏ |
| Thanh toán | Trang QR đọc API TV4, báo chuyển không gia hạn; refresh tại payBy/holdUntil một lần, poll 5 giây là dự phòng |
| Vận hành | ADMIN xem chính sách, dry-run hoặc dọn một batch quote chưa dùng quá hạn; giữ quote đã tạo đơn |

**A32 trong đề bài demo:** dữ liệu seed V6 dùng SKU `A15-32` cho Dell A15 Gen13 RAM32GB/SSD512GB, giá17.900.000đ. `A15-16T` là RAM16GB/SSD1TB, giá18.900.000đ. Không coi hai cấu hình là cùng một hàng; lấy ID thực từ API. Không có SKU seed tên chính xác `A32`.

![Giỏ chọn đúng hai cấu hình](images/cart-a32-desktop.png)

## Chạy ứng dụng để review

Máy hiện tại: preview chính `http://127.0.0.1:15173`, Swagger `http://127.0.0.1:18080/swagger-ui/index.html`. Preview dùng giờ thật và provider FIXTURE, có nhãn chưa gọi Google. Không mở console lab để dùng chức năng này.

Trên máy mới, dùng [Docker Compose](../DOCKER.md) hoặc Spring/Vite local. Đặt cấu hình trước khi khởi động:

```powershell
$env:VITE_REAL_MODULES='auth,user,cart,voucher,checkout,order,payment'
$env:SPRING_PROFILES_ACTIVE='dev,demo'
$env:DELIVERY_PROVIDER='FIXTURE'
$env:DEMO_ADMIN_PASSWORD='<mật khẩu admin riêng>'
$env:DEMO_CUSTOMER_A_PASSWORD='<mật khẩu khách A riêng>'
$env:DEMO_CUSTOMER_B_PASSWORD='<mật khẩu khách B riêng>'
docker compose up -d --build --wait
```

Ba mật khẩu khác nhau, từ8 ký tự và tối đa72 byte UTF-8. Không commit `.env`, token/cookie hoặc mật khẩu. Demo initializer chỉ tạo email chưa tồn tại: `admin@example.test`, `customer-a@example.test`, `customer-b@example.test`; đổi biến môi trường không đổi mật khẩu đã có. Compose mở frontend5173/backend8080/DB5433 mặc định; các cổng15173/18080 là preview local của phiên này.

Flyway áp V1–V7, không chạy thêm SQL tạo schema. V6 tạo catalog nhưng không nhập kho. ADMIN lấy SKU qua GET products/detail, lấy supplier qua GET admin/suppliers, POST admin/inventory/imports với referenceCode mới tối đa40 ký tự và dòng `{variantId,quantity,unitCost}`. Lặp cùng mã lô/payload replay không nhập đôi; không sửa migration đã áp dụng.

**Điểm vào mua thật hiện tại là `/cart` → Thêm laptop.** Bộ chọn này đọc catalog thật. Trang danh sách/chi tiết tổng thể có thể vẫn dùng nguồn mẫu theo phạm vi TV5/TV1; guard ngăn lấy ID mẫu để thêm vào giỏ thật. Checkout cần auth/cart/voucher/checkout/order đồng bộ nguồn; payment thật cần auth/order/payment đồng bộ. Đừng kết luận toàn bộ storefront đã dùng API chỉ vì checkout thành công.

## Demo 10–15 phút

1. ADMIN tạo voucher `LAP300` giảm300.000đ, đơn tối thiểu15.000.000đ, hiệu lực bao phủ buổi demo. Nhập kho hai SKU `A15-32` và `A15-16T` bằng API TV5 nếu chưa có tồn.
2. CUSTOMER A vào giỏ, **Thêm laptop**, chọn Dell A15 Gen13 và từng cấu hình. F5 vẫn có hai dòng. CUSTOMER B mở giỏ riêng; thử sửa dòng A bị404.
3. Checkout bỏ chọn A15-16T. Chọn điểm fixture5.001m, giao tiêu chuẩn, nhập LAP300. Tổng:17.900.000 −300.000 +23.000 = **17.623.000đ**. Không dùng nhãn fixture để tuyên bố đã đo tuyến Google thật.
4. Đặt COD, F5 xem cùng đơn và snapshot SKU/giá/phí. Chỉ A15-32 rời giỏ; A15-16T còn nguyên. COD PENDING chưa giữ máy, cần TV3 xác nhận.
5. Ca ngoại lệ: ở database thử riêng, đổi giá A15-32 sau preview. Đặt trả409, không tạo đơn/xóa giỏ; UI hiển thị báo giá mới và **Đồng ý thông tin mới**. Với giá18.900.000đ, cùng mã/phí tổng mới18.623.000đ.
6. Trong giờ QR08:00–trước20:30 Việt Nam, dùng khách/đơn mới chọn QR. Kiểm đủ máy được giữ, F5 không đổi payBy/holdUntil; báo đã chuyển chỉ sang chờ đối chiếu. ADMIN ghi khoản mẫu và verify qua TV4, UI cập nhật PAID; pickup đã trả không thu COD lần nữa. Ngoài giờ dùng bằng chứng clock thử, không đổi giờ hệ điều hành/ứng dụng chính để mở QR.

![Checkout A32, voucher và phí](images/checkout-a32-desktop.png)

![Giá đổi cần khách đồng ý lại](images/checkout-price-consent.png)

![Đơn COD giữ snapshot](images/order-a32-cod.png)

## Ma trận nghiệm thu

| Nhóm ca | Bằng chứng tự động |
| --- | --- |
| SKU thật → import → cart → voucher → shipping → COD/replay/snapshot | `Tv2HandoffPostgresIT.a32VoucherDeliveryCodReplayAndSnapshotUseActualModuleApis`; `tv2-handoff-smoke.mjs` |
| Phần trăm có trần và usageCount từ đơn | `Tv2HandoffPostgresIT.adminPercentageCapFlowsIntoCheckoutAndUsageCountFromTheCommittedOrder` |
| Giá đổi cần đồng ý lại, không mất dòng không mua | `changedPriceRequiresNewQuoteAndFreshConsentBeforeAnyCartDeletion`; browser409/consent |
| Đặt trước → ngừng chờ thấy đơn đã commit | `actualCheckoutFirstMakesWaitingDeactivationSeeCommittedPendingOrder` |
| Ngừng trước → checkout chờ đọc lại tài khoản | `actualDeactivationFirstMakesWaitingCheckoutRereadBuyerAndRollBack` |
| API docs và15 thao tác TV2 | `publishedTv2ContractContainsAll15OperationsAndRequiredConsentFields` |
| Quantity/tiền/owner/role/CSRF/giỏ đồng thời | `CartPostgresIT`, `VoucherAdminPostgresIT`, các test frontend cart/voucher |
| Cùng key đồng thời, lượt voucher cuối, rollback nhiều SKU | `CheckoutPostgresIT`, `QrCheckoutPostgresIT` |
| QR giờ/hạn/chiếc cuối/report/recovery/paid pickup | `QrCheckoutPostgresIT`; `qr-smoke.mjs` |
| QR qua mốc hạn đọc ngay một lần, API lỗi không tạo vòng lặp | Nhóm đầu `qr-smoke.mjs`, RED trước sửa → GREEN sau sửa |
| Delivery TTL/policy/chờ khóa, consumed replay | `DeliveryCheckoutPostgresIT`, `DeliveryPolicyTest`, `DeliveryTariffsTest` |
| Google transport/timeout/quota/địa chỉ mơ hồ, gọi trước khóa | `GoogleRoadDistanceProviderTest`, `GoogleDeliveryPostgresIT`, `google-delivery-smoke.mjs`; upstream HTTP giả lập |
| Cleanup cutoff/batch/dry-run/khóa dòng/two workers/CSRF | `QuoteMaintenancePostgresIT`, `QuoteCleanupSchedulingTest` |

Các race tài khoản mới dùng **checkout thật và OrderReader/RefundReader thật**, quan sát khóa PostgreSQL bằng `pg_blocking_pids`. Các bài mô phỏng TV1 cũ vẫn là lịch sử riêng. Thêm acceptance cho hành vi đã đúng có thể qua ngay; không gọi đó là một bug đã được sửa.

## Chạy lại kiểm thử

Backend: tạo DB riêng tên chính xác `laptop_store_test` trên PostgreSQL17; không trỏ preview/dữ liệu ứng dụng. Đặt `TEST_DB_URL`, `TEST_DB_USERNAME`, `TEST_DB_PASSWORD` ở môi trường riêng rồi chạy tại backend:

```powershell
.\mvnw.cmd verify -Pintegration
```

Frontend tại `frontend`: `npm.cmd ci`, `npm.cmd test -- --maxWorkers=1`, `npm.cmd run build`. Node25 cần đặt tạm `NODE_OPTIONS=--no-experimental-webstorage` cho Vitest rồi khôi phục giá trị cũ. Chạy suite riêng sau Maven/browser để tránh timeout import5 giây khi máy quá tải. Compose kiểm `docker compose config --quiet`.

Browser Windows/PowerShell7 dùng JDK, Node và Chrome/Edge đã cài. Tại repo, cài dependency frontend và `npm.cmd ci --prefix labs/checkout` để lấy Playwright/pg toolchain; **không cần chạy lab**. DB browser bắt buộc URL `jdbc:postgresql://127.0.0.1:55434/laptop_store_test`; điền username/password tương ứng bằng environment riêng:

```powershell
.\scripts\verify-tv2-browser.ps1 -Suite All
```

Lệnh tạo schema riêng, chạy server test-classpath trên127.0.0.3:18082/15176, QR clock thử và Google upstream HTTP local, chạy browser rồi dừng đúng tiến trình nó tạo. Nếu cổng đang bận, lệnh dừng thay vì tắt tiến trình khác. Không có reset/delete dữ liệu preview. Runtime/credentials/logs ở `backend/target/tv2-browser-*` đã ignore, schema được giữ để xem lại. `-Suite Qr` chạy QR và A32; `-Suite Google` chạy hợp đồng Google giả lập. Đây là kiểm thử tự động, không thêm màn hình lab.

Artifact API test: `backend/target/tv2-handoff-example.json` chứa request/quote/order tổng hợp và `backend/target/tv2-openapi.json` chứa paths TV2 cùng components dùng chung. Không có token/cookie/password; IDs/UUID trong fixture không dùng lại ở môi trường khác.

Xác minh02/01/2027: **238 unit +213 integration backend**, **169 frontend**, build frontend và Compose config đều qua. Browser qua **13 nhóm**:7 QR,2 A32/COD,4 Google HTTP giả lập; không page error, kiểm không tràn ngang390px. Có15 ảnh mới trong thư mục images. JAR kiểm không chứa BrowserPreview/GoogleMapsStub hoặc lớp acceptance.

Lượt frontend đầu timeout5 giây tại `adminOrderAccess.test.ts` khi import toàn bộ router (168 qua,1 timeout). Chạy lại cùng code/test, vẫn `--maxWorkers=1`, qua169/169; không nới timeout. Đây là điểm nhạy với tải/import lạnh của bộ test, chưa coi là đã loại bỏ flakiness. Build còn cảnh báo bundle789kB trên ngưỡng500kB.

Log local ngoài Git: `../.tools/handoff-full-verify.log`, `handoff-frontend.log`, `handoff-frontend-retry.log`, `handoff-build.log`, `handoff-portable-browser.log`. Launcher lưu riêng JSON kết quả7/2/4 nhóm và nhật ký tiến trình trong runtime mà nó in ra. Lượt launcher đầu phát hiện Oracle javapath sinh JVM con; đã sửa dùng JDK thật và kiểm PID listener, chạy lại All qua và không còn tiến trình thử chiếm cổng. Các lượt lỗi ban đầu được giữ lại để đối chiếu, không gộp thành kết quả thành công.

Review độc lập cuối đã đọc toàn bộ thay đổi,15 ảnh và log kiểm chứng; không ghi nhận Critical/Important/Minor. Preview chính đã khôi phục, backend UP và frontend200. Kết quả review này là cơ sở bàn giao local, không thay phê duyệt/CI trên PR.

Báo cáo Archify có nguồn ở `report.archify.md`; bản HTML local ngoài Git tại `../.archify/explainer-tv2-handoff-20270102/ban-giao-tv2.html` tính từ repo. Khi dựng lại, phần trích mã/test/API gắn commit đang bàn giao; receipt kiểm cấu trúc/trình duyệt/hiển thị nằm cùng thư mục `.archify` ngoài Git. Không cần mạng để đọc sơ đồ và các đoạn mã đã nhúng. Xem `SYNC-MAIN.md` cho số kiểm thử sau đồng bộ; bản trước đồng bộ gắn commit `a673905` là lịch sử.

## Bàn giao theo thành viên và triển khai

| Người nhận | Điều cần giữ khi tích hợp |
| --- | --- |
| TV1 | Dùng đúng API/DTO trong API.md, nguồn đồng bộ, lỗi409 cần consent, cache theo khách; giữ CSRF và khôi phục theo key |
| TV3 | Chỉ order ghi trạng thái/snapshot/history; COD chỉ giữ khi confirm, QR giữ từ PENDING; snapshot đơn cũ bất biến |
| TV4 | Chuẩn bị QR trước khóa SKU, cấp mốc sau khóa; report không gia hạn; API đối chiếu/expire/refund vẫn do payment/order điều phối |
| TV5 | Trả đúng selectedVariantId/SKU, giá/tồn hiện tại; khóa SKU tăng dần; chỉ biến động vật lý khi xuất/nhận lại |

Đây là nghiệm thu local trên nhánh riêng, chưa phải nhóm ký duyệt toàn app hay CI trên GitHub. Bàn giao commit kèm ma trận/ảnh và mở PR khi được yêu cầu; không push/merge trong phiên này. Nâng cấp từ increment3 không có migration mới. Rollback phần UI deadline chỉ về version trước nếu cần; không xóa DB/đơn để rollback. Rollback bảng phí/version của increment3 có thể làm quote chưa dùng cần lấy lại; đọc [chính sách bảo trì](../tv2-quote-maintenance/README.md).

## Giới hạn còn lại cần nói rõ khi bảo vệ

- Google đã có code/config/contract tests, chưa có Cloud project/key/billing và chưa nghiệm thu tuyến Việt Nam thật. Chỉ bật GOOGLE sau các bước ở [báo cáo Google](../tv2-google-delivery/README.md).
- QR và tài khoản là minh họa đồ án, không quét/chuyển tiền thật. Lần đồng bộ mới đã ghép UI admin đối soát/hoàn tiền TV4 từ main; chi tiết nghiệm thu xem ghi chú đồng bộ và tài liệu TV4.
- Bảng phí/ETA là chính sách mẫu cần nhóm chốt. Quote đã dùng được giữ cho replay; `lastRun` chỉ trong bộ nhớ từng tiến trình, chưa phải audit log bền vững.
- Trang catalog/inventory tổng thể thuộc phối hợp TV1/TV5; mua thật đi từ giỏ. Lab và runner QR trong console lab đang tạm bỏ qua theo yêu cầu.
- Build còn cảnh báo bundle trên500kB. Không coi kết quả local là bằng chứng đã qua remote CI/merge.

![Thanh toán QR thật qua API, hình minh họa](images/qr-payment.png)

![QR cập nhật tại hạn giữ](images/qr-deadline-refresh.png)
