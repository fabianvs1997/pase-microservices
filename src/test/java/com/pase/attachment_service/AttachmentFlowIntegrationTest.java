package com.pase.attachment_service;

import com.jayway.jsonpath.JsonPath;
import com.pase.attachment_service.client.OrderClient;
import com.pase.attachment_service.client.OrderInfo;
import com.pase.attachment_service.support.PostgresContainerConfig;
import com.pase.attachment_service.support.TestTokens;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.context.annotation.Import;
import org.springframework.core.io.ByteArrayResource;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.util.LinkedMultiValueMap;
import org.springframework.web.client.RestClient;

import java.util.Arrays;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.when;

/**
 * Flujo de punta a punta con un servidor Tomcat real (el límite de tamaño del multipart solo lo aplica el
 * servidor), PostgreSQL real y almacenamiento en disco. order-service está simulado.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@Import(PostgresContainerConfig.class)
@ActiveProfiles("test")
class AttachmentFlowIntegrationTest {

    private static final UUID ORDER_ID = UUID.randomUUID();
    private static final UUID UNASSIGNED_ORDER_ID = UUID.randomUUID();
    private static final int MAX_BYTES = 5 * 1024 * 1024;

    @LocalServerPort
    private int port;

    @MockitoBean
    private OrderClient orderClient;

    private RestClient client;

    @BeforeEach
    void setUp() {
        when(orderClient.findById(ORDER_ID))
                .thenReturn(Optional.of(new OrderInfo(ORDER_ID, "IN_TRANSIT", UUID.randomUUID())));
        when(orderClient.findById(UNASSIGNED_ORDER_ID))
                .thenReturn(Optional.of(new OrderInfo(UNASSIGNED_ORDER_ID, "CREATED", null)));
        client = RestClient.builder()
                .baseUrl("http://localhost:" + port + "/api/v1/orders")
                .requestFactory(new JdkClientHttpRequestFactory())
                .defaultHeader(HttpHeaders.AUTHORIZATION, "Bearer " + TestTokens.valid("operador@example.com", "USER"))
                .defaultStatusHandler(status -> true, (request, response) -> { })
                .build();
    }

    /** Subir (201) → listar (lo incluye) → descargar (mismos bytes y nombre). */
    @Test
    void uploadListAndDownload() {
        byte[] pdf = pdf(1024);

        ResponseEntity<String> created = upload(ORDER_ID, "DOCUMENT", "guía.pdf", pdf);
        assertThat(created.getStatusCode().value()).isEqualTo(201);
        String id = JsonPath.read(created.getBody(), "$.id");
        assertThat(created.getHeaders().getLocation()).hasToString(
                "http://localhost:" + port + "/api/v1/orders/" + ORDER_ID + "/attachments/" + id + "/download");

        ResponseEntity<String> list = client.get().uri("/{orderId}/attachments", ORDER_ID).retrieve().toEntity(String.class);
        assertThat(list.getStatusCode().value()).isEqualTo(200);
        assertThat(JsonPath.<java.util.List<String>>read(list.getBody(), "$[*].id")).contains(id);

        ResponseEntity<byte[]> download = client.get().uri(created.getHeaders().getLocation())
                .retrieve().toEntity(byte[].class);
        assertThat(download.getStatusCode().value()).isEqualTo(200);
        assertThat(download.getBody()).isEqualTo(pdf);
        assertThat(download.getHeaders().getContentType()).isEqualTo(MediaType.APPLICATION_PDF);
        assertThat(download.getHeaders().getContentDisposition().getFilename()).isEqualTo("guía.pdf");
    }

    /** Un archivo de exactamente 5 MB se admite. */
    @Test
    void fileOfExactlyMaxSizeIsAccepted() {
        assertThat(upload(ORDER_ID, "DOCUMENT", "grande.pdf", pdf(MAX_BYTES)).getStatusCode().value()).isEqualTo(201);
    }

    /** Un byte más que 5 MB es 400 INVALID_FILE en problem+json. */
    @Test
    void fileOverMaxSizeIsInvalid() {
        ResponseEntity<String> response = upload(ORDER_ID, "DOCUMENT", "enorme.pdf", pdf(MAX_BYTES + 1));

        assertThat(response.getStatusCode().value()).isEqualTo(400);
        assertThat(response.getHeaders().getContentType()).isEqualTo(MediaType.APPLICATION_PROBLEM_JSON);
        assertThat(JsonPath.<String>read(response.getBody(), "$.code")).isEqualTo("INVALID_FILE");
        assertThat(JsonPath.<String>read(response.getBody(), "$.instance"))
                .isEqualTo("/api/v1/orders/" + ORDER_ID + "/attachments");
    }

    /** A una orden sin conductor no se le pueden subir archivos: 409. */
    @Test
    void orderWithoutDriverIsConflict() {
        ResponseEntity<String> response = upload(UNASSIGNED_ORDER_ID, "DOCUMENT", "guia.pdf", pdf(10));

        assertThat(response.getStatusCode().value()).isEqualTo(409);
        assertThat(JsonPath.<String>read(response.getBody(), "$.code")).isEqualTo("ORDER_NOT_ASSIGNED");
    }

    /** Un adjunto no se puede descargar a través de otra orden. */
    @Test
    void attachmentIsNotReachableThroughAnotherOrder() {
        String id = JsonPath.read(upload(ORDER_ID, "DOCUMENT", "guia.pdf", pdf(10)).getBody(), "$.id");

        ResponseEntity<String> response = client.get()
                .uri("/{orderId}/attachments/{id}/download", UNASSIGNED_ORDER_ID, id)
                .retrieve().toEntity(String.class);

        assertThat(response.getStatusCode().value()).isEqualTo(404);
        assertThat(JsonPath.<String>read(response.getBody(), "$.code")).isEqualTo("ATTACHMENT_NOT_FOUND");
    }

    private ResponseEntity<String> upload(UUID orderId, String kind, String fileName, byte[] content) {
        HttpHeaders partHeaders = new HttpHeaders();
        partHeaders.setContentType(MediaType.APPLICATION_PDF);
        ByteArrayResource file = new ByteArrayResource(content) {
            @Override
            public String getFilename() {
                return fileName;
            }
        };
        LinkedMultiValueMap<String, Object> body = new LinkedMultiValueMap<>();
        body.add("file", new HttpEntity<>(file, partHeaders));
        return client.post().uri("/{orderId}/attachments?kind={kind}", orderId, kind)
                .contentType(MediaType.MULTIPART_FORM_DATA)
                .body(body)
                .retrieve().toEntity(String.class);
    }

    /** Un PDF de {@code size} bytes: cabecera {@code %PDF-} y relleno. */
    private static byte[] pdf(int size) {
        byte[] content = new byte[size];
        Arrays.fill(content, (byte) ' ');
        System.arraycopy("%PDF-1.7".getBytes(), 0, content, 0, Math.min(8, size));
        return content;
    }
}
