package com.laptopstore.order.repository;

import com.laptopstore.order.entity.OrderStatus;
import com.laptopstore.order.entity.OrderStatusHistory;
import java.util.Collection;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

public interface OrderStatusHistoryRepository extends JpaRepository<OrderStatusHistory, Long> {

    List<OrderStatusHistory> findByOrderIdOrderByChangedAtAscIdAsc(Long orderId);

    List<OrderStatusHistory> findByOrderIdInOrderByOrderIdAscChangedAtAscIdAsc(Collection<Long> orderIds);

    boolean existsByOrderIdAndStatus(Long orderId, OrderStatus status);
}
