package com.laptopstore.user.dto.request;

import com.fasterxml.jackson.annotation.JsonProperty;
import com.fasterxml.jackson.databind.annotation.JsonDeserialize;
import jakarta.validation.constraints.NotEmpty;

public record ChangePasswordRequest(
        @JsonDeserialize(using = StrictStringDeserializer.class)
        @JsonProperty(access = JsonProperty.Access.WRITE_ONLY)
        @NotEmpty(message = "Cần nhập mật khẩu hiện tại.") String currentPassword,
        @JsonDeserialize(using = StrictStringDeserializer.class)
        @JsonProperty(access = JsonProperty.Access.WRITE_ONLY) String newPassword) {
    @Override
    public String toString() {
        return "ChangePasswordRequest[redacted]";
    }
}
