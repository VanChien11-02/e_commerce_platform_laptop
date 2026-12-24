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

## 4. Danh sách endpoint `/api/v1/*` đề xuất đang chờ trong `api.ts`

Các đường dẫn dưới đây là bản nháp thống nhất ban đầu (nhóm có thể điều chỉnh khi chốt hợp đồng REST):

| Module | Endpoint đề xuất |
|---|---|
| **TV1 (`auth`, `user`)** | `POST /auth/login`, `POST /auth/register`, `GET/PUT /users/me`, `PUT /users/me/password`, `GET /admin/users`, `PATCH /admin/users/:id/active` |
| **TV5 (`catalog`, `inventory`)** | `GET /products`, `GET /products/:slug`, `POST/PUT /admin/products`, `POST /admin/products/:id/variants`, `PUT/PATCH /admin/variants/:id`, `POST /admin/inventory/imports`, `POST /admin/inventory/adjustments`, `POST/PUT /admin/suppliers` |
| **TV2 (`cart`, `voucher`, `checkout`)** | `GET /cart`, `PATCH/DELETE /cart/items/:id`, `POST /vouchers/preview`, `POST/PUT /admin/vouchers`, `POST /checkout/orders` |
| **TV3 (`order`, `review`)** | `POST /orders/:id/cancel`, `POST /admin/orders/:id/{confirm,ship,deliver,returning,returned}`, `GET /products/:id/reviews`, `POST /orders/:id/reviews` |
| **TV4 (`payment`)** | `POST /orders/:id/payment/report`, `POST /admin/payments/transactions`, `POST /admin/payments/orders/:id/verify`, `PATCH /admin/payments/transactions/:id/refund`, `POST /admin/payments/expire-overdue` |

---

## 5. Checklist trước khi gửi Pull Request sửa frontend

1. Kéo mới nhất từ nhánh nền (`git pull`) và chỉ sửa các file thuộc phạm vi module của mình.
2. Chạy kiểm thử và build TypeScript sạch:
   ```powershell
   Set-Location frontend
   npm.cmd test
   npm.cmd run build
   ```
3. Đính kèm ảnh chụp màn hình trước/sau (desktop và mobile nếu có thay đổi bố cục) cùng mẫu JSON request/response vào mô tả Pull Request theo `.github/pull_request_template.md`.
