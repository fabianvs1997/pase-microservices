package com.pase.auth_service.exception;

/**
 * Base class for business errors. Each subclass carries a stable, machine-readable
 * {@link #getCode() code} that is returned to clients next to the HTTP status.
 */
public abstract class DomainException extends RuntimeException {

    private final String code;

    protected DomainException(String code, String message) {
        super(message);
        this.code = code;
    }

    public String getCode() {
        return code;
    }
}
