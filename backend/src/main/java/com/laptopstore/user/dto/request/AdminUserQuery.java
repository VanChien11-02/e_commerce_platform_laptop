package com.laptopstore.user.dto.request;

import com.laptopstore.common.exception.ValidationException;
import java.util.Map;
import java.util.Set;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.util.MultiValueMap;

public record AdminUserQuery(String term, String status, PageRequest paging) {
    private static final Set<String> PARAMS = Set.of("q", "status", "page", "size", "sort");
    private static final Set<String> STATUSES = Set.of("ACTIVE", "DELETED", "ALL");
    private static final Set<String> SORT_FIELDS = Set.of("createdAt", "email", "fullName", "id");

    public static AdminUserQuery parse(MultiValueMap<String, String> params) {
        params.forEach((key, values) -> {
            if (!PARAMS.contains(key) || values.size() != 1 || values.getFirst() == null) throw invalid("query");
        });
        var values = params.toSingleValueMap();
        var term = values.getOrDefault("q", "").strip();
        if (term.indexOf('\0') >= 0) throw invalid("q");
        var status = values.getOrDefault("status", "ACTIVE");
        if (!STATUSES.contains(status)) throw invalid("status");
        int page = number(values.getOrDefault("page", "0"), "page");
        int size = number(values.getOrDefault("size", "20"), "size");
        if (size < 1 || size > 100) throw invalid("size");
        if ((long) page * size > Integer.MAX_VALUE) throw invalid("page");
        var sort = sort(values.getOrDefault("sort", "createdAt,desc"));
        return new AdminUserQuery(term, status, PageRequest.of(page, size, sort));
    }

    private static int number(String value, String field) {
        if (!value.matches("[0-9]{1,10}")) throw invalid(field);
        try {
            return Integer.parseInt(value);
        } catch (NumberFormatException e) {
            throw invalid(field);
        }
    }

    private static Sort sort(String value) {
        var parts = value.split(",", -1);
        if (parts.length != 2 || !SORT_FIELDS.contains(parts[0])) throw invalid("sort");
        var direction = switch (parts[1]) {
            case "asc" -> Sort.Direction.ASC;
            case "desc" -> Sort.Direction.DESC;
            default -> throw invalid("sort");
        };
        return parts[0].equals("id") ? Sort.by(direction, "id") : Sort.by(direction, parts[0], "id");
    }

    private static ValidationException invalid(String field) {
        return new ValidationException(Map.of(field, "Tham số không hợp lệ."));
    }
}
