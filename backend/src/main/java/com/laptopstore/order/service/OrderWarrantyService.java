package com.laptopstore.order.service;

import com.laptopstore.common.AppException;
import com.laptopstore.order.dto.WarrantyItemResponse;
import com.laptopstore.order.entity.Order;
import com.laptopstore.order.port.OrderClock;
import com.laptopstore.order.repository.OrderActor;
import com.laptopstore.order.repository.OrderReadRepository;
import com.laptopstore.order.repository.OrderRepository;
import java.time.LocalDate;
import java.util.List;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class OrderWarrantyService {

    private final OrderRepository orderRepository;
    private final OrderReadRepository orderReadRepository;
    private final OrderClock orderClock;

    public OrderWarrantyService(
        OrderRepository orderRepository,
        OrderReadRepository orderReadRepository,
        OrderClock orderClock
    ) {
        this.orderRepository = orderRepository;
        this.orderReadRepository = orderReadRepository;
        this.orderClock = orderClock;
    }

    @Transactional(readOnly = true)
    public List<WarrantyItemResponse> listWarrantiesForOrder(Long orderId, OrderActor actor) {
        Order order = orderRepository.findById(orderId)
            .orElseThrow(() -> new AppException(HttpStatus.NOT_FOUND, "ORDER_NOT_FOUND", "Không tìm thấy đơn hàng."));
        if (!actor.isAdmin() && !order.getUserId().equals(actor.id())) {
            throw new AppException(HttpStatus.FORBIDDEN, "FORBIDDEN", "Bạn không có quyền truy cập thông tin bảo hành của đơn này.");
        }
        LocalDate todayVn = orderClock.now().atZone(OrderResponseAssembler.VN_ZONE).toLocalDate();
        return orderReadRepository.findWarrantiesByOrderId(orderId).stream()
            .map(row -> toResponse(row, todayVn))
            .toList();
    }

    @Transactional(readOnly = true)
    public List<WarrantyItemResponse> listMyWarranties(OrderActor actor) {
        LocalDate todayVn = orderClock.now().atZone(OrderResponseAssembler.VN_ZONE).toLocalDate();
        return orderReadRepository.findWarrantiesByUserId(actor.id()).stream()
            .map(row -> toResponse(row, todayVn))
            .toList();
    }

    @Transactional(readOnly = true)
    public List<WarrantyItemResponse> listAdminWarranties(String orderCode, String sku) {
        LocalDate todayVn = orderClock.now().atZone(OrderResponseAssembler.VN_ZONE).toLocalDate();
        return orderReadRepository.findAdminWarranties(orderCode, sku).stream()
            .map(row -> toResponse(row, todayVn))
            .toList();
    }

    private static WarrantyItemResponse toResponse(OrderReadRepository.WarrantyRow row, LocalDate todayVn) {
        boolean active = row.expiresOn() != null && !todayVn.isAfter(row.expiresOn());
        return new WarrantyItemResponse(
            row.orderItemId(),
            row.orderId(),
            row.orderCode(),
            row.variantId(),
            row.sku(),
            row.productName(),
            row.configuration(),
            row.quantity(),
            row.warrantyMonths(),
            row.startsOn(),
            row.expiresOn(),
            active
        );
    }
}
