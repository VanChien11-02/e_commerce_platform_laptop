# TV2 — Checkout COD thật

Phạm vi review: từ giỏ thật, chọn các dòng cần mua, xem báo giá máy chủ (giá hiện tại, voucher, miễn phí giao hàng), nhập địa chỉ và đặt COD. Mở đơn qua API TV3. QR nằm ở phần tiếp theo.

## Hợp đồng

- `POST /api/v1/checkout/preview`: `{cartItemIds, voucherCode?}`. Chỉ nhận dòng thuộc khách hiện tại; tối đa 100 dòng, không trùng. Trả items, subtotal, discountAmount, shippingFee, totalDue, voucherCode, serverNow và availablePaymentMethods `[COD]`.
- `POST /api/v1/checkout/orders`: requestKey UUID, cartItemIds, recipientName, recipientPhone, shippingAddress, paymentMethod COD, voucherCode và expectedQuote (items gồm cartItemId/variantId/quantity/unitPrice, discountAmount, totalDue). ExpectedQuote chỉ là xác nhận của khách; backend tính lại mọi giá trị. Thay đổi báo giá trả 409, giữ nguyên giỏ.
- `GET /api/v1/checkout/orders/by-request-key/{requestKey}`: tra kết quả lần gửi trước, chỉ chủ đơn, 404 CHECKOUT_ATTEMPT_NOT_FOUND nếu chưa tạo.

## Bất biến

Một transaction: khóa buyer đang hoạt động → tìm requestKey cũ → lấy giỏ thuộc buyer → khóa voucher → khóa SKU theo thứ tự và kiểm tồn → lấy snapshot catalog, tính tiền an toàn → voucher_discount hiện có → đối chiếu báo giá → OrderCreationService → xóa đúng dòng đã mua. COD chưa giữ kho. Bất kỳ lỗi nào đều rollback. Preview không tạo đơn, không tiêu lượt voucher, không giữ kho.

Gửi cùng key và nội dung nghiệp vụ trả đúng đơn cũ trước khi kiểm lại giỏ/voucher. Cùng key nhưng nội dung khác trả 409. Frontend lưu UUID theo user trong sessionStorage trước khi POST; khôi phục kết quả sau mất phản hồi/F5, không tự POST lại. Không lưu địa chỉ vào sessionStorage. Đơn lưu bản sao địa chỉ, giá, cấu hình và bảo hành; không sửa hồ sơ.

Chỉ mở checkout khi auth/cart/voucher/checkout/order cùng nguồn dữ liệu. Giữ demo hiện có. Khách xem đơn thật khi auth/order đều thật; ADMIN không mua hàng. Không sửa rộng các module TV1/TV3/TV4.

## Nghiệm thu

PostgreSQL: preview, COD subset, voucher/quota/time, thay giá/tồn, ownership/CSRF/role, replay/concurrency/recovery và rollback. Frontend: whitelist payload, attempt storage, guard và UI; full test/build, SQL smoke. Chromium: chọn dòng → voucher → COD → chi tiết/F5; mô phỏng mất phản hồi sau commit. Tài liệu có sơ đồ, ảnh và hướng dẫn review. Commit riêng, chưa push.
