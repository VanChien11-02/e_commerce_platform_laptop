package com.laptopstore.order.controller;

import com.laptopstore.order.dto.CancelOrderRequest;
import com.laptopstore.order.dto.CompleteReturnRequest;
import com.laptopstore.order.dto.MarkReturningRequest;
import com.laptopstore.order.dto.OrderResponse;
import com.laptopstore.order.dto.ShipOrderRequest;
import com.laptopstore.order.dto.WarrantyItemResponse;
import com.laptopstore.order.entity.OrderStatus;
import com.laptopstore.order.entity.PaymentMethod;
import com.laptopstore.order.repository.OrderActor;
import com.laptopstore.order.repository.OrderActorResolver;
import com.laptopstore.order.service.OrderService;
import com.laptopstore.order.service.OrderWarrantyService;
import jakarta.validation.Valid;
import java.util.List;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/admin")
public class AdminOrderController {

    private final OrderService orderService;
    private final OrderWarrantyService warrantyService;
    private final OrderActorResolver actorResolver;

    public AdminOrderController(
        OrderService orderService,
        OrderWarrantyService warrantyService,
        OrderActorResolver actorResolver
    ) {
        this.orderService = orderService;
        this.warrantyService = warrantyService;
        this.actorResolver = actorResolver;
    }

    @GetMapping("/orders")
    public List<OrderResponse> listAdminOrders(
        @RequestParam(name = "status", required = false) OrderStatus status,
        @RequestParam(name = "paymentMethod", required = false) PaymentMethod paymentMethod,
        @RequestParam(name = "keyword", required = false) String keyword,
        Authentication authentication
    ) {
        actorResolver.requireAdmin(authentication);
        return orderService.listAdminOrders(status, paymentMethod, keyword);
    }

    @GetMapping("/orders/{orderId}")
    public OrderResponse getAdminOrderDetail(
        @PathVariable("orderId") Long orderId,
        Authentication authentication
    ) {
        actorResolver.requireAdmin(authentication);
        return orderService.getAdminOrderDetail(orderId);
    }

    @PostMapping("/orders/{orderId}/confirm")
    public OrderResponse confirmCodOrder(
        @PathVariable("orderId") Long orderId,
        Authentication authentication
    ) {
        OrderActor admin = actorResolver.requireAdmin(authentication);
        return orderService.confirmCodOrder(orderId, admin);
    }

    @PostMapping("/orders/{orderId}/cancel")
    public OrderResponse cancelOrderByAdmin(
        @PathVariable("orderId") Long orderId,
        @RequestBody(required = false) @Valid CancelOrderRequest request,
        Authentication authentication
    ) {
        OrderActor admin = actorResolver.requireAdmin(authentication);
        String reason = request == null ? null : request.reason();
        return orderService.cancelOrder(orderId, admin, reason);
    }

    @PostMapping("/orders/{orderId}/ship")
    public OrderResponse shipOrder(
        @PathVariable("orderId") Long orderId,
        @RequestBody(required = false) @Valid ShipOrderRequest request,
        Authentication authentication
    ) {
        OrderActor admin = actorResolver.requireAdmin(authentication);
        String trackingCode = request == null ? null : request.trackingCode();
        return orderService.shipOrder(orderId, admin, trackingCode);
    }

    @PostMapping("/orders/{orderId}/deliver")
    public OrderResponse deliverOrder(
        @PathVariable("orderId") Long orderId,
        Authentication authentication
    ) {
        OrderActor admin = actorResolver.requireAdmin(authentication);
        return orderService.deliverOrder(orderId, admin);
    }

    @PostMapping("/orders/{orderId}/returning")
    public OrderResponse markOrderReturning(
        @PathVariable("orderId") Long orderId,
        @RequestBody @Valid MarkReturningRequest request,
        Authentication authentication
    ) {
        OrderActor admin = actorResolver.requireAdmin(authentication);
        return orderService.markOrderReturning(orderId, admin, request.reason());
    }

    @PostMapping("/orders/{orderId}/returned")
    public OrderResponse completeOrderReturn(
        @PathVariable("orderId") Long orderId,
        @RequestBody @Valid CompleteReturnRequest request,
        Authentication authentication
    ) {
        OrderActor admin = actorResolver.requireAdmin(authentication);
        return orderService.completeOrderReturn(orderId, admin, request.lines());
    }

    @GetMapping("/warranties")
    public List<WarrantyItemResponse> listAdminWarranties(
        @RequestParam(name = "orderCode", required = false) String orderCode,
        @RequestParam(name = "sku", required = false) String sku,
        Authentication authentication
    ) {
        actorResolver.requireAdmin(authentication);
        return warrantyService.listAdminWarranties(orderCode, sku);
    }
}
