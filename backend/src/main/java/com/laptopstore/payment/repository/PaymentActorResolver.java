package com.laptopstore.payment.repository;

import com.laptopstore.common.identity.CurrentUser;
import com.laptopstore.common.identity.CurrentUserProvider;
import org.springframework.stereotype.Component;

@Component
public class PaymentActorResolver {

    private final CurrentUserProvider currentUserProvider;

    public PaymentActorResolver(CurrentUserProvider currentUserProvider) {
        this.currentUserProvider = currentUserProvider;
    }

    public PaymentActor requireCurrentActor() {
        CurrentUser user = currentUserProvider.require();
        return new PaymentActor(user.userId(), user.role());
    }
}
