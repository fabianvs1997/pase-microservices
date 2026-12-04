package com.pase.attachment_service.exception;

/**
 * Fallo de infraestructura al leer, escribir o borrar un archivo en disco. Corresponde a un 500.
 */
public class FileStorageException extends RuntimeException {

    /**
     * @param message descripción del fallo
     * @param cause   causa original, o {@code null} si no hay
     */
    public FileStorageException(String message, Throwable cause) {
        super(message, cause);
    }
}
