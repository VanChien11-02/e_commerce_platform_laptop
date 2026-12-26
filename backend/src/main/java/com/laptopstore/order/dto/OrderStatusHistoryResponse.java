package com.laptopstore.order.dto;

import com.laptopstore.order.entity.OrderStatus;
import java.time.Instant;

public record OrderStatusHistoryResponse(
    Long id,
    Long orderId,
    OrderStatus fromStatus,
    OrderStatus toStatus,
    Long actorId,
    String actorName,
    String note,
    Instant createdAt
) {
}
