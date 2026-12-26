package com.laptopstore.user;

import com.laptopstore.config.AccountClosureChecksAdapter;
import com.laptopstore.config.AccountClosureChecksAdapter.OrderReader;
import com.laptopstore.config.AccountClosureChecksAdapter.RefundReader;
import com.laptopstore.user.exception.UserManagementException;
import java.util.Optional;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThatThrownBy;

class AccountClosureChecksTest {
    @Test
    void oneMissingOrFailedReadCannotAuthorizeClosure() {
        Optional<OrderReader> orders = Optional.of(id -> false);
        Optional<RefundReader> refunds = Optional.of(id -> false);
        unavailable(new AccountClosureChecksAdapter(Optional.empty(), refunds));
        unavailable(new AccountClosureChecksAdapter(orders, Optional.empty()));
        unavailable(new AccountClosureChecksAdapter(orders, Optional.of(id -> {
            throw new IllegalStateException("Backend unavailable");
        })));
    }

    private void unavailable(AccountClosureChecksAdapter checks) {
        assertThatThrownBy(() -> checks.requireClear(1L))
                .isInstanceOf(UserManagementException.class).hasMessage("ACCOUNT_CHECK_UNAVAILABLE");
    }
}
