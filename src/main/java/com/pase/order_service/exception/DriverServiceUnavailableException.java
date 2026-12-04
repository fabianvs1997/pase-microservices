package com.pase.order_service.exception;

/**
 * driver-service no respondió a tiempo, devolvió un error o tiene el circuito abierto. Se mapea a 503:
 * el fallo es de una dependencia, no de este servicio.
 */
public class DriverServiceUnavailableException extends DomainException {

    /** Código estable que recibe el cliente. */
    public static final String CODE = "DRIVER_SERVICE_UNAVAILABLE";

    /**
     * @param message descripción del fallo
     * @param cause   excepción original de la llamada
     */
    public DriverServiceUnavailableException(String message, Throwable cause) {
        super(CODE, message);
        initCause(cause);
    }
}
