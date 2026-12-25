package com.laptopstore.user.dto.request;

import com.fasterxml.jackson.databind.annotation.JsonDeserialize;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import org.springframework.util.StringUtils;

public record UpdateProfileRequest(
        @JsonDeserialize(using = StrictStringDeserializer.class)
        @NotBlank(message = "Cần nhập họ tên.") String fullName,
        @JsonDeserialize(using = StrictStringDeserializer.class)
        @NotNull(message = "Cần nhập số điện thoại.")
        @Pattern(regexp = "[0-9]{9,20}", message = "Số điện thoại cần có 9–20 chữ số.") String phone,
        @JsonDeserialize(using = StrictStringDeserializer.class) String address) {
    public UpdateProfileRequest {
        fullName = fullName == null ? null : fullName.strip();
        phone = StringUtils.hasText(phone) ? phone : null;
        address = address == null ? null : address.strip();
    }

    @Override
    public String toString() {
        return "UpdateProfileRequest[redacted]";
    }
}
