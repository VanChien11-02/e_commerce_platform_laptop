package com.laptopstore.voucher.service;

import com.laptopstore.common.exception.AppException;
import com.laptopstore.common.exception.ValidationException;
import com.laptopstore.voucher.dto.DiscountType;
import com.laptopstore.voucher.dto.SaveVoucherRequest;
import com.laptopstore.voucher.dto.VoucherResponse;
import com.laptopstore.voucher.exception.VoucherErrorCode;
import com.laptopstore.voucher.repository.VoucherRepository;
import java.sql.SQLException;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Supplier;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class AdminVoucherService {
    private final VoucherRepository vouchers;
    public AdminVoucherService(VoucherRepository vouchers) { this.vouchers = vouchers; }

    @Transactional(readOnly = true)
    public List<VoucherResponse> list() { return vouchers.list(); }

    @Transactional
    public VoucherResponse create(SaveVoucherRequest value) {
        validate(value);
        Long id = write(() -> vouchers.create(value));
        return find(id);
    }

    @Transactional
    public VoucherResponse update(Long id, SaveVoucherRequest value) {
        validate(value);
        if (!write(() -> vouchers.update(id, value))) throw new AppException(VoucherErrorCode.VOUCHER_NOT_FOUND);
        return find(id);
    }

    @Transactional
    public VoucherResponse setActive(Long id, boolean active) {
        if (!vouchers.setActive(id, active)) throw new AppException(VoucherErrorCode.VOUCHER_NOT_FOUND);
        return find(id);
    }

    private VoucherResponse find(Long id) {
        return vouchers.find(id).orElseThrow(() -> new AppException(VoucherErrorCode.VOUCHER_NOT_FOUND));
    }

    private void validate(SaveVoucherRequest value) {
        var errors = new LinkedHashMap<String, String>();
        if (value.discountType() == DiscountType.PERCENTAGE && value.discountValue() > 100)
            errors.put("discountValue", "Phần trăm giảm phải từ 1 đến 100.");
        if (value.discountType() == DiscountType.FIXED && value.maxDiscount() != null)
            errors.put("maxDiscount", "Mã giảm tiền cố định không có trần phần trăm.");
        if (!value.startsAt().isBefore(value.endsAt()))
            errors.put("endsAt", "Thời gian kết thúc phải sau thời gian bắt đầu.");
        if (!errors.isEmpty()) throw new ValidationException(errors);
    }

    private <T> T write(Supplier<T> operation) {
        try { return operation.get(); }
        catch (DataIntegrityViolationException failure) {
            var cause = failure.getMostSpecificCause();
            if (cause instanceof SQLException sql && "23505".equals(sql.getSQLState())
                    && sql.getMessage() != null && sql.getMessage().contains("\"vouchers_code_key\"")) {
                throw new AppException(VoucherErrorCode.VOUCHER_CODE_EXISTS,
                    Map.of("code", VoucherErrorCode.VOUCHER_CODE_EXISTS.message()));
            }
            throw failure;
        }
    }
}
