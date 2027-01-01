# TV1 · Kế hoạch triển khai issue #7 — Xác thực và điều hướng theo module

> Khi triển khai, dùng Superpowers `subagent-driven-development` theo từng task hoặc `executing-plans` nếu thực hiện trực tiếp. Đánh dấu từng bước sau khi có bằng chứng.

**Mục tiêu** — Chạy Docker hoặc Vite mặc định bằng tài khoản thật, cho phép mở độc lập đơn hàng và giữ demo tách biệt. Nghiệm thu OTP và ngưng tài khoản sau khi tích hợp TV3, TV4.

**Kiến trúc** — Tách ba câu hỏi. Cấu hình yêu cầu API nào? Trang đã tích hợp nguồn dữ liệu đó chưa? Vai trò hiện tại có quyền vào trang không? Dùng một hàm thuần cho khả năng mở tính năng, giữ `resolveRouteAccess` cho vai trò và giữ kiểm tra quyền ở backend.

**Công nghệ** — React, TypeScript, React Router, TanStack Query, Vitest, Docker Compose, Spring Boot, PostgreSQL và SMTP thử nghiệm.

**Căn cứ** — [Issue #7](https://github.com/VanChien11-02/e_commerce_platform_laptop/issues/7), `main` tại `436727a`, [phân công](../../PHAN-CONG-THANH-VIEN.md) và [hướng dẫn tích hợp](../../HUONG-DAN-TICH-HOP-API-FRONTEND.md). Đây là kế hoạch đề xuất, chưa phải biên bản nghiệm thu.

## Phạm vi và giới hạn

- Nhánh `feat/tv1-issue-7-module-access` từ `origin/main`. Dùng một PR cho #7. Không sửa trực tiếp trên main. Chạy test trước khi commit mỗi phần. Báo kết quả từng task trước khi chuyển tiếp.
- Không đổi schema, JWT, API OTP hay nghiệp vụ đơn, hoàn tiền. Không bật đồng loạt module chỉ vì backend đã merge. Không tự chuyển sang mock khi API lỗi.
- Không đọc giỏ hàng, đơn, quyền mua hoặc biến động kho mẫu bằng ID thật. Không gửi ID mẫu đến API thật. Tên SKU giống nhau không chứng minh hai bản ghi có cùng ID.
- Chỉ sửa các điểm nối dùng chung trong trang của TV2–TV5. Không triển khai thay các issue #8–#11. Nếu một PR khác merge trước, đối chiếu lại trạng thái trang và test trước khi thay đổi điều kiện mở.
- Chạy lệnh ở thư mục gốc trừ khi ghi khác. Các đường dẫn bắt đầu bằng `src/` trong kế hoạch nằm dưới `frontend/`. Không sửa `.env` cá nhân, ghi OTP, mật khẩu SMTP, cookie hay token vào tài liệu, log hoặc Git.

## Quyết định đề xuất và ma trận bàn giao

Giữ một biến `VITE_REAL_MODULES`. Khi thiếu biến, mặc định là `auth,user`. Khi khai báo giá trị rỗng có chủ đích, chạy demo. Compose dùng dấu `-` thay cho `:-` để bảo toàn khác biệt này. Nếu muốn thử demo, ghi `VITE_REAL_MODULES=` trong file môi trường thử, bỏ biến cùng tên đang ghi đè trong shell. Khởi động lại Vite hoặc tạo lại riêng frontend. Không dùng `SPRING_PROFILES_ACTIVE=dev,demo` để đổi giao diện, đó là cấu hình tạo tài khoản backend.

| Cấu hình | Được phép sau #7 | Chặn hoặc chờ |
|---|---|---|
| Giá trị rỗng tường minh | Demo cũ theo vai trò, dùng ID mẫu | Ẩn OTP, không gọi API nghiệp vụ thật |
| Thiếu biến hoặc `auth,user` | Đăng ký, đăng nhập, quên mật khẩu, hồ sơ, quản lý người dùng theo quyền | Trang bán hàng công khai vẫn là mẫu chỉ đọc, không cho mua bằng tài khoản thật |
| `auth,user,order` | Khách xem danh sách, chi tiết, bảo hành. Admin xử lý đơn | Ẩn thao tác QR và đánh giá, vẫn hiển thị trạng thái thanh toán của đơn |
| `auth,user,order,review` | Thêm đánh giá từ dòng đơn thật đủ điều kiện | Chưa gửi ID sản phẩm mẫu tới API đánh giá công khai |
| Có thêm `catalog,inventory` | Sau [#8](https://github.com/VanChien11-02/e_commerce_platform_laptop/issues/8), TV5 xác nhận trang nào đã dùng ID thật | Chưa mở quản trị hàng và kho trong #7. Đánh giá công khai cần cả nguồn catalog thật và review thật |
| Có thêm `cart,voucher,checkout` | TV2 phối hợp [#9](https://github.com/VanChien11-02/e_commerce_platform_laptop/issues/9) với catalog, đơn và phương thức thanh toán tương ứng | Không mở giỏ hoặc checkout chỉ bằng cờ |
| Có thêm `payment` | TV4 nối QR và đối soát trong [#11](https://github.com/VanChien11-02/e_commerce_platform_laptop/issues/11) | Không dẫn từ đơn thật sang trang thanh toán mẫu |

TV3 kiểm thử [#10](https://github.com/VanChien11-02/e_commerce_platform_laptop/issues/10) với hai cấu hình có order. Không phải đợi checkout để thử bằng dữ liệu đơn riêng. Mỗi PR sau thay điều kiện mở của đúng tính năng, kèm test bảo đảm trang không truy cập kho mẫu bằng ID thật.

## 7.1 · Quy ước cấu hình và chế độ demo

**File** — Sửa `compose.yaml`, `.env.example`, `frontend/.env.example`, `src/shared/api/featureFlags.ts`. Tạo `src/shared/api/featureFlags.test.ts`. Giữ giao diện `isModuleMockEnabled(module: FeatureModule): boolean` cho các API hiện tại.

- [x] Viết test cho hàm mới `configuredModules(raw: string | undefined, legacy?: string): Set<string>`. Thử thêm khoảng trắng, tên viết hoa, tên trùng, cấu hình chỉ có order và cờ cũ. Gọi hàm với đối số tường minh để test giá trị thiếu độc lập với môi trường chạy.

```ts
import { expect, it } from 'vitest'
import { configuredModules } from './featureFlags'

it('phân biệt mặc định, demo và cấu hình từng phần', () => {
  expect(configuredModules(undefined)).toEqual(new Set(['auth', 'user']))
  expect(configuredModules('')).toEqual(new Set())
  expect(configuredModules(' User, ORDER,order ')).toEqual(new Set(['auth','user','order']))
  expect(configuredModules('order').has('auth')).toBe(true)
  expect(configuredModules('', 'false').has('order')).toBe(true)
})
```

- [x] Trong `frontend`, chạy `npm test -- src/shared/api/featureFlags.test.ts`. Xác nhận lỗi thiếu hàm trước khi triển khai.
- [x] Chuyển danh sách mười module đang có thành hằng `allModules`. Duy trì `VITE_USE_MOCK=false` cho cấu hình cũ, nhưng các màn hình chưa nối vẫn bị chặn ở 7.2. Đề xuất mọi cấu hình khác rỗng đều dùng danh tính thật để không ghép tài khoản mẫu với order thật. Tên lạ không mở thêm trang. Ghi rõ thay đổi này cho người từng dùng `order` riêng.

```ts
const allModules: FeatureModule[] = [
  'auth','user','catalog','cart','voucher','checkout','order','review','payment','inventory',
]
export function configuredModules(raw: string | undefined, legacy?: string): Set<string> {
  if (legacy === 'false') return new Set(allModules)
  if (raw?.trim() === '') return new Set()
  const selected = new Set((raw ?? '').toLowerCase().split(',').map(s => s.trim()))
  return new Set(['auth','user', ...allModules.filter(m => selected.has(m))])
}
export function isModuleMockEnabled(module: FeatureModule): boolean {
  const env = import.meta.env
  return !configuredModules(env.VITE_REAL_MODULES, env.VITE_USE_MOCK).has(module)
}
```

- [x] Đặt `VITE_REAL_MODULES: "${VITE_REAL_MODULES-auth,user}"` trong service frontend và `VITE_REAL_MODULES=auth,user` trong cả hai file mẫu. Giữ `MAIL_ENABLED` và mọi bí mật ở backend.
- [x] Chạy lại test trên cùng `src/features/auth/passwordReset.test.tsx`, `src/features/user/api.test.ts`, `src/features/order/api.test.ts`. Thử cấu hình Compose trên môi trường riêng với biến thiếu, rỗng, `auth,user,order`. Chỉ đọc giá trị cờ frontend, không in cấu hình chứa bí mật.

```powershell
docker compose config --format json | ConvertFrom-Json | ForEach-Object { '[' + $_.services.frontend.environment.VITE_REAL_MODULES + ']' }
```

- [x] Compose cho kết quả `[auth,user]`, `[]`, `[auth,user,order]`. Đã commit `5534357`.

### Kết quả 7.1

- Sáu ca mới thất bại trước khi bổ sung `configuredModules`. Sau khi sửa, 21/21 ca liên quan và 102/102 ca toàn frontend đạt. TypeScript và Vite build thành công. Gói JS chính 743,82 kB sau minify, vượt ngưỡng cảnh báo 500 kB.
- Kiểm tra `docker compose config` với ba file môi trường riêng. Khi render trang đăng nhập qua Vite SSR với hook xác thực giả lập, liên kết quên mật khẩu xuất hiện ở mặc định và khi có thêm order, ẩn ở demo.
- Docker Engine chưa chạy ở lần kiểm tra này. Chưa xác minh container thực tế, gửi SMTP hay truy cập đơn hàng qua UI. Kiểm tra lại các luồng này ở 7.4 sau khi hoàn tất router và menu.

## 7.2 · Quy tắc mở tính năng và bảo vệ URL

**File** — Tạo `src/shared/auth/moduleAccess.ts`, `src/shared/auth/moduleAccess.test.ts`, `src/app/routes.test.tsx`. Sửa `src/shared/auth/RouteGuards.tsx`, `src/app/routes.tsx` và `src/features/{cart,checkout,order,review,payment}/routes.tsx`. Dùng lại `src/shared/auth/routeAccess.ts` và test phân quyền hiện có.

- [x] Viết test cho `canOpen(feature: AccessFeature, modules?: ReadonlySet<string>): boolean`. Tập rỗng đại diện demo. Luôn truyền tập đã chuẩn hóa của 7.1 trong ứng dụng.

```ts
import { expect, it } from 'vitest'
import { canOpen } from './moduleAccess'
import { configuredModules } from '../api/featureFlags'

it('tách quyền vào đơn, đánh giá và thanh toán', () => {
  const orders = configuredModules('auth,user,order')
  expect(canOpen('orders', orders)).toBe(true)
  expect(canOpen('orderReview', orders)).toBe(false)
  expect(canOpen('orderReview', configuredModules('review'))).toBe(false)
  expect(canOpen('orderReview', configuredModules('order,review'))).toBe(true)
  expect(canOpen('productReviews', configuredModules('review,catalog'))).toBe(false)
  expect(canOpen('payment', configuredModules('', 'false'))).toBe(false)
  expect(canOpen('cart', configuredModules(''))).toBe(true)
})
```

- [x] Chạy `npm test -- src/shared/auth/moduleAccess.test.ts src/shared/auth/routeAccess.test.ts` trong frontend. Xác nhận test mới thất bại vì thiếu quy tắc. Tạo hàm tập trung, nêu rõ các tính năng chỉ có bản demo ở mốc #7.

```ts
import { configuredModules } from '../api/featureFlags'

export type AccessFeature = 'users' | 'orders' | 'orderReview' | 'productReviews'
  | 'payment' | 'cart' | 'checkout' | 'productsAdmin' | 'inventory' | 'voucher' | 'dashboard'

export function canOpen(feature: AccessFeature, modules: ReadonlySet<string> =
  configuredModules(import.meta.env.VITE_REAL_MODULES, import.meta.env.VITE_USE_MOCK)): boolean {
  if (modules.size === 0) return true
  if (!modules.has('auth') || !modules.has('user')) return false
  switch (feature) {
    case 'users': return true
    case 'orders': return modules.has('order')
    case 'orderReview': return modules.has('order') && modules.has('review')
    default: return false
  }
}
```

- [x] Giữ thứ tự kiểm tra phiên → vai trò → khả năng mở tính năng → render. Khách chưa đăng nhập về login kèm đường dẫn nội bộ. Sai vai trò giữ giao diện 403. Đúng vai trò nhưng thiếu module hiển thị thông báo chưa khả dụng và đường quay lại, không render trang con hoặc gọi API. Không thay hành vi `RequireAuth` của hồ sơ.
- [x] Thêm prop bắt buộc `feature: AccessFeature` cho `RequireCustomer`. Thay nhánh chặn mọi CUSTOMER khi auth thật bằng kiểm tra feature trong Guard sau khi đã xét vai trò. Khai báo `feature?: AccessFeature` ở Guard, dùng `Props & { feature: AccessFeature }` ở RequireCustomer và chuyển tiếp qua `{...props}`. Gắn `orders` cho cả hai route đơn, `orderReview` cho đánh giá, `payment` cho QR, `cart` và `checkout` cho hai trang tương ứng.

```tsx
// Ví dụ trong features/order/routes.tsx
<RequireCustomer feature="orders"><OrdersPage /></RequireCustomer>
// Trong Guard sau khi đã xử lý WAIT, REDIRECT_LOGIN và FORBIDDEN
if (feature && !canOpen(feature)) {
  return <p role="status">Chức năng chưa khả dụng. <Link to="/">Về cửa hàng</Link></p>
}
```

- [x] Trong `moduleAccess.ts` dùng chung bản đồ dưới đây cho router admin và menu. Bọc phần tử admin sau `RequireAdmin` bằng component đọc `canOpen` tại lúc render. Với URL admin chưa khai báo, chặn mặc định. Riêng `/admin` giữ dashboard ở demo, chuyển đến `/admin/users` ở chế độ thật. Không chuyển hướng `/admin/orders` nếu đã bật order.

```ts
export const adminFeature: Partial<Record<string, AccessFeature>> = {
  '/admin': 'dashboard', '/admin/users': 'users', '/admin/orders': 'orders',
  '/admin/payments': 'payment', '/admin/products': 'productsAdmin',
  '/admin/inventory': 'inventory', '/admin/suppliers': 'inventory',
  '/admin/vouchers': 'voucher',
}
export function adminPageEnabled(path: string): boolean {
  const feature = adminFeature[path]
  return !!feature && canOpen(feature)
}
```

- [x] Tạo test router với `MemoryRouter`, `useRoutes`, `renderToStaticMarkup` như `src/features/auth/passwordReset.test.tsx`. Giả lập layout bằng Outlet để kiểm tra đúng trang đích. Sau đó thêm các vai trò và đường dẫn bên dưới.

```tsx
import { afterEach, expect, it, vi } from 'vitest'
import { renderToStaticMarkup } from 'react-dom/server'
import { MemoryRouter, Outlet, useRoutes } from 'react-router-dom'
import { routes } from './routes'

const identity = vi.hoisted(() => ({ role: 'CUSTOMER', initializing: false }))
vi.mock('../shared/auth/AuthContext', () => ({ useAuth: () => identity }))
vi.mock('../layouts/StoreLayout', () => ({ StoreLayout: () => <Outlet /> }))
vi.mock('../layouts/AdminLayout', () => ({ AdminLayout: () => <Outlet /> }))
vi.mock('../features/order/pages/OrdersPage', () => ({ OrdersPage: () => <p>ORDER_LIST</p> }))
vi.mock('../features/order/pages/AdminOrdersPage', () => ({ AdminOrdersPage: () => <p>ADMIN_LIST</p> }))
function Tree() { return useRoutes(routes) }
function visit(path: string) {
  return renderToStaticMarkup(<MemoryRouter initialEntries={[path]}><Tree /></MemoryRouter>)
}
afterEach(() => { vi.unstubAllEnvs(); identity.role = 'CUSTOMER' })
it('chỉ render danh sách đơn khi đúng vai trò và module', () => {
  vi.stubEnv('VITE_USE_MOCK', 'true')
  vi.stubEnv('VITE_REAL_MODULES', 'auth,user')
  expect(visit('/orders')).toContain('Chức năng chưa khả dụng')
  vi.stubEnv('VITE_REAL_MODULES', 'auth,user,order')
  expect(visit('/orders')).toContain('ORDER_LIST')
  expect(visit('/admin/orders')).toContain('403')
  identity.role = 'ADMIN'
  expect(visit('/admin/orders')).toContain('ADMIN_LIST')
  expect(visit('/orders')).toContain('403')
})
```

- [x] Trong frontend chạy `npm test -- src/shared/auth/routeAccess.test.ts src/shared/auth/moduleAccess.test.ts src/app/routes.test.tsx`. Kiểm tra thêm admin khi tắt order, đường dẫn chi tiết, QR và review khi tắt phụ thuộc. Trên trình duyệt thử reload, phiên đang phục hồi, điều hướng về URL nội bộ sau đăng nhập và truy cập sai vai trò. SSR không chạy hiệu ứng chuyển hướng.
- [x] Đã commit `9239992` — `feat(tv1): kiểm tra quyền và module riêng cho từng route`.

### Kết quả 7.2

- Trước khi sửa, 14/16 ca router mới thất bại. Sau khi sửa, 33/33 ca tập trung, 131/131 ca toàn frontend và kiểm tra TypeScript đạt. Vite build thành công với cấu hình mặc định, thêm order, thêm order và review, và demo. Vẫn có cảnh báo gói JS trên 500 kB.
- Trên Chromium với phản hồi API giả lập, khách chờ khôi phục phiên, đăng nhập rồi trở về đúng `/orders?tab=mine` và tải lại được trang. Bật order mở danh sách và chi tiết cho khách, `/admin/orders` cho admin. Chỉ bật order chưa mở đánh giá. Bật thêm review cho phép vào trang đánh giá theo đơn.
- Sai vai trò hiển thị 403. Đúng vai trò nhưng thiếu module hiển thị thông báo chưa khả dụng và không gửi yêu cầu nghiệp vụ của trang bị chặn. Đã kiểm tra hồ sơ, chuyển hướng `/admin`, URL quản trị lạ và giữ dashboard demo. Đây là kiểm thử điều hướng frontend. Nghiệm thu quyền sở hữu dữ liệu trên backend thật thuộc 7.4.

## 7.3 · Đồng bộ menu và liên kết bên trong trang

**File** — Sửa `src/layouts/StoreLayout.tsx`, `src/layouts/AdminLayout.tsx`, `src/features/order/pages/{OrdersPage,OrderDetailPage,AdminOrdersPage}.tsx` và `src/features/catalog/pages/ProductDetailPage.tsx`. Thêm `src/layouts/moduleNavigation.test.tsx`. Dùng `canOpen` và `adminPageEnabled` của 7.2.

- [x] Viết test render layout thật, giả lập `useAuth`, `useToast` và đồng hồ nếu cần. Trong file test riêng dùng đoạn sau làm ca đầu, chạy `npm test -- src/layouts/moduleNavigation.test.tsx` để thấy thiếu mục đơn hoặc còn liên kết QR.

```tsx
import { afterEach, expect, it, vi } from 'vitest'
import { renderToStaticMarkup } from 'react-dom/server'
import { MemoryRouter } from 'react-router-dom'
import { AdminLayout } from './AdminLayout'

vi.mock('./DemoControlBar', () => ({ DemoControlBar: () => null }))
vi.mock('../shared/auth/AuthContext', () => ({
  useAuth: () => ({ user: { id: 9, role: 'ADMIN', fullName: 'Admin' }, role: 'ADMIN' }),
}))
afterEach(() => vi.unstubAllEnvs())
it('hiển thị đúng các trang quản trị đã mở', () => {
  vi.stubEnv('VITE_USE_MOCK', 'true')
  vi.stubEnv('VITE_REAL_MODULES', 'auth,user,order')
  const html = renderToStaticMarkup(<MemoryRouter><AdminLayout /></MemoryRouter>)
  expect(html).toContain('href="/admin/orders"')
  expect(html).toContain('href="/admin/users"')
  expect(html).not.toContain('href="/admin/payments"')
})
```

- [x] Tách biến `shopping` đang điều khiển cả liên kết đơn và giỏ. Lọc thanh điều hướng, menu di động, footer, biểu tượng và đường tắt theo cùng quy tắc. Giữ riêng nhánh đếm số lượng demo. Kiểm tra truy cập admin từ cửa hàng. Giữ thông tin về trạng thái thanh toán trên đơn dù trang QR chưa mở.

```tsx
const showOrders = user?.role === 'CUSTOMER' && canOpen('orders')
const showCart = user?.role !== 'ADMIN' && canOpen('cart')
const demoCart = showCart && isModuleMockEnabled('auth')
const cartCount = demoCart && user
  ? mockStore.getCart(user.id).reduce((sum, item) => sum + item.quantity, 0)
  : 0
// AdminLayout
const visibleNav = ADMIN_NAV.filter(item => adminPageEnabled(item.to))
```

- [x] Trên ba trang đơn, thêm điều kiện `canOpen('payment')` vào liên kết QR khách và đối soát admin. Thêm `canOpen('orderReview')` bên cạnh điều kiện đơn đủ quyền đánh giá đang có. Không đổi điều kiện hủy, xử lý đơn hoặc tính bảo hành.
- [x] Trên chi tiết sản phẩm mẫu, giữ chặn thêm giỏ cả lúc render lẫn trong handler. Chặn mount khối đánh giá nếu chưa có nguồn tương thích. Hiển thị chỉ dẫn dữ liệu mẫu chỉ xem khi dùng tài khoản thật. TV5 sẽ đổi điều kiện nguồn khi #8 có dữ liệu thật.

```tsx
{canOpen('productReviews') && <ProductReviewsSection productId={product.id} />}
```

- [x] Chạy lại test layout, router và `npm run build`. Kiểm tra với khách thật cả desktop lẫn mobile. Xem Network khi mở sản phẩm mẫu với `auth,user,order,review`, phải không có GET reviews hoặc summary cho ID mẫu. Thử URL trực tiếp và xác nhận không mount component bị khóa. Đăng xuất, đổi người dùng, kiểm tra cache đơn trước bị xóa.
- [x] Đã commit `33f92cc` — `fix(tv1): đồng bộ menu và thao tác theo quyền và module đang mở`.

### Kết quả 7.3

- Trước khi sửa, 10/11 ca mới thất bại. Sau khi sửa, 27/27 ca về menu và route, 142/142 ca frontend, TypeScript và build đều đạt. Gói JS chính 745,75 kB sau minify, vẫn có cảnh báo vượt 500 kB.
- Chromium chạy 7 kịch bản với Vite preview, bản sao Spring Boot và PostgreSQL 18 tạm. Dữ liệu gồm hai khách, một admin, một đơn QR đang chờ và một đơn COD đã giao. Các đơn được tạo trực tiếp trong DB thử để kiểm tra giao diện. Không gọi SMTP hoặc thực hiện giao dịch thanh toán.
- Với `auth,user,order,review`, khách và admin mở đúng trang từ menu ở chiều rộng 1366 và 375 px. Khách vào được đánh giá từ đơn đã giao. Trang laptop mẫu chỉ cho xem, không phát sinh request đọc đánh giá hoặc thống kê theo ID mẫu. Đơn QR vẫn có trạng thái thanh toán nhưng không có liên kết sang trang QR mẫu.
- Đăng xuất khách A rồi đăng nhập khách B ngay trong cùng tab không làm lộ đơn cũ. B không xem được chi tiết đơn của A. Đường dẫn thanh toán bị chặn trước khi gọi API nghiệp vụ. Ở 390 px, cấu hình chỉ thêm order ẩn đánh giá, mặc định ẩn đơn, demo vẫn có giỏ và đánh giá mẫu.
- Dữ liệu tạm đã được dọn. Kiểm tra Docker, OTP qua SMTP thử và ngưng tài khoản thuộc 7.4.

## 7.4 · Nghiệm thu và bàn giao

Kết quả trên Docker và ảnh giao diện được lưu trong [biên bản nghiệm thu #7](../../tv1-user-auth/NGHIEM-THU.md#nghiệm-thu-docker-cho-issue-7). Theo dõi kết quả GitHub Actions trên PR. Không tự merge.

**File** — Đối chiếu `.github/workflows/ci.yml`, `backend/src/test/java/com/laptopstore/` và `docs/tv1-user-auth/NGHIEM-THU.md`. Sửa hướng dẫn tại `docs/DOCKER.md`, `docs/KHOI-DONG-DU-AN.md`, `docs/HUONG-DAN-TICH-HOP-API-FRONTEND.md`, `docs/TRIEN-KHAI-FRONTEND-TV1.md`, `docs/tv1-user-auth/README.md` và bổ sung kết quả mới vào biên bản, giữ lịch sử cũ. Đối chiếu `docs/tv1-user-auth/PHOI-HOP.md` và `docs/tv1-user-auth/TRIEN-KHAI.md` để tránh hướng dẫn ngược.

- [x] Dùng project Compose thử với tên, cổng và volume riêng. Chỉ dùng mailbox giả lập hỗ trợ xác thực và STARTTLS, tài khoản thử và khóa thử riêng. Không kế thừa Gmail hoặc DB cá nhân. Với mỗi cấu hình, tạo lại frontend, xác minh cờ mà container nhận, tải mới trang rồi đi theo ma trận. Nếu source được mount, vẫn cần tạo lại container khi đổi biến.

```powershell
# Trong shell riêng, COMPOSE_ENV_FILES trỏ tới file chỉ chứa cấu hình thử với các cổng khác dự án cá nhân
$env:COMPOSE_PROJECT_NAME = 'laptop-issue7-test'
if (-not $env:COMPOSE_ENV_FILES) { throw 'Cần chỉ định file môi trường thử riêng' }
docker compose up -d --build --wait
docker compose up -d --no-deps --force-recreate --wait frontend
docker compose exec -T frontend printenv VITE_REAL_MODULES
docker compose exec -T frontend npm test
docker compose exec -T frontend npm run build
```

- [x] Trên DB dành riêng cho test có tên `laptop_store_test`, chạy theo CI. Chỉ chạy lệnh dưới khi backend test đã có kết nối `TEST_DB_URL`, `TEST_DB_USERNAME`, `TEST_DB_PASSWORD` đến DB đó. Không dùng schema của app. Không bỏ cơ chế kiểm tra URL của dự án.

```powershell
docker compose exec -T -e TEST_DB_URL -e TEST_DB_USERNAME -e TEST_DB_PASSWORD backend mvn -B -ntp -Pintegration verify
```

| Ca | Bằng chứng cần ghi |
|---|---|
| Tài khoản thật | Đăng ký, đăng nhập, tải lại, sửa hồ sơ, đăng xuất. Người chưa đăng nhập vào URL đơn được chuyển về login rồi quay lại đúng đường dẫn khi có quyền. |
| OTP | Thử nhập email, xác thực mã nhận tại SMTP thử, đặt mật khẩu khác và đăng nhập lại. Mã và quyền reset không dùng lại, phiên cũ mất hiệu lực. Khi tắt mail, POST hợp lệ trả 503, không báo gửi thành công. Demo ẩn liên kết. Đối chiếu `PasswordResetIT`. |
| Ngưng khách hợp lệ | Admin thao tác trên khách thử không có đơn dở dang hoặc khoản chờ hoàn. Phiên cũ bị thu hồi. Khôi phục không làm sống lại phiên cũ. Đối chiếu `AdminUsersIT`. |
| Còn đơn đang xử lý | 409 `USER_HAS_PENDING_ORDERS`, tài khoản và phiên còn nguyên. Thử dữ liệu của `OrderAccountClosureIT` và kiểm tra thông báo trên UI. |
| Chỉ còn khoản chờ hoàn | 409 `USER_HAS_PENDING_REFUND`, tài khoản và phiên còn nguyên. Sau khi hoàn xong thử lại. Đối chiếu `AccountClosureConcurrencyIT`. |
| Phân quyền và nguồn dữ liệu | Kiểm tra cả menu lẫn URL, khách A không xem đơn khách B, khách không vào quản trị, admin không mua hàng. Không có request sang module bị khóa. Demo vẫn mua thử bằng dữ liệu mẫu. |

- [x] Tổng hợp kết quả theo từng cấu hình và ghi riêng ca chưa chạy hoặc bị chặn. Không dùng số liệu CI cũ như kết quả #7. Kiểm tra `git diff --check`, `git status --short` và danh sách file trước commit. Commit đề xuất `docs(tv1): hướng dẫn cấu hình và nghiệm thu issue 7`.
- [x] Chuẩn bị một PR về main với `Closes #7`, cấu hình dành cho #8–#11, giới hạn và ảnh trên dữ liệu thử. Việc phê duyệt và merge do nhóm quyết định. Nếu cần quay về demo, đặt cờ rỗng tường minh rồi tạo lại riêng frontend, giữ nguyên PostgreSQL.
