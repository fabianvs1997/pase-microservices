package com.pase.driver_service;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;

/**
 * Punto de entrada del microservicio de conductores ({@code driver-service}).
 */
@SpringBootApplication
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
