package com.laptopstore.inventory.exception;

import com.laptopstore.common.exception.AppException;
import com.laptopstore.common.exception.ErrorCode;
import java.util.Map;
import org.springframework.http.HttpStatus;

public enum InventoryErrorCode implements ErrorCode {
    SUPPLIER_CODE_EXISTS(HttpStatus.CONFLICT, "Mã nhà cung cấp đã tồn tại."),
    SUPPLIER_NOT_FOUND(HttpStatus.NOT_FOUND, "Không tìm thấy nhà cung cấp."),
    INVALID_SUPPLIER(HttpStatus.BAD_REQUEST, "Nhà cung cấp không hợp lệ hoặc đã tạm ngưng."),
    INVALID_VARIANT(HttpStatus.BAD_REQUEST, "Một hoặc nhiều SKU không tồn tại."),
    INVALID_IMPORT_LINE(HttpStatus.BAD_REQUEST, "Dòng nhập kho không hợp lệ."),
    EMPTY_BATCH(HttpStatus.BAD_REQUEST, "Cần ít nhất một dòng SKU để nhập kho."),
    BATCH_CODE_CONFLICT(HttpStatus.CONFLICT, "Mã lô đã tồn tại với thông tin khác."),
    ZERO_DELTA(HttpStatus.BAD_REQUEST, "Số lượng chênh lệch phải khác 0."),
    REASON_REQUIRED(HttpStatus.BAD_REQUEST, "Lý do là bắt buộc cho thao tác này."),
    BELOW_HELD_STOCK(HttpStatus.CONFLICT, "Không thể điều chỉnh tồn kho thấp hơn số lượng đang giữ cho đơn hàng."),
    INVALID_STOCK_REQUEST(HttpStatus.BAD_REQUEST, "Yêu cầu kiểm tra tồn kho không hợp lệ."),
    STOCK_UNAVAILABLE(HttpStatus.CONFLICT, "Một hoặc nhiều SKU không đủ tồn khả dụng."),
    INVALID_EXPORT_REQUEST(HttpStatus.BAD_REQUEST, "Thiếu hoặc sai thông tin yêu cầu xuất kho."),
    ORDER_NOT_FOUND(HttpStatus.NOT_FOUND, "Không tìm thấy đơn hàng."),
    EXPORT_ALREADY_RECORDED(HttpStatus.CONFLICT, "Đơn hàng này đã được xuất kho trước đó."),
    ORDER_NOT_CONFIRMED(HttpStatus.CONFLICT, "Chỉ được xuất kho khi đơn đang ở trạng thái CONFIRMED."),
    EXPORT_ORDER_ITEMS_MISMATCH(HttpStatus.BAD_REQUEST, "Danh sách xuất kho phải khớp toàn bộ dòng và số lượng của đơn hàng."),
    INSUFFICIENT_ON_HAND(HttpStatus.CONFLICT, "Tồn kho vật lý không đủ để xuất đơn hàng."),
    INVALID_RETURN_REQUEST(HttpStatus.BAD_REQUEST, "Thông tin hoàn hàng không hợp lệ."),
    RETURN_ALREADY_RECORDED(HttpStatus.CONFLICT, "Dòng SKU này đã được ghi nhận hoàn hàng trước đó."),
    ORDER_NOT_RETURNING(HttpStatus.CONFLICT, "Chỉ được nhận hàng hoàn khi đơn đang ở trạng thái RETURNING."),
    RETURN_ORDER_ITEMS_MISMATCH(HttpStatus.BAD_REQUEST, "Danh sách hoàn hàng phải khớp toàn bộ dòng đã xuất kho của đơn hàng."),
    RETURN_QUANTITY_MISMATCH(HttpStatus.BAD_REQUEST, "Tổng số máy hoàn (đạt + lỗi) phải bằng đúng số lượng đã xuất."),
    DATA_CONFLICT(HttpStatus.CONFLICT, "Dữ liệu xung đột với ràng buộc hệ thống.");

    private final HttpStatus status;
    private final String message;

    InventoryErrorCode(HttpStatus status, String message) {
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

    public AppException forField(String field) {
        return new AppException(this, Map.of(field, message));
    }
}
