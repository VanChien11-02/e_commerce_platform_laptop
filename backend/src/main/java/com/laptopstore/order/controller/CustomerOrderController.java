package com.laptopstore.order.controller;

import com.laptopstore.order.dto.CancelOrderRequest;
import com.laptopstore.order.dto.OrderResponse;
import com.laptopstore.order.dto.WarrantyItemResponse;
import com.laptopstore.order.entity.OrderStatus;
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
@RequestMapping("/api/v1")
public class CustomerOrderController {

    private final OrderService orderService;
    private final OrderWarrantyService warrantyService;
    private final OrderActorResolver actorResolver;

    public CustomerOrderController(
        OrderService orderService,
        OrderWarrantyService warrantyService,
        OrderActorResolver actorResolver
    ) {
        this.orderService = orderService;
        this.warrantyService = warrantyService;
        this.actorResolver = actorResolver;
    }

    @GetMapping("/orders")
    public List<OrderResponse> listMyOrders(
        @RequestParam(name = "status", required = false) OrderStatus status,
        Authentication authentication
    ) {
        OrderActor actor = actorResolver.resolve(authentication);
        return orderService.listMyOrders(actor, status);
    }

    @GetMapping("/orders/{orderId}")
    public OrderResponse getOrderDetail(
        @PathVariable("orderId") Long orderId,
        Authentication authentication
    ) {
        OrderActor actor = actorResolver.resolve(authentication);
        return orderService.getOrderDetail(orderId, actor);
    }

    @PostMapping("/orders/{orderId}/cancel")
    public OrderResponse cancelOrder(
        @PathVariable("orderId") Long orderId,
        @RequestBody(required = false) @Valid CancelOrderRequest request,
        Authentication authentication
    ) {
        OrderActor actor = actorResolver.resolve(authentication);
        String reason = request == null ? null : request.reason();
        return orderService.cancelOrder(orderId, actor, reason);
    }

    @GetMapping("/orders/{orderId}/warranties")
    public List<WarrantyItemResponse> listOrderWarranties(
        @PathVariable("orderId") Long orderId,
        Authentication authentication
    ) {
        OrderActor actor = actorResolver.resolve(authentication);
        return warrantyService.listWarrantiesForOrder(orderId, actor);
    }

    @GetMapping("/warranties")
    public List<WarrantyItemResponse> listMyWarranties(Authentication authentication) {
        OrderActor actor = actorResolver.resolve(authentication);
        return warrantyService.listMyWarranties(actor);
    }
}
