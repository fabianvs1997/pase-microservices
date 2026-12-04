package com.pase.attachment_service.storage;

import com.pase.attachment_service.config.StorageProperties;
import com.pase.attachment_service.exception.FileStorageException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.core.io.PathResource;
import org.springframework.core.io.Resource;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.UUID;
import java.util.regex.Pattern;

/**
 * Guarda los archivos en el disco local, bajo {@code app.storage.path}. Los nombres se generan
 * (UUID aleatorio + extensión), así que nada de lo que envía el cliente forma parte de una ruta en disco.
 */
@Component
public class LocalFileStorage implements FileStorage {

    private static final Logger log = LoggerFactory.getLogger(LocalFileStorage.class);
    private static final Pattern EXTENSION = Pattern.compile("[a-z0-9]{1,10}");

    private final Path root;

    /**
     * Crea la carpeta raíz si no existe; si no se puede crear, el servicio no arranca.
     *
     * @param properties configuración del almacenamiento
     */
    public LocalFileStorage(StorageProperties properties) {
        this.root = Paths.get(properties.path()).toAbsolutePath().normalize();
        try {
            Files.createDirectories(root);
        } catch (IOException e) {
            throw new UncheckedIOException("No se pudo crear la carpeta de almacenamiento " + root, e);
        }
        log.info("Almacenamiento local listo en {}", root);
    }

    @Override
    public String store(InputStream content, String extension) {
        if (extension == null || !EXTENSION.matcher(extension).matches()) {
            throw new IllegalArgumentException("Extensión de archivo no válida: " + extension);
        }
        String key = UUID.randomUUID() + "." + extension;
        try {
            Files.copy(content, resolve(key));
            return key;
        } catch (IOException e) {
            throw new FileStorageException("No se pudo guardar el archivo", e);
        }
    }

    @Override
    public Resource load(String key) {
        Path file = resolve(key);
        if (!Files.isRegularFile(file)) {
            throw new FileStorageException("No existe el archivo guardado con la clave " + key, null);
        }
        return new PathResource(file);
    }

    @Override
    public void delete(String key) {
        try {
            Files.deleteIfExists(resolve(key));
        } catch (IOException e) {
            throw new FileStorageException("No se pudo borrar el archivo " + key, e);
        }
    }

    /** Convierte la clave en ruta y rechaza cualquier clave que salga de la carpeta raíz. */
    private Path resolve(String key) {
        Path file = root.resolve(key).normalize();
        if (!root.equals(file.getParent())) {
            throw new FileStorageException("La clave sale de la carpeta de almacenamiento: " + key, null);
        }
        return file;
    }
}
