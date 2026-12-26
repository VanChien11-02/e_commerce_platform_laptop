package com.laptopstore.payment.repository;

public record PaymentActor(
    Long id,
    String email,
    String role,
    boolean active
) {
    public boolean isAdmin() {
        return "ADMIN".equalsIgnoreCase(role);
    }
}
