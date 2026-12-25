package com.laptopstore.user.service;

import org.springframework.context.annotation.Profile;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@Profile("dev & demo & !prod & !production")
public class DemoAccountService {
    private final JdbcTemplate db;
    private final PasswordEncoder passwords;

    public DemoAccountService(JdbcTemplate db, PasswordEncoder passwords) {
        this.db = db;
        this.passwords = passwords;
    }

    @Transactional
    public void seed(String a, String b, String admin) {
        insert("customer-a@example.test", a, "Khách A", "CUSTOMER");
        insert("customer-b@example.test", b, "Khách B", "CUSTOMER");
        insert("admin@example.test", admin, "Quản trị", "ADMIN");
    }

    private void insert(String email, String password, String name, String role) {
        db.update("""
                insert into users(email, password_hash, full_name, role)
                values (?, ?, ?, ?) on conflict (lower(btrim(email))) do nothing
                """, email, passwords.encode(password), name, role);
    }
}
