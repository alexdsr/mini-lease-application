package com.clicklease.leasedemoapp;

import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;

/** Smoke test: the full context starts against real Postgres (Flyway migrates, Hibernate validates). */
@SpringBootTest
class LeaseDemoApplicationTests extends PostgresContainerTest {

    @Test
    void contextLoads() {
    }
}
