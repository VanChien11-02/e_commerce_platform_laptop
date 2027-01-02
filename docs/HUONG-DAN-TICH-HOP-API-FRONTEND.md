# Hướng dẫn chỉnh sửa UI & tích hợp API Frontend cho TV2–TV5

Tài liệu dành cho **TV2, TV3, TV4, TV5** để tiếp nhận khung frontend từ TV1, điều chỉnh nghiệp vụ giao diện thuộc phần mình và chuyển dần từ dữ liệu mẫu (`mockStore`) sang API Spring Boot thật mà không gây xung đột code.

[Triển khai Frontend TV1](./TRIEN-KHAI-FRONTEND-TV1.md) · [Phân công 5 thành viên](./PHAN-CONG-THANH-VIEN.md) · [Thiết kế dữ liệu](./THIET-KE-DATABASE.md)

Để chạy [11 request Postman](postman/TV1.postman_collection.json), chuẩn bị [database thử và tài khoản riêng](tv1-user-auth/README.md) trước. Xem [đầu việc TV2–TV5](tv1-user-auth/PHOI-HOP.md) và [ma trận nghiệm thu](tv1-user-auth/NGHIEM-THU.md).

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

## 2. Cấu hình module

Đặt `VITE_REAL_MODULES` trong [`.env` cạnh compose.yaml](DOCKER.md#chọn-chế-độ-frontend) rồi tạo lại frontend. [Vite chạy trực tiếp](KHOI-DONG-DU-AN.md#3-chạy-frontend) đọc `frontend/.env.local` khi khởi động. Kiểm tra biến cùng tên trong shell rồi tải lại trang sau khi đổi cấu hình.

| Giá trị `VITE_REAL_MODULES` | Chức năng ở mốc #7 |
|---|---|
| `VITE_REAL_MODULES=` (giá trị rỗng) | Demo theo vai trò, giao dịch bằng ID mẫu, ẩn liên kết quên mật khẩu. |
| Không khai báo hoặc `auth,user` | Đăng ký, đăng nhập, khôi phục mật khẩu (cần bật mail), hồ sơ và quản lý tài khoản theo quyền. Danh mục mẫu chỉ để xem. |
| `auth,user,order` | Thêm danh sách đơn của khách, chi tiết, bảo hành và xử lý đơn cho admin. Vẫn thấy trạng thái thanh toán, chưa có liên kết QR hay đánh giá. |
| `auth,user,order,review` | Thêm đánh giá từ dòng đơn thật đủ điều kiện. Chỉ thêm `review` mà thiếu `order` không mở được trang này. |

[featureFlags.ts](../frontend/src/shared/api/featureFlags.ts) luôn thêm `auth,user` cho danh sách khác rỗng, kể cả khi chỉ ghi `order`. Tên lạ không mở thêm tính năng. Cờ cũ `VITE_USE_MOCK=false` nếu có trong Vite sẽ chọn mọi API thật kể cả khi danh sách rỗng. Bỏ cờ này trước khi thử từng cấu hình. Compose hiện chỉ truyền `VITE_REAL_MODULES` để chọn module.

[canOpen và adminPageEnabled](../frontend/src/shared/auth/moduleAccess.ts) kiểm tra trang đã tích hợp nguồn dữ liệu tương ứng chưa. Có endpoint hoặc thêm tên module vào cấu hình chưa đủ để mở trang. Ở chế độ thật, `/admin` chuyển tới `/admin/users`. Khách chưa đăng nhập vào trang riêng được đưa về đăng nhập kèm đường dẫn quay lại. Sai vai trò hiển thị 403. Đúng vai trò nhưng tính năng chưa mở thì ẩn liên kết và hiển thị “Chức năng chưa khả dụng” khi mở URL trực tiếp, không gọi API nghiệp vụ. Backend vẫn kiểm tra quyền và chủ sở hữu.

### Phối hợp sau #7

- **TV5 · #8** nối `catalog,inventory` với ID thật trước khi mở quản trị sản phẩm, kho và nhà cung cấp. Đánh giá công khai cần cả sản phẩm thật và `review`.
- **TV2 · #9** nối `cart,voucher,checkout` với SKU thật, đơn hàng và phương thức thanh toán tương ứng. Giỏ, checkout và quản trị voucher hiện chỉ có ở demo.
- **TV3 · #10** thử cả hai cấu hình có `order` với đơn riêng trên PostgreSQL, không cần chờ checkout.
- **TV4 · #11, PR #12** đồng bộ nhánh với thay đổi của #7. Khi QR và đối soát đã nối với đơn thật, phối hợp TV1 mở `payment` trong `canOpen` với điều kiện cả `order` và `payment` đều dùng API thật. Kiểm tra menu và URL trực tiếp cho khách và admin. Ở mốc #7, thêm cờ `payment` vẫn chưa mở trang QR.

Mỗi PR cập nhật điều kiện mở, kiểm thử menu và URL trực tiếp. Không dùng ID thật để tra dữ liệu riêng trong `mockStore`, gửi ID mẫu tới API thật hoặc tự chuyển về demo khi API lỗi.

---

## 3. Quy trình 3 bước để nối API Spring Boot thật cho module của bạn

### Bước 1: Kiểm tra kiểu dữ liệu & hợp đồng lỗi
- Dùng [httpClient.ts](../frontend/src/shared/api/httpClient.ts) cho các API nghiệp vụ. [session.ts](../frontend/src/shared/auth/session.ts) đặt tiền tố `/api/v1`, tự gắn Bearer khi có phiên và xử lý riêng các POST auth.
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
Với trang còn đọc trực tiếp từ `mockStore`, hoàn tất các bước sau trước khi mở trong `canOpen`.
- Chuyển lời gọi đọc trong `features/<module>/pages/*.tsx` sang `useQuery` gọi các hàm đọc trong `features/<module>/api.ts` (ví dụ `fetchCatalogProducts`, `fetchProductDetail`, `fetchCart`, `fetchProductReviews`, `listAdminUsers`...).
- Sau khi `useMutation` thành công, gọi `queryClient.invalidateQueries(...)` cho các `queryKey` liên quan (ví dụ đặt đơn xong thì làm mới `['cart']`, `['orders']`, `['catalog']`, `['inventory']`).

---

## 4. Thử API xác thực, hồ sơ và quản trị qua Vite sau Task 08

Có thể thử `POST /api/v1/auth/register` (201), `POST /api/v1/auth/login` (200), `POST /api/v1/auth/refresh` (200), `POST /api/v1/auth/logout` (204), `GET /api/v1/users/me` (200) cùng hai PUT hồ sơ và bốn API quản trị bên dưới từ một trang cùng origin qua proxy Vite. Thử trên cùng một địa chỉ Vite, ví dụ `http://localhost:5173`. Dùng nhất quán tên máy và cổng ở các tab.

1. Đăng ký tại `/register`, dùng lại email đó để kiểm tra lỗi 409 rồi mở `/profile`. Sửa tên, xóa địa chỉ và lưu. Kiểm tra tên ở đầu trang và sau F5.
2. Mở hồ sơ ở hai tab, F5 cùng lúc rồi đăng xuất ở một tab. Cả hai tab đều phải mất quyền truy cập. Đăng nhập lại ở hai trình duyệt riêng và đổi mật khẩu ở một nơi. Trình duyệt còn lại phải yêu cầu đăng nhập lại khi gọi API được bảo vệ tiếp theo.
3. Với CUSTOMER, mở `/admin/users` để kiểm tra màn hình 403. Với ADMIN, tìm theo tên hoặc email, đổi trạng thái lọc, xem chi tiết và xác nhận thao tác. Thử ngừng một khách tạm không còn giao dịch (204) và khách còn đơn hoặc khoản chờ hoàn (409). Xem [điều kiện ngừng](tv1-user-auth/PHOI-HOP.md#điều-kiện-ngừng-khách-hàng).

Ảnh minh chứng đã che dữ liệu nhạy cảm · [Hồ sơ](demo/tv1/task08/profile.png) · [Quản lý tài khoản](demo/tv1/task08/admin.png)

### Chạy cục bộ và tạo dữ liệu thử

Compose mặc định dùng profile `dev`, tự sinh cặp khóa RS256 trong bộ nhớ và không tạo tài khoản. Khi chạy backend trực tiếp, đặt các biến trong [backend/.env.example](../backend/.env.example) vào môi trường tiến trình. Spring Boot không tự nạp tệp `.env`. Sau khi khởi động lại với khóa tạm, JWT cũ mất hiệu lực. Nếu cookie và phiên còn hạn, có thể gọi refresh để nhận JWT mới.

Để dùng bộ dữ liệu thử, đặt `SPRING_PROFILES_ACTIVE=dev,demo` cùng ba biến mật khẩu sau trong môi trường của terminal trước khi chạy `docker compose up -d --build`. Sau khi bỏ khoảng trắng hai đầu, ba giá trị ngẫu nhiên phải khác nhau, mỗi giá trị ít nhất 8 ký tự Unicode và tối đa 72 byte UTF-8. Không ghi mật khẩu, khóa hay token vào Git, log hoặc ảnh chụp.

| Email | Vai trò | Biến môi trường |
|---|---|---|
| customer-a@example.test | CUSTOMER | `DEMO_CUSTOMER_A_PASSWORD` |
| customer-b@example.test | CUSTOMER | `DEMO_CUSTOMER_B_PASSWORD` |
| admin@example.test | ADMIN | `DEMO_ADMIN_PASSWORD` |

Initializer chỉ thêm email chưa tồn tại. Chạy lại không đổi mật khẩu, quyền hoặc trạng thái của tài khoản cũ. Tắt profile không xóa dữ liệu đã tạo. Dùng database cục bộ riêng. Triển khai thực tế phải dùng profile triển khai riêng, tuyệt đối không bật `dev`, `demo`, `it` hoặc `test`. Cấu hình `JWT_PRIVATE_KEY_PATH` (PKCS#8 PEM), `JWT_PUBLIC_KEY_PATH` (X.509 PEM) trỏ tới cùng cặp RSA từ 2048 bit trên máy chạy backend. Đặt `JWT_ISSUER` và `JWT_AUDIENCE` riêng theo môi trường.

### Quên mật khẩu qua email

Ba POST công khai bổ sung vào 11 thao tác TV1 trước đó. Dùng tiền tố `/api/v1`, cùng origin, cookie CSRF và header `X-XSRF-TOKEN` như đăng nhập. Bỏ Bearer. Backend không dùng JWT cho ba đường dẫn này. Thiếu CSRF trả 403. Khi tắt email, yêu cầu hợp lệ trả 503 `MAIL_SERVICE_UNAVAILABLE`. Xem [cấu hình Gmail và hạn mức](tv1-user-auth/README.md#4-khôi-phục-mật-khẩu-qua-gmail).

| Đường dẫn | Các trường JSON kiểu chuỗi | Thành công | Lỗi |
|---|---|---|---|
| `/auth/forgot-password` | `email` | 202 và `message` chung cho email hợp lệ, kể cả khi không gửi | 400 `VALIDATION_ERROR`, 429 `TOO_MANY_REQUESTS` theo IP |
| `/auth/verify-otp` | `email`, `otp` gồm 6 chữ số | 204, cookie `PASSWORD_RESET_TOKEN` và header `X-Reset-Request` | 400 `INVALID_OR_EXPIRED_OTP` |
| `/auth/reset-password` | Chỉ `newPassword` | 204, xóa cookie đặt lại và refresh, đổi CSRF, yêu cầu đăng nhập lại | 400 `INVALID_OR_EXPIRED_RESET_TOKEN`, `VALIDATION_ERROR` hoặc `PASSWORD_SAME_AS_CURRENT` |

Cookie đặt lại là HttpOnly, SameSite Strict, Secure khi dùng HTTPS, đường dẫn `/api/v1/auth/reset-password`, thời hạn 300 giây. Khi gửi bước cuối, thêm header **X-Reset-Request** bằng UUID trả về từ bước xác minh trong cùng tab. UUID công khai này gắn biểu mẫu với yêu cầu, không cấp quyền nếu thiếu cookie. Nếu tab khác đã xác minh tài khoản khác, cặp UUID và cookie lệch nhau sẽ bị từ chối mà không xóa cookie mới. Lỗi mật khẩu không tiêu hao quyền đặt lại.

React giữ UUID của bước cuối trong trạng thái điều hướng để tải lại trang. Không lưu OTP, mật khẩu hoặc token trong URL, lịch sử trang, Web Storage hay log. So khớp mật khẩu xác nhận tại giao diện. Các lệnh ghi này dùng [BrowserSession](../frontend/src/shared/auth/session.ts) và không tự thử lại. Khi đặt lại thành công, ứng dụng xóa trạng thái đăng nhập và đồng bộ đăng xuất giữa các tab.

### Đăng nhập và lấy hồ sơ

Ví dụ TypeScript dưới đây chỉ giữ token trong bộ nhớ hàm. Gọi `GET /api/v1/health` để trình duyệt nhận cookie `XSRF-TOKEN`. Mọi yêu cầu ghi, kể cả khi đã có Bearer, đều cần header `X-XSRF-TOKEN` lấy từ cookie mới nhất. Đăng nhập, đăng ký, đổi hoặc đặt lại mật khẩu và đăng xuất thành công sẽ thay cookie này. Refresh giữ nguyên CSRF. Bỏ header `Authorization` trên cả bảy POST auth để JWT cũ không chặn yêu cầu.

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
| `/api/v1/users/me/password` | `currentPassword` và `newPassword` là chuỗi. Mật khẩu mới theo quy tắc đăng ký, tối thiểu 8 ký tự Unicode (đếm theo code point) và tối đa 72 byte UTF-8. Không áp dụng độ dài tối thiểu này khi đăng nhập hay kiểm tra mật khẩu hiện tại. Áp dụng giới hạn sau khi bỏ khoảng trắng hai đầu. | 204 không có body. Bỏ qua `response.json()`. Server thu hồi mọi phiên của tài khoản, xóa cookie refresh và cấp cookie CSRF mới. |

Đăng ký, xác nhận mật khẩu, đăng nhập và đổi mật khẩu cùng bỏ khoảng trắng hai đầu theo `String.trim()` của JavaScript và giữ nguyên khoảng trắng ở giữa. Với mật khẩu đăng nhập và `currentPassword`, React gửi chuỗi gốc để server có thể kiểm tra chính xác mật khẩu cũ từng lưu cả khoảng trắng. Server thử chuỗi đã chuẩn hóa trước. Nếu không khớp, server chỉ thử lại với chuỗi gốc khi hai chuỗi khác nhau và chuỗi gốc không quá 72 byte UTF-8. Không cắt chuỗi để vừa giới hạn BCrypt. Giao diện mock cũng áp dụng quy tắc này.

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

Các tab cùng origin dùng chung cookie. React đợi khôi phục phiên trước khi kiểm tra quyền. Trong một tab, các yêu cầu dùng chung một promise refresh. Trình duyệt hỗ trợ Web Locks sẽ tuần tự hóa các thao tác dùng hoặc thay đổi cookie phiên giữa các tab. Khi không có Web Locks, mỗi tab tự xếp hàng và yêu cầu đăng nhập lại nếu phiên bị thu hồi. Khi đổi danh tính, các tab nhận tín hiệu qua sự kiện storage. Khóa `laptopstore_session_change_v1` chỉ chứa trạng thái và mã thay đổi ngẫu nhiên. Khi khởi động, React xóa riêng khóa JWT cũ `laptopstore_jwt_v1`. Chỉ tự refresh khi khởi tạo phiên hoặc gặp `TOKEN_EXPIRED`. Thử lại yêu cầu tối đa một lần sau lỗi xác thực trước controller. Không tự gửi lại thao tác ghi sau timeout hoặc lỗi mạng, không refresh khi gặp 403. Khi đăng xuất hoặc đổi tài khoản, xóa cache riêng tư và bỏ qua kết quả refresh cũ về trễ.

| HTTP | Mã ví dụ | Xử lý |
|---|---|---|
| 400, 409 | `VALIDATION_ERROR`, `EMAIL_EXISTS` | Hiển thị lỗi trường hoặc báo email đã dùng. |
| 400 | `MALFORMED_JSON` | Kiểm tra cú pháp JSON. Sai kiểu hoặc thừa trường vẫn là `VALIDATION_ERROR`. |
| 400 | `WRONG_PASSWORD` | Hiển thị `fieldErrors.currentPassword` và giữ nguyên phiên đăng nhập. |
| 400 | `PASSWORD_SAME_AS_CURRENT` | Hiển thị `fieldErrors.newPassword` ở cả luồng đổi và đặt lại mật khẩu. Cho phép nhập lại khi phiên hoặc quyền đặt lại còn hiệu lực. |
| 401 | `INVALID_CREDENTIALS` | Báo đăng nhập thất bại, không phân biệt email chưa tồn tại với tài khoản đã ngừng. |
| 401 | `TOKEN_EXPIRED` | Refresh một lần nếu còn phiên. |
| 401 | `UNAUTHENTICATED`, `INVALID_TOKEN`, `SESSION_REVOKED`, `INVALID_REFRESH_TOKEN` | Xóa danh tính trong bộ nhớ, yêu cầu đăng nhập lại. |
| 403 | `CSRF_INVALID` | Kiểm tra cookie và header, khởi tạo lại qua health trước thao tác tiếp theo. |
| 403 | `ACCESS_DENIED` | Kiểm tra vai trò. CUSTOMER không vào admin, ADMIN không checkout. Không tự thử lại. |

### Quản trị tài khoản

Gửi Bearer của ADMIN cho cả bốn API dưới đây. DELETE và POST cần thêm cookie CSRF và header `X-XSRF-TOKEN`, không cần body. Không gửi ID của người thao tác. Chỉ được thay đổi trạng thái CUSTOMER.

| Phương thức và đường dẫn | Kết quả thành công |
|---|---|
| `GET /api/v1/admin/users` | 200 với `{ items, page, size, totalElements, totalPages }`. Mỗi phần tử trong `items` giống kết quả chi tiết. |
| `GET /api/v1/admin/users/{id}` | 200 với các trường của hồ sơ và `deletedAt` (UTC hoặc null), kể cả khi tài khoản đã ngừng. |
| `DELETE /api/v1/admin/users/{id}` | 204 sau khi kiểm tra đơn và hoàn tiền, ngừng tài khoản và thu hồi mọi phiên. Gọi lại giữ nguyên thời điểm ngừng đầu tiên. Email vẫn được giữ cho tài khoản này. |
| `POST /api/v1/admin/users/{id}/restore` | 204, kể cả khi đã hoạt động. Chỉ xóa thời điểm ngừng. Người dùng cần đăng nhập lại, các phiên đã thu hồi vẫn không hợp lệ. |

Ví dụ `GET /api/v1/admin/users?status=ALL&q=an&page=0&size=20&sort=createdAt,desc`. Mỗi tham số tùy chọn chỉ gửi một lần.

- `status` nhận `ACTIVE` (mặc định), `DELETED` hoặc `ALL`. `q` tìm chuỗi con trong tên hoặc email, bỏ khoảng trắng hai đầu và không phân biệt hoa thường. Mã hóa giá trị bằng `URLSearchParams` để tìm đúng cả ký tự `%` và `_`.
- `page` từ 0 (mặc định), `size` từ 1 đến 100 (mặc định 20). Tích của hai giá trị không vượt quá 2.147.483.647.
- `sort` có dạng `trường,hướng`, mặc định `createdAt,desc`. Chọn một trường trong `createdAt`, `email`, `fullName`, `id` và hướng `asc` hoặc `desc`. Nếu bằng nhau, xếp tiếp theo ID cùng hướng.

Tham số sai trả 400 `VALIDATION_ERROR`. Đích là ADMIN (kể cả chính mình) trả 403 `ADMIN_ACTION_FORBIDDEN` khi thay đổi trạng thái. ID không tồn tại trả 404 `USER_NOT_FOUND`. Khi ngừng, 409 `USER_HAS_PENDING_ORDERS` hoặc `USER_HAS_PENDING_REFUND` nghĩa là còn giao dịch cần xử lý. Với 503 `ACCOUNT_CHECK_UNAVAILABLE`, chưa thể kiểm tra. Cả 409 và 503 đều giữ nguyên tài khoản và các phiên.

**Mốc Task09 và trạng thái nhánh TV2 hiện tại.** Task09 chưa có hai bộ đọc; nhánh TV2 hiện đã dùng `OrderAccountClosureQuery` và `PaymentRefundReader` thật. Thiếu một bean hoặc không xác định được kết quả vẫn trả503. `Tv2HandoffPostgresIT` kiểm checkout thật tranh chấp với ngừng tài khoản ở cả hai thứ tự khóa; xem [bằng chứng bàn giao](tv2-handoff/README.md). Các ghi chú phối hợp TV3/TV4 dưới đây không thay thế nghiệm thu toàn bộ nghiệp vụ của hai thành viên.

- TV3 xác nhận `OrderReader.hasPendingOrders` với `PENDING`, `CONFIRMED`, `SHIPPING`, `RETURNING`. Các trạng thái `DELIVERED`, `CANCELLED`, `RETURNED` không tự chặn.
- TV4 xác nhận `RefundReader.hasPendingRefund` dựa trên `bank_transactions.refund_status=PENDING` qua `order_id → orders.user_id`, kể cả đơn đã hủy. TV3 và TV4 còn cần chốt `REVIEW_REQUIRED` và giao dịch chưa gắn đơn. Không suy ra người mua từ nội dung chuyển khoản. Chỉ trả false khi đã xác nhận không có vướng mắc. Nếu không xác định được, ném ngoại lệ để API trả 503.
- TV2 đã kiểm checkout thật khóa và đọc lại CUSTOMER trước khi ghi đơn: đặt trước thì ngừng thấy đơn và trả409; ngừng trước thì checkout chờ trả409, không tạo đơn/xóa giỏ/dùng quote. TV3/TV4 tiếp tục giữ thứ tự khóa tài khoản trước những thay đổi ảnh hưởng điều kiện ngừng. Test mô phỏng TV1 cũ vẫn lưu như bằng chứng lịch sử, không dùng thay cho ca thật mới.

### Dùng danh tính đã xác thực ở backend

Tiêm `com.laptopstore.common.identity.CurrentUserProvider` qua constructor. Trong request đã bảo vệ, gọi `var current = currentUserProvider.require()`. `current.userId()` trả `Long`, `current.role()` là chuỗi `CUSTOMER` hoặc `ADMIN`, `current.sessionId()` là `UUID`. Role lấy từ PostgreSQL khi xác thực từng yêu cầu.

TV2–TV5 tự kiểm tra quyền sở hữu của từng tài nguyên. Ví dụ khi đọc đơn của tôi, lọc theo cả ID đơn và `current.userId()`. Không dùng ID người mua trong body hoặc query để quyết định quyền. Thử lại bằng khách B trên dữ liệu khách A sau khi có API nghiệp vụ. Các route phân quyền thử trong test không có trên server thật.

## 5. Endpoint `/api/v1/*` và trạng thái tích hợp

TV2 đã có hợp đồng thực thi và kiểm tra OpenAPI ở [API bàn giao](tv2-handoff/API.md). Các dòng module khác giữ vai trò bản đồ phối hợp ban đầu; đối chiếu controller/Swagger và tài liệu của người phụ trách trước khi nối.

| Module | Endpoint / tài liệu đối chiếu |
|---|---|
| **TV1 (`auth`, `user`)** | React dùng14 API ở mục4; checkout/ngừng đã kiểm với dịch vụ thật trên nhánh TV2. Phần nghiệm thu tài khoản/hoàn tiền toàn diện xem tài liệu TV1/TV3/TV4. |
| **TV5 (`catalog`, `inventory`)** | Khách chưa đăng nhập có thể gọi `GET /products`, `GET /products/:slug` và `GET /catalog/metadata` khi tích hợp controller TV5. ADMIN dùng `POST/PUT /admin/products`, `POST /admin/products/:id/variants`, `PUT/PATCH /admin/variants/:id`, `POST /admin/inventory/imports`, `POST /admin/inventory/adjustments`, `POST/PUT /admin/suppliers` |
| **TV2 (`cart`, `voucher`, `checkout`)** | Đã có15 thao tác: giỏ, admin voucher, delivery-settings/options, checkout preview/orders/recovery và maintenance. Xem [đầy đủ DTO/ví dụ](tv2-handoff/API.md). Không có `/vouchers/preview`; voucher tính trong `/checkout/preview` từ giỏ server. |
| **TV3 (`order`, `review`)** | `POST /orders/:id/cancel`, `POST /admin/orders/:id/{confirm,ship,deliver,returning,returned}`, `GET /products/:id/reviews`, `POST /orders/:id/reviews` |
| **TV4 (`payment`)** | `POST /orders/:id/payment/report`, `POST /admin/payments/transactions`, `POST /admin/payments/orders/:id/verify`, `PATCH /admin/payments/transactions/:id/refund`, `POST /admin/payments/expire-overdue` |

---

## 6. Checklist trước khi gửi Pull Request sửa frontend

1. Làm trên nhánh riêng từ `main` đã cập nhật theo [quy trình Git và CI](PHAN-CONG-THANH-VIEN.md#6-quy-trình-git-và-ci-bắt-buộc).
2. Chạy kiểm thử và build TypeScript sạch:
   ```powershell
   Set-Location frontend
   npm.cmd test
   npm.cmd run build
   ```
3. Đính kèm ảnh chụp màn hình trước/sau (desktop và mobile nếu có thay đổi bố cục) cùng mẫu JSON request/response vào mô tả Pull Request theo `.github/pull_request_template.md`.
