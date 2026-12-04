package com.pase.attachment_service.exception;

/**
 * order-service no respondió a tiempo, devolvió un error o tiene el circuito abierto. Se mapea a 503:
 * el fallo es de una dependencia, no de este servicio.
 */
public class OrderServiceUnavailableException extends DomainException {

    /** Código estable que recibe el cliente. */
    public static final String CODE = "ORDER_SERVICE_UNAVAILABLE";

    /**
     * @param message descripción del fallo
     * @param cause   excepción original de la llamada
     */
    public OrderServiceUnavailableException(String message, Throwable cause) {
        super(CODE, message);
        initCause(cause);
    }
}
