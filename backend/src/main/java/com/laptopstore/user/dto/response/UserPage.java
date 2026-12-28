package com.laptopstore.user.dto.response;

import java.util.List;

public record UserPage(List<AdminUser> items, int page, int size, long totalElements, int totalPages) {
}
