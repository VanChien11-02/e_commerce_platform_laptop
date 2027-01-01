# Triển khai Frontend — Vai trò TV1 (Blue Retail Pro v3)

Docker và Vite mặc định dùng API thật cho `auth,user`. Danh mục mẫu chỉ để xem. Thêm `order` để khách và admin mở đơn thật theo quyền, thêm tiếp `review` để đánh giá từ đơn. Chức năng mua hàng, QR và quản trị còn dùng dữ liệu mẫu chỉ mở khi [chọn demo](#3-chạy-thử-frontend--sử-dụng-thanh-demo-mock). Xem [ma trận cấu hình](HUONG-DAN-TICH-HOP-API-FRONTEND.md#2-cấu-hình-module).

**Tài liệu liên quan:** [Phân công 5 thành viên](./PHAN-CONG-THANH-VIEN.md) · [Hướng dẫn tích hợp API cho TV2–TV5](./HUONG-DAN-TICH-HOP-API-FRONTEND.md) · [Thiết kế chi tiết TV1](./superpowers/specs/2026-12-24-tv1-frontend-ui-design.md) · [Kế hoạch 8 task](./superpowers/plans/2026-12-24-tv1-frontend-ui.md)

---

## 1. Kiến trúc giao diện

Xem [demo hai phiên trên PostgreSQL](tv1-user-auth/README.md) và [kết quả kiểm thử](tv1-user-auth/NGHIEM-THU.md). Ở chế độ thật, nút điền nhanh tài khoản mẫu được ẩn. Mỗi ô mật khẩu trên `/login`, `/register` và `/profile` có nút mắt riêng, mặc định che. Nút hoạt động bằng bàn phím và không gửi biểu mẫu. Quy tắc xử lý khoảng trắng giữ nguyên. Trên `/admin/users`, backend kiểm tra [đơn đang xử lý và khoản chờ hoàn](tv1-user-auth/PHOI-HOP.md#điều-kiện-ngừng-khách-hàng) trước khi ngừng khách.

- **Stack:** React 19, TypeScript 5.9 (`strict`), Vite 7, Tailwind CSS v4, React Router v7, TanStack Query v5, React Hook Form, Axios, Lucide React, Vitest 4. Không thêm thư viện ngoài `frontend/package.json` và không dùng ảnh/font CDN ngoài.
- **Phong cách Blue Retail Pro v3:**
  - Khu vực tiêu đề, Hero trang chủ, Footer tối kiểu biên tập (4 cột kèm đường kẻ mảnh + wordmark `LaptopStore` dạng nét viền toàn chiều ngang + thanh trạng thái hệ thống) và Sidebar Quản trị dùng tông navy đậm (`#060B17` / `#081224`).
  - Khu vực mua sắm và bảng dữ liệu quản trị dùng nền sáng (`#F8FAFC` / `#FFFFFF`) và màu nhấn xanh dương (`#2563EB`). Toàn bộ giao diện dùng [Cabinet Grotesk](https://www.fontshare.com/fonts/cabinet-grotesk), kết hợp [Manrope](https://fontsource.org/fonts/manrope) cho các ký tự tiếng Việt còn thiếu. Giá và mã số dùng `tabular-nums`.
  - Màu ngữ nghĩa tách bạch: xanh lá (còn hàng / đã đối chiếu / còn bảo hành), vàng hổ phách (chỉ còn 1 máy / chờ đối chiếu QR / chờ hoàn), đỏ (tạm hết hàng / bị chặn xác nhận / đã hủy).
- **Landing page laptop 3D ở trang chủ `/`**
  - Cuộn xuống để mở dần nắp và xoay laptop từ góc nghiêng về chính diện. Cuộn lên để gập lại. Cuộn tiếp để xem danh mục hoặc bấm **Lọc máy** để đến thẳng phần mua sắm.
  - Bấm màn hình laptop hoặc nút **←** và **→** để đổi giữa `A15/A32`, `B14/B32` và `C16/C16G`. **Xem cấu hình** mở trang chi tiết với đúng SKU đang hiển thị. Bấm thẻ **LAP300** để sao chép mã.
  - [StudioLaptop](../frontend/src/features/catalog/components/StudioLaptop.tsx) dựng thân máy và màn hình bằng CSS 3D. [StudioLaptopHero](../frontend/src/features/catalog/components/StudioLaptopHero.tsx) điều khiển góc mở theo vị trí cuộn tự nhiên. Khi bật chế độ giảm chuyển động, máy mở sẵn ở chính diện, bỏ qua đoạn cuộn hiệu ứng và tắt parallax.
- **Thêm sản phẩm vào giỏ ở trang chi tiết (demo)**
  - Chọn SKU còn hàng và số lượng rồi bấm **Thêm vào giỏ hàng**. Khi thêm thành công, ảnh thu nhỏ bay về biểu tượng giỏ ở đầu trang. Nếu ảnh đã cuộn khỏi màn hình, hiệu ứng bắt đầu từ nút. Chế độ giảm chuyển động hiển thị xác nhận ngay.
  - Thanh tóm tắt hiển thị SKU vừa thêm, tổng số máy và tạm tính của toàn bộ giỏ. **Thanh toán ngay** mở trang xác nhận đơn để khách kiểm tra trước khi đặt hàng. Nếu có dòng vượt tồn kho, **Kiểm tra giỏ** mở giỏ để điều chỉnh.

---

## 2. Bản đồ 20 màn hình demo và 3 bước khôi phục mật khẩu qua API thật

Toàn bộ route được cấu hình trong [frontend/src/app/routes.tsx](../frontend/src/app/routes.tsx), tách thành 2 layout độc lập: `StoreLayout` (khu khách hàng) và `AdminLayout` (bọc `RequireAdmin`). Bảng dưới liệt kê cả trang demo. Với tài khoản thật, `/admin` chuyển tới `/admin/users` và `/admin/orders` cần `order`. Các trang quản trị còn lại chưa mở.

### Khu Khách hàng (`StoreLayout`)

| Route | Màn hình | Module | Quyền | File chính |
|---|---|---|---|---|
| `/` | Trang chủ (landing page laptop 3D và lọc SKU) | `catalog` | Công khai | `features/catalog/pages/HomePage.tsx` |
| `/products` | Danh sách & bộ lọc cùng SKU | `catalog` | Công khai | `features/catalog/pages/ProductListPage.tsx` |
| `/products/:slug` | Chi tiết máy, chọn cấu hình nguyên bộ & đánh giá | `catalog` + `review` | Công khai | `features/catalog/pages/ProductDetailPage.tsx` |
| `/login` | Đăng nhập (+ điền nhanh tài khoản mẫu) | `auth` | Công khai | `features/auth/pages/LoginPage.tsx` |
| `/forgot-password` | Nhập email | `auth` | Công khai, API thật | `features/auth/pages/PasswordResetPage.tsx` |
| `/verify-otp` | Xác minh mã và gửi lại | `auth` | Sau bước nhập email | `features/auth/pages/PasswordResetPage.tsx` |
| `/reset-password` | Mật khẩu mới và xác nhận, mỗi ô có nút mắt | `auth` | Sau khi xác minh OTP | `features/auth/pages/PasswordResetPage.tsx` |
| `/register` | Đăng ký khách hàng (`CUSTOMER`) | `auth` | Công khai | `features/auth/pages/RegisterPage.tsx` |
| `/profile` | Hồ sơ, địa chỉ mặc định & đổi mật khẩu | `user` | Đăng nhập | `features/user/pages/ProfilePage.tsx` |
| `/cart` | Giỏ hàng theo từng SKU (chưa giữ máy) | `cart` | CUSTOMER | `features/cart/pages/CartPage.tsx` |
| `/checkout` | Đặt hàng, áp voucher `LAP300`, chọn COD/QR | `checkout` + `voucher` | CUSTOMER | `features/checkout/pages/CheckoutPage.tsx` |
| `/orders` | Danh sách đơn hàng của tôi | `order` | CUSTOMER | `features/order/pages/OrdersPage.tsx` |
| `/orders/:id` | Chi tiết đơn, timeline, hủy & tra bảo hành | `order` | CUSTOMER là chủ đơn | `features/order/pages/OrderDetailPage.tsx` |
| `/orders/:id/payment` | Mã QR, hạn chuyển 15p / hạn giữ 30p, báo chuyển | `payment` | CUSTOMER là chủ đơn | `features/payment/pages/OrderPaymentPage.tsx` |
| `/orders/:id/review` | Đánh giá từng dòng đơn đã giao (`DELIVERED`) | `review` | CUSTOMER là chủ đơn | `features/review/pages/ReviewPage.tsx` |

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
| `/admin/users` | Quản lý, ngừng hoạt động và khôi phục tài khoản khách hàng | `user` | TV1 | `features/user/pages/AdminUsersPage.tsx` |

---

## 3. Chạy thử frontend & sử dụng Thanh Demo (Mock)

| Thao tác | Video WebM | Ảnh chụp |
| --- | --- | --- |
| Cuộn để mở laptop và xoay về chính diện, sau đó chuyển từ A32 sang B32 và C16G | [Xem demo 3D](demo/tv1/studio-3d.webm) | [Máy tính](demo/tv1/trang-chu.png) · [Điện thoại](demo/tv1/mobile.png) |
| Thêm B32 vào giỏ và xem thanh tóm tắt với nút **Thanh toán ngay** | [Xem demo giỏ hàng](demo/tv1/them-vao-gio.webm) | [Sau khi thêm](demo/tv1/them-vao-gio.png) |

Để dùng thanh Demo không cần backend, ghi dòng `VITE_REAL_MODULES=` trong `frontend/.env.local` nếu chạy npm hoặc trong `.env` cạnh `compose.yaml` nếu chạy Docker. Bỏ biến ghi đè trong shell và cờ Vite cũ `VITE_USE_MOCK=false` nếu có. Chọn một trong hai cách dưới đây từ thư mục gốc. Bỏ dòng cấu hình rồi khởi động lại Vite hoặc [tạo lại frontend](DOCKER.md#chọn-chế-độ-frontend) để trở về mặc định.

Lần đầu chạy `npm run dev` hoặc `npm run build` trên máy mới, [prepare-cabinet.mjs](../frontend/scripts/prepare-cabinet.mjs) tải tệp WOFF2 từ Fontshare vào `frontend/public/fonts/`. Tệp Cabinet được lưu cục bộ và không đưa vào Git. Nếu chưa có tệp và máy ngoại tuyến, trình duyệt dùng phông dự phòng. Lần chạy tiếp theo có mạng sẽ thử lại.

```powershell
# Cách 1: Chạy trực tiếp bằng npm (từ thư mục gốc e:\tmđt)
Set-Location frontend
npm.cmd ci      # chỉ cần chạy lần đầu hoặc khi đổi package-lock.json
npm.cmd run dev

# Cách 2: Chạy bằng Docker Compose (chỉ dịch vụ frontend)
docker compose up -d --build --no-deps --force-recreate --wait frontend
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

Phạm vi kiểm thử tự động
- `src/features/auth/passwordFields.test.tsx` kiểm tra sáu ô mật khẩu mặc định che và liên kết từng nút hiện mật khẩu với đúng ô.
- `src/shared/auth/session.test.ts` kiểm tra khôi phục phiên, đăng xuất, đổi tài khoản, cô lập cache và điều phối refresh giữa các tab.
- `src/features/user/api.test.ts` kiểm tra hai chế độ dữ liệu, phân trang, lọc trạng thái và chuẩn hóa mật khẩu.
- `src/app/routes.test.ts` kiểm tra quyền mua hàng và xác nhận đủ 20 route khách & admin khớp chính xác, không rơi về `*`.
- `src/shared/api/featureFlags.test.ts` và `src/shared/auth/moduleAccess.test.ts` kiểm tra mặc định, demo và phụ thuộc giữa các module.
- `src/app/routes.test.tsx` và `src/layouts/moduleNavigation.test.tsx` kiểm tra trang đích, menu và liên kết theo vai trò và cấu hình.
- `src/shared/mock/mockStore.test.ts` kiểm tra lọc đồng thời trên cùng 1 SKU (`RAM 32 GB`, `< 17tr`, `SSD 1 TB`), voucher `LAP300`/`SV10`/`HETLUOT`, giữ hàng QR chặn đơn COD `DH1041`, idempotency `requestKey` qua mốc `20:30`, từ chối duyệt QR quá hạn giữ & chặn trùng `bankReference`, khóa hoàn tiền đơn lẻ & tự gắn `PENDING` cho khoản chuyển thiếu khi đơn hết hạn/hủy, bảo toàn bản chụp giá/bảo hành đơn cũ, kiểm soát quyền sở hữu đơn và tính hạn bảo hành theo múi giờ `Asia/Ho_Chi_Minh`.
- `src/shared/auth/routeAccess.test.ts` kiểm tra khởi tạo phiên và ma trận quyền `GUEST` / `CUSTOMER` / `ADMIN`.
- `src/features/catalog/utils/laptopPose.test.ts` (3 test) kiểm tra tư thế đầu và cuối, chiều mở và xoay khi cuộn hai chiều, giới hạn khi cuộn quá đoạn hiệu ứng và khi không có khoảng cuộn.
- `src/features/cart/cartFlight.test.ts` (3 test) kiểm tra vị trí xuất phát và đích đến của ảnh thu nhỏ, kể cả khi ảnh sản phẩm bị che, nằm ngoài màn hình hoặc chưa có ảnh.
