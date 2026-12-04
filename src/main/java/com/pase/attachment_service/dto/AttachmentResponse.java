package com.pase.attachment_service.dto;

import com.pase.attachment_service.entity.AttachmentKind;
import io.swagger.v3.oas.annotations.media.Schema;

import java.time.Instant;
import java.util.UUID;

/**
 * Metadatos de un adjunto que se devuelven al cliente. La clave de almacenamiento no se expone:
 * es un detalle interno del disco.
 *
 * @param id          identificador único del adjunto
 * @param orderId     orden a la que pertenece
 * @param kind        tipo de adjunto
 * @param fileName    nombre original del archivo
 * @param contentType tipo de contenido del archivo
 * @param size        tamaño en bytes
 * @param uploadedAt  cuándo se subió (UTC)
 */
@Schema(description = "Un archivo adjunto a una orden")
public record AttachmentResponse(
        UUID id,
        UUID orderId,
        AttachmentKind kind,
        String fileName,
        String contentType,
        long size,
        Instant uploadedAt) {
}
