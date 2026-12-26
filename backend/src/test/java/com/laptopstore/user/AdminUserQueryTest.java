package com.laptopstore.user;

import com.laptopstore.common.exception.ValidationException;
import com.laptopstore.user.dto.request.AdminUserQuery;
import org.junit.jupiter.api.Test;
import org.springframework.util.LinkedMultiValueMap;

import static org.assertj.core.api.Assertions.assertThatThrownBy;

class AdminUserQueryTest {
    @Test
    void rejectsNullBytesBeforePostgresBindsTheSearchTerm() {
        var params = new LinkedMultiValueMap<String, String>();
        params.add("q", "a\0b");
        assertThatThrownBy(() -> AdminUserQuery.parse(params)).isInstanceOf(ValidationException.class);
    }
}
