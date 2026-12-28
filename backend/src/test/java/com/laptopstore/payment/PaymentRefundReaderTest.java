package com.laptopstore.payment;

import com.laptopstore.payment.repository.PaymentRefundReader;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class PaymentRefundReaderTest {

    @Mock
    private JdbcTemplate jdbcTemplate;

    @Test
    void runsInsideCallerTransactionAndChecksPendingRefundsAcrossAllOrdersIncludingCancelled() throws NoSuchMethodException {
        Transactional tx = PaymentRefundReader.class
            .getMethod("hasPendingRefund", Long.class)
            .getAnnotation(Transactional.class);
        assertThat(tx).isNotNull();
        assertThat(tx.propagation()).isEqualTo(Propagation.MANDATORY);

        PaymentRefundReader reader = new PaymentRefundReader(jdbcTemplate);
        when(jdbcTemplate.queryForObject(anyString(), eq(Boolean.class), eq(7L))).thenReturn(true);

        assertThat(reader.hasPendingRefund(7L)).isTrue();

        ArgumentCaptor<String> sqlCaptor = ArgumentCaptor.forClass(String.class);
        verify(jdbcTemplate).queryForObject(sqlCaptor.capture(), eq(Boolean.class), eq(7L));
        assertThat(sqlCaptor.getValue())
            .containsIgnoringCase("bank_transactions")
            .containsIgnoringCase("JOIN orders")
            .containsIgnoringCase("o.user_id = ?")
            .containsIgnoringCase("refund_status = 'PENDING'")
            .doesNotContainIgnoringCase("CANCELLED");
    }

    @Test
    void returnsFalseOnlyWhenConfirmedAbsentAndThrowsWhenResultIsNull() {
        PaymentRefundReader reader = new PaymentRefundReader(jdbcTemplate);
        when(jdbcTemplate.queryForObject(anyString(), eq(Boolean.class), eq(8L))).thenReturn(false);
        assertThat(reader.hasPendingRefund(8L)).isFalse();

        when(jdbcTemplate.queryForObject(anyString(), eq(Boolean.class), eq(9L))).thenReturn(null);
        assertThatThrownBy(() -> reader.hasPendingRefund(9L))
            .isInstanceOf(IllegalStateException.class);
    }
}
