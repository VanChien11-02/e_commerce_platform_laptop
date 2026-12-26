package com.laptopstore.user.api;

public interface AccountClosureChecks {
    /** Called with the customer row locked. Must reject pending operations and unavailable reads. */
    void requireClear(Long userId);
}
