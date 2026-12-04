package com.pase.attachment_service.service;

import com.pase.attachment_service.client.OrderClient;
import com.pase.attachment_service.client.OrderInfo;
import com.pase.attachment_service.dto.AttachmentDownload;
import com.pase.attachment_service.dto.AttachmentResponse;
import com.pase.attachment_service.entity.Attachment;
import com.pase.attachment_service.entity.AttachmentKind;
import com.pase.attachment_service.exception.ConflictException;
import com.pase.attachment_service.exception.FileStorageException;
import com.pase.attachment_service.exception.FileValidationException;
import com.pase.attachment_service.exception.OrderServiceUnavailableException;
import com.pase.attachment_service.exception.ResourceNotFoundException;
import com.pase.attachment_service.mapper.AttachmentMapper;
import com.pase.attachment_service.repository.AttachmentRepository;
import com.pase.attachment_service.storage.FileSignatures;
import com.pase.attachment_service.storage.FileStorage;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.io.InputStream;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

/**
 * Sube, lista y descarga los archivos adjuntos a una orden. Los bytes van al {@link FileStorage} y los
 * metadatos a la base de datos.
 *
 * <p>No hay transacción alrededor de los métodos a propósito: la llamada a order-service puede tardar
 * varios segundos y no debe tener una conexión de base de datos ocupada mientras tanto. El tamaño máximo
 * del archivo no se comprueba aquí: lo limita {@code spring.servlet.multipart.max-file-size} antes de
 * llegar al servicio.
 */
@Service
public class AttachmentService {

    private static final Logger log = LoggerFactory.getLogger(AttachmentService.class);
    /** Longitud de la columna {@code file_name}. */
    static final int MAX_FILE_NAME_LENGTH = 255;
    private static final String GENERIC_CONTENT_TYPE = "application/octet-stream";

    private final OrderClient orderClient;
    private final AttachmentRepository attachmentRepository;
    private final FileStorage fileStorage;
    private final AttachmentMapper attachmentMapper;

    /**
     * @param orderClient          consulta de órdenes en order-service
     * @param attachmentRepository acceso a datos de los adjuntos
     * @param fileStorage          almacenamiento de los archivos
     * @param attachmentMapper     conversión entre entidad y DTOs
     */
    public AttachmentService(OrderClient orderClient, AttachmentRepository attachmentRepository,
                             FileStorage fileStorage, AttachmentMapper attachmentMapper) {
        this.orderClient = orderClient;
        this.attachmentRepository = attachmentRepository;
        this.fileStorage = fileStorage;
        this.attachmentMapper = attachmentMapper;
    }

    /**
     * Comprueba, en este orden: que la orden existe, que tiene conductor asignado y que el archivo es válido
     * para su tipo (nombre, extensión, tipo declarado y firma real). Después guarda el archivo y sus metadatos;
     * si fallan los metadatos, borra el archivo para no dejar huérfanos en disco.
     *
     * @param orderId id de la orden
     * @param kind    tipo de adjunto
     * @param file    archivo subido
     * @return los metadatos del adjunto guardado
     * @throws ResourceNotFoundException         {@code ORDER_NOT_FOUND}
     * @throws ConflictException                 {@code ORDER_NOT_ASSIGNED} si la orden no tiene conductor
     * @throws FileValidationException           si el archivo no es válido para {@code kind}
     * @throws OrderServiceUnavailableException  si order-service no responde
     */
    public AttachmentResponse upload(UUID orderId, AttachmentKind kind, MultipartFile file) {
        OrderInfo order = findOrder(orderId);
        if (order.driverId() == null) {
            throw new ConflictException(ConflictException.ORDER_NOT_ASSIGNED,
                    "La orden " + orderId + " no tiene conductor asignado; asígnale uno antes de adjuntar archivos");
        }

        String fileName = sanitizeFileName(file.getOriginalFilename());
        String contentType = validate(kind, file, fileName);

        String key;
        try (InputStream content = file.getInputStream()) {
            key = fileStorage.store(content, FileSignatures.extensionFor(contentType));
        } catch (IOException e) {
            throw new FileStorageException("No se pudo leer el archivo subido", e);
        }

        try {
            Attachment saved = attachmentRepository.saveAndFlush(
                    new Attachment(orderId, kind, fileName, contentType, file.getSize(), key));
            log.info("Adjunto subido orderId={} attachmentId={} kind={} contentType={} size={}",
                    orderId, saved.getId(), kind, contentType, file.getSize());
            return attachmentMapper.toResponse(saved);
        } catch (RuntimeException e) {
            fileStorage.delete(key);
            throw e;
        }
    }

    /**
     * @param orderId id de la orden
     * @return los adjuntos de la orden, del más antiguo al más reciente
     * @throws ResourceNotFoundException        {@code ORDER_NOT_FOUND}
     * @throws OrderServiceUnavailableException si order-service no responde
     */
    public List<AttachmentResponse> listByOrder(UUID orderId) {
        findOrder(orderId);
        return attachmentRepository.findByOrderIdOrderByUploadedAtAsc(orderId).stream()
                .map(attachmentMapper::toResponse)
                .toList();
    }

    /**
     * Busca el adjunto solo dentro de su orden, así que no se puede descargar a través de otra.
     * No consulta order-service: si el adjunto existe, su orden también.
     *
     * @param orderId      id de la orden
     * @param attachmentId id del adjunto
     * @return el archivo con su nombre, tipo y tamaño
     * @throws ResourceNotFoundException {@code ATTACHMENT_NOT_FOUND} si no existe o es de otra orden
     */
    public AttachmentDownload download(UUID orderId, UUID attachmentId) {
        Attachment attachment = attachmentRepository.findByIdAndOrderId(attachmentId, orderId)
                .orElseThrow(() -> new ResourceNotFoundException("Attachment", attachmentId));
        return new AttachmentDownload(fileStorage.load(attachment.getStorageKey()),
                attachment.getFileName(), attachment.getContentType(), attachment.getSize());
    }

    private OrderInfo findOrder(UUID orderId) {
        return orderClient.findById(orderId)
                .orElseThrow(() -> new ResourceNotFoundException("Order", orderId));
    }

    /**
     * Comprueba que no esté vacío, la extensión, el tipo declarado por el cliente y la firma real del archivo.
     * Un tipo declarado genérico ({@code application/octet-stream}) se acepta: decide la firma.
     *
     * @return el tipo de contenido detectado en los bytes del archivo
     */
    private static String validate(AttachmentKind kind, MultipartFile file, String fileName) {
        if (file.isEmpty()) {
            throw new FileValidationException("El archivo está vacío");
        }

        String extension = StringUtils.getFilenameExtension(fileName);
        extension = extension == null ? "" : extension.toLowerCase(Locale.ROOT);
        if (!kind.allowedExtensions().contains(extension)) {
            throw new FileValidationException("La extensión '" + extension + "' no está permitida para " + kind
                    + "; se admiten: " + kind.allowedExtensions());
        }

        String declared = file.getContentType();
        if (declared != null && !GENERIC_CONTENT_TYPE.equals(declared)
                && !kind.allowedContentTypes().contains(declared.toLowerCase(Locale.ROOT))) {
            throw new FileValidationException("El tipo '" + declared + "' no está permitido para " + kind
                    + "; se admiten: " + kind.allowedContentTypes());
        }

        return FileSignatures.detectContentType(readHeader(file))
                .filter(kind.allowedContentTypes()::contains)
                .orElseThrow(() -> new FileValidationException(
                        "El contenido del archivo no corresponde a un tipo permitido para " + kind
                                + " " + kind.allowedContentTypes()));
    }

    private static byte[] readHeader(MultipartFile file) {
        try (InputStream in = file.getInputStream()) {
            return in.readNBytes(FileSignatures.HEADER_LENGTH);
        } catch (IOException e) {
            throw new FileStorageException("No se pudo leer el archivo subido", e);
        }
    }

    /**
     * Se queda solo con el último segmento del nombre que envía el cliente (con separadores {@code /} o
     * {@code \}) y lo recorta a {@value #MAX_FILE_NAME_LENGTH} caracteres conservando la extensión.
     */
    static String sanitizeFileName(String original) {
        if (original == null || original.isBlank()) {
            throw new FileValidationException("El archivo necesita un nombre");
        }
        String name = StringUtils.getFilename(original.replace('\\', '/'));
        if (name == null || name.isBlank() || name.strip().equals("..")) {
            throw new FileValidationException("El nombre del archivo no es válido");
        }
        name = name.strip();
        return name.length() > MAX_FILE_NAME_LENGTH ? name.substring(name.length() - MAX_FILE_NAME_LENGTH) : name;
    }
}
