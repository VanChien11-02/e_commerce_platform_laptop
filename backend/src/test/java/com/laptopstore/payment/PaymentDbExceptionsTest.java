package com.laptopstore.payment;

import com.laptopstore.common.exception.AppException;
import com.laptopstore.payment.exception.PaymentDbExceptions;
import com.laptopstore.payment.exception.PaymentErrorCode;
import java.sql.SQLException;
import org.hibernate.exception.ConstraintViolationException;
import org.junit.jupiter.api.Test;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.dao.UncategorizedDataAccessException;
import org.springframework.http.HttpStatus;

import static org.assertj.core.api.Assertions.assertThat;

class PaymentDbExceptionsTest {

    @Test
    void translatesDuplicateBankReferenceUniqueViolationToConflict() {
        SQLException sql = new SQLException("duplicate key value", "23505");
        ConstraintViolationException cve = new ConstraintViolationException(
            "duplicate", sql, "bank_transactions_receiving_account_bank_reference_key"
        );
        DataIntegrityViolationException ex = new DataIntegrityViolationException("insert failed", cve);

        RuntimeException translated = PaymentDbExceptions.translate(ex);

        assertThat(translated).isInstanceOf(AppException.class);
        AppException appEx = (AppException) translated;
        assertThat(appEx.errorCode()).isEqualTo(PaymentErrorCode.DUPLICATE_BANK_REF);
        assertThat(appEx.errorCode().status()).isEqualTo(HttpStatus.CONFLICT);
        assertThat(appEx).hasCause(ex);
    }

    @Test
    void translatesDuplicateRefundReferenceUniqueViolationToConflict() {
        SQLException sql = new SQLException("duplicate key value", "23505");
        ConstraintViolationException cve = new ConstraintViolationException(
            "duplicate", sql, "bank_transactions_refund_reference_key"
        );
        DataIntegrityViolationException ex = new DataIntegrityViolationException("update failed", cve);

        RuntimeException translated = PaymentDbExceptions.translate(ex);

        assertThat(translated).isInstanceOf(AppException.class);
        AppException appEx = (AppException) translated;
        assertThat(appEx.errorCode()).isEqualTo(PaymentErrorCode.DUPLICATE_REFUND_REF);
        assertThat(appEx.errorCode().status()).isEqualTo(HttpStatus.CONFLICT);
    }

    @Test
    void translatesTransferLockedTriggerRaiseExceptionToConflict() {
        SQLException sql = new SQLException("ERROR: TRANSFER_LOCKED", "P0001");
        UncategorizedDataAccessException ex = new UncategorizedDataAccessException("trigger failed", sql) {};

        RuntimeException translated = PaymentDbExceptions.translate(ex);

        assertThat(translated).isInstanceOf(AppException.class);
        AppException appEx = (AppException) translated;
        assertThat(appEx.errorCode()).isEqualTo(PaymentErrorCode.TRANSFER_LOCKED);
        assertThat(appEx.errorCode().status()).isEqualTo(HttpStatus.CONFLICT);
    }

    @Test
    void leavesUnrecognizedDatabaseErrorsUntouchedForInternal500Handling() {
        SQLException unknownUnique = new SQLException("duplicate key value", "23505");
        ConstraintViolationException cve = new ConstraintViolationException(
            "duplicate", unknownUnique, "some_other_constraint"
        );
        DataIntegrityViolationException uniqueEx = new DataIntegrityViolationException("other", cve);
        assertThat(PaymentDbExceptions.translate(uniqueEx)).isSameAs(uniqueEx);

        SQLException unknownTrigger = new SQLException("ERROR: OTHER_ERROR", "P0001");
        UncategorizedDataAccessException triggerEx = new UncategorizedDataAccessException("other", unknownTrigger) {};
        assertThat(PaymentDbExceptions.translate(triggerEx)).isSameAs(triggerEx);
    }
}
