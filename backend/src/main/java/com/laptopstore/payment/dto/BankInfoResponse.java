package com.laptopstore.payment.dto;

public record BankInfoResponse(
    String bankName,
    String accountNumber,
    String receivingAccount,
    String accountHolder,
    String supportPhone
) {
}
