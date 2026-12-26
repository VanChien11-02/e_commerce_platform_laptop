package com.laptopstore.user.service;

import com.laptopstore.user.api.AccountAccessRevoked;
import com.laptopstore.user.api.AccountClosureChecks;
import com.laptopstore.user.dto.request.AdminUserQuery;
import com.laptopstore.user.dto.response.AdminUser;
import com.laptopstore.user.dto.response.UserPage;
import com.laptopstore.user.entity.User;
import com.laptopstore.user.entity.UserRole;
import com.laptopstore.user.exception.UserManagementException;
import com.laptopstore.user.mapper.UserMapper;
import com.laptopstore.user.repository.UserRepository;
import java.time.Clock;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import static com.laptopstore.user.exception.UserManagementException.Reason.ADMIN_ACTION_FORBIDDEN;
import static com.laptopstore.user.exception.UserManagementException.Reason.USER_NOT_FOUND;

@Service
public class UserManagementService {
    private final UserRepository users;
    private final AccountClosureChecks checks;
    private final ApplicationEventPublisher events;
    private final Clock clock;

    public UserManagementService(UserRepository users, AccountClosureChecks checks,
                                 ApplicationEventPublisher events, Clock clock) {
        this.users = users;
        this.checks = checks;
        this.events = events;
        this.clock = clock;
    }

    @Transactional(readOnly = true)
    public UserPage list(AdminUserQuery query) {
        var page = users.search(query.term(), query.status(), query.paging()).map(UserMapper::toAdminUser);
        return new UserPage(page.getContent(), page.getNumber(), page.getSize(),
                page.getTotalElements(), page.getTotalPages());
    }

    @Transactional(readOnly = true)
    public AdminUser detail(Long id) {
        return users.findById(id).map(UserMapper::toAdminUser)
                .orElseThrow(() -> new UserManagementException(USER_NOT_FOUND));
    }

    @Transactional
    public void deactivate(Long id) {
        var user = lockCustomer(id);
        if (user.getDeletedAt() != null) return;
        checks.requireClear(id);
        user.softDelete(clock.instant());
        events.publishEvent(new AccountAccessRevoked(id));
    }

    @Transactional
    public void restore(Long id) {
        lockCustomer(id).restore();
    }

    private User lockCustomer(Long id) {
        var target = users.findByIdForUpdate(id).orElseThrow(() -> new UserManagementException(USER_NOT_FOUND));
        if (target.getRole() != UserRole.CUSTOMER) {
            throw new UserManagementException(ADMIN_ACTION_FORBIDDEN);
        }
        return target;
    }
}
