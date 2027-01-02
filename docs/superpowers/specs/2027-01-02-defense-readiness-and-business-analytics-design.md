# Thiết kế hoàn thiện bảo vệ & Phân tích hiệu quả kinh doanh (Admin Dashboard)

- **Ngày:** 02/01/2027
- **Nhánh làm việc:** `feat/full-project-integration`
- **Trạng thái:** Đã được phê duyệt

## 1. Mục tiêu và lý do

Hoàn thiện 5 điểm cần xử lý trước buổi bảo vệ đồ án (sửa link footer lệch SKU thật, hiển thị trạng thái AI Chatbox ở trang tích hợp, bổ sung dữ liệu mẫu khớp kịch bản bảo vệ 5 phút, tối ưu kích thước bundle frontend dưới 500 kB, chuẩn bị PR vào `main` qua CI) và nâng cấp [AdminDashboardPage.tsx](../../../frontend/src/app/AdminDashboardPage.tsx) thành bảng phân tích hiệu quả kinh doanh liên kết trực tiếp với Chương 5 trong [DINH-HUONG-DO-AN.md](../../DINH-HUONG-DO-AN.md).

### Không thuộc phạm vi
- Không sửa các Flyway migration đã áp dụng (`V1`–`V8`).
- Không cài thêm thư viện biểu đồ ngoài (như `recharts`/`chart.js`).
- Không tạo thêm endpoint analytics backend mới.

## 2. Phương án đã cân nhắc và quyết định

| Hạng mục | Phương án cân nhắc | Lựa chọn | Lý do |
|---|---|---|---|
| Phân tích kinh doanh & biểu đồ Dashboard | (A) Tổng hợp ở frontend từ 4 API admin hiện có (`orders`, `inventory/movements?kind=IMPORT`, `vouchers`, `payments/transactions`) + vẽ SVG responsive thuần vs (B) Tạo endpoint `/api/v1/admin/analytics` + cài `recharts` | **A** | Không phình bundle, hoạt động đồng nhất ở cả chế độ API thật lẫn mock/demo, tận dụng dữ liệu `unitCost` lô nhập và `usageCount` voucher đã có sẵn. |
| Tối ưu kích thước bundle Frontend | (A) Tách chunk hợp lý bằng `manualChunks` trong `vite.config.ts` (giữ synchronous route imports) vs (B) Chuyển `routes.tsx` sang `React.lazy` | **A** | Loại bỏ hoàn toàn cảnh báo chunk > 500 kB (đưa mọi chunk dưới 350 kB) mà không phá các bài test SSR `renderToStaticMarkup` trong `routes.test.tsx`. |
| Seed kịch bản bảo vệ 5 phút | (A) Seed idempotent trong `DemoStoreDataService` (profile `dev,demo`), nhập bù 1-1 cho đơn lịch sử để giữ nguyên tồn khả dụng `A15-32 = 1`, `B14-32 = 3` vs (B) Tạo tay khi demo | **A** | Mở demo 1 lệnh có sẵn cả đơn COD chờ tranh chiếc cuối (`A15-32`), đơn cũ hết hạn bảo hành (có dùng `LAP300`) và đơn giao gần đây để Dashboard có ngay biểu đồ/lợi nhuận. |

## 3. Chi tiết kỹ thuật các hạng mục

1. **Footer link sản phẩm (`frontend/src/layouts/StoreLayout.tsx`)**:
   - Khi `catalog` dùng API thật (`!isModuleMockEnabled('catalog')`), 3 link sản phẩm trỏ đúng slug/SKU V6: `/products/dell-a15-gen13?sku=A15-32`, `/products/lenovo-b14-pro?sku=B14-32`, `/products/asus-studio-c16?sku=C16-16G`.
   - Khi `catalog` dùng chế độ mock, giữ slug/SKU mock (`laptop-a15?sku=A32`, `laptop-b14?sku=B32`, `studio-c16-rtx?sku=C16G`).
2. **Trạng thái tích hợp AI Chatbox (`SystemIntegrationsController.java`, `maintenanceApi.ts`, `AdminMaintenancePage.tsx`)**:
   - Bổ sung block `ai` (`enabled`, `model`, `geminiConfigured`, `zaloConfigured`, `zaloDisplayName`) vào `GET /api/v1/admin/system/integrations`; tuyệt đối không trả API key hoặc bí mật.
   - Hiển thị thẻ **Trợ lý AI (Gemini + Zalo)** trên `/admin/maintenance`.
3. **Dữ liệu mẫu bảo vệ 5 phút (`DemoStoreDataService.java`)**:
   - `DH-DEMO-COD-A32`: Đơn COD `PENDING` của `customer-b@example.test` mua 1× `A15-32` (không giữ kho, phục vụ kịch bản tranh chiếc cuối).
   - `DH-DEMO-EXPIRED-01`: Đơn COD `DELIVERED` của `customer-a@example.test` giao hơn 14 tháng trước (12 tháng bảo hành → đã hết hạn), mua 1× `A15-32`, áp voucher `LAP300` (giảm 300.000 đ).
   - `DH-DEMO-RECENT-01`: Đơn COD `DELIVERED` của `customer-b@example.test` giao cách hiện tại 2 ngày, mua 1× `B14-32` không dùng voucher (phục vụ biểu đồ 7 ngày và đối chiếu có/không dùng `LAP300`).
   - Nhập bù qua lô riêng `DEMO-HIST-01` và xuất `EXPORT` tương ứng cho 2 đơn `DELIVERED` để `available_qty` của toàn bộ SKU và số bản ghi `DEMO-INIT-01` giữ nguyên 100%.
4. **Phân tích hiệu quả kinh doanh trên `/admin` (`dashboardAnalytics.ts`, `RevenueOrdersChart.tsx`, `AdminDashboardPage.tsx`)**:
   - Bộ lọc thời gian: `7 ngày`, `30 ngày`, `Tất cả`.
   - Biểu đồ SVG kết hợp cột (doanh thu hàng giao thành công) + đường (số đơn) theo ngày giờ Việt Nam (`Asia/Ho_Chi_Minh`).
   - Khối hiệu quả voucher `LAP300`: số lượt đã dùng / giới hạn, tỷ lệ đơn giao thành công áp mã, tổng tiền giảm, đối chiếu giá trị đơn & lợi nhuận gộp bình quân giữa đơn có `LAP300` và đơn không dùng mã.
   - Khối ước tính biên lợi nhuận gộp trên đơn `DELIVERED`: $\text{Doanh thu hàng} - \text{Giá vốn bình quân gia quyền lô IMPORT} - \text{Giảm giá voucher}$ cùng tỷ suất `%` và cảnh báo minh bạch nếu có SKU thiếu phiếu nhập giá vốn.
   - Xuất CSV chuẩn UTF-8 BOM (mở đúng tiếng Việt trên Excel, chống formula injection) gồm bảng tổng hợp theo ngày và bảng chi tiết đơn giao thành công.
5. **Tối ưu bundle (`frontend/vite.config.ts`)**:
   - Tách `vendor-react`, `vendor-router`, `vendor-query`, `vendor-forms`, `vendor-icons`, `vendor-http` và `feature-ai-chat` qua `manualChunks`.
6. **Kiểm chứng & Pull Request**:
   - Chạy đầy đủ test backend, integration test PostgreSQL (nếu DB chạy), test frontend, `npm run build` và `docker compose config --quiet`; commit trên `feat/full-project-integration`, đẩy nhánh và mở PR vào `main`.
