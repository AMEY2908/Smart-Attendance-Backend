package com.smartattendance.backend.config;

import org.springframework.context.annotation.Profile;
import org.springframework.core.env.Environment;
import org.springframework.stereotype.Component;

@Component
@Profile("prod")
public class ProductionSettings {
    public ProductionSettings(Environment env) {
        if (env.matchesProfiles("dev")) {
            throw new IllegalStateException("Select one deployment profile");
        }
        String password = required(env, "DB_PASSWORD");
        if (password.length() < 16) {
            throw new IllegalStateException("Set a strong database password of at least 16 characters");
        }
        required(env, "MAIL_USERNAME");
        required(env, "MAIL_PASSWORD");
    }

    private static String required(Environment env, String property) {
        String value = env.getProperty(property);
        if (value == null || value.isBlank()) throw new IllegalStateException("Missing " + property);
        return value;
    }
}
