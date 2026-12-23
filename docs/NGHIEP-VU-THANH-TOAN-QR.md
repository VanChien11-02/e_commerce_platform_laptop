# Chuyển khoản QR và giữ hàng theo SKU

**Hướng 1 đã chọn.** Cửa hàng nhận COD và chuyển khoản QR. Quản trị viên đối chiếu thủ công trên tài khoản nhận. Chỉ quản trị viên được xác nhận tiền đã về. Nhóm không xây ngân hàng mô phỏng hoặc kết nối nhận giao dịch tự động. Nhóm cũng chọn quản lý nhà cung cấp đơn giản, phiếu nhập và tự cộng kho khi xác nhận thực nhận. Tài liệu này bổ sung cho [đơn hàng và tồn kho](./NGHIEP-VU-DON-HANG-TON-KHO.md) và [quy tắc cấu hình](./NGHIEP-VU-CAU-HINH.md).

**Quy tắc giữ hàng cho bản demo.** Khách có 15 phút để chuyển. Trong giờ có người trực, cửa hàng có thêm 15 phút đối chiếu. Ngoài giờ, xem [chính sách ngoài giờ và cách hạn chế giữ hàng ảo](#ngoai-gio). Hạn giữ được xác định lúc tạo đơn, khách bấm báo chuyển không làm thay đổi hạn. Các mốc là giả định của nhóm. Đồ án dùng dữ liệu giả lập, mã minh họa không dùng chuyển tiền thật. Chưa tích hợp tài khoản ngân hàng, thông báo tự động hay hoàn tiền tự động.

## 1. Cửa hàng hứa điều gì với khách?

Cửa hàng chỉ mời chuyển tiền sau khi đã giữ đủ tất cả SKU. Giá, phí giao, voucher và tổng tiền được chốt tại lần tạo đơn. Khách không phải chuyển lại khi đã chuyển nhưng web chưa cập nhật. Quản trị viên kiểm tra lịch sử ghi có trên tài khoản nhận trước khi cho soạn giao.

| Quyết định | COD | QR chuyển khoản trước |
|---|---|---|
| Thêm vào giỏ | Chưa giữ | Chưa giữ |
| Đặt hàng | Đơn chờ, chưa giữ | Tạo đơn và giữ trọn đơn trước khi hiện QR |
| Xác nhận | Kiểm tra đủ hàng rồi giữ | Kiểm tra đúng tiền và giữ hàng còn hiệu lực. Chuyển phần giữ tạm thành giữ cho đơn đã xác nhận |
| Bàn giao | Xuất kho và giảm giữ | Giống COD nhưng phải xác minh đã thu đủ, tiền thu hộ bằng 0 |
| Giao thành công | Ghi nhận COD, bắt đầu bảo hành | Không ghi thu lần hai, bắt đầu bảo hành |
| Giao thất bại | Không thu COD | Giữ lịch sử tiền đã nhận, xử lý khoản phải hoàn riêng sau khi xác minh |

**Tác động đến khách COD.** Nếu đơn COD mới chờ xác nhận thì đơn QR đến sau vẫn có thể giữ chiếc cuối. Nếu đơn COD đã xác nhận, đơn QR không thể lấy chiếc đó. Cả hai phương thức dùng cùng số tồn khả dụng. Giao diện COD cần nói rõ đơn chờ chưa giữ máy.

## 2. Luồng minh họa cho đơn DH1042

![Quản trị viên đối chiếu thủ công và xử lý khoản thu chưa khớp](../images/04-thanh-toan-qr.svg)

A32 là phiên bản RAM 32 GB, SSD 512 GB của mẫu A15. Còn 1 máy. Đơn gồm 1 A32 giá 17.900.000 đ, mã LAP300 giảm 300.000 đ và miễn phí giao. Tổng cần nhận là **17.600.000 đ**.

1. Khách kiểm tra địa chỉ, cấu hình, giá cuối và chọn chuyển khoản QR. Máy chủ kiểm tra lại giá, mã ưu đãi và lượng còn bán. Nếu thiếu một dòng, dừng trước khi phát QR và không giữ dòng nào.
2. Lúc 10:00, hệ thống tạo đơn chờ xác nhận, giữ 1 A32 và tạo mã nội dung duy nhất `LT1042`. Sau khi lưu thành công, trang thanh toán mới hiện QR. Tồn đạt chuẩn vẫn là 1, giữ 1, có thể bán 0.
3. Khách quét QR bằng ứng dụng ngân hàng, kiểm tra người nhận, số tiền, nội dung và xác nhận trong ứng dụng. QR có thể mang sẵn thông tin người nhận, số tiền và nội dung theo [mô tả của NAPAS](https://napas.com.vn/napas-va-cac-ngan-hang-chinh-thuc-ra-mat-thuong-hieu-vietqr-va-dich-vu-chuyen-tien-nhanh-napas247-bang-ma-qr-182755.htm).
4. Khách có thể bấm **Tôi đã chuyển khoản**. Hệ thống ghi giờ báo, ẩn QR, chuyển sang chờ đối chiếu và đưa đơn lên danh sách cần kiểm tra. Nút này không bắt buộc, không xác nhận tiền và không gia hạn giữ máy. Nếu khách quên bấm, quản trị viên vẫn có thể đối chiếu.
5. Giả sử tài khoản cửa hàng được ghi có lúc 10:14. Quản trị viên kiểm tra lúc 10:22, xác nhận đúng khoản thu. Hệ thống ghi nhận tiền, xác nhận đơn và giữ nguyên đúng một máy. Từ đây việc hết hạn chờ chuyển tiền không còn áp dụng.
6. Khi bàn giao, trong kho từ 1 xuống 0, đang giữ từ 1 xuống 0, có thể bán vẫn là 0. Phiếu giao ghi **thu hộ 0 đ**. Khi giao thành công mới tính bảo hành. Báo cáo ghi một khoản tiền vào 17.600.000 đ, không cộng thêm khi giao.

### Những gì khách cần nhìn thấy

![Khách báo chuyển không thay đổi hạn giữ hàng hoặc xác nhận thanh toán](../images/05-bao-chuyen-khoan.svg)

| Màn hình | Thông tin và thao tác |
|---|---|
| Chờ chuyển khoản | Mã đơn, cấu hình, QR, ngân hàng, tên người nhận, tài khoản, số tiền, nội dung có nút sao chép, hạn tuyệt đối và đếm ngược. Có thể mở lại từ đơn của tôi. |
| Chờ đối chiếu | “Cửa hàng đang kiểm tra giao dịch. Nếu bạn đã chuyển, vui lòng không chuyển lại.” Hiện mốc giữ hàng và cách liên hệ bằng mã đơn. |
| Đã xác nhận | “Đã nhận 17.600.000 đ. Đơn đang được chuẩn bị. Khi nhận máy bạn không cần trả thêm.” |
| Đã hết hạn giữ | “Cửa hàng không còn giữ máy cho đơn này. Nếu đã chuyển tiền, vui lòng liên hệ kèm mã DH1042 và mã giao dịch. Không chuyển thêm.” |

Một QR chuyển khoản thông thường giúp điền lệnh chuyển. Trong mô hình này, web không có kết nối đọc giao dịch nên không tự biết tiền đã về. Việc ẩn QR chỉ kết thúc lời mời thanh toán của cửa hàng. Khách có thể đã lưu ảnh hoặc lập lệnh từ trước, vì vậy vẫn cần xử lý tiền đến muộn.

## 3. Hai mốc thời gian và ba phương án xử lý

| Phương án | Ưu điểm | Rủi ro |
|---|---|---|
| Nhả đúng phút 15 nếu chưa xác nhận | Giữ kho ngắn | Tiền vừa về nhưng admin chưa thấy, máy đã bán cho người khác |
| Giữ đến khi admin quyết định | Có thể đối chiếu từng đơn trước khi nhả | Đơn bỏ quên có thể giữ hàng cả đêm |
| **15 phút chuyển + 15 phút kiểm tra có giới hạn** | Cho admin thời gian kiểm tra và có trần giữ máy | Cần kiểm tra đều, vẫn có thể trễ. Phải quản lý giao dịch chưa khớp |

**Ví dụ trong giờ trực.** Thời hạn tính từ lúc tạo đơn thành công theo đồng hồ máy chủ. Các mốc dưới đây cùng múi giờ Việt Nam.

- **Từ 10:00 đến trước 10:15.** Cho chuyển tiền. Khách báo đã chuyển sớm thì ẩn QR sớm. Admin có thể xác minh và duyệt ngay khi thấy đúng khoản thu.
- **Từ 10:15 đến trước 10:30.** Ẩn QR dù khách chưa bấm nút. Chuyển đơn chưa xác minh vào hàng đợi đối chiếu. Vẫn giữ máy. Admin có thể duyệt khoản đúng đã về trong giai đoạn này nếu máy vẫn đang được giữ. Chưa thấy tiền thì để chờ và kiểm tra lại.
- **Từ 10:30.** Nếu chưa duyệt thì kết thúc giữ tạm đúng một lần, hủy đơn với lý do hết hạn giữ, để lại hồ sơ đối chiếu. Nếu đã ghi nhận tiền chưa khớp, tiếp tục xử lý khoản đó. Không tự kết luận khách chưa chuyển. Các đơn đã được duyệt trước hạn vẫn giữ máy để giao.

Tải lại trang, đóng trình duyệt, mở trên máy khác hoặc báo đã chuyển nhiều lần đều không đổi hai mốc. Nút “Hủy vì chưa chuyển” chỉ dành cho khách chưa báo chuyển và trước hạn thanh toán. Nếu đã báo chuyển, yêu cầu hủy đi qua cửa hàng. Trường hợp hủy sớm mà tiền vẫn về đi theo quy trình tiền đến sau hủy.

<a id="ngoai-gio"></a>

### Chính sách ngoài giờ và cách hạn chế giữ hàng ảo

![Kiểm tra hạn mức tài khoản và SKU trước khi cho phép giữ máy ngoài giờ](../images/06-qr-ngoai-gio.svg)

**Vấn đề.** Lúc 23:05, một khách đã chuyển tiền, một khách khác chỉ bấm báo. Khi chưa kiểm tra được tài khoản nhận, cả hai có thể để lại dữ liệu giống nhau trên website. Bắt nhập mã giao dịch hay tải ảnh giúp tìm giao dịch, nhưng không đủ căn cứ cấp quyền giữ máy lâu hơn. Nếu tự gia hạn theo nút bấm, người báo sai được lợi còn khách chuyển thật quên bấm lại mất quyền giữ.

**Thông số dùng thử của cửa hàng.** Giả sử có người trực từ 08:00 đến 21:00 mỗi ngày. Chọn một trong hai khung ngay khi tạo đơn, trước khi mời khách chuyển tiền.

| Điều kiện lúc tạo đơn | Hạn chuyển | Hạn giữ tạm tối đa |
|---|---|---|
| Trong ca và còn đủ 30 phút để xử lý | Sau 15 phút | Sau 30 phút |
| Ngoài ca hoặc ca còn dưới 30 phút, đủ điều kiện nhận QR ngoài giờ | Sau 15 phút | 08:30 của ca sáng kế tiếp |
| Không đủ điều kiện nhận QR ngoài giờ | Chưa phát QR | Chưa giữ. Đề nghị COD nếu còn hàng hoặc chờ cửa hàng mở lại |

Ví dụ đặt lúc 23:00 thì hạn chuyển là 23:15 và hạn giữ là 08:30 sáng hôm sau. Đặt lúc 07:50 thì hạn chuyển là 08:05 và hạn giữ là 08:30 cùng ngày. Đây là một giới hạn tối đa, admin có thể duyệt sớm khi thấy tiền. Nếu không có ca sáng hôm sau hoặc không có người đối chiếu theo lịch, tạm dừng nhận QR ngoài giờ và thông báo trước khi đặt.

#### Các giới hạn cần kiểm tra trước khi giữ kho

1. **Giới hạn mỗi tài khoản.** Mỗi tài khoản có tối đa một đơn QR đang giữ tạm. Mở lại đơn hiện có nếu bấm đặt lặp. Ngoài giờ, mỗi tài khoản chỉ tạo tối đa một phiên giữ qua ca, kể cả khi tự hủy, mỗi phiên tối đa một máy. Giờ trực vẫn cho mua nhiều sản phẩm. Nếu chưa có xác minh số điện thoại, không coi số tự nhập là bằng chứng định danh.
2. **Giới hạn chung theo SKU.** Bản thận trọng chỉ cho giữ qua ca tối đa một chiếc của mỗi SKU trên toàn cửa hàng và chỉ khi sau khi giữ còn ít nhất một chiếc khả dụng. Áp dụng ngay cả khi khách dùng nhiều tài khoản. Kiểm tra cả hạn mức và tồn trong cùng giao dịch. Nếu đã có một phiên giữ qua ca cho A32 thì không nhận thêm phiên qua ca cho A32 cho đến khi phiên trước kết thúc. Giới hạn này áp dụng cho việc cấp giữ tạm, không ngăn các giao dịch hợp lệ khác sau đó.
3. **Không cho kéo dài bằng thao tác lặp.** Khách có thể báo chuyển một lần trên đơn của mình trong thời gian cho phép. Chỉ ghi giờ báo đầu tiên, ẩn QR và đưa vào hàng chờ kiểm tra. Không đổi thời hạn, số lượng giữ, giá, trạng thái đã thu hoặc thứ tự ưu tiên theo giờ hết giữ. Tải lại, bấm lặp, đóng trình duyệt hoặc mở thiết bị khác không thay đổi kết quả.
4. **Đối chiếu tất cả đơn.** Đầu ca, admin rà cả đơn không bấm báo, ưu tiên hạn giữ gần nhất. Đối chiếu khoản ghi có qua kênh chính thức của ngân hàng. Nếu khớp đủ thì xác nhận, giữ nguyên số lượng đang giữ. Nếu chưa thấy tiền, kiểm tra lại trước hạn. Đúng hạn, đơn chưa duyệt hết giữ và được lưu để đối chiếu muộn theo mục 4.

**Đánh đổi.** Bản thận trọng chấp nhận hạn chế QR cho chiếc cuối ngoài giờ và có thể làm người mua thật lỡ cơ hội mua. Nếu muốn QR khả dụng 24/7 cho mọi SKU, nhóm có thể bỏ điều kiện chừa một máy nhưng phải chấp nhận nguy cơ chiếc cuối bị giữ cả đêm. Giới hạn theo tài khoản riêng lẻ không khắc phục được tình huống này. Nếu muốn tự xác minh cả đêm, cần nguồn thông tin ghi có đáng tin cậy từ phía nhận. Trong đồ án, quản trị viên dùng bảng kê mẫu để minh họa bước đối chiếu.

#### Chống lạm dụng mà không phạt nhầm

- Quy tắc chính dùng hạn mức và thời hạn, không yêu cầu hệ thống kết luận khách gian lận. Phân biệt “hết hạn, chưa xác minh” với “đã rà giao dịch nhưng chưa tìm được khoản khớp”.
- Chỉ cân nhắc hạn chế thêm sau khi admin rà lại, ví dụ hai lần báo chuyển không khớp trong 7 ngày thì tạm dừng tạo phiên QR qua đêm 24 giờ, vẫn có thể liên hệ hoặc dùng COD. Đây là phần mở rộng. Không tính trường hợp admin kiểm tra trễ, đang tra soát, chuyển thiếu, sai nội dung hoặc trục trặc ngân hàng. Có cách gỡ hạn chế và sửa lịch sử khi tìm thấy tiền.
- Nếu khách đã chuyển nhưng không bấm báo, vẫn đối chiếu bình thường. Nếu ghi có được phát hiện sau khi nhả máy, liên hệ để xử lý khoản đã nhận. Không mời chuyển lại. Không lấy máy của một đơn khác.

#### Ca kiểm thử bổ sung

| Ca | Thử nghiệm | Kết quả mong đợi |
|---|---|---|
| C1 | Cùng đặt lúc 23:00 trên hai SKU đủ điều kiện. Một người bấm báo, một người không bấm | Cùng hạn chuyển 23:15 và hạn giữ 08:30. Không ai được tự xác nhận tiền. |
| C2 | Khách báo sai, bấm nhiều lần, tải lại, mở thiết bị khác | Một lượt báo có hiệu lực, không thêm hàng hoặc thời gian. Hết hạn nếu chưa duyệt. |
| C3 | Khách chuyển đúng nhưng quên bấm. Admin thấy tiền lúc 08:10 | Được xác nhận, không giữ lần hai, không nhả lúc 08:30. |
| C4 | SKU còn hai máy, hai tài khoản cùng xin giữ ngoài giờ | Chỉ một được cấp giữ tạm, còn một máy khả dụng. |
| C5 | SKU chỉ còn một máy vào 23:00 | Theo bản thận trọng, thông báo giới hạn trước khi nhận tiền. Không phát QR, không giữ máy. |
| C6 | Hủy đơn chưa chuyển rồi đặt lại ngay trong cùng ca đêm | Nhả máy đúng một lần, không cấp phiên giữ qua ca thứ hai cho cùng tài khoản. |
| C7 | Tiền đã về, admin vắng mặt đến 08:40 | Tồn được nhả đúng hạn. Khi phát hiện tiền, đưa vào xử lý riêng, không đánh dấu khách gian lận. |
| C8 | Đặt lúc 20:30, 20:31 và 07:50 với lịch trực nêu trên | Hạn giữ lần lượt là 21:00, 08:30 hôm sau và 08:30 cùng ngày. |

## 4. Quản trị viên kiểm tra gì?

Màn hình cần lọc đơn QR chưa xác minh và giao dịch cần xử lý, ưu tiên đơn sắp hết giữ. Hiển thị số tiền phải thu, mã nội dung, thời điểm tạo, hạn, giờ khách báo chuyển và người phụ trách.

**Trước khi xác nhận**, đối chiếu trực tiếp giao dịch ghi có trên tài khoản cửa hàng với số tiền cuối, nội dung, thời gian và mã giao dịch. Lưu riêng giờ ngân hàng ghi có và giờ admin kiểm tra. Một mã giao dịch của cùng tài khoản nhận chỉ được ghi nhận một lần. Ảnh chụp được dùng để tra cứu thêm, tuyệt đối không duyệt giao máy chỉ dựa vào ảnh. Xem [khuyến cáo về giả mạo biên lai chuyển khoản](https://vksdanang.gov.vn/hoat-dong-cua-vksnd-khu-vuc/vksnd-khu-vuc-3-thong-qua-cong-tac-xet-xu-dua-ra-mot-so-khuyen-cao-nham-nang-cao-canh-giac-doi-voi-toi-pham-lua-dao-bang-thu-doan-gia-mao-bien-lai-giao-dich-chuyen-khoan-1453.html).

Phân biệt mã `LT1042` do cửa hàng tạo để tìm đơn và mã giao dịch do ngân hàng cung cấp để phân biệt các lần nhận tiền. Hai khách có thể chuyển cùng số tiền, một khách cũng có thể chuyển hai lần cùng nội dung.

| Ngoại lệ | Quyết định về tiền | Quyết định về máy |
|---|---|---|
| Khách báo đã chuyển nhưng không thấy giao dịch | Chờ đối chiếu, không yêu cầu chuyển lại | Chỉ giữ đến mốc quy định |
| Chuyển thiếu, ví dụ 17.000.000 đ | Ghi nhận thực nhận, còn thiếu 600.000 đ. Liên hệ khách, chỉ duyệt nếu đối chiếu đủ các khoản trước hạn | Chưa bàn giao, không tự gia hạn |
| Thừa tiền hoặc chuyển hai lần | Ghi đủ từng khoản thực nhận. Xác minh phần đủ cho đơn, theo dõi khoản thừa cần hoàn riêng | Một đơn chỉ giao một lần |
| Sai nội dung | Đưa khoản tiền vào danh sách chưa khớp, tra bằng mã giao dịch và giờ nhận. Tránh ghép chỉ theo số tiền | Chỉ duyệt khi đã khớp đúng đơn và giữ còn hiệu lực |
| Tiền đến sau hủy hoặc được phát hiện sau khi nhả máy | Ghi đủ tiền, liên hệ khách. Nếu còn hàng và khách đồng ý, tạo đơn thay thế có liên kết khoản thu cũ. Nếu hết hoặc khách không đồng ý, theo dõi hoàn thủ công | Không tự khôi phục đơn, không lấy máy của đơn khác, không yêu cầu khách trả lần hai |
| Đã thu đủ rồi hủy trước giao | Lưu lịch sử thu, tạo khoản chờ hoàn. Ghi ngày, số tiền, mã hoàn khi hoàn tất | Nhả phần giữ đúng một lần khi việc hủy được duyệt |
| Đã thu đủ nhưng khách từ chối khi giao | Ghi nhận cần xử lý tiền đã thu theo chính sách cửa hàng, kiểm tra và xác minh trước khi hoàn | Chờ máy về, kiểm tra rồi nhập lại máy đạt chuẩn |

Bản hai tuần có thể xử lý các trường hợp tiền thiếu, thừa và khoản đến muộn qua một danh sách “Cần xử lý” với ghi chú, kết quả và mã tham chiếu. Việc hoàn tiền do admin thực hiện bên ngoài web, dùng dữ liệu giả lập khi bảo vệ. Không yêu cầu mật khẩu, mã OTP hay thông tin đăng nhập ngân hàng của khách.

## 5. Dữ liệu và quy tắc cho nhóm lập trình

Giữ 7 trạng thái đơn hàng đã thống nhất. Phân biệt lý do chờ bằng phương thức và trạng thái thanh toán. Trường hợp hết giữ dùng “Đã hủy” kèm lý do. Khoản tiền và khoản hoàn có thể còn cần xử lý sau khi đơn đã kết thúc.

| Nhóm thông tin | Dữ liệu tối thiểu |
|---|---|
| Đơn | Mã đơn, phương thức, khách, địa chỉ, tổng cần thu, trạng thái đơn, lý do hủy, các dòng SKU và giá đã chốt |
| Thanh toán QR | Mã nội dung duy nhất, hạn chuyển, hạn giữ, lúc khách báo, trạng thái chờ chuyển / chờ đối chiếu / đã thanh toán / hết hạn / cần xử lý |
| Giữ hàng | SKU và số lượng theo dòng đơn, trạng thái giữ tạm / giữ đã xác nhận / đã nhả / đã xuất. Mốc hết hạn chỉ áp dụng giữ tạm |
| Giao dịch đối chiếu | Tài khoản cửa hàng, mã giao dịch, số tiền thực nhận, nội dung, giờ ghi có, giờ kiểm tra, người duyệt, liên kết đơn nếu khớp. Mã giao dịch duy nhất trong từng tài khoản nhận |
| Hoàn tiền | Tham chiếu khoản thu, số phải hoàn, đang chờ / đã hoàn, thời gian, người thực hiện và mã hoàn. Không xóa khoản thu ban đầu |

**Còn bán = Tồn đạt chuẩn − Giữ tạm QR còn hiệu lực − Giữ cho đơn đã xác nhận chưa bàn giao.**

Đếm mỗi dòng hàng một lần. Với một kho, giao toàn đơn và không tách kiện, có thể lưu trạng thái giữ một lần trên đơn, lấy số lượng từ dòng hàng cố định. Khi tổng hợp, chỉ tính giữ tạm còn hạn và các đơn đã xác nhận chưa xuất. Không duy trì thêm một bộ đếm độc lập nếu chưa có cơ chế bảo đảm khớp.

### Bốn thao tác phải bảo đảm nhất quán

1. **Tạo đơn.** Dùng một mã yêu cầu duy nhất cho lần đặt. Kiểm tra lại mọi SKU, giá và voucher trên máy chủ. Khóa các dòng tồn theo cùng thứ tự với COD. Lưu đơn, giữ đủ mọi SKU và mã thanh toán trong một giao dịch. Nếu không đủ thì hoàn tác toàn bộ. Nếu QR hiển thị lỗi, cho mở lại cùng đơn với hạn cũ.
2. **Xác nhận tiền.** Kiểm tra quyền admin, khoản thu chưa dùng cho đơn khác, đơn còn chờ và chưa quá hạn giữ theo giờ máy chủ sau khi khóa. Cập nhật kết quả đối chiếu, xác nhận đơn và chuyển giữ tạm thành giữ đã xác nhận cùng lúc. Khoản thu thật vẫn phải được ghi nhận để xử lý riêng nếu đơn đã hết hạn.
3. **Hết hạn hoặc hủy.** Máy chủ kiểm tra định kỳ, ví dụ mỗi phút. Các thao tác xem tồn, giữ mới và duyệt cũng kiểm tra hạn trực tiếp để tránh phụ thuộc tác vụ chạy trễ. Chỉ nhả nếu đang giữ tạm và đã hết hạn hoặc hủy hợp lệ. Khi hết hạn và duyệt trùng nhau, chỉ một thao tác được quyết định kết quả. Đến đúng mốc hết giữ thì xử lý theo nhánh hết hạn. Đơn đã xác nhận không bị tác vụ tự hủy.
4. **Xuất kho.** Chặn bàn giao đơn QR chưa đối chiếu đủ. Giảm trong kho và lượng giữ cùng lần bàn giao. Không ghi thêm khoản thu khi phát hàng. Nếu chuyển khoản bị ghi nhận muộn, một khoản chỉ được phân bổ cho một đơn thực hiện, truy vết lại cả đơn cũ và đơn thay thế.

## 6. Kịch bản thuyết trình và kiểm thử

Dùng đồng hồ mô phỏng để nhảy tới các mốc. Dùng bảng kê mẫu ngoài website để quản trị viên tự đối chiếu và nhập mã giao dịch khi demo. Không quét chuyển tiền thật. Các ca sau là kết quả mong đợi khi xây dựng website.

| Ca | Tình huống | Kết quả mong đợi |
|---|---|---|
| 01 | Đơn QR mua A32 cuối cùng khi một đơn COD còn chờ | QR giữ được máy. COD bị chặn khi xác nhận. Đảo lại thứ tự nếu COD đã xác nhận thì không hiện QR. |
| 02 | Hai khách đặt QR đồng thời cho A32 cuối | Chỉ một đơn giữ được và thấy QR. |
| 03 | Đơn có A16 và A32, thiếu A32 | Không giữ riêng A16. Không phát yêu cầu thanh toán. |
| 04 | Khách tải lại hoặc bấm đặt hai lần | Một đơn, một mã, một lượt giữ, hạn cũ. |
| 05 | Tiền về 10:14, admin duyệt 10:22, khách quên báo | Vẫn duyệt được. Qua 10:30 giữ đúng 1 máy. Khi giao thu hộ 0 đ. |
| 06 | Bấm đã chuyển nhưng không có giao dịch | Chưa được giao. Đúng 10:30 hết giữ kể cả khi đã đóng trình duyệt. |
| 07 | Tiền về 10:14, admin phát hiện 10:35, máy đã bán | Không tự giành lại máy. Xử lý đơn thay thế với sự đồng ý của khách nếu có hàng hoặc theo dõi hoàn. |
| 08 | Duyệt trùng lúc hết hạn | Một kết quả duy nhất. Không có đơn xác nhận thiếu hàng hoặc giữ âm. |
| 09 | Dùng lại cùng mã giao dịch cho hai đơn | Chặn lần gán thứ hai. |
| 10 | Thiếu, thừa, sai nội dung hoặc hai khoản cùng số tiền | Lưu từng giao dịch, không tự duyệt qua số tiền hoặc ảnh. |
| 11 | Hủy đơn QR đã trả tiền trước giao | Ghi nhận nhả hàng và chờ hoàn. Chỉ đánh dấu đã hoàn khi có căn cứ. |
| 12 | Giao thất bại sau trả trước | Chưa nhập kho trước khi nhận lại, chưa tính bảo hành, khoản tiền vẫn được theo dõi. |

**Thông điệp bảo vệ.** QR là cách khách lập lệnh chuyển. Căn cứ giao hàng nằm ở khoản ghi có đã đối chiếu cùng phần hàng còn được giữ. Khi dữ liệu ngân hàng đến muộn, hệ thống phải giải quyết cả nghĩa vụ với khách đã trả tiền và quyền của người đang được giữ máy.
