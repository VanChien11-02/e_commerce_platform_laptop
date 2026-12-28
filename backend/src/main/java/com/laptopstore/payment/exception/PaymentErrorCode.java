package com.laptopstore.payment.exception;

import com.laptopstore.common.exception.ErrorCode;
import org.springframework.http.HttpStatus;

public enum PaymentErrorCode implements ErrorCode {
    ORDER_NOT_FOUND(HttpStatus.NOT_FOUND, "Không tìm thấy đơn hàng."),
    FORBIDDEN(HttpStatus.FORBIDDEN, "Bạn không có quyền thực hiện thao tác trên đơn hàng này."),
    INVALID_QR_STATE(HttpStatus.BAD_REQUEST, "Đơn hàng không ở trạng thái hợp lệ cho thanh toán QR."),
    QR_PAYBY_EXPIRED(HttpStatus.BAD_REQUEST, "Đã hết thời gian 15 phút để báo đã chuyển khoản."),
    QR_OUTSIDE_HOURS(HttpStatus.BAD_REQUEST, "Cửa hàng nhận đơn chuyển khoản QR từ 08:00 đến trước 20:30 giờ Việt Nam."),
    PENDING_QR_EXISTS(HttpStatus.CONFLICT, "Tài khoản đang có một đơn chuyển khoản QR chờ xử lý."),
    TRANSFER_CODE_CONFLICT(HttpStatus.CONFLICT, "Không thể tạo mã nội dung chuyển khoản duy nhất. Vui lòng thử lại."),
    ORDER_STATE_CONFLICT(HttpStatus.CONFLICT, "Đơn hàng không còn ở trạng thái chờ thanh toán QR."),
    INVALID_PARAMETER(HttpStatus.BAD_REQUEST, "Tham số yêu cầu thanh toán không hợp lệ."),
    INVALID_AMOUNT(HttpStatus.BAD_REQUEST, "Số tiền giao dịch phải lớn hơn 0."),
    DUPLICATE_BANK_REF(HttpStatus.CONFLICT, "Mã tham chiếu ngân hàng đã tồn tại trên tài khoản nhận này."),
    NO_TX_SELECTED(HttpStatus.BAD_REQUEST, "Vui lòng chọn ít nhất một giao dịch ngân hàng."),
    NOT_QR_ORDER(HttpStatus.BAD_REQUEST, "Chỉ hỗ trợ đối chiếu thanh toán cho đơn hàng QR."),
    TX_NOT_FOUND(HttpStatus.NOT_FOUND, "Không tìm thấy giao dịch ngân hàng."),
    TRANSFER_LOCKED(HttpStatus.CONFLICT, "Giao dịch ngân hàng đã bị khóa, không thể thay đổi."),
    TX_ALREADY_USED(HttpStatus.CONFLICT, "Giao dịch ngân hàng đã được khớp với một đơn hàng."),
    TX_REFUND_IN_PROGRESS(HttpStatus.CONFLICT, "Giao dịch ngân hàng đang trong quá trình chờ hoàn tiền."),
    INVALID_REFUND_STATUS(HttpStatus.BAD_REQUEST, "Trạng thái hoàn tiền chỉ chấp nhận PENDING hoặc REFUNDED."),
    INVALID_REFUND_AMOUNT(HttpStatus.BAD_REQUEST, "Số tiền hoàn không hợp lệ."),
    REFUND_REF_REQUIRED(HttpStatus.BAD_REQUEST, "Bắt buộc nhập mã tham chiếu hoàn tiền khi đánh dấu REFUNDED."),
    DATA_CONFLICT(HttpStatus.CONFLICT, "Giao dịch vừa được thay đổi đồng thời, vui lòng thử lại."),
    DUPLICATE_REFUND_REF(HttpStatus.CONFLICT, "Mã tham chiếu hoàn tiền đã tồn tại."),
    ORDER_PENDING_REFUND_FORBIDDEN(HttpStatus.CONFLICT, "Không được hoàn tiền khi đơn hàng còn ở trạng thái PENDING."),
    REFUND_EXCEEDS_OVERPAYMENT(HttpStatus.CONFLICT, "Số tiền hoàn vượt quá phần chuyển thừa; không thể làm hụt giá trị phải thu của đơn."),
    REFUND_AMOUNT_INSUFFICIENT(HttpStatus.CONFLICT, "Số tiền hoàn không đủ so với số tiền còn phải hoàn đã xác định.");

    private final HttpStatus status;
    private final String message;

    PaymentErrorCode(HttpStatus status, String message) {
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
}
