package com.clicklease.leasedemoapp;

import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.testcontainers.containers.PostgreSQLContainer;

/**
 * Base for tests that need the database: one real {@code postgres:18} container, started once
 * and shared by every test class in the run. Requires Docker.
 */
public abstract class PostgresContainerTest {

    @ServiceConnection
    protected static final PostgreSQLContainer<?> POSTGRES = new PostgreSQLContainer<>("postgres:18");

    static {
        POSTGRES.start();
    }
}
