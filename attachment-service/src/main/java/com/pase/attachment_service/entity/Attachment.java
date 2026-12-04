package com.pase.attachment_service.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.PrePersist;
import jakarta.persistence.Table;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Objects;
import java.util.UUID;

/**
 * Entidad JPA con los metadatos de un archivo adjunto a una orden, mapeada a la tabla {@code attachments}.
 * Los bytes del archivo están en disco, bajo la clave {@code storageKey}.
 *
 * <p>No hay FK a órdenes: viven en order-service. {@code orderId} es un UUID simple; que la orden exista
 * se comprueba contra order-service antes de guardar.
 *
 * <p>Un adjunto no se modifica después de subirse, por eso no tiene setters ni {@code @Version}.
 * La igualdad se basa en el {@code id}: dos instancias sin persistir nunca son iguales.
 */
@Entity
@Table(name = "attachments")
public class Attachment {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @Column(name = "order_id", nullable = false, updatable = false)
    private UUID orderId;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, updatable = false, length = 20)
    private AttachmentKind kind;

    @Column(name = "file_name", nullable = false, updatable = false, length = 255)
    private String fileName;

    @Column(name = "content_type", nullable = false, updatable = false, length = 100)
    private String contentType;

    @Column(nullable = false, updatable = false)
    private long size;

    @Column(name = "storage_key", nullable = false, updatable = false, length = 500)
    private String storageKey;

    @Column(name = "uploaded_at", nullable = false, updatable = false)
    private Instant uploadedAt;

    /** Constructor sin argumentos requerido por JPA. No usar directamente. */
    protected Attachment() {
        // requerido por JPA
    }

    /**
     * Crea los metadatos de un adjunto. El {@code id} y {@code uploadedAt} se asignan al persistirlo.
     *
     * @param orderId     id de la orden en order-service
     * @param kind        tipo de adjunto
     * @param fileName    nombre original del archivo, tal como lo envió el cliente
     * @param contentType tipo de contenido detectado
     * @param size        tamaño en bytes
     * @param storageKey  clave con la que se guardó el archivo en disco
     */
    public Attachment(UUID orderId, AttachmentKind kind, String fileName, String contentType,
                      long size, String storageKey) {
        this.orderId = orderId;
        this.kind = kind;
        this.fileName = fileName;
        this.contentType = contentType;
        this.size = size;
        this.storageKey = storageKey;
    }

    @PrePersist
    void onCreate() {
        // PostgreSQL guarda microsegundos: truncar evita que el valor en memoria difiera del leído de la base.
        this.uploadedAt = Instant.now().truncatedTo(ChronoUnit.MICROS);
    }

    /** @return el identificador del adjunto, o {@code null} si aún no se ha persistido */
    public UUID getId() {
        return id;
    }

    /** @return el id de la orden en order-service */
    public UUID getOrderId() {
        return orderId;
    }

    /** @return el tipo de adjunto */
    public AttachmentKind getKind() {
        return kind;
    }

    /** @return el nombre original del archivo */
    public String getFileName() {
        return fileName;
    }

    /** @return el tipo de contenido del archivo */
    public String getContentType() {
        return contentType;
    }

    /** @return el tamaño del archivo en bytes */
    public long getSize() {
        return size;
    }

    /** @return la clave con la que se guardó el archivo en disco */
    public String getStorageKey() {
        return storageKey;
    }

    /** @return cuándo se subió el archivo (UTC) */
    public Instant getUploadedAt() {
        return uploadedAt;
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) return true;
        if (!(o instanceof Attachment other)) return false;
        return id != null && Objects.equals(id, other.id);
    }

    @Override
    public int hashCode() {
        return getClass().hashCode();
    }
}
