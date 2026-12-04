package com.pase.attachment_service.dto;

import org.springframework.core.io.Resource;

/**
 * Un archivo guardado, listo para enviarse al cliente como descarga.
 *
 * @param resource    contenido del archivo
 * @param fileName    nombre original, para la cabecera {@code Content-Disposition}
 * @param contentType tipo de contenido, para la cabecera {@code Content-Type}
 * @param size        tamaño en bytes, para la cabecera {@code Content-Length}
 */
public record AttachmentDownload(Resource resource, String fileName, String contentType, long size) {
}
