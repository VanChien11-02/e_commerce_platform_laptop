package com.laptopstore.user;

import com.laptopstore.IntegrationDatabase;
import com.laptopstore.user.entity.User;
import com.laptopstore.user.entity.UserRole;
import com.laptopstore.user.repository.UserRepository;
import jakarta.persistence.EntityManager;
import java.time.Instant;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.jdbc.AutoConfigureTestDatabase;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@DataJpaTest(showSql = false)
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@ActiveProfiles("it")
class UserRepositoryIT extends IntegrationDatabase {
    @Autowired UserRepository users;
    @Autowired JdbcTemplate db;
    @Autowired EntityManager entityManager;

    @Test
    void legacyEmailRemainsReservedWhileAccountIsHiddenFromLoginAndListing() {
        db.update("""
            insert into users (email, password_hash, full_name, role) values
              ('  Customer@Example.org ', 'fixture', 'Customer', 'CUSTOMER'),
              ('admin@example.org', 'fixture', 'Admin', 'ADMIN')
            """);
        var customer = users.findForLogin(" CUSTOMER@example.org ").orElseThrow();
        Long id = customer.getId();
        users.findByIdForUpdate(id).orElseThrow().softDelete(Instant.parse("2026-12-25T00:00:00Z"));
        entityManager.flush();
        entityManager.clear();

        assertThat(users.findByEmail("customer@EXAMPLE.ORG ")).get().extracting(User::getId).isEqualTo(id);
        assertThat(users.findForLogin("customer@example.org")).isEmpty();
        assertThat(users.findAll()).extracting(User::getRole).containsExactly(UserRole.ADMIN);
        assertThat(users.findById(id).orElseThrow().canLogin()).isFalse();
        assertThatThrownBy(() -> db.update("""
            insert into users (email, password_hash, full_name)
            values ('customer@example.org', 'fixture', 'Duplicate')
            """)).isInstanceOf(DuplicateKeyException.class);
    }
}
