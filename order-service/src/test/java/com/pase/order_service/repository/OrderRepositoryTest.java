package com.pase.order_service.repository;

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
import org.springframework.orm.ObjectOptimisticLockingFailureException;
import org.springframework.test.context.ActiveProfiles;

import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Tests de {@link OrderRepository} contra un PostgreSQL real con las migraciones de Flyway aplicadas.
 */
@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Import(PostgresContainerConfig.class)
@ActiveProfiles("test")
class OrderRepositoryTest {

    @Autowired
    private OrderRepository orderRepository;

    @Autowired
    private EntityManager entityManager;

    /** Vacía la tabla antes de cada test para que no dependan entre sí. */
    @BeforeEach
    void cleanUp() {
        orderRepository.deleteAll();
    }

    /** Una orden nueva se guarda con UUID, en CREATED, sin conductor y con las dos fechas iguales. */
    @Test
    void savesNewOrderInCreatedWithoutDriver() {
        Order saved = orderRepository.saveAndFlush(new Order("Calle 1, CDMX", "Av. 2, Puebla"));
        entityManager.clear();

        Order found = orderRepository.findById(saved.getId()).orElseThrow();
        assertThat(found.getId()).isNotNull();
        assertThat(found.getOrigin()).isEqualTo("Calle 1, CDMX");
        assertThat(found.getDestination()).isEqualTo("Av. 2, Puebla");
        assertThat(found.getStatus()).isEqualTo(OrderStatus.CREATED);
        assertThat(found.getDriverId()).isNull();
        assertThat(found.getDriverName()).isNull();
        assertThat(found.getCreatedAt()).isNotNull().isEqualTo(found.getUpdatedAt());
    }

    /** El estado y el conductor asignado se guardan; updatedAt avanza y createdAt no cambia. */
    @Test
    void updatePersistsStatusAndDriverAndTouchesUpdatedAt() {
        Order saved = orderRepository.saveAndFlush(new Order("A", "B"));
        UUID driverId = UUID.randomUUID();

        saved.setDriverId(driverId);
        saved.setDriverName("Ana Pérez");
        saved.setStatus(OrderStatus.IN_TRANSIT);
        orderRepository.saveAndFlush(saved);
        entityManager.clear();

        Order found = orderRepository.findById(saved.getId()).orElseThrow();
        assertThat(found.getStatus()).isEqualTo(OrderStatus.IN_TRANSIT);
        assertThat(found.getDriverId()).isEqualTo(driverId);
        assertThat(found.getDriverName()).isEqualTo("Ana Pérez");
        assertThat(found.getCreatedAt()).isEqualTo(saved.getCreatedAt());
        assertThat(found.getUpdatedAt()).isAfter(found.getCreatedAt());
    }

    /** Una actualización hecha sobre una copia con versión antigua falla en lugar de pisar la última. */
    @Test
    void staleUpdateIsRejectedByOptimisticLock() {
        Order saved = orderRepository.saveAndFlush(new Order("A", "B"));
        entityManager.detach(saved);

        Order current = orderRepository.findById(saved.getId()).orElseThrow();
        current.setStatus(OrderStatus.CANCELLED);
        orderRepository.saveAndFlush(current);
        assertThat(current.getVersion()).isEqualTo(1);

        saved.setStatus(OrderStatus.IN_TRANSIT);
        assertThatThrownBy(() -> orderRepository.saveAndFlush(saved))
                .isInstanceOf(ObjectOptimisticLockingFailureException.class);
    }
}
