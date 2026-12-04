package com.pase.attachment_service.exception;

/**
 * Clase base para los errores de negocio. Cada subclase lleva un {@link #getCode() código}
 * estable y legible por máquinas que se devuelve al cliente junto con el estado HTTP.
 */
public abstract class DomainException extends RuntimeException {

    private final String code;

    /**
     * @param code    código de error estable, por ejemplo {@code ATTACHMENT_NOT_FOUND}
     * @param message descripción legible del error
     */
    protected DomainException(String code, String message) {
        super(message);
        this.code = code;
    }

    /** @return el código de error que se envía al cliente en el campo {@code code} */
    public String getCode() {
        return code;
    }
}