package com.laptopstore.auth.service;

import com.laptopstore.auth.repository.PasswordResetRepository;
import com.laptopstore.user.api.AccountAccessRevoked;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

@Component
public class AccountAccessRevokedListener {
    private final SessionService sessions;
    private final PasswordResetRepository resets;

    public AccountAccessRevokedListener(SessionService sessions, PasswordResetRepository resets) {
        this.sessions = sessions;
        this.resets = resets;
    }

    @EventListener
    @Transactional(propagation = Propagation.MANDATORY)
    public void onRevocation(AccountAccessRevoked event) {
        sessions.revokeForUser(event.userId());
        resets.revoke(event.userId());
    }
}
