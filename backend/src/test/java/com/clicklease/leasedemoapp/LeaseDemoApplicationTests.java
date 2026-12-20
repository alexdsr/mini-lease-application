package com.clicklease.leasedemoapp;

import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;

/**
 * Smoke test: the Spring context starts.
 * Story 0 has no test database yet, so DataSource, JPA and Flyway auto-configuration
 * are excluded here. Story 2 removes these exclusions and switches to Testcontainers.
 */
@SpringBootTest(properties = "spring.autoconfigure.exclude="
        + "org.springframework.boot.autoconfigure.jdbc.DataSourceAutoConfiguration,"
        + "org.springframework.boot.autoconfigure.orm.jpa.HibernateJpaAutoConfiguration,"
        + "org.springframework.boot.autoconfigure.flyway.FlywayAutoConfiguration")
class LeaseDemoApplicationTests {

    @Test
    void contextLoads() {
    }
}
