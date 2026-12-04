package com.pase.driver_service.exception;


/** Una clave de negocio única (número de licencia, e-mail) ya está en uso. Se mapea a 409. */
public class DuplicateResourceException extends DomainException {

    /**
     * @param resource nombre del recurso, por ejemplo {@code "Driver"}; genera el código {@code DRIVER_ALREADY_EXISTS}
     * @param field    campo que debe ser único
     * @param value    valor repetido
     */
    public DuplicateResourceException(String resource, String field, String value) {
        super(resource.toUpperCase() + "_ALREADY_EXISTS",
                "Ya existe un " + resource + " con " + field + " '" + value + "'");
    }
}
