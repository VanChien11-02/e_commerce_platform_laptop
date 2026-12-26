# Hướng dẫn chỉnh sửa UI & tích hợp API Frontend cho TV2–TV5

Tài liệu dành cho **TV2, TV3, TV4, TV5** để tiếp nhận khung frontend từ TV1, điều chỉnh nghiệp vụ giao diện thuộc phần mình và chuyển dần từ dữ liệu mẫu (`mockStore`) sang API Spring Boot thật mà không gây xung đột code.

**Đối chiếu thêm:** [Triển khai Frontend TV1](./TRIEN-KHAI-FRONTEND-TV1.md) · [Phân công 5 thành viên](./PHAN-CONG-THANH-VIEN.md) · [Thiết kế 18 bảng](./THIET-KE-DATABASE.md)

---

## 1. Phân vùng thư mục theo thành viên

Mỗi thành viên có thể chủ động chỉnh sửa trong thư mục nghiệp vụ của mình trong `frontend/src/features/`:

| Thành viên | Thư mục chủ động sửa | Component ghép trên màn hình dùng chung |
|---|---|---|
| **TV1** | `layouts/`, `shared/`, `styles/`, `app/`, `features/auth/`, `features/user/` | Điều phối toàn bộ phần dùng chung & review PR đụng `shared/` |
| **TV2** | `features/cart/`, `features/voucher/`, `features/checkout/` | `VoucherInput` (nhúng trong `CheckoutPage`) |
| **TV3** | `features/order/`, `features/review/` | `ProductReviewsSection` (nhúng trong `ProductDetailPage`), `WarrantyCard`, `OrderActionButtons` |
| **TV4** | `features/payment/` | `QrPaymentPanel`, `BankMatchModal`, `RefundModal` |
| **TV5** | `features/catalog/`, `features/inventory/` | `VariantSelector`, `FilterBar`, `ProductCard`, `StockImportModal`, `StockAdjustModal` |

**Lưu ý tránh xung đột Git:**
- Nếu cần đổi bố cục chung (`StoreLayout`, `AdminLayout`), bộ UI trong `shared/ui/`, router tổng (`app/routes.tsx`) hoặc cơ chế JWT (`AuthContext`, `httpClient.ts`), trao đổi trước với TV1.
- Trên các màn hình ghép liên module (vd: `ProductDetailPage.tsx` chứa `VariantSelector` của TV5 và `ProductReviewsSection` của TV3), ưu tiên sửa bên trong file component con của mình.

---

## 2. Cơ chế Mock-First Service Adapter (`featureFlags.ts`)

Hiện tại ứng dụng chạy mặc định bằng `src/shared/mock/mockStore.ts` để cả nhóm có thể bấm thử toàn bộ hành trình ngay khi chưa có backend.

- Cờ bật/tắt nằm tại [frontend/src/shared/api/featureFlags.ts](../frontend/src/shared/api/featureFlags.ts).
- Để bật API thật cho từng module trên máy cá nhân, tạo file `frontend/.env.local` (Git bỏ qua file này):

```env
# Bật API thật cho các module đã hoàn thiện backend (theo thứ tự phụ thuộc)
VITE_REAL_MODULES=auth,user,catalog,inventory

# Hoặc chuyển toàn bộ frontend sang API thật
# VITE_USE_MOCK=false
```

**Thứ tự bật API thật bắt buộc (không pha trộn ID giữa PostgreSQL và `mockStore`):**
1. `auth` + `user` (JWT thật cho `/api/v1/admin/**` và các endpoint yêu cầu đăng nhập)
2. `catalog` + `inventory` (dữ liệu `products`, `product_variants`, `sku_inventory` thật)
3. `cart` + `voucher`
4. `checkout` + `order` + `payment` + `review`

---

## 3. Quy trình 3 bước để nối API Spring Boot thật cho module của bạn

### Bước 1: Kiểm tra kiểu dữ liệu & hợp đồng lỗi
- Mọi lời gọi API thật đi qua [httpClient.ts](../frontend/src/shared/api/httpClient.ts) (đã gắn sẵn `baseURL: '/api/v1'` và header `Authorization: Bearer <token>`).
- Backend nên trả lỗi JSON theo cấu trúc `ApiError` mà `normalizeApiError(err)` đang đọc:

```json
{
  "status": 409,
  "code": "STOCK_UNAVAILABLE",
  "message": "SKU A32 không đủ tồn khả dụng.",
  "fieldErrors": {}
}
```

### Bước 2: Cập nhật nhánh gọi `httpClient` trong `features/<module>/api.ts`
Mỗi module đã có sẵn các hàm thao tác trong `features/<module>/api.ts` với cấu trúc:

```ts
if (isModuleMockEnabled('<module>')) {
  return mockStore.<method>(...)
}
const res = await httpClient.post<...>('/endpoint-that', payload)
return res.data
```

Chỉnh lại đường dẫn REST và kiểu request/response ở nhánh `httpClient` cho khớp controller Spring Boot bạn vừa viết.

### Bước 3: Chuyển phần đọc dữ liệu trên trang sang TanStack Query (`useQuery`)
Ở giai đoạn demo mock, các trang đang đọc đồng bộ trực tiếp từ `mockStore` (qua `useStoreVersion()`) để phản hồi tức thời. Khi bật `VITE_REAL_MODULES` cho module của bạn:
- Chuyển lời gọi đọc trong `features/<module>/pages/*.tsx` sang `useQuery` gọi các hàm đọc trong `features/<module>/api.ts` (ví dụ `fetchCatalogProducts`, `fetchProductDetail`, `fetchCart`, `fetchProductReviews`, `listAdminUsers`...).
- Sau khi `useMutation` thành công, gọi `queryClient.invalidateQueries(...)` cho các `queryKey` liên quan (ví dụ đặt đơn xong thì làm mới `['cart']`, `['orders']`, `['catalog']`, `['inventory']`).

---

## 4. Thử xác thực và hồ sơ thật qua Vite sau Task 06

Có thể thử `POST /api/v1/auth/register` (201), `POST /api/v1/auth/login` (200), `POST /api/v1/auth/refresh` (200), `POST /api/v1/auth/logout` (204), `GET /api/v1/users/me` (200) và hai PUT bên dưới từ một trang cùng origin qua proxy Vite. Giao diện và các module chưa tích hợp vẫn dùng mock. React chưa tự refresh cho đến Task 08.

### Chạy cục bộ và tạo dữ liệu thử

Compose mặc định dùng profile `dev`, tự sinh cặp khóa RS256 trong bộ nhớ và không tạo tài khoản. Khi chạy backend trực tiếp, đặt các biến trong [backend/.env.example](../backend/.env.example) vào môi trường tiến trình. Spring Boot không tự nạp tệp `.env`. Sau khi khởi động lại với khóa tạm, JWT cũ mất hiệu lực. Nếu cookie và phiên còn hạn, có thể gọi refresh để nhận JWT mới.

Để dùng bộ dữ liệu thử, đặt `SPRING_PROFILES_ACTIVE=dev,demo` cùng ba biến mật khẩu sau trong môi trường của terminal trước khi chạy `docker compose up -d --build`. Chọn ba giá trị ngẫu nhiên khác nhau, mỗi giá trị ít nhất 8 ký tự Unicode và tối đa 72 byte UTF-8. Không ghi mật khẩu, khóa hay token vào Git, log hoặc ảnh chụp.

| Email | Vai trò | Biến môi trường |
|---|---|---|
| customer-a@example.test | CUSTOMER | `DEMO_CUSTOMER_A_PASSWORD` |
| customer-b@example.test | CUSTOMER | `DEMO_CUSTOMER_B_PASSWORD` |
| admin@example.test | ADMIN | `DEMO_ADMIN_PASSWORD` |

Initializer chỉ thêm email chưa tồn tại. Chạy lại không đổi mật khẩu, quyền hoặc trạng thái của tài khoản cũ. Tắt profile không xóa dữ liệu đã tạo. Dùng database cục bộ riêng. Triển khai thực tế phải dùng profile triển khai riêng, tuyệt đối không bật `dev`, `demo`, `it` hoặc `test`. Cấu hình `JWT_PRIVATE_KEY_PATH` (PKCS#8 PEM), `JWT_PUBLIC_KEY_PATH` (X.509 PEM) trỏ tới cùng cặp RSA từ 2048 bit trên máy chạy backend. Đặt `JWT_ISSUER` và `JWT_AUDIENCE` riêng theo môi trường.

### Đăng nhập và lấy hồ sơ

Ví dụ TypeScript dưới đây chỉ giữ token trong bộ nhớ hàm. Gọi `GET /api/v1/health` để trình duyệt nhận cookie `XSRF-TOKEN`. Mọi yêu cầu ghi, kể cả khi đã có Bearer, đều cần header `X-XSRF-TOKEN` lấy từ cookie mới nhất. Đăng nhập, đăng ký, đổi mật khẩu và đăng xuất thành công sẽ thay cookie này. Refresh giữ nguyên CSRF. Bỏ header `Authorization` trên cả bốn POST auth để JWT cũ không chặn yêu cầu.

```ts
async function loginAndReadProfile(email: string, password: string) {
  const health = await fetch('/api/v1/health', { credentials: 'same-origin' })
  if (!health.ok) throw new Error('Không khởi tạo được CSRF')
  const csrf = document.cookie.split('; ').find(c => c.startsWith('XSRF-TOKEN='))?.split('=')[1]
  if (!csrf) throw new Error('Thiếu cookie CSRF')
  const login = await fetch('/api/v1/auth/login', {
    method: 'POST',
    credentials: 'same-origin',
    headers: { 'Content-Type': 'application/json', 'X-XSRF-TOKEN': decodeURIComponent(csrf) },
    body: JSON.stringify({ email, password })
  })
  if (!login.ok) throw await login.json()
  const { accessToken } = await login.json()
  const me = await fetch('/api/v1/users/me', {
    headers: { Authorization: `Bearer ${accessToken}` }
  })
  if (!me.ok) throw await me.json()
  return me.json()
}
```

Đăng ký gửi thêm `fullName`, `phone` (9–20 chữ số) và `address` tùy chọn. Không gửi `role`, `id`, `deletedAt` hay `confirmPassword`. Đăng ký, đăng nhập và refresh trả `{ accessToken, tokenType, expiresIn, user }` với `Cache-Control: no-store`. `expiresIn` tính bằng giây, tối đa 900 và giới hạn bởi hạn phiên. Hồ sơ `user` có cùng cấu trúc như `GET /users/me`. Chỉ giữ access token trong bộ nhớ. Không lưu token thật trong Web Storage.

### Cập nhật hồ sơ và đổi mật khẩu

CUSTOMER và ADMIN đều có thể cập nhật tài khoản của mình. Gửi JSON với `Content-Type: application/json`, `Authorization: Bearer <accessToken>` và `X-XSRF-TOKEN` mới nhất. Server xác định người dùng từ Bearer và từ chối trường JSON ngoài danh sách, kể cả `id`, `userId`, `email`, `role` và `confirmPassword`.

| PUT | Nội dung JSON | Khi thành công |
|---|---|---|
| `/api/v1/users/me` | `fullName` là chuỗi còn ký tự sau khi bỏ khoảng trắng ở hai đầu. `phone` là chuỗi 9–20 chữ số. Gửi `address` dạng chuỗi để lưu, gửi `null` hoặc bỏ trường để xóa địa chỉ mặc định. | 200 với hồ sơ như `GET /api/v1/users/me`. Dùng kết quả để cập nhật giao diện. Địa chỉ giao hàng của đơn đã tạo giữ nguyên. |
| `/api/v1/users/me/password` | `currentPassword` và `newPassword` là chuỗi. Mật khẩu mới theo quy tắc đăng ký, tối thiểu 8 ký tự Unicode (đếm theo code point) và tối đa 72 byte UTF-8. Không áp dụng độ dài tối thiểu này khi đăng nhập hay kiểm tra mật khẩu hiện tại. Giữ nguyên khoảng trắng của cả hai mật khẩu. | 204 không có body. Bỏ qua `response.json()`. Server thu hồi mọi phiên của tài khoản, xóa cookie refresh và cấp cookie CSRF mới. |

Sau 204 đổi mật khẩu, xóa access token và dữ liệu riêng tư trong bộ nhớ, bỏ qua kết quả refresh cũ về trễ và chuyển đến trang đăng nhập. Không tự refresh. Khi thử bằng hai hồ sơ trình duyệt của cùng tài khoản, cả hai JWT cũ phải nhận 401 `SESSION_REVOKED` trên `GET /api/v1/users/me` và cả hai phiên đều không refresh được. Phiên của người khác vẫn dùng được.

### Đổi token và đăng xuất phiên hiện tại

Trình duyệt tự quản lý cookie `REFRESH_TOKEN` với `HttpOnly`, `Path=/api/v1/auth`, `SameSite=Strict` cho triển khai cùng site. `Max-Age` là số giây còn lại của phiên 7 ngày tính từ lúc đăng ký hoặc đăng nhập. Backend bật `Secure` khi nhận diện HTTPS qua `request.isSecure()`. HTTP chỉ dùng để thử cục bộ. Với TLS kết thúc tại proxy, cần cấu hình backend nhận đúng giao thức từ proxy tin cậy, loại bỏ header chuyển tiếp do client tự đặt và kiểm tra `Secure` trên trình duyệt.

Sau khi đã lấy CSRF, gửi POST không body ngay cả khi access token hết hạn. Không in phản hồi chứa token ra console.

```ts
async function updateSession(action: 'refresh' | 'logout') {
  const csrf = document.cookie.split('; ').find(c => c.startsWith('XSRF-TOKEN='))?.split('=')[1]
  if (!csrf) throw new Error('Thiếu cookie CSRF')
  const response = await fetch('/api/v1/auth/' + action, {
    method: 'POST',
    credentials: 'same-origin',
    headers: { 'X-XSRF-TOKEN': decodeURIComponent(csrf) }
  })
  if (!response.ok) throw await response.json()
  if (response.status === 204) return
  return response.json()
}
```

Refresh thay cookie và JWT, giữ nguyên `sid` và hạn phiên. Dùng lại token đã đổi khiến server thu hồi phiên đó. Logout thu hồi phiên của cookie hiện tại và xóa cookie cùng tên, cùng path. Gọi lại vẫn nhận 204. Để kiểm thử hai phiên của cùng tài khoản, dùng hai hồ sơ trình duyệt riêng. Đăng xuất ở hồ sơ thứ nhất rồi thử gọi `me` bằng JWT còn hạn ở cả hai. Hồ sơ thứ nhất phải nhận 401, hồ sơ thứ hai vẫn nhận 200.

Các tab cùng origin dùng chung cookie. Hai lần refresh song song có thể buộc đăng nhập lại dù một lần nhận 200. Task 08 cần dùng chung một promise trong tab và điều phối giữa các tab. Chỉ tự refresh khi khởi tạo phiên hoặc gặp `TOKEN_EXPIRED`. Thử lại yêu cầu tối đa một lần sau lỗi xác thực trước controller. Không tự gửi lại thao tác ghi sau timeout hoặc lỗi mạng, không refresh khi gặp 403. Khi đăng xuất hoặc đổi tài khoản, xóa cache riêng tư và bỏ qua kết quả refresh cũ về trễ.

| HTTP | Mã ví dụ | Xử lý |
|---|---|---|
| 400, 409 | `VALIDATION_ERROR`, `EMAIL_EXISTS` | Hiển thị lỗi trường hoặc báo email đã dùng. |
| 400 | `WRONG_PASSWORD` | Báo mật khẩu hiện tại không đúng, giữ nguyên phiên đăng nhập. |
| 401 | `INVALID_CREDENTIALS` | Báo đăng nhập thất bại, không phân biệt email chưa tồn tại với tài khoản đã ngừng. |
| 401 | `TOKEN_EXPIRED` | Refresh một lần nếu còn phiên. |
| 401 | `UNAUTHENTICATED`, `INVALID_TOKEN`, `SESSION_REVOKED`, `INVALID_REFRESH_TOKEN` | Xóa danh tính trong bộ nhớ, yêu cầu đăng nhập lại. |
| 403 | `CSRF_INVALID` | Kiểm tra cookie và header, khởi tạo lại qua health trước thao tác tiếp theo. |
| 403 | `ACCESS_DENIED` | Kiểm tra vai trò. CUSTOMER không vào admin, ADMIN không checkout. Không tự thử lại. |

### Dùng danh tính đã xác thực ở backend

Tiêm `com.laptopstore.common.identity.CurrentUserProvider` qua constructor. Trong request đã bảo vệ, gọi `var current = currentUserProvider.require()`. `current.userId()` trả `Long`, `current.role()` là chuỗi `CUSTOMER` hoặc `ADMIN`, `current.sessionId()` là `UUID`. Role lấy từ PostgreSQL khi xác thực từng yêu cầu.

TV2–TV5 tự kiểm tra quyền sở hữu của từng tài nguyên. Ví dụ khi đọc đơn của tôi, lọc theo cả ID đơn và `current.userId()`. Không dùng ID người mua trong body hoặc query để quyết định quyền. Thử lại bằng khách B trên dữ liệu khách A sau khi có API nghiệp vụ. Các route phân quyền thử trong test không có trên server thật.

## 5. Danh sách endpoint `/api/v1/*` đề xuất đang chờ trong `api.ts`

Các đường dẫn dưới đây là bản nháp thống nhất ban đầu (nhóm có thể điều chỉnh khi chốt hợp đồng REST):

| Module | Endpoint đề xuất |
|---|---|
| **TV1 (`auth`, `user`)** | Sau Task 06 còn `GET /admin/users`, `GET/DELETE /admin/users/:id`, `POST /admin/users/:id/restore` |
| **TV5 (`catalog`, `inventory`)** | `GET /products`, `GET /products/:slug`, `POST/PUT /admin/products`, `POST /admin/products/:id/variants`, `PUT/PATCH /admin/variants/:id`, `POST /admin/inventory/imports`, `POST /admin/inventory/adjustments`, `POST/PUT /admin/suppliers` |
| **TV2 (`cart`, `voucher`, `checkout`)** | `GET /cart`, `PATCH/DELETE /cart/items/:id`, `POST /vouchers/preview`, `POST/PUT /admin/vouchers`, `POST /checkout/orders` |
| **TV3 (`order`, `review`)** | `POST /orders/:id/cancel`, `POST /admin/orders/:id/{confirm,ship,deliver,returning,returned}`, `GET /products/:id/reviews`, `POST /orders/:id/reviews` |
| **TV4 (`payment`)** | `POST /orders/:id/payment/report`, `POST /admin/payments/transactions`, `POST /admin/payments/orders/:id/verify`, `PATCH /admin/payments/transactions/:id/refund`, `POST /admin/payments/expire-overdue` |

---

## 6. Checklist trước khi gửi Pull Request sửa frontend

1. Kéo mới nhất từ nhánh nền (`git pull`) và chỉ sửa các file thuộc phạm vi module của mình.
2. Chạy kiểm thử và build TypeScript sạch:
   ```powershell
   Set-Location frontend
   npm.cmd test
   npm.cmd run build
   ```
3. Đính kèm ảnh chụp màn hình trước/sau (desktop và mobile nếu có thay đổi bố cục) cùng mẫu JSON request/response vào mô tả Pull Request theo `.github/pull_request_template.md`.
