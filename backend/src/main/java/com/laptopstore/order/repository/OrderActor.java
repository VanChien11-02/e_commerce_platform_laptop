package com.laptopstore.order.repository;

public record OrderActor(
    Long id,
    String email,
    String fullName,
    String role,
    boolean active
) {
    public boolean isAdmin() {
        return "ADMIN".equalsIgnoreCase(role);
    }
}
