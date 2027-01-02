# TV2 — Checkout Lab

[Hướng dẫn khởi động và 25 ca giao dịch thật](../../labs/checkout/README.md) · [Thiết kế và sáu khoảng trống tích hợp](../superpowers/specs/2027-01-01-tv2-checkout-lab-design.md).

Mở **http://127.0.0.2:15174/__lab/** sau khi chạy `labs/checkout/Start-Lab.ps1`. Có cửa sổ A/B, nạp dữ liệu mẫu, runner, bảng request và waterfall, snapshot DB trước–sau. Giao hàng đã chốt phí qua backend và lưu vào đơn; Google thật còn chờ. [Checkout QR](../tv2-checkout-qr/README.md) đã có ở ứng dụng; console này chưa có runner QR. Xem [delivery checkout](../tv2-delivery/README.md) cho luồng/API và các ca mới.

Mốc lịch sử 01/01/2027 (trước phần delivery):17/17 scenario thật đạt;13 kiểm thử toolkit Node,2 kiểm tra receipt trực tiếp và bộ kiểm thử định danh/journal PowerShell đạt. Console smoke đạt, không có page error và không tràn ngang ở390px. Frontend nền143 test và build đạt; còn cảnh báo bundle767kB. Start lặp không tạo process mới; stop/start giữ nguyên preview `.1`.

Rà soát độc lập phát hiện bốn điểm cần sửa và đã được kiểm chứng lại: L10 phải kiểm cả đơn đã lưu; L12 phải thử B ở POST chốt đơn; giữ đầy đủ owner journal nếu restart dở; xác minh PID + thời điểm tạo + command line để tránh dừng nhầm. Không sửa mã nghiệp vụ production trong increment lab.

![Console lab](images/lab-overview.png)

![Waterfall request](images/lab-timeline.png)

![Máy tính thử chính sách phí độc lập](images/shipping-fixtures.png)
