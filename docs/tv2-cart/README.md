# TV2 · Review giỏ hàng thật

> Báo cáo increment tại thời điểm triển khai. Xem [bàn giao TV2 hiện tại](../tv2-handoff/README.md) và [hợp đồng API đã cập nhật](../tv2-handoff/API.md) để dùng đúng luồng/DTO mới nhất; các số kiểm thử bên dưới là lịch sử của increment này.

Tài liệu này ghi phạm vi commit giỏ `ff0fd19`. Phần tiếp theo đã có [checkout COD thật](../tv2-checkout-cod/README.md); bật thêm `checkout,order` theo hướng dẫn đó để mở nút đặt hàng.

Đầu việc kế tiếp của #9, sau quản trị voucher ở commit `9a00f59`. Giỏ lưu PostgreSQL, giá/tồn đọc lại từ server, không giữ hàng. Không đổi migration hoặc nghiệp vụ catalog/kho/order.

## Chạy và review

Mở Docker Desktop, cấu hình tài khoản theo [hướng dẫn voucher](../tv2-voucher-admin/README.md), rồi bật:

```powershell
$env:VITE_REAL_MODULES='auth,user,cart,voucher'
docker compose up -d --build --wait
```

Mở `http://localhost:5173/cart`, đăng nhập `customer-a@example.test`. Admin không vào được giỏ khách. Chỉ thêm `cart` mà thiếu xác thực thật sẽ không mở giỏ. Giá trị rỗng vẫn là demo. Chỉ bật `auth,user` thì giỏ vẫn chưa mở.

Catalog trên main chưa nối giao diện thật. Nút **Thêm laptop** trong giỏ chọn tên máy và cấu hình qua hai API public hiện có của TV5. Không nhập ID kỹ thuật hoặc gửi ID mẫu. Các trang catalog mẫu giữ nguyên chế độ chỉ xem khi dùng auth thật. Checkout thật là phần tiếp theo; nút đặt hàng đang khóa có thông báo rõ.

### Chuẩn bị SKU có hàng

Seed V6 không nhập kho. Với tài khoản ADMIN, dùng phiên và CSRF trong [Postman TV1](../postman/TV1.postman_collection.json):

1. `GET /api/v1/products?includeOutOfStock=true`, sau đó `GET /api/v1/products/{slug}` để lấy ID các cấu hình.
2. `GET /api/v1/admin/suppliers` để lấy nhà cung cấp đang hoạt động.
3. `POST /api/v1/admin/inventory/imports` với ID thực vừa nhận. Body minh họa cần thay ID:

```json
{
  "supplierId": 1,
  "referenceCode": "TV2_CART_REVIEW_20270101",
  "lines": [{ "variantId": 3, "quantity": 5, "unitCost": 10000000 }],
  "note": "Dữ liệu review giỏ TV2"
}
```

Chạy lại cùng lô và cùng payload trả replay 200, không nhập trùng. Không dùng mã lô cũ cho payload mới. Bản review local đã nhập hai SKU của Dell A15 Gen 13 bằng API này và giữ lô riêng.

### Kịch bản dễ quan sát

1. Khách A mở giỏ, **Thêm laptop**, chọn mẫu/cấu hình và thêm 1 máy.
2. Thêm 2 máy cùng SKU: chỉ một dòng, số lượng 3, badge giỏ trên header bằng 3.
3. Giảm còn 2, F5: số lượng vẫn 2 và giá/tổng vẫn lấy từ server.
4. Khách B đăng nhập trình duyệt khác: giỏ riêng. Gọi PATCH trên dòng A nhận 404; DELETE không làm đổi dữ liệu A.
5. Admin giảm tồn xuống 1, A tải lại: hiện cảnh báo và nút **Giảm còn 1 máy**. Giảm số lượng không làm đổi tồn kho.
6. Xóa dòng, tải lại: dòng biến mất. Gửi DELETE lần nữa vẫn 204.
7. ADMIN mở `/cart` nhận 403. Khách chưa đăng nhập được chuyển về login kèm đường dẫn quay lại.

![Giỏ trên desktop](images/cart-desktop.png)

![Giỏ trên mobile](images/cart-mobile.png)

## Hợp đồng API

Tất cả yêu cầu CUSTOMER và Bearer thật. Thao tác ghi cần cookie `XSRF-TOKEN` và header `X-XSRF-TOKEN`; gọi `/api/v1/health` để khởi tạo cookie. Không gửi userId hoặc giá/tổng trong JSON.

| Phương thức | Đường dẫn | Body / kết quả |
| --- | --- | --- |
| GET | `/api/v1/cart` | 200, mảng dòng của khách hiện tại |
| POST | `/api/v1/cart/items` | `{variantId,quantity}`; 201 dòng mới, 200 cộng dòng cũ |
| PATCH | `/api/v1/cart/items/{id}` | `{quantity}` là số lượng mới tuyệt đối; 200 dòng đã sửa |
| DELETE | `/api/v1/cart/items/{id}` | 204, chỉ xóa trong giỏ mình; lặp/không tồn tại cũng 204 |

Ví dụ dòng trả về:

```json
{
  "id": 42, "variantId": 3, "productId": 1,
  "productName": "Dell A15 Gen 13", "slug": "dell-a15-gen13", "sku": "A15-16T",
  "configuration": "13420H / 16 GB RAM / 1024 GB SSD / Iris Xe Graphics / Bạc",
  "warrantyMonths": 12, "quantity": 2, "unitPrice": 18900000, "lineTotal": 37800000,
  "availableQty": 5, "active": true, "coverImage": "/images/products/laptop-silver.svg"
}
```

Không trả userId, onHand hoặc lượng giữ kho nội bộ. `active` là cả mẫu và SKU còn bán. GET vẫn giữ dòng hết hàng/ngừng bán để người mua xóa. Giá cập nhật theo SKU hiện tại, không chốt giá khi thêm giỏ.

Quantity là JSON số nguyên dương, tối đa 2147483647; ID là JSON số nguyên dương trong miền bigint. Số lẻ, chuỗi số, null và trường ngoài hợp đồng trả 400. POST là phép cộng, không tự retry sau timeout. PATCH và DELETE có thể gửi lại cùng giá trị mà không nhân số lượng.

Lỗi theo `ApiError`: 400 `VALIDATION_ERROR`, 404 `CART_ITEM_NOT_FOUND` khi PATCH không sở hữu/không tồn tại, 409 `CART_VARIANT_UNAVAILABLE`, `CART_STOCK_UNAVAILABLE` kèm lỗi quantity hoặc `CART_TOTAL_TOO_LARGE`. SKU không tồn tại khi khóa dùng mã `INVALID_VARIANT` của TV5. Quyền và CSRF dùng lỗi chung.

### Đổi giá và giới hạn số

Không thêm hoặc tăng giỏ vượt 9007199254740991 VND. Nếu giá đổi sau khi thêm làm trường tiền vượt miền JSON an toàn, GET trả trường đó null, giữ ID và các thao tác sửa/xóa. UI hiện **Cần kiểm tra lại giá**, không hiển thị giá/tổng làm tròn. Nếu từng dòng an toàn nhưng tổng vượt miền này, UI cũng ẩn tổng và cho người mua giảm/xóa để xử lý. PATCH giảm số lượng vẫn được phép khôi phục giỏ, kể cả các dòng khác còn vượt hạn mức.

## Tích hợp và phối hợp

- Mọi ghi khóa `users` qua `UserAccountApi.lockForSession` trước rồi khóa SKU qua `InventoryService.lockVariants`. Hai POST cùng khách/SKU tuần tự hóa, giữ unique `(user_id,variant_id)` và không mất cập nhật.
- Kho chỉ được đọc/khóa để kiểm tra, không phát sinh order hoặc stock_movement. Hai khách có thể cùng có SKU cuối trong giỏ; quyền giữ máy chỉ phát sinh ở checkout QR/xác nhận COD sau này.
- Header và trang giỏ dùng cùng query key, invalidation sau ghi, cache riêng theo danh tính/nguồn. Đổi tài khoản dùng cơ chế xóa cache chung của TV1.
- Khi ghép PR #13, đưa `cart` vào `canOpen` với auth/user/cart thật; giữ `feature="cart"`, badge và việc chặn nguồn chéo. Không mở checkout hoặc đánh giá chỉ vì mở giỏ.
- Khi TV5 nối trang chi tiết thật, dùng `addCartItem()` để ghép nút thêm giỏ. Một dòng guard trong `ProductDetailPage` hiện ngăn mua ID mẫu khi cart thật.

## Kiểm chứng

```powershell
# frontend; với Node 25.9/Windows thêm NODE_OPTIONS như hướng dẫn voucher
Set-Location frontend
npm.cmd test
npm.cmd run build

# backend, sau khi đặt TEST_DB_URL/USERNAME/PASSWORD cho laptop_store_test
Set-Location ../backend
.\mvnw.cmd -B -ntp -Pintegration verify
```

- Frontend: 132 test đạt, TypeScript/Vite build đạt. Còn cảnh báo bundle khoảng 754 kB vượt mốc 500 kB.
- Backend: 215 unit test và 158 integration test đạt, không bỏ qua. Riêng cart có 9 test PostgreSQL: CRUD, A/B, số liệu hiện tại, ghi đồng thời, dữ liệu sai, quyền/CSRF, rollback tiền và khôi phục sau đổi giá.
- SQL smoke sau V1–V6 trên DB riêng đạt; dữ liệu smoke rollback.
- Chromium thật: chọn laptop/cấu hình, cộng SKU, PATCH, badge, F5, A/B, giảm tồn rồi khôi phục, xóa/lặp, ADMIN 403, checkout khóa và mobile 390px không tràn ngang. Không có page error trong kịch bản.
- Review độc lập không phát hiện lỗi Critical; lỗi P2 về giỏ bị kẹt sau đổi giá đã tái hiện bằng test thất bại và sửa, bao gồm tràn tổng giữa nhiều dòng.
- Dùng PostgreSQL 17.6 local tách DB test/review; chưa chạy Docker Compose trong lần này.
