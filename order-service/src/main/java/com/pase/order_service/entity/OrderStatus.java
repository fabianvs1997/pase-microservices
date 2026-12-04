package com.pase.order_service.entity;

import java.util.Set;

/**
 * Estados de una orden de transporte y transiciones permitidas entre ellos.
 *
 * <pre>
 * CREATED ──► IN_TRANSIT ──► DELIVERED
 *    │             │
 *    └──► CANCELLED ◄┘
 * </pre>
 *
 * {@link #DELIVERED} y {@link #CANCELLED} son terminales: no admiten ninguna transición.
 */
public enum OrderStatus {
    CREATED,
    IN_TRANSIT,
    DELIVERED,
    CANCELLED;

    /**
     * Indica si se puede pasar de este estado a {@code target}. Quedarse en el mismo estado no es una transición válida.
     *
     * @param target estado de destino
     * @return {@code true} si la transición está permitida
     */
    public boolean canTransitionTo(OrderStatus target) {
        return allowedTargets().contains(target);
    }

    private Set<OrderStatus> allowedTargets() {
        return switch (this) {
            case CREATED -> Set.of(IN_TRANSIT, CANCELLED);
            case IN_TRANSIT -> Set.of(DELIVERED, CANCELLED);
            case DELIVERED, CANCELLED -> Set.of();
        };
    }
}
