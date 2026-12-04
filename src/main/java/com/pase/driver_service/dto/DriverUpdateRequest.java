package com.pase.driver_service.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/**
 * Datos para modificar un conductor. Ambos campos son opcionales: solo se cambia lo que se envía,
 * pero debe venir al menos uno. El número de licencia no se puede modificar.
 *
 * @param name   nuevo nombre completo (máximo 150 caracteres, no puede estar en blanco)
 * @param active {@code false} para desactivar al conductor (deja de poder recibir pedidos), {@code true} para reactivarlo
 */
@Schema(description = "Cambios a aplicar sobre un conductor; solo se modifican los campos enviados")
public record DriverUpdateRequest(
        @Schema(example = "Carlos Gómez Ruiz")
        @Size(max = 150)
        @Pattern(regexp = ".*\\S.*", message = "no debe estar en blanco")
        String name,
        @Schema(example = "false") Boolean active) {

    /** @return {@code true} si la petición trae al menos un campo que cambiar */
    @Schema(hidden = true)
    @AssertTrue(message = "debe indicar al menos un campo: name o active")
    public boolean isAnyFieldPresent() {
        return name != null || active != null;
    }
}
