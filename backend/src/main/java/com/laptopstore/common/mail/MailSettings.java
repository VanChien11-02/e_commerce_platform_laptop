package com.laptopstore.common.mail;

import java.util.Base64;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.util.StringUtils;

@ConfigurationProperties("app.mail")
public record MailSettings(boolean enabled, String host, int port, String username, String password,
                           String fromName, String otpSecretKey) {
    public MailSettings {
        if (enabled && (!StringUtils.hasText(host) || port < 1 || port > 65535
                || username == null || !username.matches("[^\\s@,;<>]+@[^\\s@,;<>]+")
                || !StringUtils.hasText(password) || !StringUtils.hasText(fromName)
                || fromName.contains("\r") || fromName.contains("\n")
                || password.equals(otpSecretKey) || !validKey(otpSecretKey))) {
            throw new IllegalStateException("Kiểm tra cấu hình SMTP và khóa OTP độc lập (Base64 từ 32 byte).");
        }
    }

    private static boolean validKey(String value) {
        try {
            return value != null && Base64.getDecoder().decode(value).length >= 32;
        } catch (IllegalArgumentException invalid) {
            return false;
        }
    }

    @Override
    public String toString() {
        return "MailSettings[ẩn]";
    }
}
