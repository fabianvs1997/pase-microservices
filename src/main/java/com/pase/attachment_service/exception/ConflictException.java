package com.pase.attachment_service.exception;

/**
 * La operación no se puede hacer en el estado actual del recurso. Se mapea a 409.
 * Los códigos posibles son las constantes de esta clase.
 */
public class ConflictException extends DomainException {

    /** Los adjuntos son de la asignación: la orden necesita un conductor antes de recibir archivos. */
    public static final String ORDER_NOT_ASSIGNED = "ORDER_NOT_ASSIGNED";

    /**
     * @param code    una de las constantes de esta clase
     * @param message descripción legible del conflicto
     */
    public ConflictException(String code, String message) {
        super(code, message);
    }
}
