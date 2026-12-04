package com.pase.attachment_service.repository;

import com.pase.attachment_service.entity.Attachment;
import com.pase.attachment_service.entity.AttachmentKind;
import com.pase.attachment_service.support.PostgresContainerConfig;
import jakarta.persistence.EntityManager;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.boot.jdbc.test.autoconfigure.AutoConfigureTestDatabase;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.ActiveProfiles;

import java.util.Comparator;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Tests de {@link AttachmentRepository} contra un PostgreSQL real con las migraciones de Flyway aplicadas.
 */
@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Import(PostgresContainerConfig.class)
@ActiveProfiles("test")
class AttachmentRepositoryTest {

    @Autowired
    private AttachmentRepository attachmentRepository;

    @Autowired
    private EntityManager entityManager;

    /** Vacía la tabla antes de cada test para que no dependan entre sí. */
    @BeforeEach
    void cleanUp() {
        attachmentRepository.deleteAll();
    }

    /** Un adjunto nuevo se guarda con UUID, fecha de subida y todos sus metadatos. */
    @Test
    void savesNewAttachmentWithMetadata() {
        UUID orderId = UUID.randomUUID();
        Attachment saved = attachmentRepository.saveAndFlush(
                new Attachment(orderId, AttachmentKind.DOCUMENT, "guía.pdf", "application/pdf", 1234, "a.pdf"));
        entityManager.clear();

        Attachment found = attachmentRepository.findById(saved.getId()).orElseThrow();
        assertThat(found.getId()).isNotNull();
        assertThat(found.getOrderId()).isEqualTo(orderId);
        assertThat(found.getKind()).isEqualTo(AttachmentKind.DOCUMENT);
        assertThat(found.getFileName()).isEqualTo("guía.pdf");
        assertThat(found.getContentType()).isEqualTo("application/pdf");
        assertThat(found.getSize()).isEqualTo(1234);
        assertThat(found.getStorageKey()).isEqualTo("a.pdf");
        assertThat(found.getUploadedAt()).isNotNull().isEqualTo(saved.getUploadedAt());
    }

    /** El listado devuelve solo los adjuntos de la orden pedida, ordenados por fecha de subida. */
    @Test
    void findsAttachmentsOfOneOrderSortedByUploadDate() {
        UUID orderId = UUID.randomUUID();
        Attachment first = attachmentRepository.saveAndFlush(image(orderId, "1.png"));
        Attachment second = attachmentRepository.saveAndFlush(image(orderId, "2.png"));
        attachmentRepository.saveAndFlush(image(UUID.randomUUID(), "otra.png"));

        List<Attachment> found = attachmentRepository.findByOrderIdOrderByUploadedAtAsc(orderId);

        assertThat(found).containsExactlyInAnyOrder(first, second)
                .isSortedAccordingTo(Comparator.comparing(Attachment::getUploadedAt));
    }

    /** Un adjunto solo se encuentra a través de su propia orden. */
    @Test
    void findByIdAndOrderIdIgnoresAttachmentsOfOtherOrders() {
        UUID orderId = UUID.randomUUID();
        Attachment saved = attachmentRepository.saveAndFlush(image(orderId, "1.png"));

        assertThat(attachmentRepository.findByIdAndOrderId(saved.getId(), orderId)).contains(saved);
        assertThat(attachmentRepository.findByIdAndOrderId(saved.getId(), UUID.randomUUID())).isEmpty();
    }

    private static Attachment image(UUID orderId, String storageKey) {
        return new Attachment(orderId, AttachmentKind.IMAGE, "foto.png", "image/png", 10, storageKey);
    }
}
