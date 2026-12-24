# Triển khai Frontend — Vai trò TV1 (Blue Retail Pro v3)

Tài liệu mô tả hiện trạng triển khai toàn bộ giao diện khách hàng và quản trị của **TV1** trên nhánh `feat/tv1-frontend-ui`. Dùng làm tài liệu tham chiếu chung cho cả nhóm 5 thành viên khi chạy thử, góp ý nghiệp vụ và chụp bằng chứng báo cáo.

**Tài liệu liên quan:** [Phân công 5 thành viên](./PHAN-CONG-THANH-VIEN.md) · [Hướng dẫn tích hợp API cho TV2–TV5](./HUONG-DAN-TICH-HOP-API-FRONTEND.md) · [Thiết kế chi tiết TV1](./superpowers/specs/2026-12-24-tv1-frontend-ui-design.md) · [Kế hoạch 8 task](./superpowers/plans/2026-12-24-tv1-frontend-ui.md)

---

## 1. Kiến trúc giao diện đã hoàn thiện

- **Stack:** React 19, TypeScript 5.9 (`strict`), Vite 7, Tailwind CSS v4, React Router v7, TanStack Query v5, React Hook Form, Axios, Lucide React, Vitest 4. Không thêm thư viện ngoài `frontend/package.json` và không dùng ảnh/font CDN ngoài.
- **Phong cách Blue Retail Pro v3:**
  - Khu vực tiêu đề, Hero trang chủ, Footer tối kiểu biên tập (4 cột kèm đường kẻ mảnh + wordmark `LaptopStore` dạng nét viền toàn chiều ngang + thanh trạng thái hệ thống) và Sidebar Quản trị dùng tông navy đậm (`#060B17` / `#081224`).
  - Khu vực mua sắm và bảng dữ liệu quản trị dùng nền sáng sạch (`#F8FAFC` / `#FFFFFF`), màu nhấn chính xanh dương (`#2563EB`), giá tiền dùng `tabular-nums`, mã SKU/đơn hàng/mã chuyển khoản/tồn kho dùng monospace.
  - Màu ngữ nghĩa tách bạch: xanh lá (còn hàng / đã đối chiếu / còn bảo hành), vàng hổ phách (chỉ còn 1 máy / chờ đối chiếu QR / chờ hoàn), đỏ (tạm hết hàng / bị chặn xác nhận / đã hủy).
- **Studio Laptop Hero (chỉ hiển thị ở Trang chủ `/`):**
  - Ảnh studio cục bộ tại `frontend/public/images/studio-laptop-hero.jpg` (`1344×756`), ghép màn hình hiển thị tương tác bằng phép biến đổi phối cảnh `matrix3d` ([homography.ts](../frontend/src/features/catalog/utils/homography.ts)) khớp 4 góc nội viền màn hình.
  - Chuyển đổi trực tiếp giữa 3 cấu hình tiêu biểu (`A15/A32`, `B14/B32`, `C16/C16G`), kèm thẻ treo ưu đãi `LAP300` lắc nhẹ và thẻ `Spec Ticket` đục lỗ. Tôn trọng `@media (prefers-reduced-motion: reduce)` và không khóa cuộn trang.

---

## 2. Bản đồ 20 màn hình & phân quyền tuyến đường

Toàn bộ route được cấu hình trong [frontend/src/app/routes.tsx](../frontend/src/app/routes.tsx), tách thành 2 layout độc lập: `StoreLayout` (khu khách hàng) và `AdminLayout` (bọc `RequireAdmin`).

### Khu Khách hàng (`StoreLayout`)

| Route | Màn hình | Module | Quyền | File chính |
|---|---|---|---|---|
| `/` | Trang chủ (Studio Hero + Lọc SKU) | `catalog` | Công khai | `features/catalog/pages/HomePage.tsx` |
| `/products` | Danh sách & bộ lọc cùng SKU | `catalog` | Công khai | `features/catalog/pages/ProductListPage.tsx` |
| `/products/:slug` | Chi tiết máy, chọn cấu hình nguyên bộ & đánh giá | `catalog` + `review` | Công khai | `features/catalog/pages/ProductDetailPage.tsx` |
| `/login` | Đăng nhập (+ điền nhanh tài khoản mẫu) | `auth` | Công khai | `features/auth/pages/LoginPage.tsx` |
| `/register` | Đăng ký khách hàng (`CUSTOMER`) | `auth` | Công khai | `features/auth/pages/RegisterPage.tsx` |
| `/profile` | Hồ sơ, địa chỉ mặc định & đổi mật khẩu | `user` | Đăng nhập | `features/user/pages/ProfilePage.tsx` |
| `/cart` | Giỏ hàng theo từng SKU (chưa giữ máy) | `cart` | Đăng nhập | `features/cart/pages/CartPage.tsx` |
| `/checkout` | Đặt hàng, áp voucher `LAP300`, chọn COD/QR | `checkout` + `voucher` | Đăng nhập | `features/checkout/pages/CheckoutPage.tsx` |
| `/orders` | Danh sách đơn hàng của tôi | `order` | Đăng nhập | `features/order/pages/OrdersPage.tsx` |
| `/orders/:id` | Chi tiết đơn, timeline, hủy & tra bảo hành | `order` | Chủ đơn / Admin | `features/order/pages/OrderDetailPage.tsx` |
| `/orders/:id/payment` | Mã QR, hạn chuyển 15p / hạn giữ 30p, báo chuyển | `payment` | Chủ đơn / Admin | `features/payment/pages/OrderPaymentPage.tsx` |
| `/orders/:id/review` | Đánh giá từng dòng đơn đã giao (`DELIVERED`) | `review` | Chủ đơn | `features/review/pages/ReviewPage.tsx` |

### Khu Quản trị (`AdminLayout` — chặn `GUEST` về `/login`, chặn `CUSTOMER` bằng màn 403)

| Route | Màn hình | Module | Phối hợp | File chính |
|---|---|---|---|---|
| `/admin` | Tổng quan KPI, đơn gấp & cảnh báo SKU | `app` | TV1 | `app/AdminDashboardPage.tsx` |
| `/admin/orders` | Xử lý vòng đời đơn, xác nhận COD, nhận hàng hoàn | `order` | TV3 | `features/order/pages/AdminOrdersPage.tsx` |
| `/admin/payments` | Hàng đợi đối soát QR, bảng kê `BANK01` & hoàn tiền | `payment` | TV4 | `features/payment/pages/AdminPaymentsPage.tsx` |
| `/admin/products` | Quản lý mẫu laptop & phiên bản SKU | `catalog` | TV5 | `features/catalog/pages/AdminProductsPage.tsx` |
| `/admin/inventory` | Bảng `sku_inventory`, nhập lô, kiểm kê & nhật ký kho | `inventory` | TV5 | `features/inventory/pages/AdminInventoryPage.tsx` |
| `/admin/suppliers` | Quản lý nhà cung cấp | `inventory` | TV5 | `features/inventory/pages/AdminSuppliersPage.tsx` |
| `/admin/vouchers` | Quản lý mã giảm giá cố định / phần trăm | `voucher` | TV2 | `features/voucher/pages/AdminVouchersPage.tsx` |
| `/admin/users` | Quản lý & khóa/mở khóa tài khoản | `user` | TV1 | `features/user/pages/AdminUsersPage.tsx` |

---

## 3. Chạy thử frontend & sử dụng Thanh Demo (Mock)

Không cần chạy Spring Boot hay PostgreSQL để kiểm tra toàn bộ giao diện:

```powershell
# Cách 1: Chạy trực tiếp bằng npm (từ thư mục gốc e:\tmđt)
Set-Location frontend
npm.cmd ci      # chỉ cần chạy lần đầu hoặc khi đổi package-lock.json
npm.cmd run dev

# Cách 2: Chạy bằng Docker Compose (chỉ dịch vụ frontend)
docker compose up -d --build --no-deps frontend
```

Mở trình duyệt tại `http://localhost:5173/`. Ở **góc dưới bên phải** có nút **`Demo: ...`** ([DemoControlBar.tsx](../frontend/src/layouts/DemoControlBar.tsx)) hỗ trợ:
- **Chuyển nhanh vai trò:** `Khách vãng lai`, `Nguyễn Văn A`, `Trần Thị B`, `Admin` (tài khoản mẫu dùng mật khẩu `password123` / `admin123` ở trang `/login`).
- **Giả lập giờ hệ thống Việt Nam (`Asia/Ho_Chi_Minh`):**
  - `10:00 (Mở QR)`: trong khung `08:00–20:30`, đặt được QR giữ máy 30 phút.
  - `20:31 (Ngoài giờ QR)`: khóa lựa chọn QR ở `/checkout`, giữ nguyên giỏ và không tự chuyển sang COD.
  - `10:31 (Quá hạn 30p)`: kiểm thử đơn QR hết hạn giữ 30 phút và tình huống tiền về muộn trên `/admin/payments`.
- **Khôi phục dữ liệu mẫu bảo vệ:** đưa toàn bộ `localStorage` (`laptopstore_mock_v1`) về trạng thái chuẩn (`A8=0`, `A16=2`, `A32=1`, `A16T=2`, `B32=3`, `C16G=2`; đơn `DH1041` COD chờ `A32`, `DH1040` còn bảo hành, `DH1001` đã hết hạn bảo hành).

---

## 4. Kiểm thử tự động & xác minh

```powershell
Set-Location frontend
npm.cmd test        # Chạy toàn bộ Vitest unit & route tests
npm.cmd run build   # Kiểm tra TypeScript (tsc --noEmit) và build Vite
```

*(Lưu ý trên Windows có dấu tiếng Việt trong đường dẫn: nếu `vite build` gặp lỗi `EPERM` khi xóa `dist/assets`, chạy `.\node_modules\.bin\tsc.cmd --noEmit` và `.\node_modules\.bin\vite.cmd build --emptyOutDir false`.)*

Phạm vi đã kiểm thử tự động (**34/34 tests PASS**):
- `src/app/routes.test.ts` (20 tests): xác nhận đủ 20 route khách & admin khớp chính xác, không rơi về `*`.
- `src/shared/mock/mockStore.test.ts` (10 tests): lọc đồng thời trên cùng 1 SKU (`RAM 32 GB`, `< 17tr`, `SSD 1 TB`), voucher `LAP300`/`SV10`/`HETLUOT`, giữ hàng QR chặn đơn COD `DH1041`, idempotency `requestKey` qua mốc `20:30`, từ chối duyệt QR quá hạn giữ & chặn trùng `bankReference`, khóa hoàn tiền đơn lẻ & tự gắn `PENDING` cho khoản chuyển thiếu khi đơn hết hạn/hủy, bảo toàn bản chụp giá/bảo hành đơn cũ, kiểm soát quyền sở hữu đơn và tính hạn bảo hành theo múi giờ `Asia/Ho_Chi_Minh`.
- `src/shared/auth/routeAccess.test.ts` (3 tests): ma trận quyền `GUEST` / `CUSTOMER` / `ADMIN`.
- `src/features/catalog/utils/homography.test.ts` (1 test): độ chính xác phép chiếu phối cảnh `matrix3d` (`< 0.01px`).
