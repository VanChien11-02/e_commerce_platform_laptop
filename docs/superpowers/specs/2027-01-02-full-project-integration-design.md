# Thiết kế tích hợp hoàn chỉnh toàn bộ dự án (10 module + trải nghiệm demo 1 lệnh)

- **Ngày:** 02/01/2027
- **Nhánh làm việc:** `feat/full-project-integration` (tách từ `main` tại `ed09189`)
- **Phạm vi:** Hoàn thiện toàn bộ phần mềm 10 module nối API thật end-to-end, trang tổng quan quản trị thật, cấu hình Docker mặc định 10 module, dữ liệu khởi tạo demo idempotent và kiểm thử tự động + E2E trình duyệt. Không viết báo cáo đồ án trong phạm vi này.

## 1. Mục tiêu và điều không làm

### Mục tiêu
1. **Storefront nối API thật 100%:**
   - `StudioLaptopHero` hiển thị đúng dữ liệu catalog thật (SKU `A15-32`, `B14-32`, `C16-16G`, giá và tồn khả dụng từ API công khai) khi `catalog` ở chế độ thật, giữ nguyên theme màu 3D theo từng mẫu và hiện thẻ mã `LAP300` khi bật `checkout` + `voucher`.
   - `ProductDetailPage` cho phép bấm **Thêm vào giỏ** trực tiếp ở chế độ API thật khi `catalog` và `cart` cùng ở chế độ thật (gọi `POST /api/v1/cart/items`, invalidate cache `['cart']`, giữ hiệu ứng bay vào giỏ và thẻ tóm tắt giỏ đọc từ dữ liệu thật).
   - Bật `canOpen('productReviews')` khi bật đồng thời `catalog` và `review` để hiển thị đánh giá thật ngay trên trang chi tiết sản phẩm.
2. **Trang tổng quan quản trị `/admin` dùng dữ liệu thật:**
   - Bật `canOpen('dashboard')` khi bật đồng thời `order`, `inventory`, `payment`.
   - `AdminDashboardPage` tổng hợp KPI từ 3 API admin sẵn có (`/admin/orders`, `/admin/inventory`, `/admin/payments/transactions`) qua React Query, vẫn giữ tương thích chế độ mock.
   - `AdminLayout` hiển thị badge số đơn QR chờ đối chiếu thật khi trang đối soát được bật ở chế độ thật.
3. **Docker mặc định 10 module + trải nghiệm demo 1 lệnh:**
   - `compose.yaml` và `.env.example` mặc định bật đủ 10 module thật (`auth,user,catalog,cart,voucher,checkout,order,review,payment,inventory`) và `DELIVERY_PROVIDER=FIXTURE`.
   - Thêm initializer riêng (`DemoStoreDataInitializer` + `DemoStoreDataService`) chạy duy nhất trong profile `dev,demo`, hoàn toàn idempotent: tự nhập lô kho đầu kỳ `DEMO-INIT-01` qua `InventoryService` (giữ `A15-8 = 0`, `A15-16 = 2`, `A15-32 = 1`, `A15-16T = 2`, `B14-32 = 3`...) và tự tạo voucher `LAP300` (giảm 300.000 đ, đơn từ 15.000.000 đ).
   - Thêm script `scripts/start-demo.ps1` khởi chạy Docker 1 lệnh cho buổi demo mà không lưu mật khẩu nhạy cảm trong Git.
4. **Hoàn thiện bổ sung:**
   - Hiển thị thêm nội dung chuyển khoản (`tx.content`) trong danh sách giao dịch đã đối chiếu trên `RealOrderPaymentPage`.
   - Cấu hình `manualChunks` trong `frontend/vite.config.ts` để loại bỏ cảnh báo chunk > 500 kB khi build mà không ảnh hưởng SSR test (`renderToStaticMarkup`).

### Ngoài phạm vi
- Không sửa các Flyway migration đã áp dụng (`V1`–`V7`).
- Không tạo thêm endpoint backend mới cho dashboard.
- Không viết báo cáo đồ án hay tự động push/mở PR/đóng issue khi chưa có xác nhận của người dùng.

## 2. Phương án đã cân nhắc và quyết định

| Hạng mục | Phương án cân nhắc | Lựa chọn | Lý do |
|---|---|---|---|
| Admin Dashboard `/admin` | (A) Tổng hợp ở frontend từ 3 API admin sẵn có vs (B) Tạo endpoint `/admin/dashboard` mới vs (C) Redirect `/admin/users` | **A** | Tận dụng đủ 3 endpoint hiện có, không đổi hợp đồng OpenAPI, tôn trọng gating từng module và đồng bộ luôn badge trên `AdminLayout`. |
| Docker & dữ liệu demo | (A) Mặc định 10 module + `FIXTURE` + `DemoStoreDataInitializer` (`dev,demo`) + `start-demo.ps1` vs (B) Giữ `compose.yaml` ở `auth,user` + thêm file compose riêng | **A** | Dựng Docker là chạy trọn 10 module ngay; giữ nguyên guard `dev,demo` để CI (`dev`) và test tích hợp không bị nhiễm dữ liệu demo. |
| Storefront API thật | (A) Nối cả `StudioLaptopHero`, `AddToCartButton`, `ProductReviewsSection` vs (B) Chỉ nối `ProductDetailPage` | **A** | Tránh lỗi link SKU mẫu cũ (`A32` thay vì `A15-32`) trên trang chủ khi bật API thật. |
| Tối ưu chunk Vite | (A) `manualChunks` trong `vite.config.ts` vs (B) `React.lazy` trên `routes.tsx` | **A** | Tách sạch vendor/features dưới ngưỡng 500 kB mà không phá các bài test SSR (`routes.test.tsx`). |

## 3. Ràng buộc kỹ thuật
- Không sửa `V1`–`V7`. `database/smoke-test.sql` tiếp tục PASS trên DB mới.
- `configuredModules(undefined)` vẫn giữ mặc định `['auth', 'user']` theo test hợp đồng TV1; biến môi trường `VITE_REAL_MODULES` trong `compose.yaml` mới là nơi bật đủ 10 module.
- `DemoStoreDataInitializer` chỉ được chạy khi active profiles đúng bằng `{dev, demo}`, chạy sau `DemoAccountInitializer` (`@Order(20)`), không lỗi khi chạy lặp nhiều lần.
- Không đọc `mockStore` bằng ID thật và không ghi ID thật vào `mockStore`.
- Tất cả kiểm thử tự động backend (`mvn verify -Pintegration`), frontend (`npm test`, `npm run build`), Docker Compose + SQL smoke và kiểm thử E2E trình duyệt phải đạt trước khi báo cáo bàn giao.
