package com.pase.attachment_service.controller;

import com.pase.attachment_service.dto.AttachmentDownload;
import com.pase.attachment_service.dto.AttachmentResponse;
import com.pase.attachment_service.entity.AttachmentKind;
import com.pase.attachment_service.service.AttachmentService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.core.io.Resource;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.servlet.support.ServletUriComponentsBuilder;

import java.net.URI;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.UUID;
import java.util.regex.Pattern;

/**
 * API REST de los archivos adjuntos a una orden, publicada en {@code /api/v1/orders/{orderId}/attachments}.
 *
 * <p>Solo traduce HTTP a llamadas a {@link AttachmentService}; los errores los convierte en
 * {@code application/problem+json} el {@link com.pase.attachment_service.exception.GlobalExceptionHandler}.
 */
@RestController
@RequestMapping("/api/v1/orders/{orderId}/attachments")
@Tag(name = "Adjuntos", description = "Documentos PDF e imágenes PNG/JPEG de la asignación de una orden")
@ApiResponse(responseCode = "401", description = "Token ausente, inválido o caducado", content = @Content(mediaType = "application/problem+json", schema = @Schema(implementation = ProblemDetail.class)))
@ApiResponse(responseCode = "503", description = "ORDER_SERVICE_UNAVAILABLE", content = @Content(mediaType = "application/problem+json", schema = @Schema(implementation = ProblemDetail.class)))
public class AttachmentController {

    /** Todo lo que no sea ASCII imprimible, más comillas y barra invertida, que romperían el valor entre comillas. */
    private static final Pattern NON_PRINTABLE_ASCII = Pattern.compile("[^\\x20-\\x7E]|[\"\\\\]");

    private final AttachmentService attachmentService;

    /** @param attachmentService subida, listado y descarga de adjuntos */
    public AttachmentController(AttachmentService attachmentService) {
        this.attachmentService = attachmentService;
    }

    /**
     * Sube un archivo a una orden con conductor asignado.
     *
     * @param orderId id de la orden
     * @param kind    {@code DOCUMENT} (PDF) o {@code IMAGE} (PNG o JPEG)
     * @param file    el archivo, en la parte {@code file} del multipart
     * @return 201 con los metadatos y la cabecera {@code Location} apuntando a la descarga
     */
    @Operation(summary = "Subir un archivo",
            description = "kind=DOCUMENT admite PDF; kind=IMAGE admite PNG o JPEG. Máximo 5 MB. Se comprueba el "
                    + "contenido real del archivo, no solo su extensión. La orden debe tener conductor asignado.")
    @ApiResponse(responseCode = "201", description = "Archivo guardado; la cabecera Location es la URL de descarga")
    @ApiResponse(responseCode = "400", description = "INVALID_FILE (vacío, de otro tipo, contenido que no coincide o mayor de 5 MB) o parámetros no válidos", content = @Content(mediaType = "application/problem+json", schema = @Schema(implementation = ProblemDetail.class)))
    @ApiResponse(responseCode = "404", description = "ORDER_NOT_FOUND", content = @Content(mediaType = "application/problem+json", schema = @Schema(implementation = ProblemDetail.class)))
    @ApiResponse(responseCode = "409", description = "ORDER_NOT_ASSIGNED: la orden no tiene conductor", content = @Content(mediaType = "application/problem+json", schema = @Schema(implementation = ProblemDetail.class)))
    @PostMapping(consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ResponseEntity<AttachmentResponse> upload(@PathVariable UUID orderId,
                                                     @RequestParam AttachmentKind kind,
                                                     @RequestPart("file") MultipartFile file) {
        AttachmentResponse created = attachmentService.upload(orderId, kind, file);
        URI location = ServletUriComponentsBuilder.fromCurrentRequestUri()
                .path("/{id}/download").buildAndExpand(created.id()).toUri();
        return ResponseEntity.created(location).body(created);
    }

    /**
     * @param orderId id de la orden
     * @return los adjuntos de la orden, del más antiguo al más reciente
     */
    @Operation(summary = "Listar los archivos de una orden")
    @ApiResponse(responseCode = "200", description = "Archivos, del más antiguo al más reciente")
    @ApiResponse(responseCode = "404", description = "ORDER_NOT_FOUND", content = @Content(mediaType = "application/problem+json", schema = @Schema(implementation = ProblemDetail.class)))
    @GetMapping
    public List<AttachmentResponse> list(@PathVariable UUID orderId) {
        return attachmentService.listByOrder(orderId);
    }

    /**
     * Devuelve el archivo como descarga, con su tipo, tamaño y nombre original.
     *
     * @param orderId      id de la orden
     * @param attachmentId id del adjunto
     * @return el contenido del archivo
     */
    @Operation(summary = "Descargar un archivo")
    @ApiResponse(responseCode = "200", description = "Contenido del archivo", content = @Content(mediaType = "application/octet-stream"))
    @ApiResponse(responseCode = "404", description = "ATTACHMENT_NOT_FOUND: no existe o es de otra orden", content = @Content(mediaType = "application/problem+json", schema = @Schema(implementation = ProblemDetail.class)))
    @GetMapping("/{attachmentId}/download")
    public ResponseEntity<Resource> download(@PathVariable UUID orderId, @PathVariable UUID attachmentId) {
        AttachmentDownload download = attachmentService.download(orderId, attachmentId);
        return ResponseEntity.ok()
                .contentType(MediaType.parseMediaType(download.contentType()))
                .contentLength(download.size())
                .header(HttpHeaders.CONTENT_DISPOSITION, contentDisposition(download.fileName()))
                .header("X-Content-Type-Options", "nosniff")
                .body(download.resource());
    }

    /**
     * {@code attachment; filename="respaldo-ascii"; filename*=UTF-8''nombre-codificado}. Los clientes antiguos
     * usan el nombre ASCII; los navegadores modernos y curl usan {@code filename*} (RFC 5987) con el nombre real.
     */
    static String contentDisposition(String fileName) {
        String asciiFallback = NON_PRINTABLE_ASCII.matcher(fileName).replaceAll("_");
        String encoded = URLEncoder.encode(fileName, StandardCharsets.UTF_8).replace("+", "%20");
        return "attachment; filename=\"" + asciiFallback + "\"; filename*=UTF-8''" + encoded;
    }
}
