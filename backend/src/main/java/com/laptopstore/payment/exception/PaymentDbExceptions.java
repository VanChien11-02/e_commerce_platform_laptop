package com.laptopstore.payment.exception;

import com.laptopstore.common.exception.AppException;
import java.sql.SQLException;
import org.hibernate.exception.ConstraintViolationException;
import org.springframework.dao.DataAccessException;

public final class PaymentDbExceptions {

    private static final String SQLSTATE_UNIQUE_VIOLATION = "23505";
    private static final String SQLSTATE_RAISE_EXCEPTION = "P0001";
    private static final String BANK_REF_UNIQUE_CONSTRAINT = "bank_transactions_receiving_account_bank_reference_key";
    private static final String REFUND_REF_UNIQUE_CONSTRAINT = "bank_transactions_refund_reference_key";
    private static final String TRANSFER_LOCKED_TOKEN = "TRANSFER_LOCKED";

    private PaymentDbExceptions() {
    }

    public static RuntimeException translate(DataAccessException failure) {
        Throwable current = failure;
        while (current != null) {
            if (current instanceof ConstraintViolationException violation
                && SQLSTATE_UNIQUE_VIOLATION.equals(violation.getSQLState())) {
                String constraint = violation.getConstraintName();
                if (BANK_REF_UNIQUE_CONSTRAINT.equals(constraint)) {
                    return new AppException(PaymentErrorCode.DUPLICATE_BANK_REF, failure);
                }
                if (REFUND_REF_UNIQUE_CONSTRAINT.equals(constraint)) {
                    return new AppException(PaymentErrorCode.DUPLICATE_REFUND_REF, failure);
                }
            }

            if (current instanceof SQLException sqlEx) {
                String state = sqlEx.getSQLState();
                String message = sqlEx.getMessage();
                if (SQLSTATE_UNIQUE_VIOLATION.equals(state) && message != null) {
                    if (message.contains(BANK_REF_UNIQUE_CONSTRAINT)) {
                        return new AppException(PaymentErrorCode.DUPLICATE_BANK_REF, failure);
                    }
                    if (message.contains(REFUND_REF_UNIQUE_CONSTRAINT)) {
                        return new AppException(PaymentErrorCode.DUPLICATE_REFUND_REF, failure);
                    }
                }
                if (SQLSTATE_RAISE_EXCEPTION.equals(state)
                    && message != null
                    && message.contains(TRANSFER_LOCKED_TOKEN)) {
                    return new AppException(PaymentErrorCode.TRANSFER_LOCKED, failure);
                }
            }

            Throwable cause = current.getCause();
            current = cause == current ? null : cause;
        }
        return failure;
    }
}
