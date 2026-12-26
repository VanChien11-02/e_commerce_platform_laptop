package com.laptopstore.auth;

import com.laptopstore.common.mail.MailSettings;
import com.laptopstore.auth.service.ResetIpLimiter;
import java.time.Instant;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import static org.assertj.core.api.Assertions.*;

class PasswordResetConfigTest {
    @ParameterizedTest
    @ValueSource(strings = {"", "invalid!", "AA=="})
    void rejectsMissingMalformedOrShortKeysWithoutLeakingSettings(String key) {
        var failure = catchThrowable(() -> new MailSettings(true, "smtp.gmail.com", 587,
                "test@example.org", "fixture", "LaptopStore", key));
        assertThat(failure).isInstanceOf(IllegalStateException.class).hasMessageNotContaining("fixture");
        if (!key.isEmpty()) assertThat(failure.getMessage()).doesNotContain(key);
    }

    @Test
    void disabledNeedsNoSecretsButEnabledRequiresCredentialsAndIndependentKey() {
        new MailSettings(false, "", 0, "", "", "", "");
        var key = "AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA=";
        for (String password : new String[]{"", key}) {
            assertThatThrownBy(() -> new MailSettings(true, "smtp.gmail.com", 587,
                    "test@example.org", password, "LaptopStore", key)).isInstanceOf(IllegalStateException.class);
        }
    }

    @Test
    void fullLimiterDoesNotEvictLiveWindowsOrBlockExistingAddresses() {
        var limiter = new ResetIpLimiter();
        for (int i = 0; i < 10000; i++) assertThat(limiter.allow("ip" + i, Instant.EPOCH)).isTrue();
        assertThat(limiter.allow("other", Instant.EPOCH)).isFalse();
        assertThat(limiter.allow("ip1", Instant.EPOCH)).isTrue();
        assertThat(limiter.allow("other", Instant.EPOCH.plusSeconds(900))).isTrue();
    }
}
