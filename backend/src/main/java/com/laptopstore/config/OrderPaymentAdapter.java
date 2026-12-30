package com.laptopstore.config;

import com.laptopstore.order.port.LockedOrderPaymentView;
import com.laptopstore.order.port.OrderPaymentDetailProjection;
import com.laptopstore.order.port.QrOrderQueueProjection;
import com.laptopstore.order.service.OrderPaymentFacade;
import com.laptopstore.payment.port.LockedQrOrder;
import com.laptopstore.payment.port.OrderPaymentDetailView;
import com.laptopstore.payment.port.OrderPaymentPort;
import com.laptopstore.payment.port.QrOrderQueueItem;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import org.springframework.stereotype.Component;

/**
 * Adapter tích hợp chiều TV4 ({@code payment}) → TV3 ({@code order}).
 * Ưu tiên thay thế {@code JdbcOrderPaymentAdapter} ({@code @Fallback}) để mọi ghi nhận
 * trạng thái đơn hàng và lịch sử trạng thái đều đi qua {@link OrderPaymentFacade}
 * trong cùng giao dịch của bên gọi.
 */
@Component
public class OrderPaymentAdapter implements OrderPaymentPort {

    private final OrderPaymentFacade orderPaymentFacade;

    public OrderPaymentAdapter(OrderPaymentFacade orderPaymentFacade) {
        this.orderPaymentFacade = orderPaymentFacade;
    }

    @Override
    public Optional<Long> findPendingQrOrderIdByUser(Long userId) {
        return orderPaymentFacade.findPendingQrOrderIdByUser(userId);
    }

    @Override
    public boolean existsTransferCode(String transferCode) {
        return orderPaymentFacade.existsTransferCode(transferCode);
    }

    @Override
    public Optional<LockedQrOrder> lockOrderAndVariants(Long orderId) {
        return orderPaymentFacade.lockOrderAndVariants(orderId)
            .map(OrderPaymentAdapter::toLockedQrOrder);
    }

    @Override
    public List<Long> findOverduePendingQrOrderIds(Instant asOf) {
        return orderPaymentFacade.findOverduePendingQrOrderIds(asOf);
    }

    @Override
    public Optional<LockedQrOrder> tryLockOverdueQrOrderAndVariants(Long orderId) {
        return orderPaymentFacade.tryLockOverdueQrOrderAndVariants(orderId)
            .map(OrderPaymentAdapter::toLockedQrOrder);
    }

    @Override
    public void markReported(Long orderId, Instant reportedAt) {
        orderPaymentFacade.markReported(orderId, reportedAt);
    }

    @Override
    public void markReviewRequired(Long orderId) {
        orderPaymentFacade.markReviewRequired(orderId);
    }

    @Override
    public void confirmQrOrderPaid(Long orderId, Instant paidAt, Long adminId, String reason) {
        orderPaymentFacade.confirmQrOrderPaid(orderId, paidAt, adminId, reason);
    }

    @Override
    public void expireQrOrder(Long orderId, Instant expiredAt, Long actorId, String reason) {
        orderPaymentFacade.expireQrOrder(orderId, expiredAt, actorId, reason);
    }

    @Override
    public Optional<OrderPaymentDetailView> findOrderPaymentDetail(Long orderId) {
        return orderPaymentFacade.findOrderPaymentDetail(orderId)
            .map(OrderPaymentAdapter::toOrderPaymentDetailView);
    }

    @Override
    public List<QrOrderQueueItem> listQrOrdersQueue(String statusFilter, String paymentStatusFilter) {
        return orderPaymentFacade.listQrOrdersQueue(statusFilter, paymentStatusFilter).stream()
            .map(OrderPaymentAdapter::toQrOrderQueueItem)
            .toList();
    }

    private static LockedQrOrder toLockedQrOrder(LockedOrderPaymentView view) {
        return new LockedQrOrder(
            view.id(),
            view.orderCode(),
            view.userId(),
            view.status(),
            view.paymentMethod(),
            view.paymentStatus(),
            view.totalDue(),
            view.transferCode(),
            view.createdAt(),
            view.payBy(),
            view.holdUntil(),
            view.reportedAt()
        );
    }

    private static OrderPaymentDetailView toOrderPaymentDetailView(OrderPaymentDetailProjection detail) {
        return new OrderPaymentDetailView(
            detail.orderId(),
            detail.orderCode(),
            detail.userId(),
            detail.status(),
            detail.paymentMethod(),
            detail.paymentStatus(),
            detail.transferCode(),
            detail.totalDue(),
            detail.createdAt(),
            detail.payBy(),
            detail.holdUntil(),
            detail.reportedAt(),
            detail.paidAt(),
            detail.cancelReason(),
            toMoneyView(detail.money()),
            detail.items().stream().map(OrderPaymentAdapter::toItemView).toList()
        );
    }

    private static QrOrderQueueItem toQrOrderQueueItem(QrOrderQueueProjection item) {
        return new QrOrderQueueItem(
            item.orderId(),
            item.orderCode(),
            item.userId(),
            item.status(),
            item.paymentStatus(),
            item.transferCode(),
            item.totalDue(),
            item.createdAt(),
            item.payBy(),
            item.holdUntil(),
            item.reportedAt(),
            toMoneyView(item.money()),
            item.items().stream().map(OrderPaymentAdapter::toItemView).toList()
        );
    }

    private static OrderPaymentDetailView.OrderMoneyView toMoneyView(
        OrderPaymentDetailProjection.OrderMoneyProjection money
    ) {
        if (money == null) {
            return null;
        }
        return new OrderPaymentDetailView.OrderMoneyView(
            money.totalDue(),
            money.received(),
            money.refundPending(),
            money.refunded(),
            money.collectOnDelivery()
        );
    }

    private static OrderPaymentDetailView.OrderItemView toItemView(
        OrderPaymentDetailProjection.OrderItemProjection item
    ) {
        return new OrderPaymentDetailView.OrderItemView(
            item.id(),
            item.variantId(),
            item.sku(),
            item.productName(),
            item.quantity(),
            item.unitPrice(),
            item.lineTotal()
        );
    }
}
