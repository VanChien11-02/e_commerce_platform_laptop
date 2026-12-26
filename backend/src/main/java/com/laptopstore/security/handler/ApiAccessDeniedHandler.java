package com.laptopstore.security.handler;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.laptopstore.common.exception.ApiError;
import com.laptopstore.security.exception.SecurityErrorCode;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.web.access.AccessDeniedHandler;
import org.springframework.security.web.csrf.CsrfException;

public record ApiAccessDeniedHandler(ObjectMapper json) implements AccessDeniedHandler {
    @Override
    public void handle(HttpServletRequest request, HttpServletResponse response, AccessDeniedException failure)
            throws IOException {
        var code = failure instanceof CsrfException ? SecurityErrorCode.CSRF_INVALID : SecurityErrorCode.ACCESS_DENIED;
        response.setStatus(code.status().value());
        response.setContentType("application/json");
        json.writeValue(response.getOutputStream(), ApiError.of(code));
    }
}
