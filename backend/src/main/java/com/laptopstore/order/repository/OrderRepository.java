package com.laptopstore.order.repository;

import com.laptopstore.order.entity.Order;
import com.laptopstore.order.entity.OrderStatus;
import jakarta.persistence.LockModeType;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface OrderRepository extends JpaRepository<Order, Long> {

    Optional<Order> findByUserIdAndRequestKey(Long userId, UUID requestKey);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT o FROM Order o WHERE o.id = :id")
    Optional<Order> findByIdForUpdate(@Param("id") Long id);

    boolean existsByOrderCode(String orderCode);

    boolean existsByTransferCode(String transferCode);

    boolean existsByUserIdAndStatusIn(Long userId, Collection<OrderStatus> statuses);

    List<Order> findByUserIdOrderByCreatedAtDescIdDesc(Long userId);

    List<Order> findByUserIdAndStatusOrderByCreatedAtDescIdDesc(Long userId, OrderStatus status);

    List<Order> findByIdIn(Collection<Long> ids);
}
