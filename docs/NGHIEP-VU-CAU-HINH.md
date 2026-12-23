# Bán laptop theo cấu hình có sẵn

Tài liệu thảo luận cho [đồ án website bán laptop](./DINH-HUONG-DO-AN.md). Mã máy, giá và số lượng dưới đây là dữ liệu minh họa. Tồn khả dụng là số còn bán được. Xem [quy tắc giữ hàng theo phương thức thanh toán và xuất kho khi bàn giao](./NGHIEP-VU-DON-HANG-TON-KHO.md).

## 1. Cửa hàng bán gì?

Khách xem một mẫu laptop và chọn một phiên bản hoàn chỉnh do cửa hàng đăng bán. Mỗi phiên bản có một mã hàng riêng, gọi là SKU. Hai chiếc máy giống hệt nhau có thể dùng chung SKU và được ghi nhận bằng số lượng 2. Nhóm chưa cần theo dõi số serial của từng chiếc.

**Ví dụ mẫu A15, cùng thế hệ, thân máy, màn hình, CPU và màu sắc**

| SKU | RAM | SSD | Giá bán | Tồn khả dụng | Cách hiển thị |
|---|---:|---:|---:|---:|---|
| A8 | 8 GB | 512 GB | 14.900.000 đ | 0 | Tạm hết hàng |
| A16 | 16 GB | 512 GB | 16.900.000 đ | 2 | Chọn mua được |
| A32 | 32 GB | 512 GB | 17.900.000 đ | 1 | Chọn mua được |
| A16T | 16 GB | 1 TB | 18.900.000 đ | 2 | Chọn mua được |

Cửa hàng có 5 chiếc A15 có thể bán. Khách cần hai chiếc A32 vẫn phải nhận thông báo chỉ còn một chiếc. A15 có RAM 32 GB ở bản A32 và SSD 1 TB ở bản A16T, nhưng không có chiếc nào mang đồng thời hai đặc điểm này.

![Bốn cấu hình A15 có giá và tồn độc lập](../images/02-cau-hinh.svg)

## 2. Quản trị viên nhập hàng thế nào?

1. Tạo mẫu A15 một lần. Chọn một hoặc nhiều danh mục, nhập hãng, tên mẫu, thế hệ, hình ảnh và mô tả dùng chung. Chỉ ghi thông số chung khi mọi cấu hình đều đúng như vậy.
2. Thêm từng cấu hình có sẵn. Chọn CPU và GPU từ danh mục chuẩn, nhập mã SKU, RAM, SSD, màu, giá bán, số tháng bảo hành và trạng thái kinh doanh. Tồn ban đầu bằng 0. Giá vốn và số lượng ghi ở lần nhập kho.
3. Kiểm tra mã duy nhất toàn cửa hàng, giá bán dương, tồn là số nguyên không âm. Trong cùng mẫu máy, phân biệt theo tổ hợp CPU, RAM, SSD, GPU và màu sắc do cửa hàng khai báo sẵn. Chặn nhập trùng cả tổ hợp. Hiện rõ các thuộc tính khác nhau trên nhãn lựa chọn. Ví dụ A15 bên dưới chỉ khác RAM và SSD.
4. Ghi biến động IMPORT cho 3 chiếc A32 thì tăng tồn A32 từ 1 lên 4. Nhập bản 32 GB / 1 TB lần đầu thì tạo SKU mới. Tránh chỉnh A32 thành cấu hình khác vì các đơn trước đã dùng mã này.
5. Khi ngừng kinh doanh một cấu hình, ẩn lựa chọn mua mới và giữ lịch sử. Các đơn đã chốt vẫn hiển thị cấu hình, giá và bảo hành lúc mua.

**Ranh giới giữa hai mẫu.** Với đồ án, nên nhóm các phiên bản cùng thiết kế và thế hệ. Nếu hai máy chỉ trùng tên thương mại nhưng khác thế hệ, thiết kế hoặc thông số được mô tả chung, tách thành hai mẫu để tránh đăng sai ảnh và mô tả. Mẫu chỉ có một cấu hình vẫn dùng một SKU, màn hình tự chọn bản đó.

## 3. Khách nhìn thấy gì?

### Danh sách và bộ lọc

Áp dụng điều kiện cho từng SKU đang bán, còn hàng. Trong cùng một nhóm có thể chọn nhiều giá trị thay thế nhau, chẳng hạn hãng A hoặc B. Giữa các nhóm, một SKU phải thỏa đồng thời hãng, giá, RAM, SSD và các điều kiện khác. Sau đó gom theo mẫu để mỗi mẫu xuất hiện một lần.

| Thao tác | Kết quả mong đợi với A15 |
|---|---|
| Xem tất cả | Một thẻ A15, giá từ 16.900.000 đ. Bản 14.900.000 đ đã hết hàng. |
| Lọc RAM 16 GB | Hai bản khớp, thẻ A15 hiện giá từ 16.900.000 đ. |
| Lọc RAM 32 GB | Chỉ A32 khớp, hiện 17.900.000 đ. Mở chi tiết chọn sẵn A32. |
| Lọc RAM 32 GB và giá dưới 17 triệu | Không có A15. A16 rẻ hơn nhưng sai RAM. |
| Lọc RAM 32 GB và SSD 1 TB | Không có A15. Mẫu B14 trong dữ liệu chung có B32 đạt cả hai điều kiện. |

Giá dùng để lọc và sắp xếp là giá bán đang hiển thị của cấu hình khớp, trước voucher áp cho cả đơn. Nếu có nhiều bản phù hợp, chọn bản rẻ nhất trong số đó. Khi mở trang chi tiết, mang theo mã phiên bản để chọn đúng cấu hình từ danh sách.

### Trang chi tiết

Với 2–4 phiên bản, dùng mỗi dòng hoặc nút cho một cấu hình đầy đủ, kèm giá. Chỉ cho phép chọn một bản. Nếu CPU, GPU hoặc màu khác nhau thì ghi rõ ngay trên nhãn. Khách có thể chủ động chuyển sang bản khác ngoài bộ lọc ban đầu.

| Tình huống | Hành vi |
|---|---|
| Phiên bản đang bán và còn kho | Chọn được. Cập nhật cùng lúc giá, thông số, tồn và bảo hành. |
| Có bán nhưng hết kho | Hiện nhãn “Tạm hết hàng”, khóa mua. Nếu nhập lại, dùng chính SKU cũ. |
| Tổ hợp chưa từng được tạo | Không có nút tương ứng. Hệ thống cũng từ chối yêu cầu đặt tổ hợp này. |
| Phiên bản ngừng bán | Ẩn khỏi lựa chọn mới. Khách mở liên kết cũ thấy thông báo và có thể tự chọn bản khác. |
| Vừa hết kho sau khi khách mở trang | Báo rõ phiên bản đã hết, giữ lựa chọn để khách biết điều gì xảy ra. Không tự đổi sang bản rẻ hơn. |
| Tất cả phiên bản đều hết | Ẩn khỏi danh sách mặc định còn hàng. Nếu mở qua liên kết trực tiếp, báo hết hàng và khóa mua. |

**Vì sao chọn nút cấu hình nguyên bộ?** Với 3 mức RAM và 2 mức SSD, hai bộ chọn độc lập dễ khiến khách kỳ vọng có 6 tổ hợp. A15 chỉ có 4 phiên bản được đăng và 3 phiên bản còn hàng. Hiển thị trực tiếp từng phiên bản giúp khách thấy ngay cấu hình nào thực sự mua được và giá tương ứng.

## 4. Từ giỏ hàng đến bảo hành

Với [chuyển khoản QR và giữ hàng](./NGHIEP-VU-THANH-TOAN-QR.md), chỉ tạo đơn từ 08:00 đến trước 20:30 giờ Việt Nam, giữ tạm ngay khi tạo đơn, chuyển sang giữ đã xác nhận khi đối chiếu đủ tiền, thu hộ 0 đ. Bảng dưới và các ca hủy đơn chờ trong tài liệu này minh họa COD.

| Mốc | Quy tắc nghiệp vụ |
|---|---|
| Thêm giỏ | Hệ thống nhận mã phiên bản và số lượng, tự kiểm tra mẫu, trạng thái, giá và kho. Hai bản khác nhau cùng mẫu tạo hai dòng. Cùng một SKU thì cộng số lượng nếu tổng không vượt tồn. |
| Đổi phiên bản | Đổi lựa chọn trên trang sản phẩm chỉ tác động lần thêm tiếp theo. Muốn đổi món đã có trong giỏ, khách xóa dòng cũ rồi thêm bản mới. Tính lại tạm tính và điều kiện voucher. |
| Đặt đơn COD | Kiểm tra lại toàn bộ giỏ. Giá thay đổi thì thông báo và yêu cầu khách đồng ý. Lưu tên mẫu, SKU, cấu hình, đơn giá, số lượng và số tháng bảo hành tại thời điểm đặt. Chưa trừ kho, hiển thị “Chờ xác nhận”. |
| Cửa hàng xác nhận | Kiểm tra đủ số lượng từng SKU và giữ hàng cùng lúc với đổi trạng thái. Một dòng thiếu thì toàn đơn vẫn chưa xác nhận và các dòng khác chưa bị giữ. Liên hệ khách, hủy có lý do nếu không đáp ứng được. |
| Hủy | Trước xác nhận, kho không đổi. Sau xác nhận và trước bàn giao, cửa hàng hủy thì nhả đúng SKU và số lượng một lần. |
| Đóng gói và giao | Phiếu soạn hàng có tên, SKU, CPU, RAM, SSD, GPU, màu và số lượng. Khi bàn giao, xuất hàng và giảm lượng đang giữ cùng lúc. Khi đang giao, không cho hủy. Giao thất bại cần nhận và kiểm tra hàng thực tế trước khi đưa lại vào tồn bán được. |
| Sau giao | Ghi nhận COD và ngày giao thành công. Tính hạn theo số tháng đã lưu cho từng dòng hàng. Khách liên hệ bằng mã đơn và SKU. Việc xác minh chiếc máy thực tế do cửa hàng thực hiện thủ công. |

**Ví dụ tiền và kho.** Giỏ gồm 1 A16 và 1 A32. Tổng 34.800.000 đ, dùng mã LAP300 hợp lệ giảm 300.000 đ một lần, miễn phí giao, khách trả 34.500.000 đ. Xác nhận thành công thì A16 còn 1, A32 còn 0, A16T vẫn còn 2. Nếu cửa hàng hủy trước bàn giao thì tồn lần lượt trở về 2, 1, 2.

**Đánh đổi của quy trình COD.** Hai khách có thể cùng gửi yêu cầu mua chiếc cuối. Đơn được cửa hàng xác nhận trước sẽ lấy hàng. Vì vậy màn hình sau đặt cần nói rõ đơn đang chờ kiểm tra.

## 5. Dữ liệu tối thiểu để các phần khớp nhau

![Quan hệ giữa mẫu, SKU, đơn, giao dịch và biến động kho](../images/07-quan-he-du-lieu.svg)

Sơ đồ trên mô tả quan hệ khái niệm. Trong [thiết kế PostgreSQL](THIET-KE-DATABASE.md), mỗi tài khoản có một giỏ hiện hành nên các dòng giỏ tham chiếu trực tiếp người dùng.

| Đối tượng | Dữ liệu chính | Người dùng dữ liệu |
|---|---|---|
| Mẫu laptop | ID mẫu, hãng, các danh mục, tên, thế hệ, ảnh, mô tả chung | Danh mục và trang chi tiết |
| Phiên bản | ID phiên bản, ID mẫu, SKU duy nhất, ID CPU và GPU, RAM, SSD, màu, giá, tồn tính từ kho, số tháng bảo hành, trạng thái bán | Bộ lọc, trang chi tiết, quản trị kho |
| Dòng giỏ | ID người dùng, ID phiên bản, số lượng. Mỗi giỏ chỉ có một dòng cho mỗi phiên bản. | Giỏ hàng và đặt hàng |
| Đơn | Mã đơn, khách, địa chỉ, trạng thái, tạm tính, giảm giá, phí, tổng phải thu, tình trạng thu tiền, ngày giao | Khách và cửa hàng |
| Dòng đơn | ID đơn, ID phiên bản và bản sao thông tin mua tại thời điểm đặt | Soạn hàng, lịch sử, bảo hành, thống kê |

Một mẫu có nhiều phiên bản. Một đơn có nhiều dòng, mỗi dòng bán đúng một phiên bản. Thống kê bán chạy có thể cộng số lượng đã giao theo mẫu, rồi xem từng SKU để quyết định nhập thêm bản nào. Tổng tồn theo mẫu được tính từ các SKU để tránh lệch số khi có đơn hoặc nhập hàng. Một mẫu có thể thuộc cả “Sinh viên” và “Văn phòng” qua `product_categories`. Khi lọc nhiều danh mục, dùng EXISTS để mỗi mẫu chỉ xuất hiện một lần.

## 6. Kiểm thử trước khi bảo vệ

Mỗi ca bắt đầu từ dữ liệu mẫu ở mục 1, trừ khi có mô tả riêng. Đây là kết quả kỳ vọng để kiểm thử khi có website.

| Ca | Thao tác | Kết quả cần quan sát |
|---|---|---|
| 01 | Lọc RAM 32 GB và SSD 1 TB | A15 bị loại, B14 xuất hiện. |
| 02 | Lọc 32 GB, mở A15, đổi từ A32 sang A16 | Giá từ 17,9 xuống 16,9 triệu, RAM và mã hàng trong giỏ đúng bản A16 vừa chọn. |
| 03 | Thử mua A8 hoặc một phiên bản không thuộc A15 từ trang A15 | Từ chối, không tự chuyển sang SKU khác. |
| 04 | Thêm A16 hai lần rồi thêm A32 | Hai dòng, A16 số lượng 2 và A32 số lượng 1. Thêm tiếp A16 bị chặn. |
| 05 | Quản trị viên tăng giá A16 sau khi khách thêm vào giỏ | Khách thấy giá mới trước khi đồng ý đặt. Đơn cũ đã đặt giữ nguyên giá. |
| 06 | Hai đơn chờ mua A32, một đơn có thêm A16. Xác nhận đơn chỉ mua A32 trước. | Đơn còn lại không xác nhận được, A16 vẫn còn 2. A32 không âm. |
| 07 | Hai phiên quản trị đồng thời xác nhận hai đơn mua chiếc A32 cuối | Chỉ một đơn thành công. Thử tuần tự chưa chứng minh được quy tắc này. |
| 08 | Hủy đơn chưa xác nhận, sau đó thử hủy hai lần một đơn đã xác nhận trước giao | Đơn chưa xác nhận không đổi tồn. Đơn đã xác nhận nhả hàng đúng một lần. |
| 09 | Giao một đơn rồi đổi thời hạn bảo hành trong danh mục hoặc ngừng bán SKU | Đơn cũ vẫn hiện đúng cấu hình, giá và hạn đã cam kết. |
| 10 | Nhập lại A8 | A8 chọn được, giá khởi điểm A15 về 14.900.000 đ. Không phát sinh bản trùng. |

**Câu hỏi bảo vệ đáng tập.** Vì sao đội bán hàng thấy A15 còn 5 chiếc mà không thể xác nhận đơn mua hai chiếc A32? Hãy cho xem tồn từng SKU, lọc 32 GB, rồi thử đặt số lượng 2. Câu trả lời nằm ngay trên dữ liệu của cửa hàng.
