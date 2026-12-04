package com.pase.auth_service;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.context.properties.ConfigurationPropertiesScan;

/**
 * Punto de entrada del microservicio de autenticación ({@code auth-service}).
 *
 * <p>{@code @ConfigurationPropertiesScan} registrará los records de configuración (p. ej. las propiedades JWT).
 */
@SpringBootApplication
@ConfigurationPropertiesScan
public class AuthServiceApplication {

	/**
	 * Arranca la aplicación Spring Boot.
	 *
	 * @param args argumentos de línea de comandos
	 */
	public static void main(String[] args) {
		SpringApplication.run(AuthServiceApplication.class, args);
	}

}
