package com.pase.driver_service;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.context.properties.ConfigurationPropertiesScan;

/**
 * Punto de entrada del microservicio de conductores ({@code driver-service}).
 *
 * <p>{@code @ConfigurationPropertiesScan} registra los records de configuración como {@code JwtProperties}.
 */
@SpringBootApplication
@ConfigurationPropertiesScan
public class DriverServiceApplication {

	/**
	 * Arranca la aplicación Spring Boot.
	 *
	 * @param args argumentos de línea de comandos
	 */
	public static void main(String[] args) {
		SpringApplication.run(DriverServiceApplication.class, args);
	}

}
