package com.pase.attachment_service.config;

import jakarta.validation.constraints.NotBlank;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

/**
 * Dónde se guardan en disco los archivos subidos. Viene de {@code STORAGE_PATH} (por defecto {@code ./uploads});
 * en Docker es {@code /app/uploads}, con un volumen montado.
 *
 * <p>El tamaño máximo de archivo no está aquí: lo limita {@code spring.servlet.multipart.max-file-size}.
 *
 * @param path carpeta raíz de los archivos; se crea al arrancar si no existe
 */
@Validated
@ConfigurationProperties(prefix = "app.storage")
public record StorageProperties(@NotBlank String path) {
}
