package com.pase.attachment_service.support;

import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.context.annotation.Bean;
import org.testcontainers.postgresql.PostgreSQLContainer;
import org.testcontainers.utility.DockerImageName;

/**
 * Un contenedor real de PostgreSQL 16 compartido por todos los contextos de test que importan esta clase.
 * {@code @ServiceConnection} apunta el DataSource a él, así que Flyway ejecuta las migraciones reales.
 *
 * <p>Boot 4 / Testcontainers 1.21+: la clase del contenedor se movió a
 * {@code org.testcontainers.postgresql} y ya no es genérica.
 */
@TestConfiguration(proxyBeanMethods = false)
public class PostgresContainerConfig {

    /** @return el contenedor de PostgreSQL; Spring lo arranca y lo detiene junto con el contexto */
    @Bean
    @ServiceConnection
    PostgreSQLContainer postgresContainer() {
        return new PostgreSQLContainer(DockerImageName.parse("postgres:16-alpine"));
    }
}
