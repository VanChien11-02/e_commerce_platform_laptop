# Full Project Integration Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Hoàn thiện toàn bộ luồng 10 module API thật (Storefront Hero/Detail/Cart/Reviews, Admin Dashboard thật, TV4 `tx.content`, Vite chunk splitting, Docker mặc định 10 module và `DemoStoreDataInitializer` + script demo 1 lệnh) với đầy đủ kiểm thử tự động và E2E trình duyệt.

**Architecture:** Giữ nguyên toàn bộ hợp đồng REST và Flyway `V1`–`V7`. Phần backend chỉ bổ sung initializer idempotent chạy riêng trong profile `dev,demo` để nạp tồn kho đầu kỳ qua `InventoryService` và voucher `LAP300` qua `AdminVoucherService`. Phần frontend mở quyền `productReviews` và `dashboard` trong `moduleAccess.ts`, nâng cấp `StudioLaptopHero`, `AddToCartButton`, `ProductDetailPage`, `AdminDashboardPage`, `AdminLayout` và `RealOrderPaymentPage` dùng React Query khi bật module thật, đồng thời cấu hình `manualChunks` trong Vite.

**Tech Stack:** Java 21, Spring Boot 3, PostgreSQL 17, Flyway, Maven, React 19, TypeScript, TanStack Query, Vitest, Vite, Docker Compose.

**Spec:** `docs/superpowers/specs/2027-01-02-full-project-integration-design.md`

## Global Constraints
- Không sửa các migration `V1`–`V7`.
- Làm việc trên nhánh `feat/full-project-integration`, không commit/push lên `main`, không tự mở PR khi chưa có xác nhận.
- Không đọc/ghi `mockStore` bằng ID thật khi module tương ứng đang ở chế độ API thật.
- `configuredModules(undefined)` giữ nguyên `Set(['auth', 'user'])`; chỉ đặt mặc định 10 module qua `compose.yaml` và `.env.example`.
- Mọi kiểm thử backend, frontend, build Vite (không cảnh báo chunk > 500 kB), Docker + SQL smoke và E2E trình duyệt phải xanh.

## Review Focus
1. **Khởi động lại backend `dev,demo` lần 2+:** `DemoStoreDataInitializer` phải idempotent (không nhân đôi tồn kho và không ném `VOUCHER_CODE_EXISTS` hay `IMPORT_REFERENCE_CONFLICT`).
2. **Chế độ lệch nguồn `catalog` thật + `cart` mock (hoặc ngược lại):** `ProductDetailPage` không được gửi ID thật vào `mockStore` hoặc ID mẫu vào `/api/v1/cart/items`.
3. **Khách chưa đăng nhập hoặc admin xem `ProductDetailPage` ở chế độ thật:** khách chưa đăng nhập bấm thêm giỏ được chuyển hướng sang `/login?redirect=...`; admin không hiện nút thêm giỏ.
4. **SKU `B14-32` và `C16-16G` trên `StudioLaptopHero`:** giữ nguyên hiệu ứng màu/theme 3D và không báo lỗi khi API catalog chưa trả kịp hoặc một SKU hết hàng.
5. **Lỗi mạng khi bấm `AddToCartButton` ở chế độ thật:** không chạy animation giả thành công, mở khóa nút để thử lại và hiển thị `ErrorBanner`.

---

### Task 1: Backend `DemoStoreDataInitializer` (profile `dev,demo`, idempotent)

**Files:**
- Create: `backend/src/main/java/com/laptopstore/config/DemoStoreDataService.java`
- Create: `backend/src/main/java/com/laptopstore/config/DemoStoreDataInitializer.java`
- Test: `backend/src/test/java/com/laptopstore/config/DemoStoreDataPostgresIT.java`

**Interfaces:**
- Consumes: `InventoryService.importStockBatch(Long actorId, ImportStockBatchRequest req)`, `AdminVoucherService.create(SaveVoucherRequest value)`, `JdbcTemplate`.
- Produces: `DemoStoreDataService.seedInitialInventoryAndVoucher()` (idempotent, chạy sau `DemoAccountInitializer` nhờ `@Order(20)`).

- [ ] **Step 1: Write failing integration test `DemoStoreDataPostgresIT`**
  - Kiểm tra sau khi seed 3 tài khoản demo (`DemoAccountService`), gọi `DemoStoreDataService.seedInitialInventoryAndVoucher()` 2 lần liên tiếp trên cùng schema PostgreSQL:
    - Lần 1 tạo đúng lô `DEMO-INIT-01` (`A15-8` vẫn `0`, `A15-16 = 2`, `A15-32 = 1`, `A15-16T = 2`, `B14-32 = 3`, các SKU còn lại đều có tồn > 0) và voucher `LAP300` (`FIXED`, `300_000`, `minOrderSubtotal = 15_000_000`, `active = true`).
    - Lần 2 không ném lỗi và tổng `on_hand` của `A15-32` vẫn đúng bằng `1` (không cộng đôi), số bản ghi `LAP300` vẫn bằng `1`.
- [ ] **Step 2: Implement `DemoStoreDataService` và `DemoStoreDataInitializer`**
  - `@Profile("dev & demo & !prod & !production")` cho cả 2 lớp; `DemoStoreDataInitializer` kiểm tra đúng tập active profile `{dev, demo}` và đặt `@Order(20)`.
  - Tra `admin@example.test`, supplier `NCC-DIGI`, map `sku -> variantId` từ `product_variants`. Nếu lô `DEMO-INIT-01` chưa tồn tại (hoặc gọi `importStockBatch` idempotent với đúng cùng `referenceCode`), gọi `InventoryService.importStockBatch`. Nếu voucher `LAP300` chưa tồn tại trong `vouchers`, gọi `AdminVoucherService.create`.
- [ ] **Step 3: Run targeted integration test**
  - Verify `DemoStoreDataPostgresIT` passes on PostgreSQL test DB.

---

### Task 2: Mở quyền `productReviews` & `dashboard` trong `moduleAccess.ts` và cập nhật unit tests

**Files:**
- Modify: `frontend/src/shared/auth/moduleAccess.ts`
- Modify: `frontend/src/shared/auth/moduleAccess.test.ts`
- Modify: `frontend/src/app/routes.test.tsx`

**Interfaces:**
- Produces:
  - `canOpen('productReviews', modules)` -> `modules.has('catalog') && modules.has('review')`
  - `canOpen('dashboard', modules)` -> `modules.has('order') && modules.has('inventory') && modules.has('payment')`

- [ ] **Step 1: Update `moduleAccess.test.ts` & `routes.test.tsx` to assert new gating rules**
- [ ] **Step 2: Implement the two cases in `moduleAccess.ts`**
- [ ] **Step 3: Run `npx vitest run src/shared/auth/moduleAccess.test.ts src/app/routes.test.tsx`**

---

### Task 3: Storefront API thật (`StudioLaptopHero`, `HomePage`, `AddToCartButton`, `ProductDetailPage`)

**Files:**
- Modify: `frontend/src/features/catalog/components/studioLaptop.css`
- Modify: `frontend/src/features/catalog/components/StudioLaptopHero.tsx`
- Modify: `frontend/src/features/catalog/pages/HomePage.tsx`
- Modify: `frontend/src/features/cart/components/AddToCartButton.tsx`
- Modify: `frontend/src/features/catalog/pages/ProductDetailPage.tsx`
- Modify: `frontend/src/layouts/moduleNavigation.test.tsx`
- Create: `frontend/src/features/catalog/storefrontRealIntegration.test.tsx`

**Interfaces:**
- `AddToCartButtonProps`:
  - `onAdd: () => boolean | Promise<boolean>`
  - `cartLines?: Array<{ quantity: number; lineTotal: number; availableQty: number }>` (khi không truyền ở mock mode vẫn fallback đọc `mockStore.getCart(userId)`).
- `StudioLaptopHero({ showPromo }: { showPromo: boolean })`:
  - Khi `!isModuleMockEnabled('catalog')`, tải `fetchProductDetail` cho 3 mẫu `dell-a15-gen13` (`A15-32`), `lenovo-b14-pro` (`B14-32`), `asus-studio-c16` (`C16-16G`) qua React Query và đặt `data-theme` (`a32` | `b32` | `c16g`) để CSS 3D hoạt động khớp cả 2 chế độ.
- `ProductDetailPage`:
  - `sameCartSource = isMock === isModuleMockEnabled('cart')`; `canShop = canCustomerShop(canOpen('cart') && sameCartSource, user?.role)`.
  - Ở chế độ API thật, `handleAddToCart` gọi `await addCartItem(user.id, current.id, qty)`, `await queryClient.invalidateQueries({ queryKey: ['cart'] })` và trả `true`; khi lỗi hiện `ErrorBanner` và trả `false`.

- [ ] **Step 1: Write tests in `storefrontRealIntegration.test.tsx` & update `moduleNavigation.test.tsx`**
  - Kiểm tra `ProductDetailPage` ở chế độ `catalog,cart,review,order,checkout,voucher,payment`: hiển thị nút thêm giỏ, bấm gọi `POST /cart/items`, lỗi API không hiện "Đã thêm vào giỏ", và hiển thị `ProductReviewsSection` thật.
  - Kiểm tra `ProductDetailPage` khi lệch nguồn (`catalog` thật + `cart` mock) không gọi `mockStore.addToCart`.
  - Kiểm tra `StudioLaptopHero` dùng SKU thật `A15-32` khi `catalog` thật và hiện `LAP300` khi đủ module.
- [ ] **Step 2: Implement changes in CSS, `StudioLaptopHero`, `HomePage`, `AddToCartButton`, `ProductDetailPage`**
- [ ] **Step 3: Run targeted Vitest suites and verify PASS**

---

### Task 4: Admin Dashboard thật (`AdminDashboardPage`, `AdminLayout`) & TV4 `tx.content` (`RealOrderPaymentPage`)

**Files:**
- Modify: `frontend/src/app/AdminDashboardPage.tsx`
- Modify: `frontend/src/layouts/AdminLayout.tsx`
- Modify: `frontend/src/features/payment/pages/RealOrderPaymentPage.tsx`
- Modify: `frontend/src/features/payment/realPayment.test.tsx`
- Create: `frontend/src/app/AdminDashboardPage.test.tsx`

**Interfaces:**
- `AdminDashboardPage`: khi `!isModuleMockEnabled('order') && !isModuleMockEnabled('inventory') && !isModuleMockEnabled('payment')`, đọc song song qua `useQuery` từ `fetchAdminOrders()`, `fetchAdminInventory()`, `fetchAdminBankTransactions()`. Hiển thị trạng thái tải/lỗi độc lập và tính đúng 4 KPI (không cộng trùng COD/QR), đơn cần xử lý và SKU sắp hết (`availableQty <= 1`).
- `AdminLayout`: khi `!demo && adminPageEnabled('/admin/payments')`, lấy số lượng đơn QR `PENDING` từ `useQuery` (`fetchAdminQrOrdersQueue({ status: 'PENDING' })`) để hiển thị badge thật.
- `RealOrderPaymentPage`: in thêm `Nội dung: {tx.content}` khi `tx.content` khác rỗng trong mỗi giao dịch đã đối chiếu.

- [ ] **Step 1: Write tests in `AdminDashboardPage.test.tsx` and add assertion for `tx.content` in `realPayment.test.tsx`**
- [ ] **Step 2: Implement `AdminDashboardPage`, `AdminLayout`, and `RealOrderPaymentPage`**
- [ ] **Step 3: Run targeted Vitest suites and verify PASS**

---

### Task 5: Cấu hình Docker mặc định 10 module, script demo 1 lệnh và tách chunk Vite

**Files:**
- Modify: `compose.yaml`
- Modify: `.env.example`
- Modify: `frontend/vite.config.ts`
- Create: `scripts/start-demo.ps1`

**Details:**
- `compose.yaml`:
  - `VITE_REAL_MODULES: "${VITE_REAL_MODULES-auth,user,catalog,cart,voucher,checkout,order,review,payment,inventory}"`
  - `DELIVERY_PROVIDER: "${DELIVERY_PROVIDER:-FIXTURE}"`
- `.env.example`: cập nhật giá trị mặc định đồng nhất với `compose.yaml`.
- `frontend/vite.config.ts`: cấu hình `build.rollupOptions.output.manualChunks` tách rõ `vendor-react`, `vendor-query`, `vendor-icons`, `vendor-http` để không còn chunk nào vượt 500 kB.
- `scripts/start-demo.ps1`: bật `SPRING_PROFILES_ACTIVE=dev,demo`, `DELIVERY_PROVIDER=FIXTURE`, đủ 10 `VITE_REAL_MODULES`, nhận mật khẩu demo từ env hoặc đặt mặc định riêng cho môi trường local dev (không đụng DB prod), chạy `docker compose up -d --build --wait` và in thông tin URL + 3 tài khoản đăng nhập.

- [ ] **Step 1: Update `compose.yaml`, `.env.example`, `frontend/vite.config.ts`, and create `scripts/start-demo.ps1`**
- [ ] **Step 2: Verify `docker compose config --quiet` and `npm run build` (0 warnings about chunk > 500 kB)**

---

### Task 6: Chạy toàn bộ kiểm thử tự động (Backend + Frontend + Docker + SQL Smoke) và E2E trình duyệt

- [ ] **Step 1: Run full frontend tests (`npm test`) and build (`npm run build`)**
- [ ] **Step 2: Start Docker via `scripts/start-demo.ps1`, run full backend unit + PostgreSQL integration tests (`mvn -B -ntp -Pintegration verify`), run `database/smoke-test.sql` and verify `GET /api/v1/health` via Vite**
- [ ] **Step 3: Run live browser E2E verification across all 10 real modules** (storefront hero + filter SKU → product detail + reviews + direct add-to-cart → cart & voucher `LAP300` → checkout COD & QR → admin dashboard + orders + payment verification + delivery → customer warranty & review).
- [ ] **Step 4: Report complete results and wait for user review before push/PR.**
