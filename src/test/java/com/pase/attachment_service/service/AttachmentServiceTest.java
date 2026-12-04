package com.pase.attachment_service.service;

import com.pase.attachment_service.client.OrderClient;
import com.pase.attachment_service.client.OrderInfo;
import com.pase.attachment_service.config.StorageProperties;
import com.pase.attachment_service.dto.AttachmentDownload;
import com.pase.attachment_service.dto.AttachmentResponse;
import com.pase.attachment_service.entity.Attachment;
import com.pase.attachment_service.entity.AttachmentKind;
import com.pase.attachment_service.exception.ConflictException;
import com.pase.attachment_service.exception.FileValidationException;
import com.pase.attachment_service.exception.ResourceNotFoundException;
import com.pase.attachment_service.mapper.AttachmentMapper;
import com.pase.attachment_service.repository.AttachmentRepository;
import com.pase.attachment_service.storage.LocalFileStorage;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.api.io.TempDir;
import org.mapstruct.factory.Mappers;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.util.ReflectionTestUtils;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/**
 * Tests unitarios de {@link AttachmentService}: order-service y el repositorio simulados, y almacenamiento real
 * en una carpeta temporal para comprobar qué queda en disco.
 */
@ExtendWith(MockitoExtension.class)
class AttachmentServiceTest {

    private static final UUID ORDER_ID = UUID.randomUUID();
    private static final UUID DRIVER_ID = UUID.randomUUID();

    static final byte[] PDF = {0x25, 0x50, 0x44, 0x46, 0x2D, 0x31, 0x2E, 0x37, 0x0A};
    static final byte[] PNG = {(byte) 0x89, 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A, 0x00};
    static final byte[] EXE = {0x4D, 0x5A, (byte) 0x90, 0x00, 0x03, 0x00, 0x00, 0x00, 0x04};

    @TempDir
    Path root;

    @Mock
    private OrderClient orderClient;

    @Mock
    private AttachmentRepository attachmentRepository;

    private AttachmentService service;

    @BeforeEach
    void setUp() {
        service = new AttachmentService(orderClient, attachmentRepository,
                new LocalFileStorage(new StorageProperties(root.toString())), Mappers.getMapper(AttachmentMapper.class));
    }

    // ---- upload ----

    /** Orden inexistente: 404 ORDER_NOT_FOUND y nada en disco. */
    @Test
    void uploadToMissingOrderIsNotFound() throws IOException {
        when(orderClient.findById(ORDER_ID)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.upload(ORDER_ID, AttachmentKind.DOCUMENT, pdf("guia.pdf")))
                .isInstanceOf(ResourceNotFoundException.class)
                .extracting("code").isEqualTo("ORDER_NOT_FOUND");
        assertThat(filesOnDisk()).isEmpty();
    }

    /** Orden sin conductor: 409 ORDER_NOT_ASSIGNED, aunque el archivo sea válido. */
    @Test
    void uploadToOrderWithoutDriverIsConflict() throws IOException {
        when(orderClient.findById(ORDER_ID)).thenReturn(Optional.of(new OrderInfo(ORDER_ID, "CREATED", null)));

        assertThatThrownBy(() -> service.upload(ORDER_ID, AttachmentKind.DOCUMENT, pdf("guia.pdf")))
                .isInstanceOf(ConflictException.class)
                .extracting("code").isEqualTo(ConflictException.ORDER_NOT_ASSIGNED);
        assertThat(filesOnDisk()).isEmpty();
        verifyNoInteractions(attachmentRepository);
    }

    /** Las órdenes entregadas o canceladas también admiten adjuntos si tienen conductor. */
    @Test
    void uploadIsNotBlockedByOrderStatus() {
        orderWithDriver("CANCELLED");
        savesWithId();

        assertThat(service.upload(ORDER_ID, AttachmentKind.DOCUMENT, pdf("guia.pdf"))).isNotNull();
    }

    /** Un PDF válido se guarda en disco con el tipo detectado y sus metadatos se persisten. */
    @Test
    void validUploadStoresFileAndMetadata() throws IOException {
        orderWithDriver("IN_TRANSIT");
        savesWithId();

        AttachmentResponse response = service.upload(ORDER_ID, AttachmentKind.DOCUMENT, pdf("C:\\docs\\guía.pdf"));

        ArgumentCaptor<Attachment> saved = ArgumentCaptor.forClass(Attachment.class);
        verify(attachmentRepository).saveAndFlush(saved.capture());
        assertThat(saved.getValue().getOrderId()).isEqualTo(ORDER_ID);
        assertThat(saved.getValue().getStorageKey()).endsWith(".pdf");
        assertThat(Files.readAllBytes(root.resolve(saved.getValue().getStorageKey()))).isEqualTo(PDF);
        assertThat(response.orderId()).isEqualTo(ORDER_ID);
        assertThat(response.kind()).isEqualTo(AttachmentKind.DOCUMENT);
        assertThat(response.fileName()).isEqualTo("guía.pdf");
        assertThat(response.contentType()).isEqualTo("application/pdf");
        assertThat(response.size()).isEqualTo(PDF.length);
    }

    /** Un tipo declarado genérico se acepta: decide la firma del archivo. */
    @Test
    void genericDeclaredTypeIsAcceptedWhenSignatureMatches() {
        orderWithDriver("IN_TRANSIT");
        savesWithId();

        AttachmentResponse response = service.upload(ORDER_ID, AttachmentKind.IMAGE,
                new MockMultipartFile("file", "foto.png", "application/octet-stream", PNG));

        assertThat(response.contentType()).isEqualTo("image/png");
    }

    /** Archivo vacío: 400 INVALID_FILE. */
    @Test
    void emptyFileIsInvalid() throws IOException {
        assertInvalid(AttachmentKind.DOCUMENT, new MockMultipartFile("file", "guia.pdf", "application/pdf", new byte[0]));
    }

    /** Extensión que no corresponde al tipo de adjunto: 400 INVALID_FILE. */
    @Test
    void extensionNotAllowedForKindIsInvalid() throws IOException {
        assertInvalid(AttachmentKind.DOCUMENT, new MockMultipartFile("file", "foto.png", "image/png", PNG));
    }

    /** Tipo declarado que no corresponde al tipo de adjunto: 400 INVALID_FILE. */
    @Test
    void declaredTypeNotAllowedForKindIsInvalid() throws IOException {
        assertInvalid(AttachmentKind.DOCUMENT, new MockMultipartFile("file", "guia.pdf", "text/plain", PDF));
    }

    /** Un ejecutable renombrado a .pdf se rechaza por su firma, aunque diga ser application/pdf. */
    @Test
    void spoofedContentIsInvalid() throws IOException {
        assertInvalid(AttachmentKind.DOCUMENT, new MockMultipartFile("file", "guia.pdf", "application/pdf", EXE));
    }

    /** Un PNG real subido como DOCUMENT se rechaza aunque se llame .pdf. */
    @Test
    void signatureOfAnotherKindIsInvalid() throws IOException {
        assertInvalid(AttachmentKind.DOCUMENT, new MockMultipartFile("file", "guia.pdf", "application/pdf", PNG));
    }

    /** Si fallan los metadatos, el archivo ya guardado se borra y el error se propaga. */
    @Test
    void failedMetadataSaveDeletesStoredFile() throws IOException {
        orderWithDriver("IN_TRANSIT");
        when(attachmentRepository.saveAndFlush(any())).thenThrow(new DataIntegrityViolationException("fallo"));

        assertThatThrownBy(() -> service.upload(ORDER_ID, AttachmentKind.DOCUMENT, pdf("guia.pdf")))
                .isInstanceOf(DataIntegrityViolationException.class);
        assertThat(filesOnDisk()).isEmpty();
    }

    // ---- listByOrder ----

    /** El listado de una orden inexistente es 404, no una lista vacía. */
    @Test
    void listOfMissingOrderIsNotFound() {
        when(orderClient.findById(ORDER_ID)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.listByOrder(ORDER_ID))
                .isInstanceOf(ResourceNotFoundException.class)
                .extracting("code").isEqualTo("ORDER_NOT_FOUND");
        verifyNoInteractions(attachmentRepository);
    }

    /** El listado devuelve los adjuntos de la orden en el orden del repositorio, aunque no tenga conductor. */
    @Test
    void listReturnsAttachmentsOfOrder() {
        when(orderClient.findById(ORDER_ID)).thenReturn(Optional.of(new OrderInfo(ORDER_ID, "CREATED", null)));
        Attachment first = persisted("a.pdf");
        Attachment second = persisted("b.pdf");
        when(attachmentRepository.findByOrderIdOrderByUploadedAtAsc(ORDER_ID)).thenReturn(List.of(first, second));

        assertThat(service.listByOrder(ORDER_ID)).extracting(AttachmentResponse::id)
                .containsExactly(first.getId(), second.getId());
    }

    // ---- download ----

    /** La descarga devuelve el archivo con su nombre, tipo y tamaño, sin consultar order-service. */
    @Test
    void downloadReturnsStoredFile() throws IOException {
        orderWithDriver("IN_TRANSIT");
        savesWithId();
        service.upload(ORDER_ID, AttachmentKind.DOCUMENT, pdf("guia.pdf"));
        ArgumentCaptor<Attachment> saved = ArgumentCaptor.forClass(Attachment.class);
        verify(attachmentRepository).saveAndFlush(saved.capture());
        Attachment attachment = saved.getValue();
        when(attachmentRepository.findByIdAndOrderId(attachment.getId(), ORDER_ID)).thenReturn(Optional.of(attachment));

        AttachmentDownload download = service.download(ORDER_ID, attachment.getId());

        assertThat(download.resource().getContentAsByteArray()).isEqualTo(PDF);
        assertThat(download.fileName()).isEqualTo("guia.pdf");
        assertThat(download.contentType()).isEqualTo("application/pdf");
        assertThat(download.size()).isEqualTo(PDF.length);
    }

    /** Un adjunto inexistente o de otra orden es 404 ATTACHMENT_NOT_FOUND, sin consultar order-service. */
    @Test
    void downloadOfUnknownAttachmentIsNotFound() {
        UUID attachmentId = UUID.randomUUID();
        when(attachmentRepository.findByIdAndOrderId(attachmentId, ORDER_ID)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.download(ORDER_ID, attachmentId))
                .isInstanceOf(ResourceNotFoundException.class)
                .extracting("code").isEqualTo("ATTACHMENT_NOT_FOUND");
        verifyNoInteractions(orderClient);
    }

    // ---- sanitizeFileName ----

    /** Del nombre del cliente solo queda el último segmento, sin espacios alrededor. */
    @Test
    void fileNameKeepsOnlyLastPathSegment() {
        assertThat(AttachmentService.sanitizeFileName("../../etc/guia.pdf")).isEqualTo("guia.pdf");
        assertThat(AttachmentService.sanitizeFileName("C:\\Users\\ana\\foto.png ")).isEqualTo("foto.png");
    }

    /** Un nombre demasiado largo se recorta por el principio para conservar la extensión. */
    @Test
    void longFileNameIsTruncatedKeepingExtension() {
        String name = AttachmentService.sanitizeFileName("a".repeat(300) + ".pdf");

        assertThat(name).hasSize(AttachmentService.MAX_FILE_NAME_LENGTH).endsWith(".pdf");
    }

    /** Sin nombre, en blanco, o que solo es un directorio: 400 INVALID_FILE. */
    @Test
    void missingOrInvalidFileNameIsRejected() {
        Stream.of(null, " ", "carpeta/", "..").forEach(name ->
                assertThatThrownBy(() -> AttachmentService.sanitizeFileName(name))
                        .as("nombre %s", name)
                        .isInstanceOf(FileValidationException.class));
    }

    // ---- utilidades ----

    private void assertInvalid(AttachmentKind kind, MockMultipartFile file) throws IOException {
        orderWithDriver("IN_TRANSIT");

        assertThatThrownBy(() -> service.upload(ORDER_ID, kind, file))
                .isInstanceOf(FileValidationException.class)
                .extracting("code").isEqualTo(FileValidationException.CODE);
        assertThat(filesOnDisk()).isEmpty();
        verify(attachmentRepository, never()).saveAndFlush(any());
    }

    private void orderWithDriver(String status) {
        when(orderClient.findById(ORDER_ID)).thenReturn(Optional.of(new OrderInfo(ORDER_ID, status, DRIVER_ID)));
    }

    /** El repositorio simulado asigna id y fecha, como haría al persistir. */
    private void savesWithId() {
        when(attachmentRepository.saveAndFlush(any())).thenAnswer(invocation -> {
            Attachment attachment = invocation.getArgument(0);
            ReflectionTestUtils.setField(attachment, "id", UUID.randomUUID());
            ReflectionTestUtils.setField(attachment, "uploadedAt", Instant.now());
            return attachment;
        });
    }

    private static Attachment persisted(String storageKey) {
        Attachment attachment = new Attachment(ORDER_ID, AttachmentKind.DOCUMENT, "guia.pdf", "application/pdf",
                PDF.length, storageKey);
        ReflectionTestUtils.setField(attachment, "id", UUID.randomUUID());
        ReflectionTestUtils.setField(attachment, "uploadedAt", Instant.now());
        return attachment;
    }

    private static MockMultipartFile pdf(String name) {
        return new MockMultipartFile("file", name, "application/pdf", PDF);
    }

    private List<Path> filesOnDisk() throws IOException {
        try (Stream<Path> files = Files.list(root)) {
            return files.toList();
        }
    }
}
