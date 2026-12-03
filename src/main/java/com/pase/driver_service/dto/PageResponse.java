package com.pase.driver_service.dto;

import org.springframework.data.domain.Page;

import java.util.List;

/**
 * Página de resultados con sus metadatos de paginación, independiente de Spring Data.
 *
 * @param content       elementos de la página actual
 * @param page          número de página (empieza en 0)
 * @param size          tamaño de página solicitado
 * @param totalElements total de elementos en todas las páginas
 * @param totalPages    total de páginas
 * @param <T>           tipo de los elementos
 */
public record PageResponse<T>(
        List<T> content,
        int page,
        int size,
        long totalElements,
        int totalPages) {

    /**
     * Construye una respuesta paginada a partir de una {@link Page} de Spring Data.
     *
     * @param page página de origen
     * @param <T>  tipo de los elementos
     * @return la respuesta con el contenido y los metadatos de la página
     */
    public static <T> PageResponse<T> of(Page<T> page) {
        return new PageResponse<>(page.getContent(), page.getNumber(), page.getSize(),
                page.getTotalElements(), page.getTotalPages());
    }
}

