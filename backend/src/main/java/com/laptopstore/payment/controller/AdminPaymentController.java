package com.laptopstore.payment.controller;

import com.laptopstore.payment.dto.BankTransactionResponse;
import com.laptopstore.payment.dto.ExpireOverdueResponse;
import com.laptopstore.payment.dto.QrOrderQueueItemResponse;
import com.laptopstore.payment.dto.RecordBankTransactionRequest;
import com.laptopstore.payment.dto.UpdateRefundRequest;
import com.laptopstore.payment.dto.VerifyQrOrderRequest;
import com.laptopstore.payment.dto.VerifyQrOrderResponse;
import com.laptopstore.payment.entity.BankTransactionStatus;
import com.laptopstore.payment.entity.RefundStatus;
import com.laptopstore.payment.repository.PaymentActor;
import com.laptopstore.payment.repository.PaymentActorResolver;
import com.laptopstore.payment.service.PaymentService;
import jakarta.validation.Valid;
import java.util.List;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/admin/payments")
public class AdminPaymentController {

    private final PaymentService paymentService;
    private final PaymentActorResolver paymentActorResolver;

    public AdminPaymentController(
        PaymentService paymentService,
        PaymentActorResolver paymentActorResolver
    ) {
        this.paymentService = paymentService;
        this.paymentActorResolver = paymentActorResolver;
    }

    @GetMapping("/orders")
    public List<QrOrderQueueItemResponse> listQrOrdersQueue(
        @RequestParam(required = false) String status,
        @RequestParam(required = false) String paymentStatus
    ) {
        return paymentService.listQrOrdersQueue(status, paymentStatus);
    }

    @GetMapping("/transactions")
    public List<BankTransactionResponse> listBankTransactions(
        @RequestParam(required = false) BankTransactionStatus status,
        @RequestParam(required = false) RefundStatus refundStatus,
        @RequestParam(required = false) Long orderId,
        @RequestParam(required = false) String keyword
    ) {
        return paymentService.listBankTransactions(status, refundStatus, orderId, keyword);
    }

    @PostMapping("/transactions")
    @ResponseStatus(HttpStatus.CREATED)
    public BankTransactionResponse recordBankTransaction(
        @Valid @RequestBody RecordBankTransactionRequest request,
        Authentication authentication
    ) {
        PaymentActor actor = paymentActorResolver.resolve(authentication);
        return paymentService.recordBankTransaction(actor.id(), request);
    }

    @PostMapping("/orders/{orderId}/verify")
    public VerifyQrOrderResponse verifyQrOrder(
        @PathVariable Long orderId,
        @Valid @RequestBody VerifyQrOrderRequest request,
        Authentication authentication
    ) {
        PaymentActor actor = paymentActorResolver.resolve(authentication);
        return paymentService.verifyQrOrder(orderId, actor.id(), request);
    }

    @PatchMapping("/transactions/{txId}/refund")
    public BankTransactionResponse updateRefund(
        @PathVariable Long txId,
        @Valid @RequestBody UpdateRefundRequest request,
        Authentication authentication
    ) {
        PaymentActor actor = paymentActorResolver.resolve(authentication);
        return paymentService.updateRefund(txId, actor.id(), request);
    }

    @PostMapping("/expire-overdue")
    public ExpireOverdueResponse expireOverdueQrOrders(Authentication authentication) {
        PaymentActor actor = paymentActorResolver.resolve(authentication);
        return paymentService.expireOverdueQrOrders(actor.id());
    }
}
