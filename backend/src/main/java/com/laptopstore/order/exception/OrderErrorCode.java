package com.laptopstore.order.exception;

import com.laptopstore.common.exception.AppException;
import com.laptopstore.common.exception.ErrorCode;
import java.util.Map;
import org.springframework.http.HttpStatus;

public enum OrderErrorCode implements ErrorCode {
    ORDER_NOT_FOUND(HttpStatus.NOT_FOUND, "Không tìm thấy đơn hàng."),
    ORDER_ACCESS_DENIED(HttpStatus.FORBIDDEN, "Bạn không có quyền truy cập đơn hàng này."),
    ORDER_CANCEL_FORBIDDEN(HttpStatus.FORBIDDEN, "Đơn hàng đã được xác nhận, vui lòng liên hệ cửa hàng để yêu cầu hủy."),
    BUYER_ACCOUNT_UNAVAILABLE(HttpStatus.FORBIDDEN, "Tài khoản người mua không còn hoạt động."),
    INVALID_ORDER_REQUEST(HttpStatus.BAD_REQUEST, "Thông tin đơn hàng không hợp lệ."),
    EMPTY_ORDER_ITEMS(HttpStatus.BAD_REQUEST, "Đơn hàng phải có ít nhất một dòng sản phẩm."),
    INVALID_ORDER_ITEM(HttpStatus.BAD_REQUEST, "Dòng sản phẩm trong đơn hàng không hợp lệ."),
    DUPLICATE_ORDER_SKU(HttpStatus.BAD_REQUEST, "Mỗi SKU chỉ được xuất hiện một lần trong cùng đơn hàng."),
    INVALID_VOUCHER_SNAPSHOT(HttpStatus.BAD_REQUEST, "Thông tin voucher áp dụng cho đơn hàng không hợp lệ."),
    QR_OUTSIDE_HOURS(HttpStatus.BAD_REQUEST, "Cửa hàng nhận đơn chuyển khoản từ 08:00 đến trước 20:30 giờ Việt Nam."),
    INVALID_QR_TERMS(HttpStatus.BAD_REQUEST, "Thông tin phiên thanh toán QR không hợp lệ."),
    INVALID_COD_TERMS(HttpStatus.BAD_REQUEST, "Đơn COD không có mã chuyển khoản hoặc hạn giữ QR."),
    INVALID_ORDER_CODE(HttpStatus.BAD_REQUEST, "Mã đơn hàng không hợp lệ."),
    ORDER_CODE_EXISTS(HttpStatus.CONFLICT, "Mã đơn hàng đã tồn tại."),
    ORDER_CODE_GENERATION_FAILED(HttpStatus.CONFLICT, "Không thể sinh mã đơn hàng duy nhất."),
    TRANSFER_CODE_CONFLICT(HttpStatus.CONFLICT, "Mã nội dung chuyển khoản đã được sử dụng cho đơn hàng khác."),
    PENDING_QR_EXISTS(HttpStatus.CONFLICT, "Mỗi tài khoản chỉ được giữ tối đa một đơn QR đang chờ."),
    COD_CONFIRM_ONLY(HttpStatus.BAD_REQUEST, "Đơn chuyển khoản QR phải được xác nhận thông qua bước đối chiếu giao dịch ngân hàng."),
    INVALID_TRANSITION(HttpStatus.CONFLICT, "Trạng thái đơn hàng không cho phép thực hiện thao tác này."),
    ORDER_ALREADY_CANCELLED(HttpStatus.CONFLICT, "Đơn hàng đã được hủy trước đó."),
    CANNOT_CANCEL(HttpStatus.CONFLICT, "Không thể hủy đơn hàng sau khi đã bàn giao vận chuyển hoặc đã kết thúc."),
    QR_REPORTED(HttpStatus.BAD_REQUEST, "Bạn đã báo chuyển khoản, yêu cầu hủy cần đi qua cửa hàng."),
    QR_UNDER_REVIEW(HttpStatus.BAD_REQUEST, "Đơn đang được cửa hàng đối chiếu thanh toán, yêu cầu hủy cần đi qua cửa hàng."),
    QR_PAYBY_EXPIRED(HttpStatus.BAD_REQUEST, "Đã quá hạn chuyển khoản 15 phút, vui lòng chờ cửa hàng đối chiếu."),
    REASON_REQUIRED(HttpStatus.BAD_REQUEST, "Bắt buộc nhập lý do cho thao tác này."),
    QR_UNPAID(HttpStatus.CONFLICT, "Không thể bàn giao đơn QR chưa đối chiếu đủ tiền."),
    INVALID_PAYMENT_STATE(HttpStatus.CONFLICT, "Trạng thái thanh toán của đơn hàng không hợp lệ."),
    INVALID_RETURN_REQUEST(HttpStatus.BAD_REQUEST, "Yêu cầu kiểm tra hàng hoàn không hợp lệ."),
    RETURN_ITEMS_MISMATCH(HttpStatus.BAD_REQUEST, "Danh sách kiểm tra hàng hoàn phải khớp trọn bộ các SKU của đơn hàng."),
    RETURN_QTY_MISMATCH(HttpStatus.BAD_REQUEST, "Tổng số máy đạt và máy lỗi phải khớp đúng số lượng đã giao của từng SKU."),
    INVALID_REPORT_TIME(HttpStatus.BAD_REQUEST, "Thiếu thời điểm khách báo chuyển khoản."),
    INVALID_QR_STATE(HttpStatus.CONFLICT, "Trạng thái đơn thanh toán QR không hợp lệ."),
    INVALID_QR_CONFIRM(HttpStatus.BAD_REQUEST, "Thiếu thời điểm hoặc quản trị viên xác nhận thanh toán QR."),
    INVALID_QR_EXPIRE(HttpStatus.BAD_REQUEST, "Thiếu thời điểm hết hạn đơn QR."),
    STOCK_UNAVAILABLE(HttpStatus.CONFLICT, "Không đủ tồn khả dụng cho một hoặc nhiều SKU. Toàn bộ đơn chưa bị giữ hàng."),
    INVALID_STOCK_REQUEST(HttpStatus.BAD_REQUEST, "Yêu cầu kiểm tra tồn kho không hợp lệ."),
    INVALID_EXPORT_REQUEST(HttpStatus.BAD_REQUEST, "Yêu cầu xuất kho không hợp lệ."),
    EXPORT_ALREADY_RECORDED(HttpStatus.CONFLICT, "Đơn hàng này đã được xuất kho trước đó."),
    INSUFFICIENT_ON_HAND(HttpStatus.CONFLICT, "Tồn kho vật lý không đủ để xuất đơn hàng."),
    RETURN_ALREADY_RECORDED(HttpStatus.CONFLICT, "Dòng SKU này đã được ghi nhận hoàn hàng trước đó."),
    ORDER_ITEM_NOT_EXPORTED(HttpStatus.BAD_REQUEST, "Dòng SKU chưa từng được xuất kho cho đơn hàng này."),
    RETURN_EXCEEDS_EXPORTED(HttpStatus.BAD_REQUEST, "Tổng số máy hoàn vượt quá số lượng đã xuất.");

    private final HttpStatus status;
    private final String message;

    OrderErrorCode(HttpStatus status, String message) {
        this.status = status;
        this.message = message;
    }

    @Override
    public HttpStatus status() {
        return status;
    }

    @Override
    public String code() {
        return name();
    }

    @Override
    public String message() {
        return message;
    }

    public AppException forField(String field, String detail) {
        return new AppException(this, Map.of(field, detail));
    }
}
