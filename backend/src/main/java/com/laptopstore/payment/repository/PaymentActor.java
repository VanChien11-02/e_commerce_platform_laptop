package com.laptopstore.payment.repository;

public record PaymentActor(
    Long id,
    String role
) {
    public boolean isAdmin() {
        return "ADMIN".equalsIgnoreCase(role);
    }
}
