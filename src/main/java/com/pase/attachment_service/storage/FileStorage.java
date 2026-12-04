package com.pase.attachment_service.storage;

import org.springframework.core.io.Resource;

import java.io.InputStream;

/**
 * Dónde viven los bytes de los adjuntos. La aplicación solo conoce claves opacas, así que el disco local
 * se puede cambiar por almacenamiento de objetos (S3, GCS...) sin tocar los servicios.
 */
public interface FileStorage {

    /**
     * Guarda el contenido bajo una clave nueva y única.
     *
     * @param content   bytes del archivo
     * @param extension extensión sin punto, p. ej. {@code pdf}
     * @return la clave que hay que persistir y pasar luego a {@link #load} o {@link #delete}
     */
    String store(InputStream content, String extension);

    /**
     * @param key clave devuelta por {@link #store}
     * @return el archivo guardado bajo esa clave
     */
    Resource load(String key);

    /**
     * Borra el archivo; si ya no existe, no hace nada.
     *
     * @param key clave devuelta por {@link #store}
     */
    void delete(String key);
}
