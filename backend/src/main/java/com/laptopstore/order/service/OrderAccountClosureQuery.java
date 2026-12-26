package com.laptopstore.order.service;

import com.laptopstore.config.AccountClosureChecksAdapter;
import com.laptopstore.order.entity.OrderStatus;
import com.laptopstore.order.repository.OrderRepository;
import java.util.Set;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Truy vấn điều kiện ngừng tài khoản khách hàng cho TV1 ({@link AccountClosureChecksAdapter.OrderReader}).
 * Chặn đóng tài khoản nếu khách còn đơn ở các trạng thái đang xử lý: PENDING, CONFIRMED, SHIPPING, RETURNING.
 */
@Service
public class OrderAccountClosureQuery implements AccountClosureChecksAdapter.OrderReader {

    public static final Set<OrderStatus> BLOCKING_STATUSES = Set.of(
        OrderStatus.PENDING,
        OrderStatus.CONFIRMED,
        OrderStatus.SHIPPING,
        OrderStatus.RETURNING
    );

    private final OrderRepository orderRepository;

    public OrderAccountClosureQuery(OrderRepository orderRepository) {
        this.orderRepository = orderRepository;
    }

    @Override
    @Transactional(readOnly = true)
    public boolean hasPendingOrders(Long userId) {
        if (userId == null) {
            throw new IllegalArgumentException("userId must not be null");
        }
        return orderRepository.existsByUserIdAndStatusIn(userId, BLOCKING_STATUSES);
    }
}
