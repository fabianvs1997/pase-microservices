package com.pase.attachment_service;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.context.properties.ConfigurationPropertiesScan;
import org.springframework.boot.security.autoconfigure.UserDetailsServiceAutoConfiguration;

/**
 * Punto de entrada del microservicio de adjuntos ({@code attachment-service}).
 *
 * <p>{@code @ConfigurationPropertiesScan} registra los records de configuración (JWT, almacenamiento,
 * order-service). Se excluye {@code UserDetailsServiceAutoConfiguration}: aquí no hay usuarios ni login
 * (solo se validan JWT), así que el usuario en memoria con contraseña generada que crearía Spring Boot sobra.
 */
@SpringBootApplication(exclude = UserDetailsServiceAutoConfiguration.class)
@ConfigurationPropertiesScan
public class AttachmentServiceApplication {

	/**
	 * Arranca la aplicación Spring Boot.
	 *
	 * @param args argumentos de línea de comandos
	 */
	public static void main(String[] args) {
		SpringApplication.run(AttachmentServiceApplication.class, args);
	}

}
