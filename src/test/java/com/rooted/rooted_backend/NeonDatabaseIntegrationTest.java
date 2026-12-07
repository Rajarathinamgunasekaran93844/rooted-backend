package com.rooted.rooted_backend;

import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

/** Provides isolated Neon settings for integration tests without using a local database. */
public abstract class NeonDatabaseIntegrationTest {

    @DynamicPropertySource
    static void configureDedicatedNeonDatabase(DynamicPropertyRegistry registry) {
        String testUrl = System.getenv("NEON_TEST_DATABASE_URL");
        if (testUrl == null || testUrl.isBlank()) {
            throw new IllegalStateException(
                    "NEON_TEST_DATABASE_URL must point to a dedicated disposable Neon test branch.");
        }

        registry.add("NEON_DATABASE_URL", () -> "");
        registry.add("DATABASE_URL", () -> testUrl);
        registry.add("DATABASE_PASSWORD", () -> {
            String password = System.getenv("NEON_TEST_DATABASE_PASSWORD");
            return password == null ? "" : password;
        });
        registry.add("spring.jpa.hibernate.ddl-auto", () -> "create-drop");
    }
}
