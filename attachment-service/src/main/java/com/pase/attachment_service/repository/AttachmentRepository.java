package com.pase.attachment_service.repository;

import com.pase.attachment_service.entity.Attachment;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * Acceso a datos de la entidad {@link Attachment} mediante Spring Data JPA.
 */
@Repository
public interface AttachmentRepository extends JpaRepository<Attachment, UUID> {

    /**
     * @param orderId id de la orden
     * @return los adjuntos de la orden, del más antiguo al más reciente
     */
    List<Attachment> findByOrderIdOrderByUploadedAtAsc(UUID orderId);

    /**
     * Busca un adjunto solo si pertenece a la orden indicada, para que no se pueda descargar
     * un adjunto a través de otra orden.
     *
     * @param id      id del adjunto
     * @param orderId id de la orden
     * @return el adjunto, o vacío si no existe o es de otra orden
     */
    Optional<Attachment> findByIdAndOrderId(UUID id, UUID orderId);
}
