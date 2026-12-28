package com.laptopstore.common.identity;

import java.util.UUID;

public record CurrentUser(Long userId, String role, UUID sessionId) {
}
