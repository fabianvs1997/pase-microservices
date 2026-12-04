package com.pase.order_service.repository;

import com.pase.order_service.dto.OrderFilter;
import com.pase.order_service.entity.Order;
import org.springframework.data.jpa.domain.Specification;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Optional;

/**
 * Traduce un {@link OrderFilter} a una {@link Specification} de JPA. Cada filtro presente se combina con AND;
 * los ausentes (o en blanco, para los textos) no restringen nada.
 */
public final class OrderSpecifications {

    private static final char ESCAPE = '\\';

    private OrderSpecifications() {
    }

    /**
     * @param filter filtros del listado
     * @return la condición combinada; sin filtros, todas las órdenes
     */
    public static Specification<Order> matching(OrderFilter filter) {
        List<Specification<Order>> specs = new ArrayList<>();
        if (filter.status() != null) {
            specs.add((root, query, cb) -> cb.equal(root.get("status"), filter.status()));
        }
        contains("origin", filter.origin()).ifPresent(specs::add);
        contains("destination", filter.destination()).ifPresent(specs::add);
        if (filter.from() != null) {
            specs.add((root, query, cb) -> cb.greaterThanOrEqualTo(root.get("createdAt"), filter.from()));
        }
        if (filter.to() != null) {
            specs.add((root, query, cb) -> cb.lessThanOrEqualTo(root.get("createdAt"), filter.to()));
        }
        return specs.isEmpty() ? Specification.unrestricted() : Specification.allOf(specs);
    }

    /**
     * El campo contiene el texto, sin distinguir mayúsculas. {@code %} y {@code _} se escapan para que se
     * busquen literalmente y no actúen como comodines.
     */
    private static Optional<Specification<Order>> contains(String field, String text) {
        if (text == null || text.isBlank()) {
            return Optional.empty();
        }
        String pattern = "%" + escapeLike(text.trim().toLowerCase(Locale.ROOT)) + "%";
        return Optional.of((root, query, cb) -> cb.like(cb.lower(root.get(field)), pattern, ESCAPE));
    }

    private static String escapeLike(String text) {
        return text.replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_");
    }
}
