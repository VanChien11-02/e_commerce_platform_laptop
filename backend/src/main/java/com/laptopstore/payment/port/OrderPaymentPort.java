package com.laptopstore.payment.port;

import java.time.Instant;
import java.util.List;
import java.util.Optional;

public interface OrderPaymentPort {

    Optional<Long> findPendingQrOrderIdByUser(Long userId);

    boolean existsTransferCode(String transferCode);

    Optional<LockedQrOrder> lockOrderAndVariants(Long orderId);

    List<Long> findOverduePendingQrOrderIds(Instant asOf);

    Optional<LockedQrOrder> tryLockOverdueQrOrderAndVariants(Long orderId);

    void markReported(Long orderId, Instant reportedAt);

    void markReviewRequired(Long orderId);

    void confirmQrOrderPaid(Long orderId, Instant paidAt, Long adminId, String reason);

    void expireQrOrder(Long orderId, Instant expiredAt, Long actorId, String reason);

    Optional<OrderPaymentDetailView> findOrderPaymentDetail(Long orderId);

    List<QrOrderQueueItem> listQrOrdersQueue(String statusFilter, String paymentStatusFilter);
}
