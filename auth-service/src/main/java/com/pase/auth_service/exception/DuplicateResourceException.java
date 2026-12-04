package com.pase.auth_service.exception;

/** A unique business key (license number, e-mail) is already taken. Mapped to 409. */
public class DuplicateResourceException extends DomainException {

    public DuplicateResourceException(String resource, String field, String value) {
        super(resource.toUpperCase() + "_ALREADY_EXISTS",
                resource + " with " + field + " '" + value + "' already exists");
    }
}
