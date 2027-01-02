package com.laptopstore.payment.dto;

public record BankInfoResponse(
    String bankName,
    String accountNumber,
    String receivingAccount,
    String accountHolder,
    String supportPhone,
    String vietqrBankBin,
    String vietqrTemplate,
    String vietqrImageUrl,
    String vietqrPayload
) {
    /** Backwards-compatible constructor for existing unit tests. */
    public BankInfoResponse(
        String bankName,
        String accountNumber,
        String receivingAccount,
        String accountHolder,
        String supportPhone
    ) {
        this(bankName, accountNumber, receivingAccount, accountHolder, supportPhone, null, null, null, null);
    }
}
