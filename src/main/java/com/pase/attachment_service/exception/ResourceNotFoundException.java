package com.pase.attachment_service.exception;

/** El recurso solicitado no existe. Se mapea a 404. */
public class ResourceNotFoundException extends DomainException {

    /**
     * @param resource nombre del recurso, por ejemplo {@code "Order"}; genera el código {@code ORDER_NOT_FOUND}
     * @param id       identificador que se buscó
     */
    public ResourceNotFoundException(String resource, Object id) {
        super(resource.toUpperCase() + "_NOT_FOUND", "No se encontró " + resource + " con id " + id);
    }
}
