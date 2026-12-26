package com.laptopstore.payment.controller;

import com.laptopstore.payment.dto.OrderPaymentDetailResponse;
import com.laptopstore.payment.dto.ReportTransferResponse;
import com.laptopstore.payment.repository.PaymentActor;
import com.laptopstore.payment.repository.PaymentActorResolver;
import com.laptopstore.payment.service.PaymentService;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/orders/{orderId}/payment")
public class CustomerPaymentController {

    private final PaymentService paymentService;
    private final PaymentActorResolver paymentActorResolver;

    public CustomerPaymentController(
        PaymentService paymentService,
        PaymentActorResolver paymentActorResolver
    ) {
        this.paymentService = paymentService;
        this.paymentActorResolver = paymentActorResolver;
    }

    @GetMapping
    public OrderPaymentDetailResponse getOrderPaymentDetail(
        @PathVariable Long orderId,
        Authentication authentication
    ) {
        PaymentActor actor = paymentActorResolver.resolve(authentication);
        return paymentService.getOrderPaymentDetail(orderId, actor);
    }

    @PostMapping("/report")
    public ReportTransferResponse reportTransfer(
        @PathVariable Long orderId,
        Authentication authentication
    ) {
        PaymentActor actor = paymentActorResolver.resolve(authentication);
        return paymentService.reportTransfer(orderId, actor);
    }
}
