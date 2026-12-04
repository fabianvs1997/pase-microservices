package com.pase.driver_service.entity;


import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.Version;

import java.util.Objects;
import java.util.UUID;

/**
 * Entidad JPA que representa a un conductor, mapeada a la tabla {@code drivers}.
 *
 * <p>La igualdad se basa en el {@code id}: dos instancias sin persistir nunca son iguales. El campo
 * {@code version} activa el bloqueo optimista: si dos peticiones modifican el mismo conductor a la vez,
 * la segunda falla con 409 en lugar de sobrescribir a la primera.
 */
@Entity
@Table(name = "drivers")
public class Driver {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @Column(nullable = false, length = 150)
    private String name;

    @Column(name = "license_number", nullable = false, unique = true, length = 30)
    private String licenseNumber;

    @Column(nullable = false)
    private boolean active = true;

    @Version
    @Column(nullable = false)
    private long version;

    /** Constructor sin argumentos requerido por JPA. No usar directamente. */
    protected Driver() {
        // requerido por JPA
    }

    /**
     * Crea un conductor nuevo, todavía sin {@code id} (se genera al persistirlo).
     *
     * @param name          nombre completo
     * @param licenseNumber número de licencia, único en el sistema
     * @param active        si el conductor está activo
     */
    public Driver(String name, String licenseNumber, boolean active) {
        this.name = name;
        this.licenseNumber = licenseNumber;
        this.active = active;
    }

    /** @return el identificador del conductor, o {@code null} si aún no se ha persistido */
    public UUID getId() {
        return id;
    }

    /** @param id el identificador del conductor */
    public void setId(UUID id) {
        this.id = id;
    }

    /** @return el nombre completo del conductor */
    public String getName() {
        return name;
    }

    /** @param name el nombre completo del conductor */
    public void setName(String name) {
        this.name = name;
    }

    /** @return el número de licencia */
    public String getLicenseNumber() {
        return licenseNumber;
    }

    /** @param licenseNumber el número de licencia */
    public void setLicenseNumber(String licenseNumber) {
        this.licenseNumber = licenseNumber;
    }

    /** @return {@code true} si el conductor está activo */
    public boolean isActive() {
        return active;
    }

    /** @param active si el conductor está activo */
    public void setActive(boolean active) {
        this.active = active;
    }

    /** @return la versión de la fila, que Hibernate incrementa en cada actualización */
    public long getVersion() {
        return version;
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) return true;
        if (!(o instanceof Driver other)) return false;
        return id != null && Objects.equals(id, other.id);
    }

    @Override
    public int hashCode() {
        return getClass().hashCode();
    }
}
