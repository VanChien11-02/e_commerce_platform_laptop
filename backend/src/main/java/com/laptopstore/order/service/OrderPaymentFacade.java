package com.laptopstore.order.service;

import com.laptopstore.common.exception.AppException;
import com.laptopstore.order.entity.Order;
import com.laptopstore.order.entity.OrderStatus;
import com.laptopstore.order.entity.OrderStatusHistory;
import com.laptopstore.order.entity.PaymentMethod;
import com.laptopstore.order.entity.PaymentStatus;
import com.laptopstore.order.exception.OrderErrorCode;
import com.laptopstore.payment.exception.PaymentErrorCode;
import com.laptopstore.order.port.LockedOrderPaymentView;
import com.laptopstore.order.port.OrderPaymentDetailProjection;
import com.laptopstore.order.port.QrOrderQueueProjection;
import com.laptopstore.order.repository.OrderReadRepository;
import com.laptopstore.order.repository.OrderRepository;
import com.laptopstore.order.repository.OrderStatusHistoryRepository;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * Facade nghiệp vụ của TV3 cung cấp đầy đủ 11 thao tác mà TV4 ({@code OrderPaymentPort}) cần.
 * Bảo đảm nguyên tắc phân công: chỉ module {@code order} ghi {@code orders.status},
 * {@code orders.payment_status} và {@code order_status_history} trong cùng giao dịch.
 */
@Service
public class OrderPaymentFacade {

    private final OrderRepository orderRepository;
    private final OrderStatusHistoryRepository historyRepository;
    private final OrderReadRepository orderReadRepository;

    public OrderPaymentFacade(
        OrderRepository orderRepository,
        OrderStatusHistoryRepository historyRepository,
        OrderReadRepository orderReadRepository
    ) {
        this.orderRepository = orderRepository;
        this.historyRepository = historyRepository;
        this.orderReadRepository = orderReadRepository;
    }

    @Transactional(readOnly = true)
    public Optional<Long> findPendingQrOrderIdByUser(Long userId) {
        return orderReadRepository.findPendingQrOrderIdByUser(userId);
    }

    @Transactional(readOnly = true)
    public boolean existsTransferCode(String transferCode) {
        return orderRepository.existsByTransferCode(transferCode);
    }

    @Transactional(propagation = Propagation.MANDATORY)
    public Optional<LockedOrderPaymentView> lockOrderAndVariants(Long orderId) {
        return orderReadRepository.lockOrderAndVariants(orderId);
    }

    @Transactional(readOnly = true)
    public List<Long> findOverduePendingQrOrderIds(Instant asOf) {
        return orderReadRepository.findOverduePendingQrOrderIds(asOf);
    }

    @Transactional(propagation = Propagation.MANDATORY)
    public Optional<LockedOrderPaymentView> tryLockOverdueQrOrderAndVariants(Long orderId) {
        return orderReadRepository.tryLockOverdueQrOrderAndVariants(orderId);
    }

    @Transactional(propagation = Propagation.MANDATORY)
    public void markReported(Long orderId, Instant reportedAt) {
        if (reportedAt == null) {
            throw new AppException(OrderErrorCode.INVALID_REPORT_TIME);
        }
        Order order = lockOrderOrThrow(orderId);
        if (order.getPaymentMethod() != PaymentMethod.QR || order.getStatus() != OrderStatus.PENDING) {
            throw new AppException(PaymentErrorCode.INVALID_QR_STATE);
        }
        if (order.getPaymentStatus() != PaymentStatus.UNPAID || order.getReportedAt() != null) {
            throw new AppException(PaymentErrorCode.INVALID_QR_STATE);
        }
        if (reportedAt.isBefore(order.getCreatedAt()) || !reportedAt.isBefore(order.getPayBy())) {
            throw new AppException(PaymentErrorCode.QR_PAYBY_EXPIRED);
        }
        order.setReportedAt(reportedAt);
        order.setPaymentStatus(PaymentStatus.PENDING_VERIFICATION);
        orderRepository.saveAndFlush(order);
    }

    @Transactional(propagation = Propagation.MANDATORY)
    public void markReviewRequired(Long orderId) {
        Order order = lockOrderOrThrow(orderId);
        if (order.getPaymentMethod() != PaymentMethod.QR || order.getStatus() != OrderStatus.PENDING) {
            throw new AppException(PaymentErrorCode.INVALID_QR_STATE);
        }
        if (order.getPaymentStatus() != PaymentStatus.REVIEW_REQUIRED) {
            order.setPaymentStatus(PaymentStatus.REVIEW_REQUIRED);
            orderRepository.saveAndFlush(order);
        }
    }

    @Transactional(propagation = Propagation.MANDATORY)
    public void confirmQrOrderPaid(Long orderId, Instant paidAt, Long adminId, String reason) {
        if (paidAt == null || adminId == null) {
            throw new AppException(OrderErrorCode.INVALID_QR_CONFIRM);
        }
        Order order = lockOrderOrThrow(orderId);
        if (order.getPaymentMethod() != PaymentMethod.QR || order.getStatus() != OrderStatus.PENDING) {
            throw new AppException(PaymentErrorCode.ORDER_STATE_CONFLICT);
        }
        order.setStatus(OrderStatus.CONFIRMED);
        order.setPaymentStatus(PaymentStatus.PAID);
        order.setPaidAt(paidAt);
        orderRepository.saveAndFlush(order);

        String note = (reason == null || reason.isBlank())
            ? "Xác nhận thanh toán QR đủ tiền, chuyển giữ tạm thành giữ đã xác nhận."
            : reason.trim();
        historyRepository.saveAndFlush(new OrderStatusHistory(
            order.getId(),
            OrderStatus.CONFIRMED,
            adminId,
            note,
            paidAt
        ));
    }

    @Transactional(propagation = Propagation.MANDATORY)
    public void expireQrOrder(Long orderId, Instant expiredAt, Long actorId, String reason) {
        if (expiredAt == null) {
            throw new AppException(OrderErrorCode.INVALID_QR_EXPIRE);
        }
        Order order = lockOrderOrThrow(orderId);
        if (order.getPaymentMethod() != PaymentMethod.QR || order.getStatus() != OrderStatus.PENDING) {
            throw new AppException(PaymentErrorCode.ORDER_STATE_CONFLICT);
        }
        String cancelReason = (reason == null || reason.isBlank())
            ? "Hết hạn giữ hàng QR (30 phút)"
            : reason.trim();

        order.setStatus(OrderStatus.CANCELLED);
        order.setPaymentStatus(PaymentStatus.EXPIRED);
        order.setCancelReason(cancelReason);
        orderRepository.saveAndFlush(order);

        historyRepository.saveAndFlush(new OrderStatusHistory(
            order.getId(),
            OrderStatus.CANCELLED,
            actorId,
            cancelReason,
            expiredAt
        ));
    }

    @Transactional(readOnly = true)
    public Optional<OrderPaymentDetailProjection> findOrderPaymentDetail(Long orderId) {
        return orderReadRepository.findOrderPaymentDetail(orderId);
    }

    @Transactional(readOnly = true)
    public List<QrOrderQueueProjection> listQrOrdersQueue(String statusFilter, String paymentStatusFilter) {
        return orderReadRepository.listQrOrdersQueue(statusFilter, paymentStatusFilter);
    }

    private Order lockOrderOrThrow(Long orderId) {
        return orderRepository.findByIdForUpdate(orderId)
            .orElseThrow(() -> new AppException(OrderErrorCode.ORDER_NOT_FOUND));
    }
}
