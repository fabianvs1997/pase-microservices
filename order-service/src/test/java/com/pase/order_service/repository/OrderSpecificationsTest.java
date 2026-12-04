package com.pase.order_service.repository;

import com.pase.order_service.dto.OrderFilter;
import com.pase.order_service.entity.Order;
import com.pase.order_service.entity.OrderStatus;
import com.pase.order_service.support.PostgresContainerConfig;
import jakarta.persistence.EntityManager;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.boot.jdbc.test.autoconfigure.AutoConfigureTestDatabase;
import org.springframework.context.annotation.Import;
import org.springframework.data.domain.Sort;
import org.springframework.test.context.ActiveProfiles;

import java.time.Instant;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Tests de {@link OrderSpecifications} contra PostgreSQL real: lo que importa es el SQL que generan.
 */
@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Import(PostgresContainerConfig.class)
@ActiveProfiles("test")
class OrderSpecificationsTest {

    @Autowired
    private OrderRepository orderRepository;

    @Autowired
    private EntityManager entityManager;

    @BeforeEach
    void seed() {
        orderRepository.deleteAll();
        save("Av. Reforma 222, CDMX", "Puebla Centro", OrderStatus.CREATED, "2026-12-01T10:00:00Z");
        save("Monterrey Norte", "cdmx sur", OrderStatus.IN_TRANSIT, "2026-12-02T10:00:00Z");
        save("Bodega 100% Norte", "Guadalajara", OrderStatus.CREATED, "2026-12-03T10:00:00Z");
        save("Calle_Uno", "Querétaro", OrderStatus.DELIVERED, "2026-12-04T10:00:00Z");
    }

    /** Sin filtros salen todas. */
    @Test
    void noFiltersReturnsAll() {
        assertThat(find(new OrderFilter(null, null, null, null, null))).hasSize(4);
    }

    /** El estado filtra por igualdad. */
    @Test
    void filtersByStatus() {
        assertThat(find(new OrderFilter(OrderStatus.CREATED, null, null, null, null)))
                .containsExactly("Av. Reforma 222, CDMX", "Bodega 100% Norte");
    }

    /** Origen y destino filtran por "contiene", sin distinguir mayúsculas; los espacios alrededor se ignoran. */
    @Test
    void originAndDestinationAreCaseInsensitiveContains() {
        assertThat(find(new OrderFilter(null, "  norte ", null, null, null)))
                .containsExactly("Monterrey Norte", "Bodega 100% Norte");
        assertThat(find(new OrderFilter(null, null, "CDMX", null, null)))
                .containsExactly("Monterrey Norte");
    }

    /** Un texto en blanco no filtra. */
    @Test
    void blankTextIsIgnored() {
        assertThat(find(new OrderFilter(null, "   ", "", null, null))).hasSize(4);
    }

    /** {@code %} y {@code _} se buscan literalmente, no como comodines. */
    @Test
    void likeWildcardsAreEscaped() {
        assertThat(find(new OrderFilter(null, "%", null, null, null))).containsExactly("Bodega 100% Norte");
        assertThat(find(new OrderFilter(null, "_", null, null, null))).containsExactly("Calle_Uno");
    }

    /** {@code from} y {@code to} incluyen sus extremos. */
    @Test
    void createdAtRangeIsInclusive() {
        assertThat(find(new OrderFilter(null, null, null,
                Instant.parse("2026-12-02T10:00:00Z"), Instant.parse("2026-12-03T10:00:00Z"))))
                .containsExactly("Monterrey Norte", "Bodega 100% Norte");
        assertThat(find(new OrderFilter(null, null, null, Instant.parse("2026-12-04T00:00:00Z"), null)))
                .containsExactly("Calle_Uno");
        assertThat(find(new OrderFilter(null, null, null, null, Instant.parse("2026-12-01T10:00:00Z"))))
                .containsExactly("Av. Reforma 222, CDMX");
    }

    /** Los filtros se combinan con AND. */
    @Test
    void filtersAreCombinedWithAnd() {
        assertThat(find(new OrderFilter(OrderStatus.CREATED, "norte", null,
                Instant.parse("2026-12-03T00:00:00Z"), null)))
                .containsExactly("Bodega 100% Norte");
    }

    private List<String> find(OrderFilter filter) {
        return orderRepository.findAll(OrderSpecifications.matching(filter), Sort.by("createdAt")).stream()
                .map(Order::getOrigin)
                .toList();
    }

    /** Guarda una orden y le fija la fecha de creación (que JPA no deja cambiar) con SQL directo. */
    private void save(String origin, String destination, OrderStatus status, String createdAt) {
        Order order = new Order(origin, destination);
        order.setStatus(status);
        orderRepository.saveAndFlush(order);
        entityManager.createNativeQuery("UPDATE orders SET created_at = ?1 WHERE id = ?2")
                .setParameter(1, Instant.parse(createdAt))
                .setParameter(2, order.getId())
                .executeUpdate();
        entityManager.clear();
    }
}
