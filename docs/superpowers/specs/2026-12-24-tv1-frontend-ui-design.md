# Thiết kế Frontend UX/UI — Vai trò TV1 (Website Bán Laptop)

**Ngày:** 2026-12-24  
**Nhánh làm việc:** `feat/tv1-frontend-ui` (tách từ `main`)  
**Phạm vi:** Toàn bộ giao diện khách hàng & quản trị (20 route / 10 module nghiệp vụ), hệ thống giao diện dùng chung, phân quyền tuyến đường React và lớp dữ liệu mẫu liên thông (Mock-First Service Adapter).  
**Tài liệu nghiệp vụ đối chiếu:** [Định hướng đồ án](../../DINH-HUONG-DO-AN.md) · [Phân công thành viên](../../PHAN-CONG-THANH-VIEN.md) · [Cấu hình bán sẵn](../../NGHIEP-VU-CAU-HINH.md) · [Đơn hàng & tồn kho](../../NGHIEP-VU-DON-HANG-TON-KHO.md) · [Thanh toán QR](../../NGHIEP-VU-THANH-TOAN-QR.md) · [Thiết kế 18 bảng](../../THIET-KE-DATABASE.md)

---

## 1. Mục tiêu và Lý do (Intent & Why)

Trong kế hoạch 14 ngày của nhóm 5 người, TV1 phụ trách toàn bộ giao diện khách hàng và quản trị, đồng thời là điểm mở khóa cho TV2–TV5. Hiện tại, backend của dự án mới ở mức khung khởi tạo (`HealthController`, `SecurityConfig`, Flyway V1) và chưa có hợp đồng API REST cụ thể.

Bản thiết kế này nhằm dựng hoàn chỉnh toàn bộ UX/UI frontend ngay từ sớm với dữ liệu mẫu bám sát nghiệp vụ thật để:
1. TV2–TV5 có thể mở trình duyệt xem, bấm thử trọn vẹn hành trình mua hàng lẫn vận hành quản trị, từ đó góp ý hoặc tự chỉnh sửa các màn hình thuộc thư mục `frontend/src/features/<module>/` của mình cho khớp nghiệp vụ.
2. Khi backend từng module hoàn thành, mỗi thành viên chỉ cần thay phần cài đặt gọi API trong `features/<module>/api.ts` mà không phá vỡ bố cục chung, design system hay gây xung đột merge.

---

## 2. Phạm vi (Goals, Non-Goals, Anti-Goals)

### Goals (Phải đạt)
- **Giao diện Blue Retail Pro (bản duyệt v3):** Đồng bộ bảng màu xanh dương công nghệ trên toàn bộ khu Cửa hàng và khu Quản trị.
- **Studio Laptop Hero tối giản chỉ ở Trang chủ (`/`):** Sử dụng ảnh studio laptop nhôm bạc góc nghiêng 3/4 đặt trên mặt bàn xanh slate, ghép màn hình tương tác chuẩn phối cảnh (`matrix3d`) hiển thị 3 cấu hình nổi bật (`A15/A32`, `B14/B32`, `C16/C16G`), kèm thẻ ưu đãi `LAP300` treo lắc nhẹ và thẻ `Spec Ticket` đục lỗ.
- **Hoàn thiện đủ 20 route** (Trang chủ `/`, Dashboard `/admin` và toàn bộ 18 feature route đang là `FeaturePage` trong 10 thư mục `features/`).
- **Lớp dữ liệu mẫu liên thông (Phương án 1):** Thao tác ở trang khách (lọc A32, thêm giỏ, áp mã `LAP300`, đặt COD/QR, báo đã chuyển) cập nhật ngay sang trang Đơn hàng, Tồn kho `sku_inventory` và Đối soát QR ở `/admin`, có nút **Khôi phục dữ liệu mẫu** và công cụ chuyển vai trò / giờ hệ thống VN cho buổi demo & kiểm thử.
- **Phân quyền React theo vai trò:** `GUEST`, `CUSTOMER`, `ADMIN` với bảo vệ route `/profile`, `/cart`, `/checkout`, `/orders/*`, `/admin/*`.
- **Tương thích kiểm thử & build:** `npm test` (Vitest) và `npm run build` (`tsc --noEmit && vite build`) chạy sạch, không thêm dependency mới vào `frontend/package.json`.

### Non-Goals (Ngoài phạm vi spec này)
- Triển khai backend Spring Boot (`auth`, `user`, `SecurityConfig` và các API nghiệp vụ TV2–TV5) — sẽ làm ở đầu việc backend riêng.
- Cài thêm thư viện 3D (`three.js`), `msw`, hay bộ UI component nặng bên ngoài.
- Các nút chọn linh kiện (`Màn hình / CPU / GPU / RAM / SSD`) và chế độ bóc tách linh kiện 3D (X-Ray) — đã thống nhất loại bỏ hoàn toàn.
- Các tính năng ngoài phạm vi 14 ngày của đồ án (bảng hỏi tư vấn, chat, quản lý serial từng máy, phiếu sửa chữa, hoàn tiền/ngân hàng tự động).

### Anti-Goals (Tuyệt đối tránh)
- **Không khóa cuộn toàn trang (`overflow: hidden` trên `body`)**: Khách mua sắm phải cuộn tự nhiên trên mọi màn hình.
- **Không hiển thị sai giá khi lọc SKU**: Lọc RAM 32 GB tuyệt đối không được hiện giá 16.900.000 đ (A16) hay 14.900.000 đ (A8).
- **Không tách dropdown RAM và SSD rời rạc trên trang chi tiết**: Phải hiển thị nút chọn cấu hình nguyên bộ có sẵn (SKU) kèm giá và tình trạng kho.
- **Không đưa hiệu ứng 3D vào các trang nghiệp vụ (Chi tiết, Giỏ, Checkout, Thanh toán QR, Quản trị)**: Ưu tiên độ rõ số liệu, mã đối soát và tốc độ thao tác.
- **Không gom code của nhiều thành viên vào cùng một file lớn**: Màn hình ghép liên module (như Chi tiết sản phẩm hoặc Checkout) phải tách component con theo đúng module sở hữu.

---

## 3. Ràng buộc kỹ thuật (Constraints)

- **Stack cố định theo `frontend/package.json`:** React 19, TypeScript 5.9, Vite 7, Tailwind CSS v4 (`@tailwindcss/vite`), React Router v7, TanStack Query v5, React Hook Form, Axios, Lucide React, Vitest 4.
- **Chạy offline trong Docker Compose:** Không phụ thuộc URL ảnh/font/video từ CDN bên ngoài.
  - Ảnh studio laptop gốc (`1344×756`) đã duyệt ở bản v3 nằm tại artifact phiên làm việc (`ultrabook_studio_hero_v2_1798081288071.jpg`) và sẽ được chép nguyên bản vào `frontend/public/images/studio-laptop-hero.jpg` khi triển khai để khớp tuyệt đối 4 tọa độ nội viền `matrix3d`.
  - *(Đề xuất kỹ thuật của builder)* Ảnh sản phẩm cho các mẫu trong danh mục (~14 SKU thuộc 3 hãng) dùng bộ ảnh/SVG cục bộ trong `frontend/public/images/products/` (phân biệt theo dòng máy văn phòng bạc, ultrabook xám, gaming/đồ họa đen); màn hình `/admin/products` hỗ trợ chọn nhanh ảnh cục bộ có sẵn hoặc nhập đường dẫn URL ảnh (`product_images.url`) vì backend chưa có API upload file.
- **Giữ tương thích route hiện hữu:** Toàn bộ các đường dẫn đã kiểm tra trong `frontend/src/app/routes.test.ts` phải tiếp tục hợp lệ.
- **Khớp mô hình dữ liệu 18 bảng & 3 view:** Tên enum trạng thái đơn (`PENDING`, `CONFIRMED`, `SHIPPING`, `DELIVERED`, `RETURNING`, `RETURNED`, `CANCELLED`), trạng thái thanh toán (`UNPAID`, `PENDING_VERIFICATION`, `PAID`, `EXPIRED`, `REVIEW_REQUIRED`), trạng thái hoàn tiền (`NONE`, `PENDING`, `REFUNDED`), loại biến động kho (`IMPORT`, `EXPORT`, `RETURN`, `ADJUSTMENT`), loại giảm giá (`FIXED`, `PERCENTAGE`), và cột view (`on_hand`, `temporary_qty`, `confirmed_qty`, `available_qty`) phải khớp với [THIET-KE-DATABASE.md](../../THIET-KE-DATABASE.md).
- **Hỗ trợ giảm chuyển động:** Tôn trọng `@media (prefers-reduced-motion: reduce)` trên toàn bộ hiệu ứng parallax, lanyard sway và flash.

---

## 4. Các phương án kiến trúc đã cân nhắc (Approaches)

| Phương án | Tóm tắt cách làm | Đánh đổi chính |
|---|---|---|
| **1. Mock-First Service Adapter theo từng module (Đã chọn)** | Mỗi `features/<module>/` có `types.ts`, `mockData.ts`, `api.ts` (TanStack Query), `pages/`, `components/`. Lớp `api.ts` đọc/ghi qua `shared/mock/store.ts` liên thông; từng thành viên có thể bật cờ chuyển từng hàm sang `httpClient` thật độc lập. | TV2–TV5 bấm thử được trọn luồng nghiệp vụ liên module ngay trên web, không cần cài thêm thư viện, không xung đột Vite proxy Docker. Tốn công viết lớp mock store ban đầu. |
| 2. UI Tĩnh (Static Showcase) | Dựng 18 màn hình với dữ liệu cứng cục bộ từng trang, không liên thông trạng thái. TV2–TV5 tự viết hooks và `api.ts` sau. | Ra giao diện nhanh nhất nhưng TV2–TV5 không kiểm thử được các ca liên module (tranh máy cuối, hết hạn QR) và dễ lệch chuẩn hook/lỗi khi ghép API. |
| 3. Mock bằng MSW (`msw`) | Gọi thẳng `httpClient` ngay từ đầu và chặn request `/api/v1/*` bằng Service Worker. | Giống production nhất nhưng thêm dependency phải rebuild Docker cho 5 máy và dễ xung đột khi chạy song song Vite proxy `/api` → `backend:8080`. |

**Quyết định:** Chọn **Phương án 1** theo thống nhất của TV1.

---

## 5. Thiết kế chi tiết (Design Decisions)

### 5.1 Hệ thống thị giác — Blue Retail Pro (v3)
- **Bảng màu:**
  - Header, Hero nền sâu & Sidebar Admin: Navy đậm `#081224` / Slate-Blue `#12263A`.
  - Màu chủ đạo (CTA, active tab, giá bán, liên kết): Xanh dương `#2563EB` (hover `#1D4ED8`), điểm sáng nhẹ Sky `#38BDF8` trên nền tối.
  - Nền mua sắm & Admin chính: `#F8FAFC`, thẻ nổi `#FFFFFF`, viền `#E2E8F0`, chữ chính `#0F172A`, chữ phụ `#64748B`.
  - Màu ngữ nghĩa (chỉ dùng cho trạng thái nghiệp vụ, không dùng trang trí):
    - Xanh lá `#059669`: Còn hàng, Đã thanh toán/đối chiếu, Đã giao, Còn bảo hành.
    - Vàng hổ phách `#D97706`: Chỉ còn 1 máy, QR chờ đối chiếu / đếm ngược giữ hàng, Chờ hoàn tiền.
    - Đỏ `#DC2626`: Tạm hết hàng, Bị chặn xác nhận thiếu kho, Đơn hủy / Hết hạn QR / Lỗi xác thực.
- **Typography:**
  - Dùng hệ font sans sạch mặc định tối ưu tiếng Việt (`"Segoe UI", system-ui, -apple-system, sans-serif`) kết hợp `tabular-nums` cho mọi giá tiền và đếm ngược.
  - Dùng font monospace (`ui-monospace, Consolas, monospace`) cho mã SKU (`A32`), mã đơn (`DH1042`), mã nội dung chuyển khoản (`LT1042`), mã giao dịch ngân hàng (`BANK01`) và các cột số tồn kho trong `/admin`.

### 5.2 Sân khấu Studio Laptop Hero (chỉ ở Trang chủ `/`)
- **Phạm vi xuất hiện:** Duy nhất trên đầu trang chủ `/`, chiều cao tối đa `620px` trên desktop, cuộn trang hoàn toàn tự nhiên xuống thanh lọc và danh mục sản phẩm bên dưới.
- **Cấu trúc hiển thị:**
  - Nền là ảnh studio chiếc laptop nhôm bạc góc nghiêng 3/4 đặt trên mặt bàn xanh slate (`public/images/studio-laptop-hero.jpg`, tỉ lệ gốc 16:9 `1344×756`).
  - Wordmark SVG `"LAPTOP STORE"` cỡ lớn mờ dần tinh tế phía sau phần tường trên.
  - **Màn hình sống khớp phối cảnh (`matrix3d` homography):** Tính tự động theo kích thước hiển thị thực tế của ảnh từ 4 góc nội viền màn hình chuẩn hóa (`TL 29.02% × 28.31%`, `TR 58.48% × 26.85%`, `BR 61.16% × 61.24%`, `BL 31.55% × 66.40%`). Bên trong màn hình hiển thị gọn gàng thông tin mẫu đang chiếu (hãng, SKU, tên máy, 1 dòng tóm tắt CPU/RAM/SSD/màn hình, giá bán, tồn kho & hạn bảo hành) — **không đặt nút linh kiện bên trong**.
  - **Tương tác:** Click trực tiếp vào màn hình hoặc nút tròn `←` / `→` để chuyển giữa 3 mẫu nổi bật (`A15/A32`, `B14/B32`, `C16/C16G`) kèm hiệu ứng `flash` nhẹ 420ms; parallax chuột rất nhẹ (`±6px`) dịch chuyển đồng thời ảnh và lớp màn hình nên không bao giờ lệch khung.
  - **Các khối phụ gọn:**
    - Trái: Tag `// laptop a15 · bản a32`, tên mẫu, mô tả điểm mạnh/hạn chế ngắn, 2 nút (`Xem cấu hình A32 →`, `Lọc máy ↓`), và bộ nút `←` / `→` + `01 / 03`.
    - Trên phải (desktop rộng `xl`): Thẻ treo ưu đãi `LAP300` lắc nhẹ (`±1.1°`), click để copy mã.
    - Dưới phải (`lg+`): Thẻ `Spec Ticket` đục 4 lỗ hiển thị SKU, RAM/SSD, giá bán, tình trạng kho.
    - Mobile (`< md`): Ẩn các overlay hai bên để tránh che laptop; hiển thị dải tóm tắt gọn ngay dưới ảnh laptop kèm nút `←` / `→` và nút `Xem cấu hình`.

### 5.3 Bố cục & Điều hướng (Layouts & Auth/Demo Controls)
Thay thế `AppLayout` đơn giản hiện tại bằng 2 layout riêng biệt trong `src/layouts/`:
1. **`StoreLayout` (cho khu khách hàng):**
   - Header navy `#081224`: Logo `LaptopStore`, thanh tìm kiếm theo tên/SKU dẫn sang `/products?q=...`, liên kết nhanh (`Danh mục`, `Đơn của tôi`), nút Giỏ hàng có badge đếm tổng số lượng SKU, menu Tài khoản (`Đăng nhập`/`Đăng ký` hoặc tên khách + `Hồ sơ`/`Đăng xuất` + liên kết sang `/admin` nếu vai trò là `ADMIN`).
   - Dải thông báo chiến dịch xanh dương ngay dưới header: mã `LAP300` (bấm copy nhanh) + thông báo giờ nhận QR `08:00–20:30 giờ VN · COD nhận cả ngày`.
   - Footer gọn: thông tin cửa hàng mô phỏng, chính sách bảo hành 12 tháng từ ngày giao, liên hệ bằng mã đơn & SKU.
2. **`AdminLayout` (cho `/admin` và `/admin/*`):**
   - Sidebar trái navy đậm `#081224` (thu thành drawer trên mobile): Tổng quan (`/admin`), Xử lý đơn hàng (`/admin/orders`), Đối soát QR (`/admin/payments`), Sản phẩm (`/admin/products`), Tồn kho SKU (`/admin/inventory`), Nhà cung cấp (`/admin/suppliers`), Voucher (`/admin/vouchers`), Tài khoản (`/admin/users`), và nút quay lại Cửa hàng.
   - Topbar hiển thị giờ hệ thống Việt Nam đang dùng, badge số đơn QR chờ đối chiếu, và nút quay về/đổi tài khoản.
3. **Thanh công cụ Demo nổi gọn (Demo Switcher — góc dưới trái, thu gọn được):**
   - Cho phép cả nhóm & giảng viên chuyển nhanh tài khoản thử: `Khách vãng lai`, `Khách A (nguyenvana@demo.vn)`, `Khách B (tranthib@demo.vn)`, `Quản trị viên (admin@laptopstore.vn)`.
   - Cho phép chọn mốc **Giờ Việt Nam mô phỏng**: `10:00 (Trong giờ QR)`, `20:31 (Ngoài giờ QR)`, `10:31 (Quá hạn giữ DH1042)` — giúp kiểm thử đầy đủ bảng mốc giờ QR mà không phải đợi thời gian thực.
   - Nút **Khôi phục dữ liệu mẫu** (reset toàn bộ mock store về trạng thái chuẩn buổi bảo vệ: `A32` còn 1, `A16` còn 2, `A8` hết hàng, `A16T` còn 2, `B32` còn 3, `C16G` còn 2).
   - Thanh này chỉ hiển thị khi chạy ở chế độ mock (`USE_MOCK = true`).

### 5.4 Kiến trúc thư mục & Ranh giới cộng tác TV1–TV5

```text
frontend/src/
├── app/
│   ├── routes.tsx              # Gắn StoreLayout, AdminLayout, RouteGuards và 10 feature routes
│   └── routes.test.ts          # Kiểm tra toàn bộ 20 route + guard
├── layouts/
│   ├── StoreLayout.tsx
│   ├── AdminLayout.tsx
│   └── DemoControlBar.tsx      # Chuyển vai trò / giờ VN / reset dữ liệu mẫu (khi mock)
├── shared/
│   ├── api/
│   │   ├── httpClient.ts       # Axios /api/v1 + gắn Bearer token + chuẩn hóa ApiError
│   │   └── featureFlags.ts     # Bật/tắt USE_MOCK mặc định và cho phép override theo từng module
│   ├── auth/
│   │   ├── AuthContext.tsx     # useAuth(): user, role, login, register, logout, switchDemoUser
│   │   └── RouteGuards.tsx     # RequireAuth, RequireAdmin (điều hướng rõ + trang 403)
│   ├── mock/
│   │   ├── seedData.ts         # Dữ liệu chuẩn A15/B14/C16, LAP300, DH1042/DH1041, BANK01, lịch sử kho
│   │   └── mockStore.ts        # Store phản ứng (lưu localStorage) + đầy đủ quy tắc nghiệp vụ cốt lõi
│   ├── ui/
│   │   ├── Button.tsx, Badge.tsx, StatusPill.tsx, Card.tsx
│   │   ├── DataTable.tsx, Modal.tsx, Drawer.tsx
│   │   ├── EmptyState.tsx, ErrorBanner.tsx, LoadingSkeleton.tsx
│   │   ├── MoneyText.tsx, SkuTag.tsx, ToastContext.tsx
│   └── utils/
│       ├── format.ts           # Format VND, GB/TB, ngày giờ Asia/Ho_Chi_Minh
│       └── vnClock.ts          # Đọc giờ VN thật hoặc giờ mô phỏng, kiểm tra khung QR 08:00–20:30
└── features/
    ├── auth/       (TV1)  routes, types, api, pages/{LoginPage, RegisterPage}
    ├── user/       (TV1)  routes, types, api, pages/{ProfilePage, AdminUsersPage}
    ├── catalog/    (TV5)  routes, types, api, components/{StudioLaptopHero, FilterBar, ProductCard, VariantSelector}, pages/{HomePage, ProductListPage, ProductDetailPage, AdminProductsPage}
    ├── cart/       (TV2)  routes, types, api, components/{CartItemRow, CartSummary}, pages/{CartPage}
    ├── voucher/    (TV2)  routes, types, api, components/{VoucherInput}, pages/{AdminVouchersPage}
    ├── checkout/   (TV2)  routes, types, api, components/{PaymentMethodSelector, PriceChangeAlert}, pages/{CheckoutPage}
    ├── order/      (TV3)  routes, types, api, components/{OrderTimeline, WarrantyCard, OrderActionButtons}, pages/{OrdersPage, OrderDetailPage, AdminOrdersPage}
    ├── review/     (TV3)  routes, types, api, components/{ProductReviewsSection, StarRating}, pages/{ReviewPage}
    ├── payment/    (TV4)  routes, types, api, components/{QrPaymentPanel, BankMatchModal, RefundModal}, pages/{OrderPaymentPage, AdminPaymentsPage}
    └── inventory/  (TV5)  routes, types, api, components/{StockImportModal, StockAdjustModal}, pages/{AdminInventoryPage, AdminSuppliersPage}
```

**Quy tắc ghép màn hình liên module (tránh xung đột TV1–TV5):**
- Trang chi tiết sản phẩm (`catalog/pages/ProductDetailPage.tsx`) chỉ làm vỏ ghép, nhúng `VariantSelector` (TV5) và `ProductReviewsSection` (TV3) qua props chuẩn (`productId`, `selectedVariantId`).
- Trang đặt hàng (`checkout/pages/CheckoutPage.tsx`) nhúng `VoucherInput` (TV2) và `PaymentMethodSelector` (đọc chính sách giờ QR từ `payment/api.ts` của TV4).
- Trang chi tiết đơn (`order/pages/OrderDetailPage.tsx`) nhúng `WarrantyCard` (TV3) và nút mở thanh toán QR dẫn sang `/orders/:id/payment` (TV4) hoặc đánh giá `/orders/:id/review` (TV3).
- Mỗi file `features/<module>/api.ts` kiểm tra `isModuleMockEnabled('<module>')`: khi `true` gọi `mockStore`, khi `false` gọi `httpClient`. TV2–TV5 có thể bật API thật cho riêng module mình trong `.env.local` (vd: `VITE_REAL_MODULES=auth,catalog,inventory`).
- *(Đề xuất kỹ thuật của builder)* **Quy ước nhánh `httpClient` và chế độ kết hợp (`VITE_REAL_MODULES`):**
  - Nhánh `httpClient` trong `features/<module>/api.ts` viết sẵn khung gọi REST đề xuất gọn gàng theo chuẩn `/api/v1/<resource>` (và `/api/v1/admin/<resource>` cho quản trị) trả trực tiếp kiểu TypeScript của module, kết hợp hàm chuẩn hóa lỗi `normalizeApiError(error)` trong `shared/api/httpClient.ts` (đọc `code`, `message`, `fieldErrors` nếu có). Không viết lớp chuyển đổi DTO phức tạp khi hợp đồng backend chưa chốt — TV2–TV5 chỉ cần chỉnh đúng URL/field trong file `api.ts` của mình khi backend sẵn sàng.
  - Không xây lớp ánh xạ ID chéo giữa PostgreSQL thật và `mockStore`. Khi bật API thật cho module cần xác thực hoặc phụ thuộc dữ liệu từ module khác, bật theo thứ tự phụ thuộc (`auth` + `user` → `catalog` + `inventory` → `cart` + `voucher` → `checkout` + `order` + `payment`). Ghi chú rõ quy ước này trong `shared/api/featureFlags.ts`.

### 5.5 Đặc tả 20 màn hình theo từng nghiệp vụ

| Khu | Route | Module (Phối hợp) | Yêu cầu hiển thị & hành vi bắt buộc |
|---|---|---|---|
| Khách | `/` | `catalog` (TV1/TV5) | Studio Laptop Hero (chỉ ở trang này) + thanh lọc nhanh + lưới sản phẩm nổi bật + khối cam kết bảo hành & thanh toán COD/QR minh bạch. |
| Khách | `/products` | `catalog` (TV5) | Tìm theo tên/SKU; lọc kết hợp Khoảng giá, Hãng, Danh mục, CPU, RAM, SSD, GPU; sắp xếp giá tăng/giảm; hiển thị chip lọc đang bật & xóa từng chip; **lọc đồng thời trên cùng 1 SKU còn hàng**; giữ tiêu chí lọc khi 0 kết quả; mở chi tiết mang theo `?sku=<SKU>`. |
| Khách | `/products/:slug` | `catalog` + `review` (TV5/TV3) | Tự chọn đúng SKU từ `?sku=`; hiển thị ảnh, thông số, điểm mạnh/hạn chế, bảo hành; **nút chọn cấu hình nguyên bộ** (`A8` hết hàng làm mờ và khóa mua, `A32` "Còn 1 máy"); cập nhật đồng thời giá/tồn/bảo hành khi đổi SKU; khối đánh giá đã mua (`ProductReviewsSection`). |
| Khách | `/login`, `/register` | `auth` (TV1) | Form React Hook Form validate email/mật khẩu; đăng ký chỉ tạo `CUSTOMER`; thông báo rõ tài khoản bị khóa; nút điền nhanh tài khoản mẫu khi đang ở chế độ mock. |
| Khách | `/profile` | `user` (TV1) | Sửa họ tên, số điện thoại, địa chỉ mặc định (dùng điền sẵn khi checkout), đổi mật khẩu. Yêu cầu đăng nhập. |
| Khách | `/cart` | `cart` (TV2) | Danh sách dòng theo từng SKU (`A16` và `A32` là 2 dòng riêng); tăng/giảm số lượng chặn vượt `available_qty`; xóa dòng; ghi rõ **"Giỏ hàng chưa giữ máy"**; tóm tắt tạm tính và nút sang `/checkout`. |
| Khách | `/checkout` | `checkout` + `voucher` + `payment` (TV2/TV4) | Điền sẵn địa chỉ từ hồ sơ nhưng sửa riêng cho đơn; ô nhập mã giảm giá `LAP300` (hiển thị rõ lý do khi từ chối: chưa đủ 15tr, hết lượt, hết hạn); cảnh báo xác nhận lại nếu giá SKU thay đổi; chọn COD (ghi rõ "Đơn chờ xác nhận chưa giữ máy") hoặc QR (khóa chọn ngoài `08:00–20:30` giờ VN + thông báo rõ, không tự chuyển sang COD); sinh `requestKey` chống bấm đặt lặp tạo 2 đơn. |
| Khách | `/orders` | `order` (TV3) | Danh sách đơn của chính khách, lọc theo trạng thái, hiển thị mã đơn, phương thức, tổng cần thu, trạng thái đơn & thanh toán, lối tắt thanh toán QR (nếu đang chờ) hoặc xem bảo hành. |
| Khách | `/orders/:id` | `order` (TV3) | Chi tiết cấu hình đã chụp lúc đặt (không đổi khi danh mục đổi giá/bảo hành), timeline lịch sử chuyển bước, lý do hủy/giao thất bại, nút tự hủy chỉ bật khi hợp lệ (COD `PENDING` hoặc QR chưa báo chuyển & còn trong hạn chuyển), khối **Bảo hành** chỉ hiện ngày nhận & hạn hết khi `DELIVERED` kèm hướng dẫn liên hệ bằng mã đơn + SKU. |
| Khách | `/orders/:id/payment` | `payment` (TV4) | Màn hình chuyển khoản QR cho đơn QR: mã QR minh họa (SVG), ngân hàng, chủ tài khoản, số tiền chính xác, nội dung `LTxxxx` có nút copy, **2 mốc thời gian độc lập** (hạn chuyển 15p và hạn giữ 30p theo đồng hồ máy chủ/VN); nút **"Tôi đã chuyển khoản"** ẩn QR, chuyển sang trạng thái chờ đối chiếu và nêu rõ không gia hạn giữ máy; trạng thái hết hạn giữ yêu cầu liên hệ kèm mã đơn & không chuyển thêm. |
| Khách | `/orders/:id/review` | `review` (TV3) | Chỉ mở cho chủ đơn ở trạng thái `DELIVERED`, đánh giá 1–5 sao & nội dung cho từng dòng đơn (tối đa 1 lượt/dòng); hiển thị thông báo từ chối rõ nếu đơn chưa giao hoặc đã đánh giá. |
| Admin | `/admin` | `order` + `payment` + `inventory` (TV1) | Dashboard tổng quan: KPI đơn QR sắp hết hạn giữ, đơn COD chờ xác nhận, SKU sắp hết hàng (`available_qty <= 1`), doanh thu thực thu (tách COD đã thu theo ngày giao và QR đã đối chiếu — không cộng trùng); lối tắt nhanh vào các hàng đợi cần xử lý. |
| Admin | `/admin/orders` | `order` (TV3) | Tìm theo mã đơn/SĐT, lọc trạng thái, ưu tiên đơn chờ lâu nhất & hàng `RETURNING`; drawer/chi tiết đơn **chỉ bật thao tác hợp lệ tiếp theo** (`Xác nhận` COD kiểm tra đủ toàn bộ SKU và chặn + báo rõ SKU thiếu như ca A32; `Hủy` kèm lý do; `Bàn giao` xuất kho & thu hộ `0 đ` với QR; `Giao thành công`; `Giao thất bại → Chờ hàng về`; `Nhận hàng quay về` nhập số máy đạt và số máy lỗi `damaged_qty`). |
| Admin | `/admin/payments` | `payment` (TV4) | 2 tab rõ ràng: (1) **Hàng đợi đơn QR chờ đối chiếu** ưu tiên hạn giữ gần nhất; (2) **Giao dịch ngân hàng (`bank_transactions`) & Cần xử lý** cho phép nhập khoản ghi có từ bảng kê mẫu (`BANK01`, số tiền, giờ ghi có, nội dung), chặn dùng trùng mã giao dịch, ghép khớp và duyệt đơn (kiểm tra hạn giữ), xử lý thiếu/thừa/tiền đến muộn và ghi nhận hoàn thủ công 1 lần (`NONE → PENDING → REFUNDED` kèm mã hoàn). |
| Admin | `/admin/products` | `catalog` (TV5) | Danh sách mẫu laptop & bảng các phiên bản SKU bên trong từng mẫu; tạo/sửa mẫu (hãng, nhiều danh mục, mô tả chung), thêm SKU mới (chọn CPU, GPU chuẩn, RAM, SSD, màu, giá bán, số tháng bảo hành; chặn trùng tổ hợp & trùng SKU; tồn ban đầu = 0), bật/tắt ngừng kinh doanh (`active`). |
| Admin | `/admin/inventory` | `inventory` (TV5) | Bảng `sku_inventory` cột monospace căn phải: `SKU | Mẫu & Cấu hình | Trong kho | Giữ tạm QR | Giữ COD | Có thể bán`; bấm vào số đang giữ để xem nhanh các đơn đang giữ SKU đó; modal **Nhập kho theo lô** (nhà cung cấp, mã lô `reference_code`, danh sách SKU, số lượng, giá vốn — chặn nhập trùng lô+SKU); modal **Điều chỉnh kiểm kê** bắt buộc có lý do (chặn giảm thấp hơn tổng đang giữ); tab **Nhật ký `stock_movements`**. |
| Admin | `/admin/suppliers` | `inventory` (TV5) | Quản lý danh sách nhà cung cấp (mã, tên, liên hệ, trạng thái hoạt động), thêm/sửa và bật/tắt. |
| Admin | `/admin/vouchers` | `voucher` (TV2) | Quản lý mã ưu đãi (`LAP300`, mã phần trăm có trần `max_discount`), điều kiện đơn tối thiểu, thời gian hiệu lực, giới hạn lượt tổng & theo khách, xem lượt đã dùng / còn lại, tạo/sửa/tắt mã. |
| Admin | `/admin/users` | `user` (TV1) | Danh sách tài khoản (`CUSTOMER` / `ADMIN`), tìm theo email/tên, khóa hoặc mở khóa tài khoản (`active`), không cho admin tự khóa chính mình. |

### 5.6 Dữ liệu mẫu chuẩn hóa trong `mockStore` (Khớp tài liệu bảo vệ)
- **Danh mục & SKU:**
  - `A15` (Hãng A · Core i5-13420H · Iris Xe · 15.6" FHD · 1,4 kg · Sinh viên, Văn phòng): `A8` (8/512, 14.9tr, kho 0), `A16` (16/512, 16.9tr, kho 2), `A32` (32/512, 17.9tr, kho 1), `A16T` (16/1TB, 18.9tr, kho 2).
  - `B14` (Hãng B · Ryzen 7 7840U · Radeon 780M · 14" 2.8K OLED · 1,35 kg · Lập trình, Di động): `B32` (32/1TB, 19.9tr, kho 3).
  - `C16` (Hãng C · Core i7-13700H · RTX 4060 · 16" QHD+ 165Hz · 2,1 kg · Đồ họa, Gaming): `C16G` (16/1TB, 26.9tr, kho 2).
  - Bổ sung thêm 6–8 SKU phủ đủ 3 hãng và dải giá phổ thông đến cao cấp (tổng ~14 SKU như định hướng 12–18 cấu hình).
- **Voucher:** `LAP300` (FIXED 300.000 đ, đơn tối thiểu 15.000.000 đ, còn lượt), `SV10` (PERCENTAGE 10%, trần 500.000 đ, đơn tối thiểu 12.000.000 đ), `HETLUOT` (đã hết lượt để demo ca từ chối).
- **Đơn hàng mẫu sẵn có:**
  - `DH1041`: Khách B đặt COD `1 × A32` (dùng `LAP300`, `17.600.000 đ`, `PENDING`, chưa giữ máy).
  - `DH1040`: Khách A đặt COD `1 × A16`, đã `DELIVERED` ngày `15/03/2026` (còn bảo hành đến `15/03/2027`, cho phép test đánh giá).
  - `DH1001`: Khách A đặt đơn cũ đã `DELIVERED` ngày `10/01/2025` (bảo hành 12 tháng → hiển thị **"Đã hết hạn"** để đối chiếu khi bảo vệ).
  - (Khi Khách A đặt QR `1 × A32` mới trong lúc demo, đơn mới tạo mã `DH1042` / `LT1042` và giữ tạm ngay chiếc `A32` cuối, khiến `DH1041` bị chặn khi admin bấm xác nhận!).

---

## 6. Kiểm thử & Tiêu chí nghiệm thu (Verification)

1. `npm test` (Vitest) xanh 100%, bao phủ:
   - Toàn bộ 20 route trong `routes.tsx` khớp đúng không rơi về `*`.
   - Bộ lọc trên cùng SKU (`RAM 32 GB`, `RAM 32 GB + < 17tr`, `RAM 32 GB + SSD 1 TB`).
   - Công thức tồn khả dụng `available_qty = on_hand - temporary_qty - confirmed_qty` và chặn xác nhận COD khi thiếu 1 SKU.
   - Quy tắc tính voucher (`FIXED`, `PERCENTAGE` có trần) và khung giờ nhận QR (`08:00` ≤ giờ VN `< 20:30`).
   - Chặn tạo trùng đơn cùng `requestKey` và bảo vệ route Admin đối với tài khoản `CUSTOMER`.
2. `npm run build` (`tsc --noEmit && vite build`) thành công không lỗi TypeScript.
3. Kiểm tra trực quan trên trình duyệt (desktop & mobile width `390px`) cả khu Khách hàng (đặc biệt độ khớp màn hình laptop trên Hero Studio) và khu Quản trị `/admin`.

---

## 7. Phần để lại cho người triển khai (Left to the Builder)

- Cách chia nhỏ các sub-component nội bộ trong từng trang (miễn giữ đúng ranh giới thư mục `features/<module>/` để không gây xung đột cho TV2–TV5).
- Chi tiết micro-copy thông báo validate form, kích thước breakpoint trung gian và thứ tự sắp xếp trường bên trong các modal thêm/sửa của Admin.
- Chi tiết lưu trữ `localStorage` của `mockStore` (key version hóa để tránh lỗi dữ liệu cũ khi schema mock cập nhật).
