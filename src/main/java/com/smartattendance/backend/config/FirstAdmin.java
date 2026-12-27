package com.smartattendance.backend.config;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.CommandLineRunner;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.nio.charset.StandardCharsets;
import java.util.Locale;

/**
 * Creates the first administrator from APP_ADMIN_EMAIL and APP_ADMIN_PASSWORD.
 * It does nothing once any administrator exists, so it can never reset or replace one.
 */
@Slf4j
@Component
@org.springframework.core.annotation.Order(2)
@RequiredArgsConstructor
public class FirstAdmin implements CommandLineRunner {
    private final JdbcTemplate db;
    private final PasswordEncoder encoder;

    @Value("${app.admin.email:}")
    private String email;
    @Value("${app.admin.password:}")
    private String password;

    @Override
    @Transactional
    public void run(String... args) {
        if (email.isBlank()) return;
        if (db.queryForObject("select count(*) from users where role='ADMIN'", Integer.class) > 0) {
            log.info("An administrator already exists. Remove APP_ADMIN_EMAIL and APP_ADMIN_PASSWORD.");
            return;
        }
        String address = email.strip().toLowerCase(Locale.ROOT);
        if (!address.matches("[^@\\s]+@[^@\\s]+\\.[^@\\s]+") || address.length() > 200)
            throw new IllegalStateException("APP_ADMIN_EMAIL is not a valid email address");
        if (password.length() < 12 || password.getBytes(StandardCharsets.UTF_8).length > 72)
            throw new IllegalStateException("APP_ADMIN_PASSWORD needs 12 or more characters, up to 72 bytes");
        int created = db.update("""
            insert into users(name,email,role,password)
            select 'Administrator',?,'ADMIN',? where not exists(select 1 from users where lower(email)=?)
            """, address, encoder.encode(password), address);
        if (created != 1) throw new IllegalStateException("APP_ADMIN_EMAIL already belongs to another account");
        db.update("insert into campus_log(actor,event,detail) values(null,'First administrator created','From server settings')");
        log.info("First administrator created. Remove APP_ADMIN_EMAIL and APP_ADMIN_PASSWORD now.");
    }
}
