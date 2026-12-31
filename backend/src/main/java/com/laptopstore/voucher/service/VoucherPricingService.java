package com.laptopstore.voucher.service;

import com.laptopstore.common.exception.AppException;
import com.laptopstore.voucher.exception.VoucherErrorCode;
import java.sql.SQLException;
import java.util.Map;
import org.springframework.dao.DataAccessException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/** Khóa voucher trước SKU; dùng đúng chính sách voucher_discount của baseline. */
@Service
@Transactional(propagation = Propagation.MANDATORY)
public class VoucherPricingService {
    private final JdbcTemplate jdbc;
    public VoucherPricingService(JdbcTemplate jdbc) { this.jdbc = jdbc; }
    public Long lock(String code) {
        if (code == null) return null;
        return jdbc.query("SELECT id FROM vouchers WHERE code = ? FOR UPDATE", (rs, row) -> rs.getLong(1), code)
            .stream().findFirst().orElseThrow(() -> invalid(VoucherErrorCode.VOUCHER_NOT_APPLICABLE));
    }
    public long discount(Long id, Long buyer, long subtotal) {
        if (id == null) return 0;
        try { return jdbc.queryForObject("SELECT voucher_discount(?, ?, ?)", Long.class, id, buyer, subtotal); }
        catch (DataAccessException failure) {
            Throwable root = failure.getMostSpecificCause();
            if (root instanceof SQLException sql && "P0001".equals(sql.getSQLState())) {
                if (sql.getMessage().startsWith("ERROR: VOUCHER_LIMIT_REACHED")) throw invalid(VoucherErrorCode.VOUCHER_LIMIT_REACHED);
                if (sql.getMessage().startsWith("ERROR: VOUCHER_NOT_APPLICABLE")) throw invalid(VoucherErrorCode.VOUCHER_NOT_APPLICABLE);
            }
            throw failure;
        }
    }
    private AppException invalid(VoucherErrorCode code) { return new AppException(code, Map.of("voucherCode", code.message())); }
}
