package com.laptopstore.security.handler;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.laptopstore.common.exception.ApiError;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.util.Map;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.web.access.AccessDeniedHandler;
import org.springframework.security.web.csrf.CsrfException;

public record ApiAccessDeniedHandler(ObjectMapper json) implements AccessDeniedHandler {
    @Override
    public void handle(HttpServletRequest request, HttpServletResponse response, AccessDeniedException failure)
            throws IOException {
        var code = failure instanceof CsrfException ? "CSRF_INVALID" : "ACCESS_DENIED";
        response.setStatus(403);
        response.setContentType("application/json");
        json.writeValue(response.getOutputStream(), new ApiError(403, code, "Yêu cầu bị từ chối.", Map.of()));
    }
}
