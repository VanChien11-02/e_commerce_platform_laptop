# Phân công nhóm xây dựng website bán laptop

**5 thành viên · 14 ngày · React + TypeScript · Spring Boot · PostgreSQL**

**Bắt buộc cho TV1–TV5** — Mỗi nhiệm vụ dùng một nhánh mới tách từ `main` đã cập nhật. Không code, commit hoặc push trực tiếp lên `main`. Xem [quy trình Git và CI](#git-ci) trước khi bắt đầu.

**TV1 phụ trách toàn bộ frontend khách hàng và quản trị**, từ thiết kế, dựng trang, kết nối API đến kiểm tra giao diện cuối cùng. TV1 cũng phụ trách backend tài khoản và bảo mật. TV2–TV5 làm backend theo nghiệp vụ và được trực tiếp chỉnh frontend thuộc phần mình khi cần tích hợp hoặc sửa lỗi.

## 1. Ai phụ trách phần nào?

| Thành viên | Trách nhiệm chính | Thư mục nghiệp vụ React có thể chỉnh cùng TV1 | Kết quả cần demo |
|---|---|---|---|
| **TV1** | Toàn bộ frontend, tài khoản, xác thực, phân quyền và bảo mật | Toàn bộ `frontend/`, trực tiếp quản lý `auth`, `user` và phần dùng chung | Khách đăng ký, đăng nhập và mua hàng. Admin đăng nhập, vào trang quản trị. Khách bị chặn khi gọi API quản trị. |
| **TV2** | Giỏ hàng, voucher, tính tiền và đặt hàng | `cart`, `voucher`, `checkout` | Áp mã, chốt giá, chọn COD hoặc QR, gửi lặp vẫn chỉ có một đơn. |
| **TV3** | Vòng đời đơn hàng, giao nhận, bảo hành và đánh giá | `order`, `review` | Xác nhận, hủy, giao thành công hoặc nhận hàng quay về. Chỉ đơn đã giao mới có hạn bảo hành và quyền đánh giá. |
| **TV4** | Thanh toán QR, đối soát, hết hạn, hoàn tiền và hỗ trợ tích hợp backend | `payment` | Báo chuyển không gia hạn. Duyệt đúng tiền, xử lý hết hạn, tiền đến muộn và hoàn thủ công. |
| **TV5** | Danh mục laptop, cấu hình, nhà cung cấp và tồn kho | `catalog`, `inventory` | Lọc đúng SKU, nhập theo lô, giữ chiếc cuối, xuất và nhận lại đúng số máy. |

Các thư mục nghiệp vụ trên nằm trong `frontend/src/features/` theo cấu trúc dự kiến. TV2–TV5 là đầu mối trả lời về dữ liệu và quy tắc của màn hình tương ứng. TV1 chịu trách nhiệm đồng bộ trải nghiệm trên toàn website.

## 2. Đầu việc và phần bàn giao

### TV1 — Frontend và bảo mật

- Dựng bố cục khách hàng và admin, điều hướng, giao diện dùng chung, trình gọi API, thông báo lỗi và trạng thái tải. Kiểm tra trên điện thoại và máy tính.
- Làm toàn bộ trang khách hàng từ đăng nhập, danh sách, chi tiết, giỏ, checkout, QR đến lịch sử đơn, bảo hành và đánh giá. Làm các trang quản trị tài khoản, sản phẩm, voucher, đơn, đối soát, nhà cung cấp và kho.
- Phụ trách `auth`, `user` và Spring Security. Xử lý đăng ký, đăng nhập, làm mới phiên, đăng xuất, hồ sơ, đổi mật khẩu, ngừng và khôi phục tài khoản, xác thực JWT và phân quyền `CUSTOMER` / `ADMIN`. Đăng ký công khai chỉ tạo khách hàng. Xem [demo TV1](tv1-user-auth/README.md).
- Cung cấp cách lấy người dùng hiện tại cho các module. Kiểm tra quyền ở backend và điều hướng theo vai trò ở React. Phối hợp từng thành viên kiểm thử khách không truy cập được dữ liệu của người khác.
- Bàn giao hai tài khoản khách và một tài khoản admin thử, cách gọi API và khung trang mẫu để mọi người có thể tích hợp song song.

### TV2 — Giỏ hàng, voucher và checkout

- Quản lý giỏ theo tài khoản và SKU. Thêm, cập nhật số lượng hoặc xóa dòng. Tính tiền theo giá hiện tại và kiểm tra mã giảm cố định hoặc phần trăm.
- Tách xem trước và đặt thật. Khi đặt, tính lại giá, kiểm tra lượt voucher, dùng `requestKey` chống tạo trùng, gọi TV5 kiểm kho, TV4 lấy chính sách QR và TV3 tạo đơn. Chỉ xóa dòng giỏ đã mua khi giao dịch thành công.
- Cung cấp cho TV1 ví dụ phản hồi khi giá thay đổi, voucher hết lượt, thiếu hàng và QR ngoài giờ. Demo một đơn A32 có voucher và một lần đặt thất bại giữ nguyên giỏ.

### TV3 — Đơn hàng và sau giao

- Quản lý tạo đơn, bản sao giá và cấu hình, lịch sử trạng thái, xác nhận COD, hủy, xuất giao, giao thành công, giao thất bại và nhận hàng quay về.
- Cung cấp thao tác xác nhận QR và hết hạn cho TV4. Chỉ module `order` ghi trạng thái đơn và trạng thái thanh toán trên đơn. Mỗi thay đổi hợp lệ ghi lịch sử trong cùng giao dịch.
- Tra hạn bảo hành theo ngày giao và số tháng đã chốt. Kiểm tra chủ đơn, trạng thái đã giao và giới hạn một đánh giá mỗi dòng. Cung cấp dữ liệu đánh giá theo mẫu cho trang chi tiết của TV1.
- Demo hủy trước bàn giao, giao thất bại có máy lỗi và một lần đánh giá bị từ chối.

### TV4 — Thanh toán, đối soát và tích hợp backend

- Chuẩn bị cấu trúc Spring Boot, cấu hình kết nối PostgreSQL, điều phối phiên bản migration và quy ước lỗi API. TV1 quản lý riêng cấu hình bảo mật.
- Tạo thông tin QR, kiểm tra giờ Việt Nam từ 08:00 đến trước 20:30. Đặt hạn chuyển 15 phút và hạn giữ 30 phút từ lúc tạo. Ghi nhận lần báo đầu qua module đơn hàng. Tác vụ hết hạn gọi thao tác của TV3.
- Ghi nhận và đối chiếu thủ công từng giao dịch, xử lý tiền thiếu, thừa, trùng hoặc về muộn. Theo dõi tối đa một lần hoàn toàn bộ hoặc một phần cho mỗi khoản thu. Dùng bảng kê mẫu khi demo.
- Kiểm thử cùng TV3 tình huống admin duyệt đúng lúc hết hạn. Chỉ một kết quả có hiệu lực, khoản tiền đã nhận vẫn tra cứu được.

### TV5 — Danh mục và tồn kho

- Quản lý mẫu, hãng, danh mục, ảnh, CPU, GPU, cấu hình có sẵn, giá và thời hạn bảo hành. Chuẩn bị dữ liệu A15, A32 và các SKU phục vụ tích hợp.
- Lọc tất cả tiêu chí trên cùng SKU. Trả đúng `selectedVariantId` để TV1 mở sẵn phiên bản khách đã chọn và cung cấp giá hiện tại cho TV2.
- Quản lý nhà cung cấp, nhập trực tiếp theo lô, kiểm kê và lịch sử biến động. Cung cấp thao tác khóa và kiểm tra tồn, xuất kho, nhận lại máy đạt kiểm tra cho TV2 và TV3.
- Ưu tiên dữ liệu có sẵn cho hãng, CPU và GPU để giảm khối lượng trong hai tuần. Demo hai đơn cùng tranh chiếc A32 cuối cùng.

## 3. Phối hợp khi nhiều người cùng sửa frontend

| Tình huống | Cách làm |
|---|---|
| API thay đổi trường hoặc cần bổ sung trạng thái hiển thị | Người phụ trách module cập nhật kiểu dữ liệu, lời gọi API, biểu mẫu hoặc thông báo trong thư mục tính năng của mình. Ghi rõ màn hình bị ảnh hưởng trong pull request. |
| Hai người cùng cần sửa một trang | Báo tên file trên nhóm trước khi sửa. Chia theo component hoặc để một người merge trước rồi người kia cập nhật nhánh. |
| Cần đổi layout, router tổng, HTTP client, CSS chung, thư viện hoặc cơ chế đăng nhập | Trao đổi với TV1 trước. TV1 thực hiện hoặc review thay đổi dùng chung. |
| Một màn hình dùng nhiều nghiệp vụ | TV1 quản lý trang ghép. Từng người sửa component của mình. Ví dụ TV3 sửa khối đánh giá và TV5 sửa bộ chọn cấu hình trên trang sản phẩm. |
| Backend chưa xong | TV2–TV5 gửi mẫu JSON thành công và lỗi từ đầu. TV1 dựng giao diện bằng dữ liệu mẫu rồi cùng người phụ trách kiểm tra lại khi API sẵn sàng. |

**Ví dụ** Khi voucher hết lượt, TV2 có thể sửa trực tiếp thông báo trong `features/checkout/` và gửi ảnh màn hình kèm pull request. Nếu cần thay cách hiển thị lỗi cho mọi trang, TV2 phối hợp TV1 sửa phần dùng chung một lần.

## 4. Ai ghi dữ liệu và ai gọi nghiệp vụ?

| Thành viên | Bảng do module phụ trách ghi |
|---|---|
| TV1 | `users`, `auth_sessions`, `auth_refresh_history` |
| TV2 | `cart_items`, `vouchers` |
| TV3 | `orders`, `order_items`, `order_status_history`, `reviews` |
| TV4 | `bank_transactions` |
| TV5 | `brands`, `categories`, `product_categories`, `products`, `product_images`, `cpus`, `gpus`, `product_variants`, `suppliers`, `stock_movements` |

- **Đặt hàng** — TV2 điều phối giao dịch. COD chưa giữ máy khi đặt. QR kiểm tra giờ và giữ đủ hàng trước khi trả mã. Nếu một bước thất bại, hoàn tác cả giao dịch.
- **Duyệt QR** — TV4 đối chiếu khoản thu, gọi thao tác của TV3 để khóa và kiểm tra đơn, chốt kết quả trong cùng giao dịch. Đơn đã giữ tạm chỉ đổi loại giữ. Tiền về sau hủy xử lý trên đơn gốc.
- **Bàn giao và nhận lại** — TV3 điều phối chuyển trạng thái, gọi TV5 ghi biến động vật lý trong cùng giao dịch. Mỗi SKU chỉ xuất một lần. Hàng quay về cần kiểm tra trước khi cộng lại.
- **Phân quyền** — TV1 cung cấp danh tính và vai trò. Mỗi thành viên dùng danh tính đó để kiểm tra quyền sở hữu dữ liệu tại API của mình. TV1 kiểm thử chéo bằng tài khoản khách khác và tài khoản admin.
- **Ngừng tài khoản** — TV2 phối hợp khóa người mua khi checkout, TV3 kiểm tra đơn và TV4 kiểm tra hoàn tiền. Khi còn đơn đang xử lý hoặc khoản chờ hoàn, API trả 409. Nếu chưa thể kiểm tra, API trả 503. Xem [việc cần bàn giao theo thành viên](tv1-user-auth/PHOI-HOP.md) và [kết quả nghiệm thu](tv1-user-auth/NGHIEM-THU.md#nghiệm-thu-docker-cho-issue-7).

## 5. Tiến độ và tiêu chí hoàn thành

| Ngày | Mốc bàn giao chung |
|---|---|
| 1–2 | TV1 bàn giao giao diện mẫu và xác thực cơ bản. TV4 chuẩn bị backend và database thử. TV5 chuẩn bị SKU mẫu. TV2–TV5 thống nhất với TV1 đường dẫn, phương thức, JSON và mã lỗi cho từng API. |
| 3–5 | Chạy từ đăng nhập đến lọc A32, thêm giỏ, đặt COD và xem đơn trong trang quản trị. |
| 6–7 | Chạy nhập kho, xác nhận COD, checkout QR và đối soát. Kiểm tra một đơn thiếu hàng và một đơn QR hết hạn. |
| 8–9 | Chạy trọn hai luồng COD và QR đến giao hàng. Thử tranh máy cuối, hủy đơn và gửi lặp. |
| 10–12 | Kiểm thử phân quyền, giao thất bại, hoàn tiền, bảo hành và đánh giá. Khóa tính năng, sửa lỗi và chụp bằng chứng. |
| 13–14 | Tổng hợp báo cáo, tập bảo vệ, chạy lại trên máy trình chiếu và dự phòng sự cố. |

Mỗi người viết phần báo cáo nghiệp vụ của mình, chuẩn bị ít nhất một ca thành công và một ca ngoại lệ.

<a id="git-ci"></a>

## 6. Quy trình Git và CI bắt buộc

### Bước 1. Tạo nhánh trước khi sửa file

Chạy tại thư mục gốc. Kiểm tra `git status` trước khi đổi nhánh. Nếu còn thay đổi của việc khác, lưu chúng trên nhánh tương ứng trước. Ví dụ TV2 làm giỏ hàng có thể dùng các lệnh sau.

```sh
git status
git switch main
git pull --ff-only origin main
git switch -c feature/tv2-cart
git branch --show-current
```

Dòng cuối phải in ra nhánh mới. Tên nhánh nên nêu rõ nhiệm vụ, ví dụ `feature/tv1-login`, `fix/tv3-order-cancel`, `feature/tv4-qr` hoặc `feature/tv5-catalog`. Nếu lỡ sửa file trên `main` và chưa commit, dùng `git switch -c ten-nhanh-moi` ngay để mang thay đổi sang nhánh riêng.

### Bước 2. Kiểm tra, commit và push nhánh của mình

Chạy kiểm thử liên quan theo [hướng dẫn Docker](DOCKER.md). Thay đường dẫn và tên nhánh trong ví dụ bằng phần việc thực tế. Kiểm tra danh sách file trước khi commit, không đưa `.env`, thông tin đăng nhập hay dữ liệu thật vào Git.

```sh
git status
git add -- frontend/src/features/cart backend/src/main/java/com/laptopstore/cart
git diff --cached --stat
git diff --cached --check
git commit -m "Thêm chức năng cập nhật số lượng trong giỏ"
git push -u origin feature/tv2-cart
```

### Bước 3. Mở pull request và đợi CI

1. Trên GitHub chọn **Compare & pull request**. Đặt base là `main` và compare là nhánh vừa push. Ghi cách kiểm tra, đính kèm ảnh nếu sửa giao diện và mẫu JSON nếu đổi API.
2. [CI](../.github/workflows/ci.yml) chạy khi push lên nhánh và khi mở, mở lại hoặc cập nhật pull request vào `main`. Job **Build and test** kiểm tra Docker Compose, build ứng dụng, chạy kiểm thử Spring Boot và React, kiểm tra kết nối qua Vite và chạy SQL trên PostgreSQL sau khi Flyway tạo bảng.
3. Nếu lỗi, mở **Checks → Build and test** để xem bước thất bại. Sửa trên chính nhánh đó rồi commit và chạy `git push`. Pull request tự cập nhật. Nếu có xung đột, chạy `git fetch origin` và `git merge origin/main` trên nhánh đang làm, giải quyết xung đột, kiểm thử rồi push lại.
4. Chỉ merge qua pull request sau khi CI của thay đổi mới nhất đạt. Bắt đầu nhiệm vụ kế tiếp bằng một nhánh mới từ `main`.

**Lưu ý cho người quản lý repo** — Workflow kiểm tra code sau khi push. Để GitHub từ chối push trực tiếp lên `main`, cần bật quy tắc bảo vệ nhánh riêng, yêu cầu pull request và đặt `Build and test` là kiểm tra bắt buộc.

**Tài liệu đối chiếu** · [Định hướng dự án](DINH-HUONG-DO-AN.md) · [Thiết kế dữ liệu và Flyway V5](THIET-KE-DATABASE.md) · [Cấu hình](NGHIEP-VU-CAU-HINH.md) · [Đơn và kho](NGHIEP-VU-DON-HANG-TON-KHO.md) · [Thanh toán QR](NGHIEP-VU-THANH-TOAN-QR.md)
