package com.pase.order_service.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.PrePersist;
import jakarta.persistence.PreUpdate;
import jakarta.persistence.Table;
import jakarta.persistence.Version;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Objects;
import java.util.UUID;

/**
 * Entidad JPA que representa una orden de transporte, mapeada a la tabla {@code orders}.
 *
 * <p>No hay FK a conductores: viven en driver-service. {@code driverId} es un UUID simple y
 * {@code driverName} es una foto del nombre en el momento de la asignación, para poder consultar
 * la orden sin llamar a driver-service.
 *
 * <p>La igualdad se basa en el {@code id}: dos instancias sin persistir nunca son iguales. El campo
 * {@code version} activa el bloqueo optimista: si dos peticiones modifican la misma orden a la vez,
 * la segunda falla en lugar de sobrescribir a la primera.
 */
@Entity
@Table(name = "orders")
public class Order {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @Column(nullable = false, length = 200)
    private String origin;

    @Column(nullable = false, length = 200)
    private String destination;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private OrderStatus status = OrderStatus.CREATED;

    @Column(name = "driver_id")
    private UUID driverId;

    @Column(name = "driver_name", length = 150)
    private String driverName;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    @Version
    @Column(nullable = false)
    private long version;

    /** Constructor sin argumentos requerido por JPA. No usar directamente. */
    protected Order() {
        // requerido por JPA
    }

    /**
     * Crea una orden nueva en estado {@link OrderStatus#CREATED} y sin conductor.
     * El {@code id} y las fechas se asignan al persistirla.
     *
     * @param origin      dirección de origen
     * @param destination dirección de destino
     */
    public Order(String origin, String destination) {
        this.origin = origin;
        this.destination = destination;
    }

    @PrePersist
    void onCreate() {
        // PostgreSQL guarda microsegundos: truncar evita que el valor en memoria difiera del leído de la base.
        Instant now = Instant.now().truncatedTo(ChronoUnit.MICROS);
        this.createdAt = now;
        this.updatedAt = now;
    }

    @PreUpdate
    void onUpdate() {
        this.updatedAt = Instant.now().truncatedTo(ChronoUnit.MICROS);
    }

    /** @return el identificador de la orden, o {@code null} si aún no se ha persistido */
    public UUID getId() {
        return id;
    }

    /** @return la dirección de origen */
    public String getOrigin() {
        return origin;
    }

    /** @return la dirección de destino */
    public String getDestination() {
        return destination;
    }

    /** @return el estado actual de la orden */
    public OrderStatus getStatus() {
        return status;
    }

    /**
     * Cambia el estado sin validar la transición; quien lo llame debe comprobar antes
     * {@link OrderStatus#canTransitionTo(OrderStatus)}.
     *
     * @param status el nuevo estado
     */
    public void setStatus(OrderStatus status) {
        this.status = status;
    }

    /** @return el id del conductor asignado, o {@code null} si no hay */
    public UUID getDriverId() {
        return driverId;
    }

    /** @param driverId el id del conductor en driver-service */
    public void setDriverId(UUID driverId) {
        this.driverId = driverId;
    }

    /** @return el nombre del conductor en el momento de la asignación, o {@code null} si no hay */
    public String getDriverName() {
        return driverName;
    }

    /** @param driverName el nombre del conductor en el momento de la asignación */
    public void setDriverName(String driverName) {
        this.driverName = driverName;
    }

    /** @return cuándo se creó la orden (UTC) */
    public Instant getCreatedAt() {
        return createdAt;
    }

    /** @return cuándo se modificó la orden por última vez (UTC) */
    public Instant getUpdatedAt() {
        return updatedAt;
    }

    /** @return la versión de la fila, que Hibernate incrementa en cada actualización */
    public long getVersion() {
        return version;
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) return true;
        if (!(o instanceof Order other)) return false;
        return id != null && Objects.equals(id, other.id);
    }

    @Override
    public int hashCode() {
        return getClass().hashCode();
    }
}
