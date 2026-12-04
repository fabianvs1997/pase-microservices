package com.pase.auth_service.support;

import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.context.annotation.Bean;
import org.testcontainers.postgresql.PostgreSQLContainer;
import org.testcontainers.utility.DockerImageName;

/**
 * One real PostgreSQL 16 container shared by every test context that imports this class.
 * {@code @ServiceConnection} points the DataSource at it, so Flyway runs the real migrations.
 *
 * <p>Boot 4 / Testcontainers 1.21+: the container class moved to
 * {@code org.testcontainers.postgresql} and is no longer generic.
 */
@TestConfiguration(proxyBeanMethods = false)
public class PostgresContainerConfig {

    @Bean
    @ServiceConnection
    PostgreSQLContainer postgresContainer() {
        return new PostgreSQLContainer(DockerImageName.parse("postgres:16-alpine"));
    }
}
