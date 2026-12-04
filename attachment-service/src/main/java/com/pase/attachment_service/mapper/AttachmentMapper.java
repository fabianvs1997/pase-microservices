package com.pase.attachment_service.mapper;

import com.pase.attachment_service.dto.AttachmentResponse;
import com.pase.attachment_service.entity.Attachment;
import org.mapstruct.Mapper;

/**
 * Conversión de la entidad {@link Attachment} a sus DTOs. MapStruct genera la implementación
 * en tiempo de compilación como un bean de Spring.
 */
@Mapper(componentModel = "spring")
public interface AttachmentMapper {

    /**
     * Convierte una entidad en la respuesta que se envía al cliente, sin la clave de almacenamiento.
     *
     * @param attachment entidad de origen
     * @return el DTO de respuesta, o {@code null} si {@code attachment} es {@code null}
     */
    AttachmentResponse toResponse(Attachment attachment);
}
