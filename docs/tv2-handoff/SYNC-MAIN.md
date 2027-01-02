# Đồng bộ main trước khi push TV2

Yêu cầu: kiểm tra rồi push nhánh TV2. Khi fetch, `origin/main` đã tới `b793388`, có19 commit mới của TV1/TV3/TV4/TV5 so với nền TV2;12 file xung đột. Đồng bộ bằng merge vào `feature/tv2-voucher-admin`, giữ lịch sử cả hai phía. Không sửa/push main, không rebase hoặc force-push.

## Cách ghép

- Giữ chính sách mặc định TV1: thiếu cấu hình thì auth/user thật; danh sách rỗng là demo; module thật tự kèm auth/user. Dùng chung `canOpen` cho menu và route. Bật các trường hợp TV2/cart/voucher/checkout và payment đã triển khai, vẫn kiểm đủ module và đúng vai trò.
- Giữ catalog/inventory frontend và các thay đổi đơn/đánh giá trên main. Giỏ/header đọc API theo đúng người dùng. Nút thêm giỏ dạng animation của catalog vẫn chỉ dùng trong demo; với API thật, trang chi tiết dẫn tới bộ chọn SKU thật trong giỏ, không ghi ID thật vào mockStore.
- Giữ đầy đủ API/DTO và màn hình admin đối soát/hoàn tiền TV4. Trang QR thật của TV2 giữ khóa thao tác khi dữ liệu lỗi/cũ, đồng hồ đơn điệu, refresh tại mốc hạn và khôi phục đơn. Khối khách hiển thị tiền đã đối chiếu/chờ hoàn/đã hoàn và các giao dịch do server trả. Trang demo dùng màn hình TV4 mới.
- Các kỳ vọng test cũ “TV2 chỉ chạy demo”, cấu hình thiếu auth tự làm mode lệch và route bị Navigate đã lỗi thời. Test được cập nhật theo chính sách TV1 mới, vẫn kiểm sai vai trò, thiếu module và trang unavailable. Có regression riêng chứng minh menu/route chung mở đúng cart/voucher/checkout/payment.

## Kiểm chứng

Browser chạy lại với đủ10 module thật, database/schema riêng, clock QR thử và Google upstream HTTP giả lập. Bao gồm QR/paid pickup, trang admin TV4, tiền đối chiếu trên trang khách, catalog thật và đường vào cart picker, A32/voucher/giá đổi/consent, recovery và lỗi provider. Không gọi Google/ngân hàng thật hoặc sửa dữ liệu preview chung.

Các lỗi fixture/test ban đầu được giữ trong log: moduleAccess chặn các phần TV2 đã có (RED→GREEN), thiếu khối tiền TV4 trên trang QR thật (RED→GREEN), và selector tên laptop cần tính cả cấu hình trong heading mới. Không nới timeout hoặc bỏ các kiểm tra quyền để làm suite qua.

Kết quả lượt cuối trên trạng thái merge ngày02/01/2027:

- Backend `mvnw.cmd verify -Pintegration`: **238 unit +214 integration**, không lỗi/skip, BUILD SUCCESS. Có cả ca nghiệm thu TV3 mới từ main.
- Frontend `npm.cmd test -- --maxWorkers=1`: **287/287**,33 file. `npm.cmd run build` qua TypeScript và Vite; JavaScript846,00kB (gzip249,40kB), còn cảnh báo chunk trên500kB.
- Browser `verify-tv2-browser.ps1 -Suite All`: **13 nhóm** (7 QR,2 A32/COD,4 Google HTTP giả lập), có kiểm thêm khối tiền khách, UI admin TV4 và nguồn catalog/cart. Đã cập nhật16 ảnh bàn giao.
- Diff theo nền `origin/main` không có lỗi whitespace hoặc file cấu hình bí mật/runtime được thêm. Review tích hợp không có Critical/Important; giới hạn và Minor ở dưới.

Log local ngoài Git: `.tools/tv2-sync-backend-final.log`, `tv2-sync-frontend-final.log`, `tv2-sync-build-final.log`, `tv2-sync-browser-final.log` tại workspace cha. Kết quả CI sẽ được kiểm sau push; các số trên là kiểm chứng local.

## Review và giới hạn

Review tích hợp độc lập so với cả HEAD TV2 cũ và main mới không ghi nhận Critical/Important. Một Minor để lại: khối giao dịch trên trang khách chưa in thêm trường `content` của từng giao dịch; vẫn có bankReference, ngày ghi có, tiền, thông tin hoàn và ghi chú, còn mã chuyển của đơn có trong luồng QR. Không ảnh hưởng số tiền, trạng thái hoặc đối soát backend.

Giới hạn review là phần tích hợp và xung đột; không thay việc kiểm toán lại toàn bộ module không xung đột. Các báo cáo increment/ảnh cũ gắn commit cũ là lịch sử; dùng điểm bàn giao hiện tại và ghi chú này để đọc trạng thái mới. Thêm trực tiếp từ chi tiết sản phẩm sang giỏ thật còn để riêng, người mua dùng cart picker. Google Cloud/billing/tuyến thật, QR ngân hàng và chuyển tiền thật vẫn chưa được nghiệm thu.
