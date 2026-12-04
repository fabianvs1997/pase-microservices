package com.pase.attachment_service.mapper;

import com.pase.attachment_service.dto.AttachmentResponse;
import com.pase.attachment_service.entity.Attachment;
import com.pase.attachment_service.entity.AttachmentKind;
import org.junit.jupiter.api.Test;
import org.mapstruct.factory.Mappers;
import org.springframework.test.util.ReflectionTestUtils;

import java.time.Instant;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Tests unitarios de {@link AttachmentMapper}, sin contexto de Spring.
 */
class AttachmentMapperTest {

    private final AttachmentMapper mapper = Mappers.getMapper(AttachmentMapper.class);

    /** La entidad se convierte en el DTO con todos sus metadatos, sin la clave de almacenamiento. */
    @Test
    void mapsAttachmentToResponse() {
        UUID id = UUID.randomUUID();
        UUID orderId = UUID.randomUUID();
        Instant uploadedAt = Instant.parse("2026-12-01T10:00:00Z");
        Attachment attachment = new Attachment(orderId, AttachmentKind.IMAGE, "foto.png", "image/png",
                2048L, "clave-interna.png");
        ReflectionTestUtils.setField(attachment, "id", id);
        ReflectionTestUtils.setField(attachment, "uploadedAt", uploadedAt);

        assertThat(mapper.toResponse(attachment)).isEqualTo(new AttachmentResponse(
                id, orderId, AttachmentKind.IMAGE, "foto.png", "image/png", 2048L, uploadedAt));
    }

    /** Una entrada {@code null} produce {@code null}. */
    @Test
    void nullInputMapsToNull() {
        assertThat(mapper.toResponse(null)).isNull();
    }
}
