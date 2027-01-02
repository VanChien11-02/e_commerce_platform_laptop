package com.laptopstore.order.service;

import com.laptopstore.order.dto.OrderItemResponse;
import com.laptopstore.order.dto.OrderMoneySummary;
import com.laptopstore.order.dto.OrderResponse;
import com.laptopstore.order.dto.OrderStatusHistoryResponse;
import com.laptopstore.order.entity.Order;
import com.laptopstore.order.entity.OrderItem;
import com.laptopstore.order.entity.OrderStatus;
import com.laptopstore.order.entity.OrderStatusHistory;
import com.laptopstore.order.entity.PaymentMethod;
import com.laptopstore.order.entity.PaymentStatus;
import com.laptopstore.order.port.OrderClock;
import com.laptopstore.order.repository.OrderItemRepository;
import com.laptopstore.order.repository.OrderReadRepository;
import com.laptopstore.order.repository.OrderStatusHistoryRepository;
import com.laptopstore.review.entity.Review;
import com.laptopstore.review.repository.ReviewRepository;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.springframework.stereotype.Component;

@Component
public class OrderResponseAssembler {

    public static final ZoneId VN_ZONE = ZoneId.of("Asia/Ho_Chi_Minh");

    private final OrderItemRepository orderItemRepository;
    private final OrderStatusHistoryRepository historyRepository;
    private final OrderReadRepository orderReadRepository;
    private final ReviewRepository reviewRepository;
    private final OrderClock orderClock;

    public OrderResponseAssembler(
        OrderItemRepository orderItemRepository,
        OrderStatusHistoryRepository historyRepository,
        OrderReadRepository orderReadRepository,
        ReviewRepository reviewRepository,
        OrderClock orderClock
    ) {
        this.orderItemRepository = orderItemRepository;
        this.historyRepository = historyRepository;
        this.orderReadRepository = orderReadRepository;
        this.reviewRepository = reviewRepository;
        this.orderClock = orderClock;
    }

    public OrderResponse toResponse(Order order) {
        return toResponses(List.of(order)).getFirst();
    }

    public List<OrderResponse> toResponses(List<Order> orders) {
        if (orders == null || orders.isEmpty()) {
            return List.of();
        }

        List<Long> orderIds = orders.stream().map(Order::getId).toList();
        List<OrderItem> allItems = orderItemRepository.findByOrderIdInOrderByOrderIdAscIdAsc(orderIds);
        List<OrderStatusHistory> allHistory = historyRepository.findByOrderIdInOrderByOrderIdAscChangedAtAscIdAsc(orderIds);

        Map<Long, List<OrderItem>> itemsByOrder = new LinkedHashMap<>();
        Set<Long> variantIds = new HashSet<>();
        List<Long> itemIds = new ArrayList<>(allItems.size());
        for (OrderItem item : allItems) {
            itemsByOrder.computeIfAbsent(item.getOrderId(), ignored -> new ArrayList<>()).add(item);
            variantIds.add(item.getVariantId());
            if (item.getId() != null) {
                itemIds.add(item.getId());
            }
        }

        Map<Long, List<OrderStatusHistory>> historyByOrder = new LinkedHashMap<>();
        Set<Long> actorIds = new HashSet<>();
        for (OrderStatusHistory h : allHistory) {
            historyByOrder.computeIfAbsent(h.getOrderId(), ignored -> new ArrayList<>()).add(h);
            if (h.getActorId() != null) {
                actorIds.add(h.getActorId());
            }
        }

        Map<Long, OrderReadRepository.MoneyRow> moneyByOrder = orderReadRepository.findOrderMoneyByOrderIds(orderIds);
        Map<Long, String> actorNames = orderReadRepository.findUserFullNamesByIds(actorIds);
        Map<Long, Long> productIdsByVariant = orderReadRepository.findProductIdsByVariantIds(variantIds);

        Set<Long> reviewedItemIds = new HashSet<>();
        if (!itemIds.isEmpty()) {
            for (Review review : reviewRepository.findByOrderItemIdIn(itemIds)) {
                reviewedItemIds.add(review.getOrderItemId());
            }
        }

        Instant now = null;
        boolean needsClock = orders.stream().anyMatch(o ->
            (o.getStatus() == OrderStatus.DELIVERED && o.getDeliveredAt() != null)
                || (o.getStatus() == OrderStatus.PENDING && o.getPaymentMethod() == PaymentMethod.QR)
        );
        if (needsClock) {
            now = orderClock.now();
        }
        LocalDate todayVn = now == null ? null : now.atZone(VN_ZONE).toLocalDate();

        List<OrderResponse> responses = new ArrayList<>(orders.size());
        for (Order order : orders) {
            List<OrderItem> orderItems = itemsByOrder.getOrDefault(order.getId(), List.of());
            List<OrderStatusHistory> orderHistory = historyByOrder.getOrDefault(order.getId(), List.of());
            responses.add(buildSingle(order, orderItems, orderHistory, moneyByOrder.get(order.getId()), actorNames, productIdsByVariant, reviewedItemIds, now, todayVn));
        }
        return responses;
    }

    private OrderResponse buildSingle(
        Order order,
        List<OrderItem> items,
        List<OrderStatusHistory> history,
        OrderReadRepository.MoneyRow moneyRow,
        Map<Long, String> actorNames,
        Map<Long, Long> productIdsByVariant,
        Set<Long> reviewedItemIds,
        Instant now,
        LocalDate todayVn
    ) {
        LocalDate warrantyStartsOn = null;
        if (order.getStatus() == OrderStatus.DELIVERED && order.getDeliveredAt() != null) {
            warrantyStartsOn = order.getDeliveredAt().atZone(VN_ZONE).toLocalDate();
        }

        List<OrderItemResponse> itemDtos = new ArrayList<>(items.size());
        for (OrderItem item : items) {
            LocalDate startsOn = warrantyStartsOn;
            LocalDate expiresOn = startsOn == null ? null : startsOn.plusMonths(item.getWarrantyMonths());
            Boolean warrantyActive = (expiresOn == null || todayVn == null) ? null : !todayVn.isAfter(expiresOn);
            itemDtos.add(new OrderItemResponse(
                item.getId(),
                item.getOrderId(),
                item.getVariantId(),
                productIdsByVariant.get(item.getVariantId()),
                item.getSku(),
                item.getProductName(),
                item.getConfiguration(),
                item.getUnitPrice(),
                item.getQuantity(),
                item.getLineTotal(),
                item.getWarrantyMonths(),
                startsOn,
                expiresOn,
                warrantyActive,
                item.getId() != null && reviewedItemIds.contains(item.getId())
            ));
        }

        List<OrderStatusHistoryResponse> historyDtos = new ArrayList<>(history.size());
        OrderStatus previousStatus = null;
        String failureReason = null;
        for (OrderStatusHistory row : history) {
            String actorName;
            if (row.getActorId() == null) {
                actorName = "Hệ thống tự động";
            } else {
                actorName = actorNames.getOrDefault(row.getActorId(), "User #" + row.getActorId());
            }
            if (row.getStatus() == OrderStatus.RETURNING && row.getReason() != null && !row.getReason().isBlank()) {
                failureReason = row.getReason();
            }
            historyDtos.add(new OrderStatusHistoryResponse(
                row.getId(),
                row.getOrderId(),
                previousStatus,
                row.getStatus(),
                row.getActorId(),
                actorName,
                row.getReason() == null ? "" : row.getReason(),
                row.getChangedAt()
            ));
            previousStatus = row.getStatus();
        }

        OrderMoneySummary money = moneyRow != null
            ? new OrderMoneySummary(
                moneyRow.totalDue(),
                moneyRow.received(),
                moneyRow.refundPending(),
                moneyRow.refunded(),
                moneyRow.collectOnDelivery()
            )
            : fallbackMoney(order);

        return new OrderResponse(
            order.getId(),
            order.getOrderCode(),
            order.getUserId(),
            order.getRequestKey(),
            order.getRecipient(),
            order.getPhone(),
            order.getShippingAddress(),
            order.getPaymentMethod(),
            order.getStatus(),
            order.getPaymentStatus(),
            order.getVoucherId(),
            order.getVoucherCode(),
            order.getSubtotal(),
            order.getDiscount(),
            order.getShippingFee(),
            order.getTotalDue(),
            order.getTransferCode(),
            order.getPayBy(),
            order.getHoldUntil(),
            order.getReportedAt(),
            order.getPaidAt(),
            order.getTrackingCode(),
            order.getCancelReason(),
            failureReason,
            order.getDeliveredAt(),
            order.getCreatedAt(),
            isCustomerCancellable(order, now),
            money,
            itemDtos,
            historyDtos,
            order.getDelivery()
        );
    }

    static boolean isCustomerCancellable(Order order, Instant now) {
        if (order.getStatus() != OrderStatus.PENDING) {
            return false;
        }
        if (order.getPaymentMethod() == PaymentMethod.COD) {
            return true;
        }
        if (order.getPaymentMethod() == PaymentMethod.QR) {
            if (order.getReportedAt() != null || order.getPaymentStatus() != PaymentStatus.UNPAID) {
                return false;
            }
            return order.getPayBy() == null || (now != null && now.isBefore(order.getPayBy()));
        }
        return false;
    }

    private static OrderMoneySummary fallbackMoney(Order order) {
        long totalDue = order.getTotalDue();
        long received = (order.getPaymentMethod() == PaymentMethod.COD && order.getPaymentStatus() == PaymentStatus.PAID)
            ? totalDue
            : 0L;
        long collectOnDelivery = (order.getPaymentMethod() == PaymentMethod.COD
            && (order.getStatus() == OrderStatus.CONFIRMED || order.getStatus() == OrderStatus.SHIPPING))
            ? totalDue
            : 0L;
        return new OrderMoneySummary(totalDue, received, 0L, 0L, collectOnDelivery);
    }
}
