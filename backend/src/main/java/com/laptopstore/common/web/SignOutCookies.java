package com.laptopstore.common.web;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

public interface SignOutCookies {
    void clearAndRotateCsrf(HttpServletRequest request, HttpServletResponse response);
}
