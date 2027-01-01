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
  gap('G01','Chọn delivery và phí theo địa chỉ','Còn thiếu: baseline không có delivery options, shippingFee luôn0.','Quan sát checkout hiện tại','So sánh bộ tính phí mẫu ở tab Giao hàng'),
  gap('G02','Chọn QR tại checkout thật','Còn thiếu: baseline trả409 CHECKOUT_PAYMENT_UNAVAILABLE.','Xem hợp đồng COD/QR','Nâng cấp theo policy hai pha của TV4'),
  gap('G03','Báo giá hết hạn','Cần quoteId/expiresAt và từ chối quote cũ.','Chờ qua TTL','Sửa bảng phí sau preview','Không dùng đồng hồ browser làm chuẩn'),
  gap('G04','Đổi địa chỉ khi đang tính phí','Chỉ địa chỉ mới được áp; phí cũ phải vô hiệu ngay.','Địa chỉA response chậm','Đổi sangB','A trả sauB'),
  gap('G05','Google timeout/quota/không có đường','Không tự miễn phí hay thay road distance bằng đường chim bay.','Chọn fixture lỗi','Xem delivery không khả dụng','Chuẩn bị key backend khi nối Google'),
  gap('G06','QR sát giờ đóng/hết giữ/tiền muộn','Không tự đổi COD, gia hạn giữ hoặc hồi sinh đơn đã hủy.','Biên20:30 VN,15 phút trả,30 phút giữ','Tiền về sau hủy phải xử lý hoàn','Không chuyển tiền thật trong lab'),
]
export function requireRunnable(id) {
  const scenario=scenarios.find(s=>s.id===id&&s.kind==='run')
  if(!scenario)throw new Error('Ca này chưa có runner. Không thể đánh dấu đạt.')
  return scenario
}
