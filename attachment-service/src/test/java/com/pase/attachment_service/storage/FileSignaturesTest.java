package com.pase.attachment_service.storage;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Tests de {@link FileSignatures}: detección por números mágicos y extensión canónica.
 */
class FileSignaturesTest {

    private static final byte[] PDF = {0x25, 0x50, 0x44, 0x46, 0x2D, 0x31, 0x2E, 0x37};
    private static final byte[] PNG = {(byte) 0x89, 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A};
    private static final byte[] JPEG = {(byte) 0xFF, (byte) 0xD8, (byte) 0xFF, (byte) 0xE0, 0, 0x10, 0x4A, 0x46};
    private static final byte[] EXE = {0x4D, 0x5A, (byte) 0x90, 0, 0x03, 0, 0, 0};

    /** Reconoce PDF, PNG y JPEG por sus primeros bytes. */
    @Test
    void detectsSupportedTypes() {
        assertThat(FileSignatures.detectContentType(PDF)).hasValue("application/pdf");
        assertThat(FileSignatures.detectContentType(PNG)).hasValue("image/png");
        assertThat(FileSignatures.detectContentType(JPEG)).hasValue("image/jpeg");
    }

    /** Un ejecutable, una cabecera incompleta o un archivo vacío no se reconocen. */
    @Test
    void unknownOrTooShortHeadersAreNotDetected() {
        assertThat(FileSignatures.detectContentType(EXE)).isEmpty();
        assertThat(FileSignatures.detectContentType(new byte[]{0x25, 0x50})).isEmpty();
        assertThat(FileSignatures.detectContentType(new byte[0])).isEmpty();
    }

    /** Cada tipo admitido tiene su extensión; uno no admitido es un error. */
    @Test
    void mapsContentTypesToCanonicalExtensions() {
        assertThat(FileSignatures.extensionFor("application/pdf")).isEqualTo("pdf");
        assertThat(FileSignatures.extensionFor("image/png")).isEqualTo("png");
        assertThat(FileSignatures.extensionFor("image/jpeg")).isEqualTo("jpg");
        assertThatThrownBy(() -> FileSignatures.extensionFor("text/plain"))
                .isInstanceOf(IllegalArgumentException.class);
    }
}
