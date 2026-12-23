# Quản lý đơn hàng và tồn kho laptop

Bản đề xuất nghiệp vụ cho nhóm 5 người trong 14 ngày. Liên quan đến [định hướng đồ án](./DINH-HUONG-DO-AN.md) và [cấu hình bán sẵn](./NGHIEP-VU-CAU-HINH.md).

## 1. Phạm vi và quyết định chính

**Đã thống nhất về sản phẩm.** Một mẫu có nhiều cấu hình có sẵn, có thể khác CPU, RAM, SSD, GPU và màu. Cửa hàng quản lý tồn từng mã cấu hình (SKU). Chỉ cộng tồn các SKU khi xem báo cáo tổng hợp. Không dùng số tổng của mẫu để duyệt đơn.

**Phạm vi.** Một kho, giao trọn đơn, COD và [chuyển khoản QR và giữ hàng](./NGHIEP-VU-THANH-TOAN-QR.md) do admin đối chiếu thủ công. Quản trị viên mô phỏng giao nhận. Cửa hàng xử lý hủy trước bàn giao. Sau bàn giao, nếu khách từ chối nhận, phải theo dõi hàng quay về. Bảo hành bắt đầu ngày giao thành công.

### Khi nào nên giữ hàng?

| Thời điểm | Lợi ích | Điều phải xử lý |
|---|---|---|
| Khách thêm vào giỏ | Khách có thời gian cân nhắc | Giỏ bỏ quên có thể giữ hết laptop. Phải quy định thời hạn và cách nhả hàng. |
| Khách đặt đơn | Người đặt thành công đầu tiên được ưu tiên | Đơn ảo hoặc không liên lạc được giữ hàng. Cần giới hạn và quy trình giải phóng đơn chờ. |
| **Cửa hàng xác nhận** | Kiểm tra thông tin và khả năng giao trước khi ưu tiên hàng cho đơn. Dễ minh họa với COD. | Hai đơn có thể cùng chờ một chiếc. Phải xử lý sớm, minh bạch với khách và kiểm tra kho lại khi xác nhận. |

COD dùng cách thứ ba. QR dùng cách thứ hai, giữ tạm trước khi hiển thị mã. Với COD, màn hình khách ghi “Đã nhận đơn. Cửa hàng sẽ kiểm tra và xác nhận còn hàng.” Danh sách quản trị mặc định ưu tiên đơn chờ lâu nhất. Đây là thứ tự làm việc. Quyền giữ hàng thực tế thuộc về đơn xác nhận thành công trước. Nếu muốn bảo đảm người đặt đầu tiên luôn có hàng thì chuyển sang giữ lúc đặt và quy định thời hạn giữ.

## 2. Tách đơn hàng, tiền và kho

- **Đơn hàng** cho biết cửa hàng đang làm gì và thao tác nào được phép tiếp theo.
- **Tiền COD** có hai trạng thái trong demo, chưa thu và đã thu. Đơn hủy hoặc trả về giữ số tiền đã thu bằng 0. Lưu giá trị đơn gốc để tra cứu. Việc hãng vận chuyển chuyển tiền lại cho shop thuộc phần đối soát, để ngoài phạm vi demo.
- **Tiền QR** do admin xác minh trước khi bàn giao. Khi giao không thu lại. Đơn trả trước bị hủy vẫn cần theo dõi tiền đã nhận và khoản phải hoàn.
- **Kho** trả lời hai câu khác nhau. Cửa hàng đang có bao nhiêu máy đạt kiểm tra? Trong số đó còn bao nhiêu chiếc có thể nhận bán cho đơn mới?

Theo [giờ nhận đơn QR](./NGHIEP-VU-THANH-TOAN-QR.md#ngoai-gio), chỉ tạo đơn QR từ 08:00 đến trước 20:30 giờ Việt Nam. Khách có 15 phút chuyển, hạn giữ là 30 phút kể từ lúc tạo. Báo đã chuyển không gia hạn. Đơn đã cấp tiếp tục theo hạn cũ. Ngoài khung này nhận đơn mới bằng COD.

### Quy ước số lượng theo SKU

**Có thể bán = Trong kho đạt chuẩn − Giữ tạm QR còn hạn − Giữ cho đơn đã xác nhận chưa xuất.**

“Trong kho đạt chuẩn” gồm cả hàng đang soạn hoặc đóng gói tại cửa hàng. Hàng bên vận chuyển, đang quay về hoặc chờ kiểm tra lỗi được theo dõi riêng. Khi kiểm kê thực tế, đối chiếu cả khu hàng lỗi để không nhầm hàng bị cách ly với hàng thất thoát.

Tính lượng đang giữ từ các dòng hàng trong phiên QR còn hiệu lực và các đơn đã xác nhận chưa xuất. Khi QR được duyệt, chỉ chuyển loại giữ. Mỗi dòng hàng tham gia đúng một nhóm.

| Sự kiện với số lượng q | Trong kho đạt chuẩn | Đang giữ | Có thể bán |
|---|---:|---:|---:|
| Nhập hàng đạt kiểm tra | +q | 0 | +q |
| Thêm giỏ hoặc đặt đơn COD chờ | 0 | 0 | 0 |
| Xác nhận COD hoặc tạo đơn QR thành công | 0 | +q | −q |
| Duyệt QR khi đã giữ tạm | 0 | 0 | 0 |
| Nhả giữ tạm do hủy hoặc hết hạn QR | 0 | −q | +q |
| Khách hủy đơn COD chờ | 0 | 0 | 0 |
| Cửa hàng hủy trước giao, máy còn nguyên | 0 | −q | +q |
| Bàn giao cho vận chuyển | −q | −q | 0 |
| Giao thành công hoặc báo thất bại | 0 | 0 | 0 |
| Nhận lại máy đạt kiểm tra | +q | 0 | +q |
| Nhận lại máy lỗi | 0 | 0 | 0 |

Số 0 trong bảng nghĩa là không đổi. Mỗi SKU luôn thỏa **0 ≤ đang giữ ≤ trong kho đạt chuẩn**. Bàn giao làm giảm đồng thời hai cột đầu. Nếu tiếp tục trừ số có thể bán ở bước này, hệ thống sẽ trừ cùng chiếc máy hai lần.

## 3. Ai được chuyển trạng thái?

```text
Chờ xác nhận ──→ Đã xác nhận ──→ Đang giao ──→ Đã giao
     │                 │                │
     └──→ Đã hủy ←─────┘                └──→ Chờ hàng về ──→ Đã nhận lại
```

Đóng gói là công việc trong bước đã xác nhận. Bản demo chưa cần một trạng thái riêng. “Chờ hàng về” chỉ dùng khi vận chuyển báo chắc chắn sẽ hoàn hàng. Nếu đang hẹn giao lại, đơn vẫn ở “Đang giao”.

Bảng chuyển trạng thái bên dưới minh họa COD. Với QR, áp dụng [quy tắc đối chiếu, hủy và hoàn](./NGHIEP-VU-THANH-TOAN-QR.md) trước các bước giao hàng.

| Từ → đến | Ai thao tác | Điều kiện và kết quả |
|---|---|---|
| Giỏ → Chờ xác nhận | Khách | Kiểm tra địa chỉ, số lượng, từng SKU còn bán, giá và mã giảm. Nếu giá thay đổi, hỏi lại khách. Lưu tổng và thông tin từng dòng. Gửi lại cùng yêu cầu đặt chỉ tạo một đơn. |
| Chờ xác nhận → Đã xác nhận | Quản trị viên | Kiểm tra liên hệ và đủ tất cả SKU. Giữ trọn đơn. Nếu thiếu, báo mã thiếu, không giữ dòng nào, liên hệ khách để chờ nhập hoặc hủy có lý do. |
| Chờ xác nhận → Đã hủy | Khách sở hữu đơn hoặc quản trị viên | Ghi người hủy, thời điểm và lý do nếu có. Chưa giữ hàng nên kho không đổi. |
| Đã xác nhận → Đã hủy | Quản trị viên | Kiểm tra chưa bàn giao, ghi lý do, nhả đúng lượng đã giữ một lần. Nếu phát hiện máy lỗi khi soạn, cách ly máy lỗi cùng lúc. |
| Đã xác nhận → Đang giao | Quản trị viên | Đối chiếu nhãn SKU, cấu hình và số lượng, lưu thời điểm bàn giao và mã vận chuyển nếu có. Xuất số máy đã giữ. |
| Đang giao → Đã giao | Quản trị viên | Ghi nhận đã giao và đã thu đúng tổng COD trong demo. Lưu ngày giao một lần, tính hạn theo từng dòng đơn. |
| Đang giao → Chờ hàng về | Quản trị viên | Ghi lý do từ chối hoặc không giao được. Chưa thu tiền, chưa bảo hành, chưa cộng kho. |
| Chờ hàng về → Đã nhận lại | Quản trị viên | Đối chiếu số thực nhận từng SKU. Chỉ cộng máy đạt kiểm tra. Ghi số máy lỗi và lý do trên dòng hoàn. Nếu còn thiếu máy, giữ đơn chờ xử lý, chưa ghi nhận nhập lại toàn lô. |

**Kết thúc** ở đã giao, đã hủy hoặc đã nhận lại. Không mở lại đơn đã kết thúc bằng cách sửa trạng thái tùy ý. Đề nghị đổi cấu hình trước giao được xử lý bằng hủy và đặt lại sau khi khách đồng ý. Khách đã nhận máy rồi báo lỗi đi theo chính sách bảo hành, tách khỏi giao thất bại.

## 4. Ca demo xuyên suốt với COD

Dùng mẫu A15 với A32 còn 1 và A16 còn 2. A32 giá 17,9 triệu, A16 giá 16,9 triệu. Đơn 01 mua một A32. Đơn 02 mua một A32 và một A16. Hai khách gửi đơn trước khi cửa hàng xác nhận. Mỗi đơn dùng một mã giảm 300.000 đ hợp lệ và được miễn phí giao.

| Bước | Còn bán A32 | Còn bán A16 | Điều người xem cần thấy |
|---|---:|---:|---|
| Hai đơn đang chờ | 1 | 2 | Hai yêu cầu đang chờ, chưa có tiền thu. |
| Xác nhận đơn 01 | 0 | 2 | A32 vẫn trong kho nhưng đã dành cho đơn 01. |
| Thử xác nhận đơn 02 | 0 | 2 | Báo thiếu A32. A16 không bị giữ theo. |
| Cửa hàng hủy đơn 01 theo yêu cầu khách | 1 | 2 | Nhả A32, chưa thu COD. Đơn 02 vẫn chờ. |
| Xác nhận lại đơn 02 | 0 | 1 | Giữ đủ cả hai SKU, phải thu 34.500.000 đ. |
| Bàn giao đơn 02 | 0 | 1 | A32 trong kho về 0, A16 về 1. Không trừ số còn bán lần nữa. |

**Nhánh giao thành công.** Thu 34.500.000 đ trong mô phỏng. Bắt đầu bảo hành cho cả hai dòng đơn. Giá bán, ưu đãi và thời hạn bảo hành lấy từ lúc đặt, kể cả khi danh mục đã thay đổi.

**Nhánh khách từ chối.** Khi hàng đang quay về, A32 vẫn còn bán 0, A16 còn bán 1. Sau khi nhận đủ và kiểm tra đạt, A32 còn bán 1, A16 còn bán 2. Nếu chiếc A32 bị móp, chỉ nhập lại A16. A32 giữ mức 0 và có biên bản cách ly một chiếc. Cả hai trường hợp từ chối đều chưa thu COD và chưa bắt đầu bảo hành.

## 5. Quản trị kho ngoài luồng bán hàng

![Nhập trực tiếp và biến động tồn của hai máy A32 từ lúc nhận đến khi hoàn về](../images/03-nhap-va-giu-kho.svg)

| Công việc | Cách xử lý và ví dụ |
|---|---|
| Nhập hàng | Chọn một nhà cung cấp, nhập SKU, số thực nhận đạt và đơn giá vốn. Khi lưu, ghi trực tiếp các dòng IMPORT cùng mã lô trong một giao dịch. Đặt 5 máy nhưng mới nhận 3 thì chỉ cộng 3. |
| Kiểm kê | Đếm cả hàng đã soạn còn ở cửa hàng, tách máy lỗi. So với số trong kho đạt chuẩn. Lập điều chỉnh chênh lệch có lý do, giữ nguyên lịch sử cũ. |
| Mất hoặc lỗi hàng đã giữ | Nếu số đếm thấp hơn lượng đang giữ, chặn xác nhận mới cho SKU đó. Kiểm tra đơn bị ảnh hưởng, liên hệ khách và xử lý phần đã giữ trước khi chốt điều chỉnh. Không để tồn âm hoặc bán máy lỗi. |
| Cảnh báo nhập thêm | Có thể thử ngưỡng 1 chiếc theo SKU. Khi còn bán 0, kiểm tra đang giữ và đơn chờ trước khi kết luận cần nhập thêm. |
| Ngừng bán | Ẩn SKU khỏi đặt mới, giữ lịch sử, giải quyết đơn chờ thủ công. Hàng còn tồn vẫn hiển thị trong báo cáo kho. |

**Nhật ký kho.** Ghi `stock_movements` cho nhập (IMPORT), xuất (EXPORT), nhận lại (RETURN) và kiểm kê (ADJUSTMENT). Mỗi dòng có người thực hiện, thời gian, SKU và số lượng có dấu. Nhập có nhà cung cấp, giá vốn và mã lô, xuất và nhận lại gắn đúng dòng đơn. Điều chỉnh phải có lý do. Gộp SKU trùng trước khi ghi. Mỗi cặp mã lô và SKU chỉ được nhập một lần. Không có bước lưu nháp hay duyệt phiếu.

**Nhật ký đơn.** Đọc việc giữ, nhả từ trạng thái, mốc hết hạn và số lượng từng dòng cố định. Lưu mỗi lần chuyển bước trong `order_status_history`. Giữ và nhả không sinh dòng kho vật lý.

## 6. Màn hình và quy tắc kiểm soát

**Khách hàng**

- Trang đặt hàng hiển thị đúng mã cấu hình, số lượng, đơn giá, giảm giá, phí giao, phương thức, tổng phải trả và địa chỉ trước khi gửi. Điền sẵn địa chỉ duy nhất từ hồ sơ nếu có. Khi khách sửa địa chỉ giao, lưu riêng trên đơn.
- Đơn của tôi hiển thị trạng thái hiện tại, các mốc thời gian, lý do hủy hoặc giao thất bại và hạn bảo hành sau giao. Chỉ chủ đơn được xem, nút tự hủy chỉ khả dụng khi chờ xác nhận COD hoặc QR chưa báo chuyển và còn trong hạn chuyển.

**Quản trị viên**

- Danh sách đơn tìm theo mã hoặc số điện thoại, lọc trạng thái, ưu tiên đơn chờ lâu và hàng chưa quay về. Trong chi tiết đơn chỉ hiện các thao tác hợp lệ tiếp theo.
- Trang kho hiển thị từng SKU, mô tả cấu hình, trong kho, đang giữ và còn bán. Bấm số đang giữ để tìm đơn liên quan. Có chức năng nhập hàng, điều chỉnh kèm lý do và xem lịch sử.
- Báo cáo tách giá trị đơn đặt, số tiền COD đã thu theo ngày giao, số đơn hủy, số đơn giao thất bại và máy đã giao theo SKU. Ví dụ nếu đơn 01 hủy còn 02 giao thành công thì tiền đã thu là 34,5 triệu dù tổng giá trị hai đơn sau giảm là 52,1 triệu. Với QR, theo dõi tiền đã đối chiếu, tiền chưa khớp và hoàn riêng. Không cộng lại tiền QR khi giao.

**Điểm kỹ thuật ảnh hưởng trực tiếp đến nghiệp vụ**

1. Mỗi thao tác kiểm tra quyền, trạng thái hiện tại và số lượng trên máy chủ. Không chỉ ẩn nút trên giao diện.
2. Khi xác nhận COD hoặc tạo giữ QR, kiểm tra điều kiện đặt và khóa các dòng kho liên quan theo thứ tự SKU thống nhất. Đọc lại lượng có thể bán sau khi khóa. Chỉ lưu khi mọi dòng đủ hàng. Nếu có lỗi, hoàn tác cả giao dịch.
3. Khi hủy và bàn giao xảy ra đồng thời, chỉ một thao tác được chuyển đơn ra khỏi trạng thái đã xác nhận. Thao tác còn lại đọc lại trạng thái và thông báo kết quả. Không để một đơn vừa hoàn kho vừa xuất hàng.
4. Yêu cầu gửi lại do mạng chậm chỉ có hiệu lực một lần. Không trừ, cộng kho, tính tiền hoặc kích hoạt bảo hành lần hai. Không tự thay SKU đã đặt.

## 7. Kiểm thử nghiệm thu

Các ca sau là kết quả kỳ vọng cho website, chưa phải kết quả kiểm thử hệ thống thật. Các ca đơn hàng ở đây dùng COD. Tài liệu QR có thêm 12 ca cơ bản và bảng kiểm tra theo giờ nhận đơn.

| Ca | Thao tác | Kết quả đạt |
|---|---|---|
| 01 | Nhập A32 hai lần bằng cùng mã lô do bấm lặp | Chỉ một lần tăng kho. |
| 02 | Giỏ có A32, cửa hàng thay giá trước khi khách đặt | Khách thấy giá mới và phải đồng ý trước khi đặt. |
| 03 | Hủy đơn chờ | Kho không đổi, khách khác không thể hủy hộ. |
| 04 | Hai phiên quản trị xác nhận hai đơn mua A32 cuối cùng một lúc | Chỉ một đơn giữ được máy. Kiểm thử tuần tự chưa chứng minh được xử lý đồng thời. |
| 05 | Một đơn có hai SKU, chỉ một SKU còn đủ | Đơn chờ, không giữ bất kỳ dòng nào, chỉ rõ SKU thiếu. |
| 06 | Hủy đơn đã xác nhận rồi gửi lại lệnh hủy | Nhả đúng số lượng một lần. |
| 07 | Đồng thời hủy và bàn giao cùng đơn | Chỉ một nhánh thành công, các số tồn khớp với nhánh đó. |
| 08 | Bàn giao và giao thành công | Xuất kho một lần, không giảm lại lượng còn bán, ghi tiền và ngày bảo hành đúng một lần. |
| 09 | Khách từ chối, hàng đang về | Chưa có hàng để bán lại, không thu tiền, không bảo hành. |
| 10 | Nhận đủ hàng về gồm A16 đạt, A32 lỗi | Chỉ A16 được cộng vào kho bán được. A32 có ghi nhận lỗi. |
| 11 | Kiểm kê thực tế thấp hơn số đang giữ | Chặn điều chỉnh gây âm, kiểm tra các đơn đang giữ và xử lý chênh lệch. |
| 12 | Sửa giá hoặc bảo hành của SKU sau khi đặt | Đơn giữ nguyên cấu hình, số lượng, giá và thời hạn cũ. |

### Giới hạn cho 14 ngày

Ưu tiên thực hiện COD và QR đối chiếu thủ công từ đặt đến giao, hủy hai thời điểm, giữ và xuất kho theo SKU, tra lịch sử, nhà cung cấp, nhập trực tiếp theo lô và nhận lại hàng đạt kiểm tra. Nếu thiếu thời gian, ghi nhận hàng lỗi bằng biên bản thủ công, trình bày kiểm kê và cảnh báo nhập thêm trong báo cáo. Chưa cần nhiều kho, giao từng phần, đồng bộ giao dịch ngân hàng, đổi trả tự động sau mua, tích hợp vận chuyển hay theo dõi serial.
