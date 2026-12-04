-- Versión para el bloqueo optimista (@Version en Driver): evita que dos actualizaciones simultáneas se pisen.
ALTER TABLE drivers ADD COLUMN version BIGINT NOT NULL DEFAULT 0;
