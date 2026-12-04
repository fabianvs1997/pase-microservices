package com.pase.attachment_service.entity;

import java.util.Set;

/**
 * Tipo de archivo adjunto a una orden, con los tipos de contenido y extensiones que admite cada uno.
 */
public enum AttachmentKind {
    DOCUMENT(Set.of("application/pdf"), Set.of("pdf")),
    IMAGE(Set.of("image/png", "image/jpeg"), Set.of("png", "jpg", "jpeg"));

    private final Set<String> allowedContentTypes;
    private final Set<String> allowedExtensions;

    AttachmentKind(Set<String> allowedContentTypes, Set<String> allowedExtensions) {
        this.allowedContentTypes = allowedContentTypes;
        this.allowedExtensions = allowedExtensions;
    }

    /** @return los tipos de contenido (MIME, en minúsculas) aceptados para este tipo */
    public Set<String> allowedContentTypes() {
        return allowedContentTypes;
    }

    /** @return las extensiones de archivo (sin punto, en minúsculas) aceptadas para este tipo */
    public Set<String> allowedExtensions() {
        return allowedExtensions;
    }
}
