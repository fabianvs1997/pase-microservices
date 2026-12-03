package com.pase.driver_service;


import com.pase.driver_service.support.PostgresContainerConfig;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.ActiveProfiles;

/**
 * Comprueba que el contexto completo de Spring arranca contra un PostgreSQL real (Testcontainers).
 */
@Import(PostgresContainerConfig.class)
@SpringBootTest
@ActiveProfiles("test")
class DriverServiceApplicationTests {

	/** El contexto de la aplicación se carga sin errores. */
	@Test
	void contextLoads() {
	}
}
