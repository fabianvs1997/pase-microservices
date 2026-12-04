package com.pase.attachment_service.storage;

import com.pase.attachment_service.config.StorageProperties;
import com.pase.attachment_service.exception.FileStorageException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.core.io.Resource;

import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Tests de {@link LocalFileStorage} sobre una carpeta temporal.
 */
class LocalFileStorageTest {

    @TempDir
    Path tempDir;

    private Path root;
    private LocalFileStorage storage;

    @BeforeEach
    void setUp() {
        root = tempDir.resolve("uploads");
        storage = new LocalFileStorage(new StorageProperties(root.toString()));
    }

    /** La carpeta raíz se crea al construir el almacenamiento. */
    @Test
    void createsRootDirectoryOnStartup() {
        assertThat(root).isDirectory();
    }

    /** Cada archivo recibe una clave única con su extensión y se puede leer de vuelta. */
    @Test
    void storesUnderUniqueKeyAndLoadsBack() throws Exception {
        String key = storage.store(new ByteArrayInputStream(bytes("hola")), "pdf");
        String other = storage.store(new ByteArrayInputStream(bytes("hola")), "pdf");

        assertThat(key).endsWith(".pdf").isNotEqualTo(other);
        Resource resource = storage.load(key);
        assertThat(resource.exists()).isTrue();
        assertThat(resource.getContentAsByteArray()).isEqualTo(bytes("hola"));
    }

    /** Borrar elimina el archivo; borrar uno que ya no existe no falla. */
    @Test
    void deleteRemovesFileAndIgnoresMissingOnes() {
        String key = storage.store(new ByteArrayInputStream(bytes("x")), "png");

        storage.delete(key);
        storage.delete(key);

        assertThat(root.resolve(key)).doesNotExist();
    }

    /** Pedir una clave que no existe es un error de almacenamiento. */
    @Test
    void loadingMissingKeyFails() {
        assertThatThrownBy(() -> storage.load("no-existe.pdf"))
                .isInstanceOf(FileStorageException.class);
    }

    /** Ninguna clave puede apuntar fuera de la carpeta raíz. */
    @Test
    void rejectsKeysThatEscapeTheRootDirectory() {
        assertThatThrownBy(() -> storage.load("../fuera.pdf"))
                .isInstanceOf(FileStorageException.class);
        assertThatThrownBy(() -> storage.delete("../../fuera.pdf"))
                .isInstanceOf(FileStorageException.class);
    }

    /** Una extensión con caracteres de ruta se rechaza antes de tocar el disco. */
    @Test
    void rejectsExtensionsWithPathCharacters() {
        assertThatThrownBy(() -> storage.store(new ByteArrayInputStream(bytes("x")), "/../pdf"))
                .isInstanceOf(IllegalArgumentException.class);
    }

    private static byte[] bytes(String s) {
        return s.getBytes(StandardCharsets.UTF_8);
    }
}
