package com.laptopstore.config;

import com.laptopstore.user.api.AccountClosureChecks;
import com.laptopstore.user.exception.UserManagementException;
import java.util.Optional;
import org.springframework.stereotype.Component;

import static com.laptopstore.user.exception.UserManagementException.Reason.*;

@Component
public record AccountClosureChecksAdapter(Optional<OrderReader> orders, Optional<RefundReader> refunds)
        implements AccountClosureChecks {

    // TV3 and TV4 implement these reads inside the caller's transaction.
    // Return false only for a confirmed absence. Throw if the result is uncertain.
    public interface OrderReader {
        boolean hasPendingOrders(Long userId);
    }

    public interface RefundReader {
        boolean hasPendingRefund(Long userId);
    }

    @Override
    public void requireClear(Long userId) {
        if (orders.isEmpty() || refunds.isEmpty()) {
            throw new UserManagementException(ACCOUNT_CHECK_UNAVAILABLE);
        }
        boolean pendingOrder;
        boolean pendingRefund;
        try {
            pendingOrder = orders.get().hasPendingOrders(userId);
            pendingRefund = !pendingOrder && refunds.get().hasPendingRefund(userId);
        } catch (RuntimeException failure) {
            throw new UserManagementException(ACCOUNT_CHECK_UNAVAILABLE, failure);
        }
        if (pendingOrder) throw new UserManagementException(USER_HAS_PENDING_ORDERS);
        if (pendingRefund) throw new UserManagementException(USER_HAS_PENDING_REFUND);
    }
}
