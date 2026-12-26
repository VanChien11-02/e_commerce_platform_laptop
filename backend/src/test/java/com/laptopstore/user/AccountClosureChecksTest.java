package com.laptopstore.user;

import com.laptopstore.common.exception.AppException;
import com.laptopstore.config.AccountClosureChecksAdapter;
import com.laptopstore.config.AccountClosureChecksAdapter.OrderReader;
import com.laptopstore.config.AccountClosureChecksAdapter.RefundReader;
import com.laptopstore.user.exception.UserErrorCode;
import java.util.Optional;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowableOfType;

class AccountClosureChecksTest {
    @Test
    void oneMissingOrFailedReadCannotAuthorizeClosure() {
        Optional<OrderReader> orders = Optional.of(id -> false);
        Optional<RefundReader> refunds = Optional.of(id -> false);
        unavailable(new AccountClosureChecksAdapter(Optional.empty(), refunds));
        unavailable(new AccountClosureChecksAdapter(orders, Optional.empty()));
        var cause = new IllegalStateException("Backend unavailable");
        var failure = unavailable(new AccountClosureChecksAdapter(orders, Optional.of(id -> { throw cause; })));
        assertThat(failure).hasCause(cause);
    }

    private AppException unavailable(AccountClosureChecksAdapter checks) {
        var error = catchThrowableOfType(AppException.class, () -> checks.requireClear(1L));
        assertThat(error.errorCode()).isEqualTo(UserErrorCode.ACCOUNT_CHECK_UNAVAILABLE);
        return error;
    }
}
