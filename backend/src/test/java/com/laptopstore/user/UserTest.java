package com.laptopstore.user;

import com.laptopstore.user.entity.User;
import com.laptopstore.user.entity.UserRole;
import java.time.Instant;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class UserTest {
    private final Instant now = Instant.parse("2026-12-25T00:00:00Z");
    private final User user = new User("  User@Example.org ", "fixture", "User", now);

    @Test
    void newCustomerCanLoginWithNormalizedEmail() {
        assertThat(user.getEmail()).isEqualTo("user@example.org");
        assertThat(user.getRole()).isEqualTo(UserRole.CUSTOMER);
        assertThat(user.canLogin()).isTrue();
    }

    @Test
    void repeatingSoftDeletePreservesFirstTimestampAndBlocksLogin() {
        user.softDelete(now);
        user.softDelete(now.plusSeconds(1));
        assertThat(user.getDeletedAt()).isEqualTo(now);
        assertThat(user.canLogin()).isFalse();
    }

    @Test
    void repeatingRestoreAllowsLogin() {
        user.softDelete(now);
        user.restore();
        user.restore();
        assertThat(user.getDeletedAt()).isNull();
        assertThat(user.canLogin()).isTrue();
    }
}
