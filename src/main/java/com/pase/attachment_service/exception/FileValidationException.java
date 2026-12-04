package com.pase.attachment_service.exception;

/**
 * El archivo subido está vacío, no tiene un nombre válido o su tipo no está permitido para el tipo de adjunto.
 * Se mapea a 400.
 */
public class FileValidationException extends DomainException {

    /** Código estable que recibe el cliente. */
    public static final String CODE = "INVALID_FILE";

    /** @param message qué tiene de malo el archivo */
    public FileValidationException(String message) {
        super(CODE, message);
    }
}
