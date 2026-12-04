package com.pase.attachment_service.controller;

import com.pase.attachment_service.dto.AttachmentDownload;
import com.pase.attachment_service.dto.AttachmentResponse;
import com.pase.attachment_service.entity.AttachmentKind;
import com.pase.attachment_service.exception.ConflictException;
import com.pase.attachment_service.exception.FileValidationException;
import com.pase.attachment_service.exception.OrderServiceUnavailableException;
import com.pase.attachment_service.exception.ResourceNotFoundException;
import com.pase.attachment_service.service.AttachmentService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.core.io.ByteArrayResource;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Tests de la capa web de {@link AttachmentController} con MockMvc: el servicio está simulado y los filtros
 * desactivados, así que se prueban el mapeo HTTP y el formato de los errores.
 */
@WebMvcTest(AttachmentController.class)
@AutoConfigureMockMvc(addFilters = false)
@ActiveProfiles("test")
class AttachmentControllerTest {

    private static final UUID ORDER_ID = UUID.fromString("11111111-2222-3333-4444-555555555555");
    private static final UUID ATTACHMENT_ID = UUID.fromString("3f1c2a9e-8b7d-4c6e-9a1b-2d3e4f5a6b7c");
    private static final String ATTACHMENTS = "/api/v1/orders/" + ORDER_ID + "/attachments";
    private static final Instant NOW = Instant.parse("2026-12-01T10:00:00Z");
    private static final MockMultipartFile FILE =
            new MockMultipartFile("file", "guia.pdf", "application/pdf", new byte[]{0x25, 0x50, 0x44, 0x46, 0x2D});

    @Autowired
    private MockMvc mvc;

    @MockitoBean
    private AttachmentService attachmentService;

    // ---- POST ----

    /** Una subida válida responde 201 con los metadatos y Location apuntando a la descarga, sin la query. */
    @Test
    void uploadReturns201WithDownloadLocation() throws Exception {
        when(attachmentService.upload(eq(ORDER_ID), eq(AttachmentKind.DOCUMENT), any())).thenReturn(response());

        upload("DOCUMENT")
                .andExpect(status().isCreated())
                .andExpect(header().string("Location",
                        "http://localhost" + ATTACHMENTS + "/" + ATTACHMENT_ID + "/download"))
                .andExpect(jsonPath("$.id").value(ATTACHMENT_ID.toString()))
                .andExpect(jsonPath("$.orderId").value(ORDER_ID.toString()))
                .andExpect(jsonPath("$.kind").value("DOCUMENT"))
                .andExpect(jsonPath("$.fileName").value("guía.pdf"))
                .andExpect(jsonPath("$.contentType").value("application/pdf"))
                .andExpect(jsonPath("$.size").value(5))
                .andExpect(jsonPath("$.uploadedAt").value("2026-12-01T10:00:00Z"))
                .andExpect(jsonPath("$.storageKey").doesNotExist());
    }

    /** Un {@code kind} desconocido es 400 INVALID_PARAMETER con los valores permitidos. */
    @Test
    void unknownKindReturns400() throws Exception {
        upload("VIDEO")
                .andExpect(status().isBadRequest())
                .andExpect(content().contentType(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.code").value("INVALID_PARAMETER"))
                .andExpect(jsonPath("$.detail").value(containsString("[DOCUMENT, IMAGE]")));
        verifyNoInteractions(attachmentService);
    }

    /** Sin {@code kind} o sin la parte {@code file}: 400. */
    @Test
    void missingKindOrFileReturns400() throws Exception {
        mvc.perform(multipart(ATTACHMENTS).file(FILE))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("BAD_REQUEST"));
        mvc.perform(multipart(ATTACHMENTS).param("kind", "DOCUMENT"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("BAD_REQUEST"));
        verifyNoInteractions(attachmentService);
    }

    /** Un id de orden que no es UUID es 400 INVALID_PARAMETER. */
    @Test
    void malformedOrderIdReturns400() throws Exception {
        mvc.perform(get("/api/v1/orders/no-es-uuid/attachments"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVALID_PARAMETER"));
    }

    /** Archivo no válido: 400 INVALID_FILE con el motivo. */
    @Test
    void invalidFileReturns400() throws Exception {
        when(attachmentService.upload(eq(ORDER_ID), any(), any()))
                .thenThrow(new FileValidationException("El archivo está vacío"));

        upload("DOCUMENT")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVALID_FILE"))
                .andExpect(jsonPath("$.type").value("urn:problem-type:transport-orders:invalid-file"))
                .andExpect(jsonPath("$.detail").value("El archivo está vacío"));
    }

    /** Orden sin conductor: 409 ORDER_NOT_ASSIGNED. */
    @Test
    void orderWithoutDriverReturns409() throws Exception {
        when(attachmentService.upload(eq(ORDER_ID), any(), any())).thenThrow(
                new ConflictException(ConflictException.ORDER_NOT_ASSIGNED, "sin conductor"));

        upload("DOCUMENT")
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("ORDER_NOT_ASSIGNED"));
    }

    /** order-service caído: 503 ORDER_SERVICE_UNAVAILABLE. */
    @Test
    void orderServiceDownReturns503() throws Exception {
        when(attachmentService.upload(eq(ORDER_ID), any(), any())).thenThrow(
                new OrderServiceUnavailableException("order-service no está disponible", new RuntimeException()));

        upload("DOCUMENT")
                .andExpect(status().isServiceUnavailable())
                .andExpect(jsonPath("$.code").value("ORDER_SERVICE_UNAVAILABLE"));
    }

    /** Un error no previsto responde 500 INTERNAL_ERROR sin detalles internos. */
    @Test
    void unexpectedErrorReturns500WithoutInternals() throws Exception {
        when(attachmentService.upload(eq(ORDER_ID), any(), any()))
                .thenThrow(new IllegalStateException("detalle interno secreto"));

        upload("DOCUMENT")
                .andExpect(status().isInternalServerError())
                .andExpect(jsonPath("$.code").value("INTERNAL_ERROR"))
                .andExpect(jsonPath("$.detail", not(containsString("secreto"))));
    }

    // ---- GET ----

    /** El listado devuelve los adjuntos de la orden. */
    @Test
    void listReturns200() throws Exception {
        when(attachmentService.listByOrder(ORDER_ID)).thenReturn(List.of(response()));

        mvc.perform(get(ATTACHMENTS))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].id").value(ATTACHMENT_ID.toString()));
    }

    /** El listado de una orden inexistente es 404 ORDER_NOT_FOUND. */
    @Test
    void listOfMissingOrderReturns404() throws Exception {
        when(attachmentService.listByOrder(ORDER_ID)).thenThrow(new ResourceNotFoundException("Order", ORDER_ID));

        mvc.perform(get(ATTACHMENTS))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("ORDER_NOT_FOUND"))
                .andExpect(jsonPath("$.instance").value(ATTACHMENTS));
    }

    // ---- GET download ----

    /** La descarga devuelve los bytes con tipo, tamaño, nombre original y nosniff. */
    @Test
    void downloadReturnsFileWithHeaders() throws Exception {
        byte[] bytes = {1, 2, 3};
        when(attachmentService.download(ORDER_ID, ATTACHMENT_ID)).thenReturn(
                new AttachmentDownload(new ByteArrayResource(bytes), "foto ñ.png", "image/png", bytes.length));

        mvc.perform(get(ATTACHMENTS + "/" + ATTACHMENT_ID + "/download"))
                .andExpect(status().isOk())
                .andExpect(content().contentType(MediaType.IMAGE_PNG))
                .andExpect(content().bytes(bytes))
                .andExpect(header().longValue("Content-Length", 3))
                .andExpect(header().string("Content-Disposition",
                        "attachment; filename=\"foto _.png\"; filename*=UTF-8''foto%20%C3%B1.png"))
                .andExpect(header().string("X-Content-Type-Options", "nosniff"));
    }

    /** Un adjunto inexistente o de otra orden es 404 ATTACHMENT_NOT_FOUND. */
    @Test
    void downloadOfMissingAttachmentReturns404() throws Exception {
        when(attachmentService.download(ORDER_ID, ATTACHMENT_ID))
                .thenThrow(new ResourceNotFoundException("Attachment", ATTACHMENT_ID));

        mvc.perform(get(ATTACHMENTS + "/" + ATTACHMENT_ID + "/download"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("ATTACHMENT_NOT_FOUND"));
    }

    /** Comillas y barras invertidas del nombre no rompen la cabecera. */
    @Test
    void contentDispositionEscapesUnsafeCharacters() {
        assertThat(AttachmentController.contentDisposition("a\"b\\c.pdf"))
                .isEqualTo("attachment; filename=\"a_b_c.pdf\"; filename*=UTF-8''a%22b%5Cc.pdf");
    }

    private ResultActions upload(String kind) throws Exception {
        return mvc.perform(multipart(ATTACHMENTS).file(FILE).param("kind", kind));
    }

    private static AttachmentResponse response() {
        return new AttachmentResponse(ATTACHMENT_ID, ORDER_ID, AttachmentKind.DOCUMENT, "guía.pdf",
                "application/pdf", 5, NOW);
    }
}
