package com.laptopstore.payment;

import com.laptopstore.common.exception.AppException;
import com.laptopstore.payment.port.LockedQrOrder;
import com.laptopstore.payment.port.OrderPaymentDetailView;
import com.laptopstore.payment.port.QrOrderQueueItem;
import com.laptopstore.payment.repository.JdbcOrderPaymentAdapter;
import java.sql.Types;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InOrder;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.context.annotation.Fallback;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.jdbc.core.SqlParameterValue;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.contains;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class JdbcOrderPaymentAdapterTest {

    @Mock
    private JdbcTemplate jdbcTemplate;

    private JdbcOrderPaymentAdapter adapter;

    @BeforeEach
    void setUp() {
        adapter = new JdbcOrderPaymentAdapter(jdbcTemplate);
    }

    @Test
    @SuppressWarnings("unchecked")
    void lockOrderAndVariantsLocksOrderBeforeVariantsInAscendingIdOrder() {
        LockedQrOrder lockedOrder = new LockedQrOrder(
            10L,
            "ORD-2026-0010",
            7L,
            "PENDING",
            "QR",
            "UNPAID",
            25_000_000L,
            "LS10ABCD",
            Instant.parse("2026-12-26T02:00:00Z"),
            Instant.parse("2026-12-26T02:15:00Z"),
            Instant.parse("2026-12-26T02:30:00Z"),
            null
        );
        when(jdbcTemplate.query(contains("FROM orders"), any(RowMapper.class), eq(10L)))
            .thenReturn(List.of(lockedOrder));
        when(jdbcTemplate.query(contains("FROM product_variants"), any(RowMapper.class), eq(10L)))
            .thenReturn(List.of(101L, 102L));

        Optional<LockedQrOrder> result = adapter.lockOrderAndVariants(10L);

        assertThat(result).contains(lockedOrder);
        ArgumentCaptor<String> sqlCaptor = ArgumentCaptor.forClass(String.class);
        InOrder order = inOrder(jdbcTemplate);
        order.verify(jdbcTemplate).query(contains("FROM orders"), any(RowMapper.class), eq(10L));
        order.verify(jdbcTemplate).query(contains("FROM product_variants"), any(RowMapper.class), eq(10L));
        verify(jdbcTemplate, times(2)).query(sqlCaptor.capture(), any(RowMapper.class), eq(10L));

        assertThat(sqlCaptor.getAllValues().get(0))
            .containsIgnoringCase("FROM orders")
            .containsIgnoringCase("WHERE id = ?")
            .containsIgnoringCase("FOR UPDATE")
            .doesNotContainIgnoringCase("SKIP LOCKED");
        assertThat(sqlCaptor.getAllValues().get(1))
            .containsIgnoringCase("SELECT v.id")
            .containsIgnoringCase("FROM product_variants v")
            .containsIgnoringCase("JOIN order_items i ON i.variant_id = v.id")
            .containsIgnoringCase("WHERE i.order_id = ?")
            .containsIgnoringCase("ORDER BY v.id")
            .containsIgnoringCase("FOR UPDATE OF v");
    }

    @Test
    @SuppressWarnings("unchecked")
    void lockOrderAndVariantsSkipsVariantQueryWhenOrderMissing() {
        when(jdbcTemplate.query(contains("FROM orders"), any(RowMapper.class), eq(99L)))
            .thenReturn(List.of());

        Optional<LockedQrOrder> result = adapter.lockOrderAndVariants(99L);

        assertThat(result).isEmpty();
        verify(jdbcTemplate, never()).query(contains("product_variants"), any(RowMapper.class), eq(99L));
    }

    @Test
    @SuppressWarnings("unchecked")
    void tryLockOverdueQrOrderAndVariantsUsesSkipLockedAndSkipsVariantsWhenEmpty() {
        when(jdbcTemplate.query(contains("FROM orders"), any(RowMapper.class), eq(10L)))
            .thenReturn(List.of());

        Optional<LockedQrOrder> result = adapter.tryLockOverdueQrOrderAndVariants(10L);

        assertThat(result).isEmpty();
        ArgumentCaptor<String> orderSql = ArgumentCaptor.forClass(String.class);
        verify(jdbcTemplate).query(orderSql.capture(), any(RowMapper.class), eq(10L));
        assertThat(orderSql.getValue())
            .containsIgnoringCase("FROM orders")
            .containsIgnoringCase("payment_method = 'QR'")
            .containsIgnoringCase("status = 'PENDING'")
            .containsIgnoringCase("FOR UPDATE SKIP LOCKED");
        verify(jdbcTemplate, never()).query(contains("product_variants"), any(RowMapper.class), eq(10L));
    }

    @Test
    @SuppressWarnings("unchecked")
    void tryLockOverdueQrOrderAndVariantsLocksVariantsAfterSkipLockedOrder() {
        LockedQrOrder lockedOrder = new LockedQrOrder(
            10L,
            "ORD-2026-0010",
            7L,
            "PENDING",
            "QR",
            "UNPAID",
            25_000_000L,
            "LS10ABCD",
            Instant.parse("2026-12-26T02:00:00Z"),
            Instant.parse("2026-12-26T02:15:00Z"),
            Instant.parse("2026-12-26T02:30:00Z"),
            null
        );
        when(jdbcTemplate.query(contains("SKIP LOCKED"), any(RowMapper.class), eq(10L)))
            .thenReturn(List.of(lockedOrder));
        when(jdbcTemplate.query(contains("product_variants"), any(RowMapper.class), eq(10L)))
            .thenReturn(List.of(101L));

        Optional<LockedQrOrder> result = adapter.tryLockOverdueQrOrderAndVariants(10L);

        assertThat(result).contains(lockedOrder);
        InOrder order = inOrder(jdbcTemplate);
        order.verify(jdbcTemplate).query(contains("FOR UPDATE SKIP LOCKED"), any(RowMapper.class), eq(10L));
        order.verify(jdbcTemplate).query(contains("ORDER BY v.id"), any(RowMapper.class), eq(10L));
    }

    @Test
    void adapterUsesSpringFallbackAnnotation() {
        assertThat(JdbcOrderPaymentAdapter.class).hasAnnotation(Fallback.class);
    }

    @Test
    void confirmQrOrderPaidUpdatesOrderAndInsertsConfirmedStatusHistory() {
        Instant paidAt = Instant.parse("2026-12-26T02:10:00Z");
        OffsetDateTime paidAtUtc = paidAt.atOffset(ZoneOffset.UTC);
        when(jdbcTemplate.update(contains("UPDATE orders"), eq(paidAtUtc), eq(10L))).thenReturn(1);

        adapter.confirmQrOrderPaid(10L, paidAt, 1L, "Đã đối soát đủ tiền");

        ArgumentCaptor<String> updateSql = ArgumentCaptor.forClass(String.class);
        ArgumentCaptor<String> insertSql = ArgumentCaptor.forClass(String.class);
        InOrder order = inOrder(jdbcTemplate);
        order.verify(jdbcTemplate).update(updateSql.capture(), eq(paidAtUtc), eq(10L));
        order.verify(jdbcTemplate).update(
            insertSql.capture(),
            eq(10L),
            eq(1L),
            eq("Đã đối soát đủ tiền"),
            eq(paidAtUtc)
        );

        assertThat(updateSql.getValue())
            .containsIgnoringCase("UPDATE orders")
            .containsIgnoringCase("status = 'CONFIRMED'")
            .containsIgnoringCase("payment_status = 'PAID'")
            .containsIgnoringCase("paid_at = ?")
            .containsIgnoringCase("WHERE id = ?")
            .containsIgnoringCase("payment_method = 'QR'")
            .containsIgnoringCase("status = 'PENDING'");
        assertThat(insertSql.getValue())
            .containsIgnoringCase("INSERT INTO order_status_history")
            .containsIgnoringCase("'CONFIRMED'");
    }

    @Test
    void confirmQrOrderPaidThrowsConflictAndSkipsHistoryWhenOrderNotUpdated() {
        Instant paidAt = Instant.parse("2026-12-26T02:10:00Z");
        OffsetDateTime paidAtUtc = paidAt.atOffset(ZoneOffset.UTC);
        when(jdbcTemplate.update(contains("UPDATE orders"), eq(paidAtUtc), eq(10L))).thenReturn(0);

        assertThatThrownBy(() -> adapter.confirmQrOrderPaid(10L, paidAt, 1L, "Đã đối soát đủ tiền"))
            .isInstanceOf(AppException.class)
            .satisfies(ex -> {
                AppException appEx = (AppException) ex;
                assertThat(appEx.errorCode().status()).isEqualTo(HttpStatus.CONFLICT);
                assertThat(appEx.errorCode().code()).isEqualTo("ORDER_STATE_CONFLICT");
            });

        verify(jdbcTemplate, never()).update(
            contains("INSERT INTO order_status_history"),
            any(),
            any(),
            any(),
            any()
        );
    }

    @Test
    void expireQrOrderCancelsOrderWithExpiredStatusAndNullableActorHistory() {
        Instant expiredAt = Instant.parse("2026-12-26T02:35:00Z");
        OffsetDateTime expiredAtUtc = expiredAt.atOffset(ZoneOffset.UTC);
        when(jdbcTemplate.update(contains("UPDATE orders"), eq("Quá hạn giữ chỗ QR"), eq(10L))).thenReturn(1);

        adapter.expireQrOrder(10L, expiredAt, null, "Quá hạn giữ chỗ QR");

        ArgumentCaptor<String> updateSql = ArgumentCaptor.forClass(String.class);
        ArgumentCaptor<String> insertSql = ArgumentCaptor.forClass(String.class);
        ArgumentCaptor<SqlParameterValue> actorParam = ArgumentCaptor.forClass(SqlParameterValue.class);
        InOrder order = inOrder(jdbcTemplate);
        order.verify(jdbcTemplate).update(updateSql.capture(), eq("Quá hạn giữ chỗ QR"), eq(10L));
        order.verify(jdbcTemplate).update(
            insertSql.capture(),
            eq(10L),
            actorParam.capture(),
            eq("Quá hạn giữ chỗ QR"),
            eq(expiredAtUtc)
        );

        assertThat(updateSql.getValue())
            .containsIgnoringCase("UPDATE orders")
            .containsIgnoringCase("status = 'CANCELLED'")
            .containsIgnoringCase("payment_status = 'EXPIRED'")
            .containsIgnoringCase("cancel_reason = ?")
            .containsIgnoringCase("WHERE id = ?")
            .containsIgnoringCase("payment_method = 'QR'")
            .containsIgnoringCase("status = 'PENDING'");
        assertThat(insertSql.getValue())
            .containsIgnoringCase("INSERT INTO order_status_history")
            .containsIgnoringCase("'CANCELLED'");
        assertThat(actorParam.getValue().getSqlType()).isEqualTo(Types.BIGINT);
        assertThat(actorParam.getValue().getValue()).isNull();
    }

    @Test
    void expireQrOrderThrowsConflictAndSkipsHistoryWhenOrderNotUpdated() {
        Instant expiredAt = Instant.parse("2026-12-26T02:35:00Z");
        when(jdbcTemplate.update(contains("UPDATE orders"), eq("Quá hạn giữ chỗ QR"), eq(10L))).thenReturn(0);

        assertThatThrownBy(() -> adapter.expireQrOrder(10L, expiredAt, null, "Quá hạn giữ chỗ QR"))
            .isInstanceOf(AppException.class)
            .satisfies(ex -> {
                AppException appEx = (AppException) ex;
                assertThat(appEx.errorCode().status()).isEqualTo(HttpStatus.CONFLICT);
                assertThat(appEx.errorCode().code()).isEqualTo("ORDER_STATE_CONFLICT");
            });

        verify(jdbcTemplate, never()).update(
            contains("INSERT INTO order_status_history"),
            any(),
            any(),
            any(),
            any()
        );
    }

    @Test
    void markReportedOnlyTransitionsUnpaidUnreportedOrder() {
        Instant reportedAt = Instant.parse("2026-12-26T02:08:00Z");
        OffsetDateTime reportedAtUtc = reportedAt.atOffset(ZoneOffset.UTC);

        adapter.markReported(10L, reportedAt);

        ArgumentCaptor<String> sql = ArgumentCaptor.forClass(String.class);
        verify(jdbcTemplate).update(sql.capture(), eq(reportedAtUtc), eq(10L));
        assertThat(sql.getValue())
            .containsIgnoringCase("UPDATE orders")
            .containsIgnoringCase("reported_at = ?")
            .containsIgnoringCase("payment_status = 'PENDING_VERIFICATION'")
            .containsIgnoringCase("WHERE id = ?")
            .containsIgnoringCase("payment_method = 'QR'")
            .containsIgnoringCase("status = 'PENDING'")
            .containsIgnoringCase("payment_status = 'UNPAID'")
            .containsIgnoringCase("reported_at IS NULL");
    }

    @Test
    void markReviewRequiredUpdatesPendingQrOrder() {
        adapter.markReviewRequired(10L);

        ArgumentCaptor<String> sql = ArgumentCaptor.forClass(String.class);
        verify(jdbcTemplate).update(sql.capture(), eq(10L));
        assertThat(sql.getValue())
            .containsIgnoringCase("UPDATE orders")
            .containsIgnoringCase("payment_status = 'REVIEW_REQUIRED'")
            .containsIgnoringCase("status = 'PENDING'");
    }

    @Test
    @SuppressWarnings("unchecked")
    void findOverduePendingQrOrderIdsPassesUtcOffsetDateTime() {
        Instant asOf = Instant.parse("2026-12-26T02:30:00Z");
        when(jdbcTemplate.query(anyString(), any(RowMapper.class), eq(asOf.atOffset(ZoneOffset.UTC))))
            .thenReturn(List.of(10L, 12L));

        List<Long> ids = adapter.findOverduePendingQrOrderIds(asOf);

        assertThat(ids).containsExactly(10L, 12L);
        ArgumentCaptor<String> sql = ArgumentCaptor.forClass(String.class);
        verify(jdbcTemplate).query(sql.capture(), any(RowMapper.class), eq(asOf.atOffset(ZoneOffset.UTC)));
        assertThat(sql.getValue())
            .containsIgnoringCase("payment_method = 'QR'")
            .containsIgnoringCase("status = 'PENDING'")
            .containsIgnoringCase("hold_until <= ?");
    }

    @Test
    @SuppressWarnings("unchecked")
    void listQrOrdersQueueSortsPendingFirstAndBatchesItemsQuery() {
        QrOrderQueueItem item1 = new QrOrderQueueItem(
            10L,
            "ORD-10",
            7L,
            "PENDING",
            "PENDING_VERIFICATION",
            "LS10",
            20_000_000L,
            Instant.parse("2026-12-26T02:00:00Z"),
            Instant.parse("2026-12-26T02:15:00Z"),
            Instant.parse("2026-12-26T02:30:00Z"),
            Instant.parse("2026-12-26T02:05:00Z"),
            new OrderPaymentDetailView.OrderMoneyView(20_000_000L, 0L, 0L, 0L, 0L),
            List.of()
        );
        QrOrderQueueItem item2 = new QrOrderQueueItem(
            11L,
            "ORD-11",
            8L,
            "CONFIRMED",
            "PAID",
            "LS11",
            30_000_000L,
            Instant.parse("2026-12-26T01:00:00Z"),
            Instant.parse("2026-12-26T01:15:00Z"),
            Instant.parse("2026-12-26T01:30:00Z"),
            null,
            new OrderPaymentDetailView.OrderMoneyView(30_000_000L, 30_000_000L, 0L, 0L, 0L),
            List.of()
        );
        when(jdbcTemplate.query(contains("FROM orders o"), any(RowMapper.class), eq("PENDING")))
            .thenReturn(List.of(item1, item2));
        when(jdbcTemplate.query(contains("FROM order_items"), any(RowMapper.class), eq(10L), eq(11L)))
            .thenReturn(List.of());

        List<QrOrderQueueItem> result = adapter.listQrOrdersQueue("PENDING", null);

        assertThat(result).hasSize(2);
        ArgumentCaptor<String> queueSql = ArgumentCaptor.forClass(String.class);
        ArgumentCaptor<String> itemsSql = ArgumentCaptor.forClass(String.class);
        verify(jdbcTemplate).query(queueSql.capture(), any(RowMapper.class), eq("PENDING"));
        verify(jdbcTemplate).query(itemsSql.capture(), any(RowMapper.class), eq(10L), eq(11L));
        assertThat(queueSql.getValue())
            .containsIgnoringCase("CASE WHEN o.status = 'PENDING' THEN 0 ELSE 1 END")
            .containsIgnoringCase("CASE WHEN o.status = 'PENDING' THEN o.hold_until END ASC NULLS LAST")
            .containsIgnoringCase("o.created_at DESC")
            .containsIgnoringCase("o.id DESC");
        assertThat(itemsSql.getValue()).containsIgnoringCase("WHERE order_id IN (?,?)");
    }
}
