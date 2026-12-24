# Frontend UX/UI TV1 (Blue Retail Pro v3) Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Triển khai toàn bộ 20 màn hình giao diện khách hàng & quản trị cho TV1 theo phong cách Blue Retail Pro v3 (Studio Laptop Hero tối giản chỉ ở Trang chủ `/`) với kiến trúc Mock-First Service Adapter để TV2–TV5 xem, bấm thử trọn luồng nghiệp vụ và dễ dàng nối API thật từng module.

**Architecture:** Tách 2 layout độc lập (`StoreLayout` cho khách hàng, `AdminLayout` cho `/admin/*`) dùng chung bộ UI primitives (`src/shared/ui/`), `AuthContext` + `RouteGuards` (`src/shared/auth/`), và 1 `mockStore` liên thông (`src/shared/mock/mockStore.ts`) lưu `localStorage` kèm đồng hồ VN mô phỏng. Mỗi thư mục trong `src/features/<module>/` chứa `types.ts`, `api.ts` (chuyển mạch giữa `mockStore` và `httpClient` qua `featureFlags.ts`), `components/`, `pages/`, và `routes.tsx`.

**Tech Stack:** React 19, TypeScript 5.9 (`strict`, `noUnusedLocals`, `noUnusedParameters`), Vite 7, Tailwind CSS v4, React Router v7, TanStack Query v5, React Hook Form, Axios, Lucide React, Vitest 4 (Node environment).

**Spec:** [docs/superpowers/specs/2026-12-24-tv1-frontend-ui-design.md](../specs/2026-12-24-tv1-frontend-ui-design.md)

## Global Constraints

- Làm việc trên nhánh `feat/tv1-frontend-ui`, không commit trực tiếp lên `main`.
- Không thêm dependency mới vào `frontend/package.json`; không dùng CDN ảnh/font bên ngoài.
- Không dùng Ponytail; không thêm nút linh kiện (CPU/RAM/GPU/SSD/Màn hình) hay chế độ bóc tách 3D ở bất kỳ màn hình nào.
- Ảnh Hero gốc (`1344×756`) từ `C:\Users\hp\.gemini\antigravity\brain\e79c9857-ae76-4934-b5b5-84d29f66059d\ultrabook_studio_hero_v2_1798081288071.jpg` chép nguyên bản vào `frontend/public/images/studio-laptop-hero.jpg`; 4 góc nội viền màn hình chuẩn hóa cố định: `TL(390/1344, 214/756)`, `TR(786/1344, 203/756)`, `BR(822/1344, 463/756)`, `BL(424/1344, 502/756)`.
- Mọi giá tiền là số nguyên VND (`number`), hiển thị bằng `tabular-nums`; mã SKU/đơn/nội dung CK/giao dịch NH/số kho dùng font monospace.
- Tên enum khớp [THIET-KE-DATABASE.md](../../THIET-KE-DATABASE.md): `OrderStatus` (`PENDING|CONFIRMED|SHIPPING|DELIVERED|RETURNING|RETURNED|CANCELLED`), `PaymentMethod` (`COD|QR`), `PaymentStatus` (`UNPAID|PENDING_VERIFICATION|PAID|EXPIRED|REVIEW_REQUIRED`), `RefundStatus` (`NONE|PENDING|REFUNDED`), `StockMovementKind` (`IMPORT|EXPORT|RETURN|ADJUSTMENT`), `DiscountType` (`FIXED|PERCENTAGE`), `UserRole` (`CUSTOMER|ADMIN`).
- `Vitest` chạy trong môi trường Node mặc định: các test phải kiểm tra pure logic / store / route matching mà không phụ thuộc DOM/jsdom.
- Mọi task kết thúc bằng `npm.cmd test` và `npm.cmd run build` xanh trong `frontend/`.

## Review Focus

1. **Lọc kết hợp nhiều tiêu chí trên cùng mẫu A15 (`RAM 32 GB` + giá `< 17.000.000 đ`)**: Phải trả về danh sách rỗng thay vì hiện A15 với giá A16 (16,9tr) hoặc A8 (14,9tr); giữ nguyên tiêu chí lọc trên UI. *(Test ở Task 1)*
2. **Admin duyệt đơn QR đúng lúc quá hạn giữ (`hold_until`)**: Phải kiểm tra lại `getVnNow()` tại thời điểm duyệt, từ chối xác nhận đơn quá hạn nhưng vẫn lưu giao dịch ngân hàng (`bank_transactions`) để xử lý hoàn thủ công. *(Test ở Task 1)*
3. **Gửi lặp lệnh đặt hàng cùng `requestKey` ngay khi bước sang ngoài giờ QR (`20:30`)**: Phải trả về đúng đơn đã tạo trước khi kiểm tra giờ nhận QR mới, không tạo đơn thứ hai và không giữ kho 2 lần. *(Test ở Task 1)*
4. **Admin sửa giá bán hoặc số tháng bảo hành của SKU sau khi đơn đã đặt/giao**: Các dòng `order_items` cũ giữ nguyên bản chụp `unit_price`, `configuration`, `warranty_months` tại thời điểm đặt. *(Test ở Task 1)*
5. **Phân quyền truy cập `/admin/*` và chủ sở hữu đơn hàng `/orders/:id`**: `GUEST` bị chặn về `/login`, `CUSTOMER` vào `/admin/*` nhận màn 403, và `CUSTOMER` không thể xem/hủy đơn thuộc tài khoản khác. *(Test ở Task 1 & Task 2)*

---

## File Structure Map

- **Static offline assets:** `frontend/public/images/studio-laptop-hero.jpg`, `frontend/public/images/products/{laptop-silver,laptop-slate,laptop-gaming}.svg`
- **Shared core:** `frontend/src/shared/{utils/format.ts, utils/vnClock.ts, api/featureFlags.ts, api/httpClient.ts, mock/types.ts, mock/seedData.ts, mock/mockStore.ts}`
- **Shared UI & Auth & Layouts:** `frontend/src/styles/main.css`, `frontend/src/shared/ui/{Button,Badge,StatusPill,Card,DataTable,Modal,EmptyState,ErrorBanner,MoneyText,SkuTag,ToastContext,index}.tsx`, `frontend/src/shared/auth/{AuthContext,RouteGuards,routeAccess}.ts(x)`, `frontend/src/layouts/{StoreLayout,AdminLayout,DemoControlBar}.tsx`
- **10 Feature Modules (`frontend/src/features/<module>/`):** `auth`, `user`, `catalog`, `cart`, `voucher`, `checkout`, `order`, `review`, `payment`, `inventory` — mỗi module gồm `types.ts`, `api.ts`, `components/`, `pages/`, `routes.tsx`.
- **App wiring:** `frontend/src/app/{AdminDashboardPage.tsx, routes.tsx, routes.test.ts}`, `frontend/src/main.tsx`.

---

### Task 1: Tài sản ảnh cục bộ, Tiện ích dùng chung, Feature Flags & Mock Store liên thông

**Files:**
- Create: `frontend/public/images/studio-laptop-hero.jpg` (chép từ artifact `ultrabook_studio_hero_v2_1798081288071.jpg`)
- Create: `frontend/public/images/products/laptop-silver.svg`, `laptop-slate.svg`, `laptop-gaming.svg`
- Create: `frontend/src/shared/utils/format.ts`
- Create: `frontend/src/shared/utils/vnClock.ts`
- Create: `frontend/src/shared/api/featureFlags.ts`
- Modify: `frontend/src/shared/api/httpClient.ts`
- Create: `frontend/src/shared/mock/types.ts`
- Create: `frontend/src/shared/mock/seedData.ts`
- Create: `frontend/src/shared/mock/mockStore.ts`
- Test: `frontend/src/shared/mock/mockStore.test.ts`

**Interfaces:**
- Produces:
  - `formatVnd(amount: number): string`, `formatSsd(gb: number): string`, `formatDateVN(iso: string): string`, `formatDateTimeVN(iso: string): string`, `computeWarrantyStatus(deliveredAt: string, months: number, now: Date): { expiresAt: string; active: boolean }`
  - `getVnNow(): Date`, `isQrWindowOpen(now?: Date): boolean`, `getSimulatedClock(): VnClockPreset`, `setSimulatedClock(preset: VnClockPreset): void` (`'REAL' | '10:00' | '20:31' | '10:31'`)
  - `isModuleMockEnabled(module: FeatureModule): boolean`
  - `ApiError` (`{ status: number; code: string; message: string; fieldErrors?: Record<string, string> }`), `normalizeApiError(err: unknown): ApiError`, `setAuthToken(token: string | null): void`
  - `mockStore` singleton với các phương thức nghiệp vụ đầy đủ: `subscribe`, `reset`, `getState`, `login`, `register`, `updateProfile`, `changePassword`, `toggleUserActive`, `filterCatalogProducts`, `getProductBySlug`, `upsertProduct`, `upsertVariant`, `toggleVariantActive`, `getSkuInventory`, `getCart`, `addToCart`, `updateCartQty`, `removeCartItem`, `previewVoucher`, `upsertVoucher`, `toggleVoucherActive`, `placeOrder`, `listOrders`, `getOrderById`, `cancelOrder`, `confirmCodOrder`, `shipOrder`, `deliverOrder`, `markOrderReturning`, `completeOrderReturn`, `reportQrTransferred`, `recordBankTransaction`, `verifyQrOrderWithTransactions`, `markBankTransactionRefund`, `expireOverdueQrOrders`, `listReviewsByProduct`, `submitReview`, `importStockBatch`, `adjustStock`, `upsertSupplier`, `toggleSupplierActive`.

- [ ] **Step 1: Chuẩn bị ảnh cục bộ & viết test thất bại cho `mockStore` và `vnClock`**

Chép `ultrabook_studio_hero_v2_1798081288071.jpg` vào `frontend/public/images/studio-laptop-hero.jpg` và tạo 3 file SVG laptop sạch trong `frontend/public/images/products/`. Tạo `frontend/src/shared/mock/mockStore.test.ts` kiểm thử:
1. Lọc SKU trên cùng 1 biến thể: `ramGb=32` trả `A15` với `selectedVariant.sku === 'A32'` (`17_900_000`); `ramGb=32, maxPrice=17_000_000` trả rỗng `[]`; `ramGb=32, ssdGb=1024` loại `A15`, trả `B14 (B32)`.
2. Công thức tồn khả dụng `availableQty = onHand - temporaryQty - confirmedQty`: đặt QR `1 × A32` lúc `10:00` giảm `availableQty` của `A32` từ `1 → 0` (`temporaryQty=1`), chặn xác nhận đơn COD `DH1041` với mã lỗi `STOCK_UNAVAILABLE`; hủy/hết hạn QR nhả đúng 1 lần, gọi hủy lần 2 không làm tăng tồn.
3. Voucher: `LAP300` giảm `300_000` cho đơn `17_900_000`, bị từ chối khi subtotal `< 15_000_000`; `SV10` (10%, trần `500_000`) trên `17_900_000` giảm đúng `500_000`; `HETLUOT` bị từ chối với lý do hết lượt.
4. Giờ QR `Asia/Ho_Chi_Minh`: `07:59:59` (`false`), `08:00:00` (`true`), `20:29:59` (`true`), `20:30:00` (`false`); gửi lặp cùng `requestKey` lúc `20:31` vẫn trả về đơn QR đã tạo trước đó.
5. Chặn duyệt QR quá hạn (`10:31` > `holdUntil`), vẫn lưu `bank_transactions` và chặn trùng `bankReference`; sửa giá/bảo hành của `A16` sau khi giao không làm thay đổi `order_items` của `DH1040`; `CUSTOMER` đọc đơn người khác bị ném lỗi `FORBIDDEN`; điều chỉnh kiểm kê thấp hơn `temporaryQty + confirmedQty` bị chặn.

- [ ] **Step 2: Chạy test xác nhận fail**

Run: `Set-Location frontend; npm.cmd test`  
Expected: FAIL vì các module `mockStore`, `vnClock` chưa tồn tại.

- [ ] **Step 3: Triển khai `format.ts`, `vnClock.ts`, `featureFlags.ts`, cập nhật `httpClient.ts`, `types.ts`, `seedData.ts`, `mockStore.ts`**

- `vnClock.ts`: Khi `preset !== 'REAL'`, trả mốc thời gian cố định trên cùng ngày tham chiếu `2026-04-15T<HH:mm>:00+07:00` để đồng bộ với đơn mẫu và mọi đếm ngược QR.
- `mockStore.ts`:
  - Khởi tạo dữ liệu mẫu đúng mục 5.6 của spec (3 hãng, ~14 SKU trong đó `A15` có `A8`/`A16`/`A32`/`A16T`, `B14` có `B32`, `C16` có `C16G`; 3 tài khoản mẫu `Khách A`, `Khách B`, `Admin`; 3 voucher `LAP300`, `SV10`, `HETLUOT`; 3 đơn mẫu `DH1041` COD chờ `A32`, `DH1040` đã giao còn bảo hành, `DH1001` đã giao hết hạn bảo hành; 2 nhà cung cấp & các dòng `IMPORT` tạo đúng tồn kho ban đầu).
  - Tự động lưu/đọc `localStorage` an toàn (kiểm tra `typeof localStorage !== 'undefined'` để chạy sạch trong Vitest Node).
  - Bảo đảm mọi quy tắc toàn vẹn trong Review Focus #1–#5.

- [ ] **Step 4: Chạy test và build kiểm chứng**

Run: `Set-Location frontend; npm.cmd test; npm.cmd run build`  
Expected: Toàn bộ test mới + `routes.test.ts` PASS; `tsc --noEmit && vite build` thành công.

- [ ] **Step 5: Commit**

```powershell
git add frontend/public/images frontend/src/shared
git commit -m "feat(frontend): xây dựng tiện ích, feature flags và mockStore liên thông cho TV1"
```

---

### Task 2: Design System (Blue Retail Pro v3), AuthContext, Route Guards & 2 Layouts

**Files:**
- Modify: `frontend/src/styles/main.css`
- Create: `frontend/src/shared/ui/Button.tsx`
- Create: `frontend/src/shared/ui/Badge.tsx`
- Create: `frontend/src/shared/ui/StatusPill.tsx`
- Create: `frontend/src/shared/ui/Card.tsx`
- Create: `frontend/src/shared/ui/DataTable.tsx`
- Create: `frontend/src/shared/ui/Modal.tsx`
- Create: `frontend/src/shared/ui/EmptyState.tsx`
- Create: `frontend/src/shared/ui/ErrorBanner.tsx`
- Create: `frontend/src/shared/ui/MoneyText.tsx`
- Create: `frontend/src/shared/ui/SkuTag.tsx`
- Create: `frontend/src/shared/ui/ToastContext.tsx`
- Create: `frontend/src/shared/ui/index.ts`
- Create: `frontend/src/shared/auth/routeAccess.ts`
- Create: `frontend/src/shared/auth/AuthContext.tsx`
- Create: `frontend/src/shared/auth/RouteGuards.tsx`
- Create: `frontend/src/layouts/DemoControlBar.tsx`
- Create: `frontend/src/layouts/StoreLayout.tsx`
- Create: `frontend/src/layouts/AdminLayout.tsx`
- Modify: `frontend/src/app/routes.tsx` (tách nhánh `StoreLayout` và `AdminLayout` bọc `RequireAdmin`, lọc route `/admin/*` theo `path`, bỏ `AppLayout.tsx` & `Workspace.tsx`)
- Modify: `frontend/src/main.tsx`
- Delete: `frontend/src/layouts/AppLayout.tsx`, `frontend/src/app/Workspace.tsx`
- Test: `frontend/src/shared/auth/routeAccess.test.ts`

**Interfaces:**
- Consumes: `mockStore`, `vnClock`, `featureFlags`, `formatVnd`, `User`, `UserRole` từ Task 1.
- Produces:
  - `resolveRouteAccess(role: UserRole | null, requirement: 'PUBLIC' | 'AUTH' | 'ADMIN'): 'ALLOW' | 'REDIRECT_LOGIN' | 'FORBIDDEN'`
  - `useAuth(): { user: User | null; role: UserRole | null; login; register; logout; switchDemoAccount; refreshUser }`
  - `RequireAuth`, `RequireAdmin` (React Router wrapper components)
  - `StoreLayout`, `AdminLayout`, `useToast()`
  - Toàn bộ UI primitives export từ `src/shared/ui/index.ts`.

- [ ] **Step 1: Viết test thất bại cho `resolveRouteAccess`**

Tạo `frontend/src/shared/auth/routeAccess.test.ts` kiểm tra đủ 9 tổ hợp (`null | 'CUSTOMER' | 'ADMIN'` × `'PUBLIC' | 'AUTH' | 'ADMIN'`): `GUEST` vào `AUTH`/`ADMIN` trả `'REDIRECT_LOGIN'`, `CUSTOMER` vào `ADMIN` trả `'FORBIDDEN'`, `ADMIN` vào mọi mức trả `'ALLOW'`.

- [ ] **Step 2: Chạy test xác nhận fail**

Run: `Set-Location frontend; npm.cmd test`  
Expected: FAIL vì `routeAccess.ts` chưa tồn tại.

- [ ] **Step 3: Triển khai `main.css`, toàn bộ `shared/ui/`, `shared/auth/`, `layouts/` và bọc `main.tsx`**

- `main.css`: Khai báo bảng màu Blue Retail Pro (`#081224`, `#2563EB`, `#38BDF8`, `#F8FAFC`), class `.tabular-nums`, `.tactile-btn`, `.lanyard-pendulum`, `.screen-glass`, `.flash-active`, `.drip-bead` và `@media (prefers-reduced-motion: reduce)` tắt toàn bộ animation/transition.
- `StoreLayout.tsx`: Header navy `#081224`, ô tìm kiếm đẩy sang `/products?q=...`, badge số lượng giỏ hàng đồng bộ theo `mockStore`, menu tài khoản (kèm lối tắt `/admin` khi là `ADMIN`), thanh ưu đãi xanh dương `LAP300` (bấm copy + toast), footer chính sách bảo hành 12 tháng, gắn `DemoControlBar`.
- `AdminLayout.tsx`: Sidebar navy đậm (collapse drawer trên mobile) đủ 8 mục điều hướng (`/admin`, `/admin/orders`, `/admin/payments`, `/admin/products`, `/admin/inventory`, `/admin/suppliers`, `/admin/vouchers`, `/admin/users`), topbar hiển thị giờ VN đang dùng + badge số đơn QR chờ đối chiếu + nút về Cửa hàng, gắn `DemoControlBar`.
- `DemoControlBar.tsx`: Nút nổi gọn góc dưới trái (mặc định thu gọn thành 1 viên thuốc nhỏ "Demo · Khách A · 10:00", mở ra chọn vai trò, mốc giờ VN `10:00`/`20:31`/`10:31`/`REAL`, và nút **Khôi phục dữ liệu mẫu**). Chỉ hiện khi `isModuleMockEnabled('auth')`.

- [ ] **Step 4: Chạy test và build kiểm chứng**

Run: `Set-Location frontend; npm.cmd test; npm.cmd run build`  
Expected: PASS và build xanh.

- [ ] **Step 5: Commit**

```powershell
git add frontend/src/styles frontend/src/shared/ui frontend/src/shared/auth frontend/src/layouts frontend/src/app/routes.tsx frontend/src/main.tsx
git rm frontend/src/layouts/AppLayout.tsx frontend/src/app/Workspace.tsx
git commit -m "feat(frontend): xây dựng design system Blue Retail Pro, AuthContext và 2 layout"
```

---

### Task 3: Module Auth & User (Đăng nhập, Đăng ký, Hồ sơ, Quản lý tài khoản)

**Files:**
- Create: `frontend/src/features/auth/types.ts`
- Create: `frontend/src/features/auth/api.ts`
- Create: `frontend/src/features/auth/pages/LoginPage.tsx`
- Create: `frontend/src/features/auth/pages/RegisterPage.tsx`
- Modify: `frontend/src/features/auth/routes.tsx`
- Create: `frontend/src/features/user/types.ts`
- Create: `frontend/src/features/user/api.ts`
- Create: `frontend/src/features/user/pages/ProfilePage.tsx`
- Create: `frontend/src/features/user/pages/AdminUsersPage.tsx`
- Modify: `frontend/src/features/user/routes.tsx`

**Interfaces:**
- Consumes: `useAuth`, `RequireAuth`, `RequireAdmin`, `shared/ui`, `mockStore`, `httpClient`, `isModuleMockEnabled`.
- Produces: `authRoutes` (`/login`, `/register`), `userRoutes` (`/profile`, `/admin/users`).

- [ ] **Step 1: Cài đặt `features/auth/{types,api}.ts` và `LoginPage`, `RegisterPage`**

- Dùng React Hook Form validate email/mật khẩu (tối thiểu 6 ký tự).
- `LoginPage`: Hỗ trợ `redirect` query/state quay về trang trước khi bị chặn auth; có 3 nút điền nhanh tài khoản mẫu (`Khách A`, `Khách B`, `Admin`) khi ở chế độ mock; hiển thị lỗi rõ khi sai mật khẩu hoặc tài khoản bị khóa.
- `RegisterPage`: Đăng ký công khai chỉ tạo vai trò `CUSTOMER`, từ chối email trùng (sau chuẩn hóa lowercase + trim).

- [ ] **Step 2: Cài đặt `features/user/{types,api}.ts` và `ProfilePage`, `AdminUsersPage`**

- `ProfilePage` (bọc `RequireAuth`): Form cập nhật họ tên, SĐT, địa chỉ giao hàng mặc định (dùng điền sẵn lúc checkout) và form đổi mật khẩu riêng.
- `AdminUsersPage` (bọc `RequireAdmin`): Tìm theo tên/email, lọc vai trò `CUSTOMER`/`ADMIN`, nút khóa/mở khóa tài khoản (vô hiệu hóa nút tự khóa trên chính tài khoản admin đang đăng nhập).

- [ ] **Step 3: Cập nhật `features/auth/routes.tsx` và `features/user/routes.tsx`**

- [ ] **Step 4: Chạy test và build kiểm chứng**

Run: `Set-Location frontend; npm.cmd test; npm.cmd run build`  
Expected: PASS và build xanh.

- [ ] **Step 5: Commit**

```powershell
git add frontend/src/features/auth frontend/src/features/user
git commit -m "feat(frontend): hoàn thiện màn hình auth và quản lý tài khoản (TV1)"
```

---

### Task 4: Module Catalog Khách hàng & Studio Laptop Hero (`/` · `/products` · `/products/:slug`)

**Files:**
- Create: `frontend/src/features/catalog/types.ts`
- Create: `frontend/src/features/catalog/api.ts`
- Create: `frontend/src/features/catalog/utils/homography.ts`
- Create: `frontend/src/features/catalog/components/StudioLaptopHero.tsx`
- Create: `frontend/src/features/catalog/components/FilterBar.tsx`
- Create: `frontend/src/features/catalog/components/ProductCard.tsx`
- Create: `frontend/src/features/catalog/components/VariantSelector.tsx`
- Create: `frontend/src/features/catalog/pages/HomePage.tsx`
- Create: `frontend/src/features/catalog/pages/ProductListPage.tsx`
- Create: `frontend/src/features/catalog/pages/ProductDetailPage.tsx`
- Modify: `frontend/src/features/catalog/routes.tsx`
- Test: `frontend/src/features/catalog/utils/homography.test.ts`

**Interfaces:**
- Consumes: `mockStore`, `httpClient`, `isModuleMockEnabled`, `shared/ui`, `formatVnd`, `formatSsd`, `useAuth`, `useToast`.
- Produces: `HomePage`, `ProductListPage`, `ProductDetailPage`, `VariantSelector` (props: `variants`, `selectedSku`, `onSelect`), `computeMatrix3d(w, h, dst)`.

- [ ] **Step 1: Viết test thất bại cho `computeMatrix3d`**

Tạo `frontend/src/features/catalog/utils/homography.test.ts` kiểm tra hàm `computeMatrix3d(w, h, dst)` (và helper `applyHomography(matrix, x, y)`) biến đổi chính xác 4 điểm `(0,0)`, `(480,0)`, `(480,300)`, `(0,300)` thành 4 tọa độ màn hình mục tiêu với sai số `< 0.01` pixel và xuất chuỗi bắt đầu bằng `matrix3d(`.

- [ ] **Step 2: Chạy test xác nhận fail**

Run: `Set-Location frontend; npm.cmd test`  
Expected: FAIL vì `homography.ts` chưa tồn tại.

- [ ] **Step 3: Triển khai `homography.ts` và `StudioLaptopHero.tsx`**

- `StudioLaptopHero.tsx`: Dựng đúng bản v3 đã chốt: ảnh `public/images/studio-laptop-hero.jpg`, wordmark mờ `"LAPTOP STORE"`, màn hình sống khớp phối cảnh `matrix3d` (tự tính lại trên `onload` + `ResizeObserver`), trình diễn 3 mẫu `A15/A32`, `B14/B32`, `C16/C16G` không có nút linh kiện hay chế độ X-Ray; click màn hình hoặc nút `←`/`→` chuyển mẫu có flash nhẹ; parallax chuột rất nhẹ (`±6px`); thẻ treo `LAP300` lắc nhẹ (`xl+`), thẻ `Spec Ticket` đục 4 lỗ (`lg+`), mobile fallback gọn dưới ảnh.

- [ ] **Step 4: Triển khai `FilterBar`, `ProductCard`, `VariantSelector` và 3 trang `HomePage`, `ProductListPage`, `ProductDetailPage`**

- `FilterBar`: Thanh lọc ngang kiểu Retail Pro (Hãng, Danh mục, Khoảng giá, CPU, RAM, SSD, GPU, sắp xếp giá tăng/giảm) + chip các tiêu chí đang bật có nút `×` xóa từng điều kiện.
- `ProductCard`: Thông số cố định 4 dòng (`CPU`, `RAM / SSD`, `GPU`, `Bảo hành`), hiển thị đúng giá & mã SKU khớp bộ lọc, link sang `/products/${slug}?sku=${selectedVariant.sku}`.
- `ProductDetailPage`: Đọc `?sku=` từ `useSearchParams`, chọn đúng cấu hình trong `VariantSelector` (nút cấu hình nguyên bộ kèm giá & trạng thái kho; `A8` khóa mua + nhãn "Tạm hết hàng"; nếu mở link SKU ngừng bán/hết hàng thì báo rõ và không tự nhảy SKU khác); nút "Thêm vào giỏ" kiểm tra đăng nhập & gọi `mockStore.addToCart`; có vùng slot sẵn cho khối đánh giá (sẽ gắn `ProductReviewsSection` ở Task 6).

- [ ] **Step 5: Chạy test và build kiểm chứng**

Run: `Set-Location frontend; npm.cmd test; npm.cmd run build`  
Expected: PASS và build xanh.

- [ ] **Step 6: Commit**

```powershell
git add frontend/src/features/catalog
git commit -m "feat(frontend): triển khai Studio Laptop Hero v3 và luồng danh mục lọc theo SKU"
```

---

### Task 5: Module Giỏ hàng, Voucher & Đặt hàng (`cart`, `voucher`, `checkout`)

**Files:**
- Create: `frontend/src/features/cart/types.ts`, `api.ts`, `components/CartItemRow.tsx`, `components/CartSummary.tsx`, `pages/CartPage.tsx`
- Modify: `frontend/src/features/cart/routes.tsx`
- Create: `frontend/src/features/voucher/types.ts`, `api.ts`, `components/VoucherInput.tsx`, `pages/AdminVouchersPage.tsx`
- Modify: `frontend/src/features/voucher/routes.tsx`
- Create: `frontend/src/features/checkout/types.ts`, `api.ts`, `components/PaymentMethodSelector.tsx`, `components/PriceChangeAlert.tsx`, `pages/CheckoutPage.tsx`
- Modify: `frontend/src/features/checkout/routes.tsx`

**Interfaces:**
- Consumes: `mockStore`, `vnClock`, `useAuth`, `RequireAuth`, `RequireAdmin`, `shared/ui`.
- Produces: `cartRoutes` (`/cart`), `voucherRoutes` (`/admin/vouchers`), `checkoutRoutes` (`/checkout`), `VoucherInput` component.

- [ ] **Step 1: Triển khai `features/cart` (`CartPage`, `CartItemRow`, `CartSummary`)**

- Bọc `RequireAuth`. Hiển thị từng dòng SKU riêng biệt, kiểm tra trần số lượng theo `availableQty`, cảnh báo rõ nếu SKU trong giỏ vừa hết hàng, ghi chú nổi bật **"Giỏ hàng chưa giữ máy"**, nút tiếp tục sang `/checkout`.

- [ ] **Step 2: Triển khai `features/voucher` (`VoucherInput`, `AdminVouchersPage`)**

- `VoucherInput`: Cho nhập mã (`LAP300`, `SV10`, `HETLUOT`) hoặc bấm chọn nhanh gợi ý, hiển thị số tiền giảm thực tế hoặc lý do từ chối cụ thể.
- `AdminVouchersPage` (bọc `RequireAdmin`): Bảng quản lý voucher, xem lượt đã dùng / trần lượt tổng & theo khách, modal tạo/sửa mã (`FIXED` hoặc `PERCENTAGE` + `maxDiscount`), bật/tắt trạng thái.

- [ ] **Step 3: Triển khai `features/checkout` (`CheckoutPage`, `PaymentMethodSelector`, `PriceChangeAlert`)**

- Bọc `RequireAuth`. Điền sẵn người nhận, SĐT, địa chỉ từ hồ sơ khách (lưu riêng trên đơn khi đặt).
- Sinh `requestKey` (`crypto.randomUUID()` ổn định cho mỗi phiên xác nhận) để gửi lặp không tạo 2 đơn.
- `PriceChangeAlert`: Nếu giá SKU thay đổi so với lúc mở checkout (có nút mô phỏng đổi giá trong chế độ demo hoặc khi admin sửa giá ở tab khác), buộc khách xác nhận lại giá mới trước khi đặt.
- `PaymentMethodSelector`: COD mở cả ngày với mô tả *"Đơn chờ xác nhận chưa giữ máy"*; QR đọc `isQrWindowOpen()` — khi ngoài khung `08:00–20:30` giờ VN thì khóa tùy chọn QR kèm thông báo đúng văn bản spec và **không tự đổi sang COD**.
- Đặt COD thành công điều hướng sang `/orders/:id`; đặt QR thành công điều hướng sang `/orders/:id/payment`.

- [ ] **Step 4: Chạy test và build kiểm chứng**

Run: `Set-Location frontend; npm.cmd test; npm.cmd run build`  
Expected: PASS và build xanh.

- [ ] **Step 5: Commit**

```powershell
git add frontend/src/features/cart frontend/src/features/voucher frontend/src/features/checkout
git commit -m "feat(frontend): hoàn thiện giỏ hàng, voucher LAP300 và checkout COD/QR"
```

---

### Task 6: Module Đơn hàng, Bảo hành & Đánh giá (`order`, `review`)

**Files:**
- Create: `frontend/src/features/review/types.ts`, `api.ts`, `components/StarRating.tsx`, `components/ProductReviewsSection.tsx`, `pages/ReviewPage.tsx`
- Modify: `frontend/src/features/review/routes.tsx`
- Create: `frontend/src/features/order/types.ts`, `api.ts`, `components/OrderTimeline.tsx`, `components/WarrantyCard.tsx`, `components/OrderActionButtons.tsx`, `pages/OrdersPage.tsx`, `pages/OrderDetailPage.tsx`, `pages/AdminOrdersPage.tsx`
- Modify: `frontend/src/features/order/routes.tsx`
- Modify: `frontend/src/features/catalog/pages/ProductDetailPage.tsx` (gắn `ProductReviewsSection`)

**Interfaces:**
- Consumes: `mockStore`, `vnClock`, `useAuth`, `RequireAuth`, `RequireAdmin`, `shared/ui`.
- Produces: `orderRoutes` (`/orders`, `/orders/:id`, `/admin/orders`), `reviewRoutes` (`/orders/:id/review`), `ProductReviewsSection`.

- [ ] **Step 1: Triển khai `features/review` và gắn vào `ProductDetailPage`**

- `ProductReviewsSection`: Hiển thị điểm trung bình + danh sách đánh giá theo mẫu laptop.
- `ReviewPage` (bọc `RequireAuth`): Kiểm tra đúng chủ đơn và `order.status === 'DELIVERED'`; cho đánh giá 1–5 sao + nội dung cho từng dòng đơn chưa đánh giá, khóa dòng đã đánh giá.

- [ ] **Step 2: Triển khai `OrdersPage` và `OrderDetailPage` (Khách hàng)**

- `OrdersPage` (bọc `RequireAuth`): Lọc trạng thái, hiển thị mã đơn, phương thức, tổng cần thu, trạng thái đơn & thanh toán, nút mở QR (`/orders/:id/payment`) nếu đơn QR đang chờ, nút đánh giá nếu `DELIVERED`.
- `OrderDetailPage` (bọc `RequireAuth`): Hiển thị snapshot cấu hình/giá/bảo hành từng dòng lúc đặt, `OrderTimeline` từ `order_status_history`, nút tự hủy chỉ hiện khi hợp lệ kèm nhập lý do, và `WarrantyCard` (chỉ tính từ `deliveredAt`, hiện **"Còn bảo hành đến ..."** hoặc **"Đã hết hạn"** + hướng dẫn liên hệ cửa hàng kèm mã đơn & SKU).

- [ ] **Step 3: Triển khai `AdminOrdersPage` (`/admin/orders`)**

- Bọc `RequireAdmin`. Tìm theo mã đơn/SĐT, lọc trạng thái, mặc định ưu tiên đơn chờ lâu nhất và hàng `RETURNING`.
- Drawer/panel chi tiết đơn với `OrderActionButtons` chỉ bật đúng thao tác hợp lệ tiếp theo:
  - `PENDING (COD)` → `Xác nhận` (hiển thị lỗi rõ mã SKU thiếu nếu không đủ tồn như `DH1041`), hoặc `Hủy` có lý do.
  - `CONFIRMED` → `Bàn giao vận chuyển` (nhập mã vận đơn tùy chọn; hiển thị rõ thu hộ `0 đ` với QR) hoặc `Hủy trước giao` có lý do.
  - `SHIPPING` → `Giao thành công` hoặc `Giao thất bại (Chờ hàng về)` kèm lý do.
  - `RETURNING` → Modal `Nhận hàng quay về` nhập `delta` (số máy đạt kiểm tra) và `damagedQty` (số máy lỗi) + ghi chú cho từng dòng đơn (`delta + damagedQty === quantity`).

- [ ] **Step 4: Chạy test và build kiểm chứng**

Run: `Set-Location frontend; npm.cmd test; npm.cmd run build`  
Expected: PASS và build xanh.

- [ ] **Step 5: Commit**

```powershell
git add frontend/src/features/order frontend/src/features/review frontend/src/features/catalog/pages/ProductDetailPage.tsx
git commit -m "feat(frontend): hoàn thiện vòng đời đơn hàng, bảo hành và đánh giá"
```

---

### Task 7: Module Thanh toán QR, Đối soát & Hoàn tiền (`payment`)

**Files:**
- Create: `frontend/src/features/payment/types.ts`
- Create: `frontend/src/features/payment/api.ts`
- Create: `frontend/src/features/payment/components/QrPaymentPanel.tsx`
- Create: `frontend/src/features/payment/components/BankMatchModal.tsx`
- Create: `frontend/src/features/payment/components/RefundModal.tsx`
- Create: `frontend/src/features/payment/pages/OrderPaymentPage.tsx`
- Create: `frontend/src/features/payment/pages/AdminPaymentsPage.tsx`
- Modify: `frontend/src/features/payment/routes.tsx`

**Interfaces:**
- Consumes: `mockStore`, `vnClock`, `useAuth`, `RequireAuth`, `RequireAdmin`, `shared/ui`.
- Produces: `paymentRoutes` (`/orders/:id/payment`, `/admin/payments`).

- [ ] **Step 1: Triển khai `OrderPaymentPage` & `QrPaymentPanel` (Khách hàng)**

- Bọc `RequireAuth`. Hiển thị đầy đủ 4 trạng thái từ [NGHIEP-VU-THANH-TOAN-QR.md](../../NGHIEP-VU-THANH-TOAN-QR.md):
  1. **Chờ chuyển khoản** (trong 15 phút đầu): Mã QR SVG minh họa có nhúng nội dung `LTxxxx` + số tiền, tên ngân hàng, chủ tài khoản, số tài khoản, nút sao chép số tiền & nội dung, 2 mốc đếm ngược độc lập (`payBy` 15p và `holdUntil` 30p tính theo `getVnNow()`), nút **"Tôi đã chuyển khoản"** (ghi rõ không gia hạn giữ máy), nút **"Hủy vì chưa chuyển"**.
  2. **Chờ đối chiếu** (đã bấm báo chuyển hoặc qua 15p nhưng còn trong 30p): Ẩn QR, hiện thông báo *"Cửa hàng đang kiểm tra giao dịch. Nếu bạn đã chuyển, vui lòng không chuyển lại."* + mốc giữ máy.
  3. **Đã xác nhận**: *"Đã nhận [số tiền]. Đơn đang được chuẩn bị. Khi nhận máy bạn không cần trả thêm."*
  4. **Đã hết hạn giữ**: *"Cửa hàng không còn giữ máy cho đơn này. Nếu đã chuyển tiền, vui lòng liên hệ kèm mã đơn và mã giao dịch. Không chuyển thêm."*

- [ ] **Step 2: Triển khai `AdminPaymentsPage`, `BankMatchModal`, `RefundModal` (`/admin/payments`)**

- Bọc `RequireAdmin`. Gồm 2 tab:
  - **Tab 1 — Đơn QR cần đối chiếu:** Sắp xếp ưu tiên `holdUntil` gần nhất, hiện mã đơn, nội dung `LTxxxx`, số tiền cần thu, giờ khách báo chuyển, nút **Ghi nhận & đối chiếu khoản thu** (`BankMatchModal`), nút **Kiểm tra hết hạn ngay** (gọi `expireOverdueQrOrders`).
  - **Tab 2 — Giao dịch ngân hàng (`bank_transactions`) & Hoàn tiền:** Cho phép thêm dòng ghi có từ bảng kê mẫu (`receivingAccount`, `bankReference` như `BANK01`, `amount`, `creditedAt`, `content`), báo lỗi nếu trùng mã giao dịch; hỗ trợ gán khớp đơn QR (xử lý tiền thiếu / thừa / về sau hủy) và mở `RefundModal` ghi nhận hoàn thủ công 1 lần (`NONE → PENDING → REFUNDED` kèm số tiền hoàn và mã hoàn `refundReference`, khóa dòng đã `REFUNDED`).

- [ ] **Step 3: Chạy test và build kiểm chứng**

Run: `Set-Location frontend; npm.cmd test; npm.cmd run build`  
Expected: PASS và build xanh.

- [ ] **Step 4: Commit**

```powershell
git add frontend/src/features/payment
git commit -m "feat(frontend): hoàn thiện thanh toán QR, đối soát thủ công và hoàn tiền"
```

---

### Task 8: Quản trị Sản phẩm, Kho SKU, Nhà cung cấp, Admin Dashboard & Đấu nối Router hoàn chỉnh

**Files:**
- Create: `frontend/src/features/catalog/pages/AdminProductsPage.tsx`
- Modify: `frontend/src/features/catalog/routes.tsx`
- Create: `frontend/src/features/inventory/types.ts`, `api.ts`, `components/StockImportModal.tsx`, `components/StockAdjustModal.tsx`, `pages/AdminInventoryPage.tsx`, `pages/AdminSuppliersPage.tsx`
- Modify: `frontend/src/features/inventory/routes.tsx`
- Create: `frontend/src/app/AdminDashboardPage.tsx`
- Modify: `frontend/src/app/routes.tsx` (gắn `HomePage` tại `/` và `AdminDashboardPage` tại `/admin`)
- Modify: `frontend/src/app/routes.test.ts`
- Delete: `frontend/src/shared/components/FeaturePage.tsx` (sau khi đã thay thế 100% route)

**Interfaces:**
- Consumes: Toàn bộ 10 feature routes, `StoreLayout`, `AdminLayout`, `RequireAdmin`, `HomePage`, `mockStore`.
- Produces: `routes` hoàn chỉnh tách rõ nhánh `StoreLayout` và `AdminLayout`, kiểm thử toàn bộ 20 route trong `routes.test.ts`.

- [ ] **Step 1: Triển khai `AdminProductsPage` (`/admin/products`)**

- Bọc `RequireAdmin`. Hiển thị danh sách mẫu laptop có thể mở rộng xem từng phiên bản SKU bên trong; modal tạo/sửa mẫu (hãng, nhiều danh mục, chọn ảnh cục bộ có sẵn hoặc dán URL, thông số chung & mô tả); modal thêm/sửa SKU (chọn CPU/GPU chuẩn, RAM, SSD, màu, giá bán, bảo hành; chặn trùng SKU hoặc trùng tổ hợp trong cùng mẫu; tồn ban đầu = 0) và nút ẩn/mở bán (`active`).

- [ ] **Step 2: Triển khai `AdminInventoryPage`, `AdminSuppliersPage`, `StockImportModal`, `StockAdjustModal`**

- `AdminInventoryPage` (bọc `RequireAdmin`):
  - Bảng `sku_inventory` cột monospace căn phải (`SKU | Mẫu & Cấu hình | Trong kho | Giữ tạm QR | Giữ COD | Có thể bán`), bấm vào số đang giữ mở modal liệt kê các đơn đang giữ SKU đó.
  - `StockImportModal`: Chọn nhà cung cấp, nhập mã lô `referenceCode`, thêm nhiều dòng `(SKU, số lượng, giá vốn)` — gộp SKU trùng và chặn trùng cặp `(referenceCode, SKU)`.
  - `StockAdjustModal`: Nhập chênh lệch kiểm kê kèm lý do bắt buộc, chặn giảm khiến `onHand < temporaryQty + confirmedQty`.
  - Tab **Nhật ký `stock_movements`** hiển thị lịch sử `IMPORT / EXPORT / RETURN / ADJUSTMENT`.
- `AdminSuppliersPage` (bọc `RequireAdmin`): Danh sách, thêm/sửa và bật/tắt nhà cung cấp.

- [ ] **Step 3: Triển khai `AdminDashboardPage`, đấu nối `app/routes.tsx`, dọn file khung cũ & mở rộng `routes.test.ts`**

- `AdminDashboardPage`: 4 thẻ KPI (QR chờ đối chiếu, COD chờ xác nhận, SKU sắp hết hàng `availableQty <= 1`, Thực thu ròng tách COD đã thu theo ngày giao + QR đã khớp trừ đã hoàn), danh sách đơn cần xử lý ngay và cảnh báo tồn kho thấp.
- `app/routes.tsx`: Tách 2 nhánh layout:
  - Nhánh `StoreLayout`: `/` (`HomePage`), toàn bộ customer routes từ 10 modules, `*` (trang 404 thân thiện về `/`).
  - Nhánh `AdminLayout` (bọc `RequireAdmin`): `/admin` (`AdminDashboardPage`), toàn bộ `/admin/*` routes.
- Cập nhật `frontend/src/app/routes.test.ts` kiểm tra đầy đủ tất cả **20 đường dẫn** (`/`, `/login`, `/register`, `/profile`, `/products`, `/products/laptop-a15`, `/cart`, `/checkout`, `/orders`, `/orders/42`, `/orders/42/payment`, `/orders/42/review`, `/admin`, `/admin/users`, `/admin/products`, `/admin/vouchers`, `/admin/orders`, `/admin/payments`, `/admin/inventory`, `/admin/suppliers`).
- Xóa `FeaturePage.tsx` vì toàn bộ 20 route đã được thay bằng màn hình thật.

- [ ] **Step 4: Chạy kiểm thử toàn bộ & build kiểm chứng**

Run: `Set-Location frontend; npm.cmd test; npm.cmd run build`  
Expected: Toàn bộ Vitest test suites PASS (0 fail), `tsc --noEmit && vite build` thành công (0 error/warning unused).

- [ ] **Step 5: Kiểm tra trực quan bằng trình duyệt (Desktop & Mobile)**

Chạy Vite dev server ngắn hạn và kiểm tra thực tế trên trình duyệt:
- `/` desktop (độ khớp màn hình laptop trên Studio Hero, chuyển 3 mẫu, cuộn xuống lọc SKU) và mobile (`390px`).
- `/products` (lọc `RAM 32 GB` → mở `A15` chọn sẵn `A32`), `/cart`, `/checkout` (`LAP300`, thử đổi giờ VN sang `20:31` kiểm tra khóa QR), `/orders/:id/payment`.
- `/admin`, `/admin/orders`, `/admin/payments`, `/admin/inventory` (dùng Demo Switcher chuyển sang `Admin` và xác nhận `DH1041` bị chặn khi `A32` bị giữ).

- [ ] **Step 6: Commit**

```powershell
git add frontend/src/features/catalog frontend/src/features/inventory frontend/src/app frontend/src/layouts frontend/src/shared
git commit -m "feat(frontend): hoàn thiện khu quản trị, đấu nối router 20 màn hình và kiểm thử"
```
