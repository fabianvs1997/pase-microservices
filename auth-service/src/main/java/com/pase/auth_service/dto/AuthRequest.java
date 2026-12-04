package com.pase.auth_service.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;

@Schema(description = "Login credentials")
public record AuthRequest(
        @Schema(example = "dispatcher@example.com") @NotBlank String email,
        @Schema(example = "S3cure-Passw0rd") @NotBlank String password) {
}
