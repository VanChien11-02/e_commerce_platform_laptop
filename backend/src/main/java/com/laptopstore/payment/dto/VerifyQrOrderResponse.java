package com.laptopstore.payment.dto;

import java.util.List;

public record VerifyQrOrderResponse(
    VerifyQrOutcome outcome,
    String message,
    Long orderId,
    String orderCode,
    String orderStatus,
    String paymentStatus,
    Long totalDue,
    Long netMatchedAmount,
    Long missingAmount,
    Long overpaidAmount,
    OrderMoneyResponse money,
    List<BankTransactionResponse> matchedTransactions
) {
    public VerifyQrOrderResponse {
        matchedTransactions = matchedTransactions == null ? List.of() : List.copyOf(matchedTransactions);
    }
}
