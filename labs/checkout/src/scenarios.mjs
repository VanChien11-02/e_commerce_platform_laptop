const run=(id,title,expected,...steps)=>({id,title,expected,steps,kind:'run'})
const gap=(id,title,expected,...steps)=>({id,title,expected,steps,kind:'gap'})
export const scenarios=[
  run('L01','Đúng variant từ giỏ đến đơn','Đơn lưu SKU RAM32, giá22 triệu, cấu hình và bảo hành đúng.','A chọn RAM32/SSD512','Preview và đặt COD','Đối chiếu snapshot đơn với SKU'),
  run('L02','Chỉ mua một phần giỏ','Chỉ dòng đã chọn bị xóa; dòng còn lại giữ nguyên.','A có hai SKU','Chọn một SKU','Đặt đơn và tải lại giỏ'),
  run('L03','Giá đổi sau preview','409 CHECKOUT_QUOTE_CHANGED; không đơn mới; giỏ còn nguyên.','Lấy báo giá','Tăng giá SKU','Gửi báo giá cũ'),
  run('L04','Variant ngừng bán','409 STOCK_UNAVAILABLE; rollback và giữ giỏ.','Preview SKU đang bán','Tắt SKU','Thử đặt đơn'),
  run('L05','Tồn giảm trong lúc cân nhắc','409 thiếu tồn; không ghi đơn/lịch sử/xóa giỏ.','A cần2 máy','Giảm tồn còn1','Thử đặt đơn'),
  run('L06','Hai khách tranh lượt voucher cuối','Một đơn thành công, một409 VOUCHER_LIMIT_REACHED.','A/B cùng preview voucher1 lượt','Gửi đồng thời','Kiểm tra quota và giỏ bên thua'),
  run('L07','Gửi cùng key đồng thời','Hai phản hồi cùng orderId; chỉ một đơn.','Chuẩn bị cùng payload/key','POST đồng thời','Đếm đơn/lịch sử'),
  run('L08','Mất phản hồi sau commit + F5','Không tự POST lại; khóa khi chưa xác minh; F5 tìm đúng đơn cũ.','Backend tạo đơn rồi gateway cắt phản hồi','Chặn tra kết quả tạm thời','Mở lại và F5'),
  run('L09','Phản hồi cũ về sau phản hồi mới','Timeline #2 về trước #1; UI vẫn giữ tổng và lựa chọn mới.','Preview đầu giữ1800ms sau backend','Đổi lựa chọn, response mới100ms','Chờ response cũ và xem UI'),
  run('L10','GET giỏ cũ hơn báo giá','UI hiển thị số lượng2/giá từ quote, không hiển thị1 máy rồi đặt2.','Giữ phản hồi GET cart cũ','Đổi số lượng trên server thành2','Cho GET cũ về rồi preview mới'),
  run('L11','Hai đơn COD tranh chiếc cuối','Hai PENDING hợp lệ; chỉ một confirm giữ được máy.','Tồn SKU=1','A/B cùng đặt COD','Admin confirm đồng thời'),
  run('L12','Quyền sở hữu và số liệu tự khai','B không mua dòng A; userId/subtotal/shippingFee tự khai bị400.','B dùng cartItemId củaA','A thêm trường ngoài hợp đồng','Đối chiếu dữ liệu không đổi'),
  run('L13','Cùng key nhưng đổi nội dung','409 CHECKOUT_REQUEST_KEY_REUSED; recovery vẫn ra đơn cũ.','Tạo đơn hợp lệ','Đổi địa chỉ với key cũ','Tra kết quả theo key'),
  run('L14','Voucher hết hạn trước lúc đặt','409 VOUCHER_NOT_APPLICABLE; cart/order không đổi.','Preview voucher hợp lệ','Cho voucher hết hạn','Đặt bằng preview cũ'),
  run('L15','Hủy đơn trong lúc admin xác nhận','Không500; trạng thái và phần giữ kho/lịch sử khớp nhau.','Tạo COD','Khách hủy và admin confirm đồng thời','Kiểm trạng thái cuối và tồn'),
  run('L16','Đóng tài khoản trong lúc đặt','Checkout hoặc đóng tài khoản thắng hợp lệ; không tạo đơn mới cho tài khoản đã đóng.','A preview','Admin đóng và A đặt đồng thời','Kiểm tài khoản/đơn/giỏ'),
  run('L17','TCP reset và retry của trình duyệt','Dù trình duyệt có gửi lại POST ở tầng mạng, cùng key vẫn chỉ có một đơn.','Backend commit rồi TCP reset trước header','Quan sát số POST thực tế và mã attempt','Đối chiếu đúng một orderId'),
  run('G01','Chọn delivery và phí theo địa chỉ','Đơn STANDARD20.000đ và EXPRESS85.000đ lưu snapshot tuyến/giá.','A chọn tiêu chuẩn2,4km; B nhanh12,2km','Đặt COD','GET lại đơn và đối chiếu DB'),
  gap('G02','QR — chưa có runner trong console','Ứng dụng đã hỗ trợ checkout QR; console này chưa có runner QR.','Xem docs/tv2-checkout-qr','Kiểm thử QR riêng dùng policy hai pha TV4'),
  run('G03','Báo giá hết hạn','DB từ chối quote cũ; UI hết hạn khóa đặt, yêu cầu lấy lại và đồng ý.','Hết hạn quote trong DB, thử POST','Tiến đồng hồ UI qua TTL để quan sát khóa','Lấy báo giá mới và xác nhận lại'),
  run('G04','Đổi địa chỉ khi đang tính phí','Response địa chỉ/phương thức cũ không ghi đè; đơn lưu phí mới50.000đ.','MEDIUM chậm, đổi sang5.001m','Tiêu chuẩn chậm, đổi sang nhanh','Đặt đơn và F5 đối chiếu'),
  run('G05','Google timeout/quota/không có đường','Fixture lỗi: home delivery không khả dụng, fee=null; chỉ pickup miễn phí.','AMBIGUOUS/NO_ROUTE/TIMEOUT/QUOTA','API preview giao tận nơi trả409','Chọn pickup một cách tường minh'),
  gap('G06','QR sát giờ đóng/hết giữ/tiền muộn','Không tự đổi COD, gia hạn giữ hoặc hồi sinh đơn đã hủy.','Biên20:30 VN,15 phút trả,30 phút giữ','Tiền về sau hủy phải xử lý hoàn','Không chuyển tiền thật trong lab'),
  run('D01','Làm tròn quãng đường vượt','5.001m: tiêu chuẩn23.000đ; tổng20.023.000đ.','Lấy quote điểm5.001m','Đặt COD','Đối chiếu phí và tổng DB'),
  run('D02','Ngoài vùng giao nhanh và tiêu chuẩn','20.001m khóa nhanh nhưng tiêu chuẩn68.000đ;50.001m khóa cả hai.','Kiểm tra options theo từng điểm','Thử preview phương thức bị khóa','Không phát sinh đơn'),
  run('D03','Giả phí, địa chỉ và quyền sở hữu quote','Không chấp nhận phí/khoảng cách client tự khai hoặc quote người khác.','Đổi expectedFee, address, method','Thêm trường distance/fee ngoài hợp đồng','Đối chiếu giỏ và đơn không đổi'),
  run('D04','Bàn giao COD tại cửa hàng','Admin xác nhận bàn giao: DELIVERED/PAID, một EXPORT và bảo hành; replay409.','Đặt pickup rồi xác nhận tồn','Chặn khách bàn giao và courier ship','Admin bàn giao trên UI, F5 đơn'),
]
export function requireRunnable(id) {
  const scenario=scenarios.find(s=>s.id===id&&s.kind==='run')
  if(!scenario)throw new Error('Ca này chưa có runner. Không thể đánh dấu đạt.')
  return scenario
}
