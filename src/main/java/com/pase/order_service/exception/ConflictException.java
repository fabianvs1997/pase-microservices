package com.pase.order_service.exception;

/**
 * La operación no se puede hacer en el estado actual del recurso. Se mapea a 409.
 * Los códigos posibles son las constantes de esta clase.
 */
public class ConflictException extends DomainException {

    /** El estado actual de la orden no permite pasar al estado pedido. */
    public static final String INVALID_STATUS_TRANSITION = "INVALID_STATUS_TRANSITION";
    /** Solo se puede asignar conductor a una orden en {@code CREATED}. */
    public static final String ORDER_NOT_ASSIGNABLE = "ORDER_NOT_ASSIGNABLE";
    /** El conductor existe pero está inactivo. */
    public static final String DRIVER_NOT_AVAILABLE = "DRIVER_NOT_AVAILABLE";

    /**
     * @param code    una de las constantes de esta clase
     * @param message descripción legible del conflicto
     */
    public ConflictException(String code, String message) {
        super(code, message);
    }
}
