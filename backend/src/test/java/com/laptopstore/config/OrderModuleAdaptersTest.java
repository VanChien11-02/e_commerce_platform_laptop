package com.laptopstore.config;

import com.laptopstore.inventory.dto.ReturnStockLine;
import com.laptopstore.inventory.service.InventoryService;
import com.laptopstore.order.port.LockedOrderPaymentView;
import com.laptopstore.order.port.OrderPaymentDetailProjection;
import com.laptopstore.order.port.OrderRefundPort;
import com.laptopstore.order.port.QrOrderQueueProjection;
import com.laptopstore.order.port.ReturnStockLineCommand;
import com.laptopstore.order.service.OrderPaymentFacade;
import com.laptopstore.payment.port.LockedQrOrder;
import com.laptopstore.payment.port.OrderPaymentDetailView;
import com.laptopstore.payment.port.OrderRefundHook;
import com.laptopstore.payment.port.QrOrderQueueItem;
import java.lang.reflect.Method;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.transaction.annotation.Transactional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class OrderModuleAdaptersTest {

    private static final Instant CREATED = Instant.parse("2026-12-26T02:00:00Z");
    private static final Instant PAY_BY = Instant.parse("2026-12-26T02:15:00Z");
    private static final Instant HOLD_UNTIL = Instant.parse("2026-12-26T02:30:00Z");
    private static final Instant REPORTED = Instant.parse("2026-12-26T02:05:00Z");
    private static final Instant PAID = Instant.parse("2026-12-26T02:10:00Z");

    @Mock
    private OrderPaymentFacade orderPaymentFacade;

    @Mock
    private OrderRefundHook orderRefundHook;

    @Mock
    private InventoryService inventoryService;

    @Test
    void orderPaymentAdapterForwardsAllElevenMethodsOnceWithoutRequiresNew() {
        assertThat(OrderPaymentAdapter.class.getAnnotation(Transactional.class)).isNull();
        for (Method method : OrderPaymentAdapter.class.getDeclaredMethods()) {
            assertThat(method.getAnnotation(Transactional.class))
                .as("Adapter method %s must preserve caller transaction", method.getName())
                .isNull();
        }

        OrderPaymentAdapter adapter = new OrderPaymentAdapter(orderPaymentFacade);

        when(orderPaymentFacade.findPendingQrOrderIdByUser(7L)).thenReturn(Optional.of(10L));
        assertThat(adapter.findPendingQrOrderIdByUser(7L)).contains(10L);

        when(orderPaymentFacade.existsTransferCode("LT1001")).thenReturn(true);
        assertThat(adapter.existsTransferCode("LT1001")).isTrue();

        LockedOrderPaymentView lockedView = new LockedOrderPaymentView(
            10L, "DH1001", 7L, "PENDING", "QR", "UNPAID",
            17_600_000L, "LT1001", CREATED, PAY_BY, HOLD_UNTIL, null
        );
        when(orderPaymentFacade.lockOrderAndVariants(10L)).thenReturn(Optional.of(lockedView));
        Optional<LockedQrOrder> mappedLocked = adapter.lockOrderAndVariants(10L);
        assertThat(mappedLocked).contains(new LockedQrOrder(
            10L, "DH1001", 7L, "PENDING", "QR", "UNPAID",
            17_600_000L, "LT1001", CREATED, PAY_BY, HOLD_UNTIL, null
        ));

        when(orderPaymentFacade.lockOrderAndVariants(999L)).thenReturn(Optional.empty());
        assertThat(adapter.lockOrderAndVariants(999L)).isEmpty();

        when(orderPaymentFacade.findOverduePendingQrOrderIds(HOLD_UNTIL)).thenReturn(List.of(10L, 11L));
        assertThat(adapter.findOverduePendingQrOrderIds(HOLD_UNTIL)).containsExactly(10L, 11L);

        when(orderPaymentFacade.tryLockOverdueQrOrderAndVariants(10L)).thenReturn(Optional.of(lockedView));
        assertThat(adapter.tryLockOverdueQrOrderAndVariants(10L)).contains(mappedLocked.orElseThrow());

        when(orderPaymentFacade.tryLockOverdueQrOrderAndVariants(11L)).thenReturn(Optional.empty());
        assertThat(adapter.tryLockOverdueQrOrderAndVariants(11L)).isEmpty();

        adapter.markReported(10L, REPORTED);
        adapter.markReviewRequired(10L);
        adapter.confirmQrOrderPaid(10L, PAID, 99L, "Đủ tiền QR");
        adapter.expireQrOrder(10L, HOLD_UNTIL, null, "Hết hạn giữ hàng QR (30 phút)");

        OrderPaymentDetailProjection.OrderMoneyProjection moneyProj =
            new OrderPaymentDetailProjection.OrderMoneyProjection(17_600_000L, 17_600_000L, 0L, 0L, 0L);
        OrderPaymentDetailProjection.OrderItemProjection itemProj =
            new OrderPaymentDetailProjection.OrderItemProjection(101L, 50L, "A32", "Mẫu A15", 1, 17_600_000L, 17_600_000L);
        OrderPaymentDetailProjection detailProj = new OrderPaymentDetailProjection(
            10L, "DH1001", 7L, "CONFIRMED", "QR", "PAID", "LT1001", 17_600_000L,
            CREATED, PAY_BY, HOLD_UNTIL, REPORTED, PAID, null, moneyProj, List.of(itemProj)
        );
        when(orderPaymentFacade.findOrderPaymentDetail(10L)).thenReturn(Optional.of(detailProj));
        when(orderPaymentFacade.findOrderPaymentDetail(999L)).thenReturn(Optional.empty());

        Optional<OrderPaymentDetailView> detailView = adapter.findOrderPaymentDetail(10L);
        assertThat(detailView).isPresent();
        assertThat(detailView.get().orderId()).isEqualTo(10L);
        assertThat(detailView.get().money()).isEqualTo(
            new OrderPaymentDetailView.OrderMoneyView(17_600_000L, 17_600_000L, 0L, 0L, 0L)
        );
        assertThat(detailView.get().items()).containsExactly(
            new OrderPaymentDetailView.OrderItemView(101L, 50L, "A32", "Mẫu A15", 1, 17_600_000L, 17_600_000L)
        );
        assertThat(adapter.findOrderPaymentDetail(999L)).isEmpty();

        QrOrderQueueProjection queueProj = new QrOrderQueueProjection(
            10L, "DH1001", 7L, "PENDING", "UNPAID", "LT1001", 17_600_000L,
            CREATED, PAY_BY, HOLD_UNTIL, null, moneyProj, List.of(itemProj)
        );
        when(orderPaymentFacade.listQrOrdersQueue("PENDING", "UNPAID")).thenReturn(List.of(queueProj));

        List<QrOrderQueueItem> queueItems = adapter.listQrOrdersQueue("PENDING", "UNPAID");
        assertThat(queueItems).hasSize(1);
        assertThat(queueItems.getFirst().orderCode()).isEqualTo("DH1001");
        assertThat(queueItems.getFirst().money()).isEqualTo(detailView.get().money());
        assertThat(queueItems.getFirst().items()).containsExactly(detailView.get().items().getFirst());

        verify(orderPaymentFacade).findPendingQrOrderIdByUser(7L);
        verify(orderPaymentFacade).existsTransferCode("LT1001");
        verify(orderPaymentFacade).lockOrderAndVariants(10L);
        verify(orderPaymentFacade).lockOrderAndVariants(999L);
        verify(orderPaymentFacade).findOverduePendingQrOrderIds(HOLD_UNTIL);
        verify(orderPaymentFacade).tryLockOverdueQrOrderAndVariants(10L);
        verify(orderPaymentFacade).tryLockOverdueQrOrderAndVariants(11L);
        verify(orderPaymentFacade).markReported(10L, REPORTED);
        verify(orderPaymentFacade).markReviewRequired(10L);
        verify(orderPaymentFacade).confirmQrOrderPaid(10L, PAID, 99L, "Đủ tiền QR");
        verify(orderPaymentFacade).expireQrOrder(10L, HOLD_UNTIL, null, "Hết hạn giữ hàng QR (30 phút)");
        verify(orderPaymentFacade).findOrderPaymentDetail(10L);
        verify(orderPaymentFacade).findOrderPaymentDetail(999L);
        verify(orderPaymentFacade).listQrOrdersQueue("PENDING", "UNPAID");
        verifyNoMoreInteractions(orderPaymentFacade);
    }

    @Test
    void orderRefundPortBeanDelegatesDirectlyToOrderRefundHook() {
        OrderModuleIntegrationConfig config = new OrderModuleIntegrationConfig();
        OrderRefundPort port = config.orderRefundPort(orderRefundHook);

        when(orderRefundHook.markOrderTransactionsPendingRefund(42L, "Hủy đơn QR")).thenReturn(2);

        int count = port.markOrderTransactionsPendingRefund(42L, "Hủy đơn QR");

        assertThat(count).isEqualTo(2);
        verify(orderRefundHook).markOrderTransactionsPendingRefund(42L, "Hủy đơn QR");
        verifyNoMoreInteractions(orderRefundHook);
    }

    @Test
    void orderInventoryAdapterDelegatesAllOperationsToInventoryService() {
        assertThat(OrderInventoryAdapter.class.getAnnotation(Transactional.class)).isNull();
        for (Method method : OrderInventoryAdapter.class.getDeclaredMethods()) {
            assertThat(method.getAnnotation(Transactional.class))
                .as("Adapter method %s must preserve caller transaction", method.getName())
                .isNull();
        }

        OrderInventoryAdapter adapter = new OrderInventoryAdapter(inventoryService);

        adapter.lockVariantsAscending(List.of(20L, 10L));
        adapter.requireStock(Map.of(10L, 1, 20L, 2));
        adapter.exportForOrder(55L, Map.of(10L, 1), 99L, "Lý do phía order");
        adapter.returnForOrder(55L, List.of(
            new ReturnStockLineCommand(10L, 1, 0, "Đạt"),
            new ReturnStockLineCommand(20L, 0, 1, "Móp góc")
        ), 99L);
        adapter.returnForOrder(55L, null, 99L);

        verify(inventoryService).lockVariants(List.of(20L, 10L));
        verify(inventoryService).requireStock(Map.of(10L, 1, 20L, 2));
        verify(inventoryService).exportStock(55L, Map.of(10L, 1), 99L);
        verify(inventoryService).returnStock(55L, List.of(
            new ReturnStockLine(10L, 1, 0, "Đạt"),
            new ReturnStockLine(20L, 0, 1, "Móp góc")
        ), 99L);
        verify(inventoryService).returnStock(55L, null, 99L);
        verifyNoMoreInteractions(inventoryService);
    }
}
