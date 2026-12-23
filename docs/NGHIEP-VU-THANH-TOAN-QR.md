# Chuyển khoản QR và giữ hàng theo SKU

**Hướng 1 đã chọn.** Cửa hàng nhận COD và chuyển khoản QR. Quản trị viên đối chiếu thủ công trên tài khoản nhận. Chỉ quản trị viên được xác nhận tiền đã về. Nhóm không xây ngân hàng mô phỏng hoặc kết nối nhận giao dịch tự động. Tài liệu này bổ sung cho [đơn hàng và tồn kho](./NGHIEP-VU-DON-HANG-TON-KHO.md) và [quy tắc cấu hình](./NGHIEP-VU-CAU-HINH.md).

**Phương án A.** Mở đơn QR từ 08:00 đến trước 20:30 mỗi ngày, theo giờ Việt Nam. Khách có 15 phút để chuyển, cửa hàng có thêm 15 phút đối chiếu. [Ngoài khung nhận QR](#ngoai-gio), khách có thể đặt COD. Đồ án dùng bảng kê mẫu và mã minh họa, không chuyển tiền thật.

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

1. Khách kiểm tra địa chỉ, cấu hình, giá cuối và chọn chuyển khoản QR. Máy chủ kiểm tra giờ nhận QR, giá, mã ưu đãi và lượng còn bán. Nếu thiếu một dòng, dừng trước khi phát QR và không giữ dòng nào.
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

## 3. Hai mốc thời gian tính từ lúc đặt

**Ví dụ trong giờ trực.** Thời hạn tính từ lúc tạo đơn thành công theo đồng hồ máy chủ. Các mốc dưới đây cùng múi giờ Việt Nam.

- **Từ 10:00 đến trước 10:15.** Cho chuyển tiền. Khách báo đã chuyển sớm thì ẩn QR sớm. Admin có thể xác minh và duyệt ngay khi thấy đúng khoản thu.
- **Từ 10:15 đến trước 10:30.** Ẩn QR dù khách chưa bấm nút. Chuyển đơn chưa xác minh vào hàng đợi đối chiếu. Vẫn giữ máy. Admin có thể duyệt khoản đúng đã về trong giai đoạn này nếu máy vẫn đang được giữ. Chưa thấy tiền thì để chờ và kiểm tra lại.
- **Từ 10:30.** Nếu chưa duyệt thì kết thúc giữ tạm đúng một lần, hủy đơn với lý do hết hạn giữ, để lại hồ sơ đối chiếu. Nếu đã ghi nhận tiền chưa khớp, tiếp tục xử lý khoản đó. Không tự kết luận khách chưa chuyển. Các đơn đã được duyệt trước hạn vẫn giữ máy để giao.

Tải lại trang, đóng trình duyệt, mở trên máy khác hoặc báo đã chuyển nhiều lần đều không đổi hai mốc. Nút “Hủy vì chưa chuyển” chỉ dành cho khách chưa báo chuyển và trước hạn thanh toán. Nếu đã báo chuyển, yêu cầu hủy đi qua cửa hàng. Trường hợp hủy sớm mà tiền vẫn về đi theo quy trình tiền đến sau hủy.

<a id="ngoai-gio"></a>

### Giờ nhận đơn QR và cách hạn chế giữ hàng ảo

![Mốc giờ nhận đơn QR và lựa chọn COD](../images/06-qr-ngoai-gio.svg)

Cửa hàng trực 08:00–21:00. Từ **20:30** dừng cấp mã mới để hoàn tất đối chiếu. COD nhận đơn cả ngày và chỉ giữ hàng sau khi cửa hàng xác nhận. Mọi mốc tính theo `Asia/Ho_Chi_Minh`.

| Thời điểm gửi yêu cầu | Kết quả mong đợi |
|---|---|
| 07:59:59 | Chỉ nhận COD. Giỏ vẫn còn nguyên nếu khách không đặt. |
| 08:00 | Nhận QR, hạn chuyển 08:15, hạn giữ 08:30. |
| 20:29:59 | Nhận QR, hạn chuyển 20:44:59, hạn giữ 20:59:59. |
| 20:30, 21:00 hoặc 23:00 | Từ chối tạo QR, không ghi đơn, không giữ hàng, không tiêu lượt voucher. |
| Khách mở trang lúc 20:29 nhưng gửi lúc 20:31 | Máy chủ kiểm tra lại. Hiện lựa chọn COD và giữ nguyên giỏ. |
| Khách mở lại đơn đã cấp lúc 20:25 vào 20:35 | Vẫn được chuyển trước 20:40 và được giữ đến 20:55 nếu chưa duyệt. |

Giao diện khóa tùy chọn QR khi ngoài giờ và giải thích “Cửa hàng nhận đơn chuyển khoản từ 08:00 đến trước 20:30. Bạn có thể chọn COD hoặc quay lại sau.” Không tự đổi đơn sang COD. Khi gửi lại cùng mã yêu cầu, trả đơn đã tạo trước khi xét giờ nhận đơn mới.

**Mỗi tài khoản chỉ có một đơn QR đang chờ.** Khóa đơn và ghi lần báo đầu tiên khi khách còn trong hạn chuyển. Bấm liên tục, mở lại trên máy khác hoặc không bấm đều giữ nguyên hạn. Admin kiểm tra cả đơn chưa báo, ưu tiên hạn giữ gần nhất. Hết hạn chưa xác minh không đủ căn cứ kết luận khách gian lận.

Hệ thống không cấp phiên giữ tạm qua đêm. Đơn đã xác nhận vẫn giữ hàng đến khi hủy hoặc bàn giao.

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
| Tiền về sau hủy hoặc phát hiện sau khi nhả máy | Khớp khoản thu với đơn cũ, liên hệ và hoàn thủ công. Khách muốn mua lại thì đặt đơn độc lập | Giữ nguyên trạng thái hủy. Không lấy hàng của đơn khác |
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
| Hoàn tiền | Ghi ngay trên giao dịch ngân hàng, tối đa một lần hoàn toàn bộ hoặc một phần. Lưu số tiền, trạng thái, thời gian, người và mã hoàn |

**Còn bán = Tồn đạt chuẩn − Giữ tạm QR còn hiệu lực − Giữ cho đơn đã xác nhận chưa bàn giao.**

Đếm mỗi dòng hàng một lần. View `sku_inventory` tính lượng giữ từ trạng thái đơn, thời hạn và số lượng từng dòng. Không ghi thêm biến động vật lý khi giữ hoặc nhả.

**Hoàn thủ công.** Mỗi lần ghi có là một dòng `bank_transactions`. Với khoản đã khớp, giữ nguyên liên kết đến đơn gốc. Đánh dấu `PENDING` cho số tiền cần hoàn và chỉ chuyển `REFUNDED` khi có mã hoàn. Nếu khách chuyển dư rồi đơn bị hủy, gộp phần cần trả trước khi thực hiện hoàn. Nếu đã hoàn một phần mà phát sinh nghĩa vụ hoàn tiếp, admin phải đối chiếu và xử lý ngoài phạm vi bản demo, không ghi đè bằng chứng cũ.

### Bốn thao tác phải bảo đảm nhất quán

1. **Tạo đơn.** Dùng một mã yêu cầu duy nhất cho lần đặt. Kiểm tra giờ nhận QR trước và sau khi chờ khóa. Kiểm tra lại mọi SKU, giá và voucher trên máy chủ. Khóa các dòng tồn theo cùng thứ tự với COD. Lưu đơn, giữ đủ mọi SKU và mã thanh toán trong một giao dịch. Nếu không đủ thì hoàn tác toàn bộ. Nếu QR hiển thị lỗi, cho mở lại cùng đơn với hạn cũ.
2. **Xác nhận tiền.** Kiểm tra quyền admin, khoản thu chưa dùng cho đơn khác, đơn còn chờ và chưa quá hạn giữ theo giờ máy chủ sau khi khóa. Cập nhật kết quả đối chiếu, xác nhận đơn và chuyển giữ tạm thành giữ đã xác nhận cùng lúc. Khoản thu thật vẫn phải được ghi nhận để xử lý riêng nếu đơn đã hết hạn.
3. **Hết hạn hoặc hủy.** Máy chủ kiểm tra định kỳ, ví dụ mỗi phút. Các thao tác xem tồn, giữ mới và duyệt cũng kiểm tra hạn trực tiếp để tránh phụ thuộc tác vụ chạy trễ. Chỉ nhả nếu đang giữ tạm và đã hết hạn hoặc hủy hợp lệ. Khi hết hạn và duyệt trùng nhau, chỉ một thao tác được quyết định kết quả. Đến đúng mốc hết giữ thì xử lý theo nhánh hết hạn. Đơn đã xác nhận không bị tác vụ tự hủy.
4. **Xuất kho.** Chặn bàn giao đơn QR chưa đối chiếu đủ. Giảm trong kho và lượng giữ cùng lần bàn giao. Không ghi thêm khoản thu khi phát hàng.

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
| 07 | Tiền về 10:14, admin phát hiện 10:35, máy đã bán | Không mở lại đơn. Ghi nhận khoản tiền và theo dõi hoàn thủ công. |
| 08 | Duyệt trùng lúc hết hạn | Một kết quả duy nhất. Không có đơn xác nhận thiếu hàng hoặc giữ âm. |
| 09 | Dùng lại cùng mã giao dịch cho hai đơn | Chặn lần gán thứ hai. |
| 10 | Thiếu, thừa, sai nội dung hoặc hai khoản cùng số tiền | Lưu từng giao dịch, không tự duyệt qua số tiền hoặc ảnh. |
| 11 | Hủy đơn QR đã trả tiền trước giao | Ghi nhận nhả hàng và chờ hoàn. Chỉ đánh dấu đã hoàn khi có căn cứ. |
| 12 | Giao thất bại sau trả trước | Chưa nhập kho trước khi nhận lại, chưa tính bảo hành, khoản tiền vẫn được theo dõi. |

**Thông điệp bảo vệ.** QR là cách khách lập lệnh chuyển. Căn cứ giao hàng nằm ở khoản ghi có đã đối chiếu cùng phần hàng còn được giữ. Khi dữ liệu ngân hàng đến muộn, hệ thống phải giải quyết cả nghĩa vụ với khách đã trả tiền và quyền của người đang được giữ máy.
