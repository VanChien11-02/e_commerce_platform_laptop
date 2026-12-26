package com.laptopstore.auth.api;

import com.laptopstore.common.identity.CurrentUser;
import java.util.UUID;

public interface SessionValidationApi {
    CurrentUser requireValid(UUID sid, Long userId);
}
