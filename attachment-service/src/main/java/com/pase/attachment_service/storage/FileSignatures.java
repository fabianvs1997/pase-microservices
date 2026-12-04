package com.pase.attachment_service.storage;

import java.util.Arrays;
import java.util.Map;
import java.util.Optional;

/**
 * Detecta el tipo real de un archivo por sus primeros bytes ("números mágicos"), para que un ejecutable
 * renombrado no pase por PDF solo porque el cliente declaró {@code application/pdf}.
 */
public final class FileSignatures {

    /** Bytes necesarios para reconocer todos los tipos admitidos. */
    public static final int HEADER_LENGTH = 8;

    private static final byte[] PDF = bytes(0x25, 0x50, 0x44, 0x46, 0x2D);                    // %PDF-
    private static final byte[] PNG = bytes(0x89, 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A); // .PNG....
    private static final byte[] JPEG = bytes(0xFF, 0xD8, 0xFF);                                 // marcador SOI

    private static final Map<String, String> EXTENSION_BY_CONTENT_TYPE = Map.of(
            "application/pdf", "pdf",
            "image/png", "png",
            "image/jpeg", "jpg");

    private FileSignatures() {
    }

    /**
     * @param header primeros bytes del archivo (al menos {@link #HEADER_LENGTH} si los hay)
     * @return el tipo de contenido detectado, o vacío si no coincide con ninguno admitido
     */
    public static Optional<String> detectContentType(byte[] header) {
        if (startsWith(header, PDF)) {
            return Optional.of("application/pdf");
        }
        if (startsWith(header, PNG)) {
            return Optional.of("image/png");
        }
        if (startsWith(header, JPEG)) {
            return Optional.of("image/jpeg");
        }
        return Optional.empty();
    }

    /**
     * @param contentType un tipo de contenido admitido
     * @return la extensión canónica, sin punto, con la que se guarda en disco
     * @throws IllegalArgumentException si el tipo no está admitido
     */
    public static String extensionFor(String contentType) {
        String extension = EXTENSION_BY_CONTENT_TYPE.get(contentType);
        if (extension == null) {
            throw new IllegalArgumentException("Tipo de contenido no admitido: " + contentType);
        }
        return extension;
    }

    private static boolean startsWith(byte[] header, byte[] signature) {
        return header.length >= signature.length
                && Arrays.equals(header, 0, signature.length, signature, 0, signature.length);
    }

    private static byte[] bytes(int... values) {
        byte[] result = new byte[values.length];
        for (int i = 0; i < values.length; i++) {
            result[i] = (byte) values[i];
        }
        return result;
    }
}
