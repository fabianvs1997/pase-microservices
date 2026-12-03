package com.pase.driver_service.exception;

/** El recurso solicitado no existe. Se mapea a 404. */
public class ResourceNotFoundException extends DomainException {

    /**
     * @param resource nombre del recurso, por ejemplo {@code "Driver"}; genera el código {@code DRIVER_NOT_FOUND}
     * @param id       identificador que se buscó
     */
    public ResourceNotFoundException(String resource, Object id) {
        super(resource.toUpperCase() + "_NOT_FOUND", resource + " with id " + id + " was not found");
    }
}
