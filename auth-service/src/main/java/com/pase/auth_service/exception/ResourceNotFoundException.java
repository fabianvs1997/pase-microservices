package com.pase.auth_service.exception;

/** The requested resource does not exist. Mapped to 404. */
public class ResourceNotFoundException extends DomainException {

    public ResourceNotFoundException(String resource, Object id) {
        super(resource.toUpperCase() + "_NOT_FOUND", resource + " with id " + id + " was not found");
    }
}
